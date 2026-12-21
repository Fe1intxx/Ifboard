/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「高级」分类页 —— 系统兼容、数据导入导出、底层 Fcitx 专家选项与故障排查。
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceScreen
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.data.UserDataManager
import org.fcitx.fcitx5.android.ifboard.CloudBackup
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.common.showWarm
import org.fcitx.fcitx5.android.ui.common.withLoadingDialog
import org.fcitx.fcitx5.android.ui.main.LogActivity
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.AppUtil
import org.fcitx.fcitx5.android.utils.buildDocumentsProviderIntent
import org.fcitx.fcitx5.android.utils.buildPrimaryStorageIntent
import org.fcitx.fcitx5.android.utils.formatDateTime
import org.fcitx.fcitx5.android.utils.importErrorDialog
import org.fcitx.fcitx5.android.utils.iso8601UTCDateTime
import org.fcitx.fcitx5.android.utils.lazyRoute
import org.fcitx.fcitx5.android.utils.navigateWithAnim
import org.fcitx.fcitx5.android.utils.queryFileName
import org.fcitx.fcitx5.android.utils.startActivity
import org.fcitx.fcitx5.android.utils.toast

class CategoryAdvancedFragment : CategoryPreferenceFragment(AppPrefs.getInstance().advanced) {

    private val args by lazyRoute<SettingsRoute.CategoryAdvanced>()
    private val viewModel: MainViewModel by activityViewModels()

    private var exportTimestamp = System.currentTimeMillis()
    private lateinit var exportLauncher: ActivityResultLauncher<String>
    private lateinit var importLauncher: ActivityResultLauncher<String>

    override fun highlightTargetKey(): String? = args.highlightKey

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        importLauncher =
            registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri == null) return@registerForActivityResult
                val ctx = requireContext()
                val cr = ctx.contentResolver
                lifecycleScope.withLoadingDialog(ctx) {
                    val name = cr.queryFileName(uri) ?: return@withLoadingDialog
                    if (!name.endsWith(".zip")) {
                        ctx.importErrorDialog(R.string.exception_user_data_filename, name)
                        return@withLoadingDialog
                    }
                    restore(ctx) { cr.openInputStream(uri)!! }
                }
            }
        exportLauncher =
            registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
                if (uri == null) return@registerForActivityResult
                val ctx = requireContext()
                lifecycleScope.withLoadingDialog(ctx) {
                    try {
                        withContext(Dispatchers.IO) {
                            val outputStream = ctx.contentResolver.openOutputStream(uri)!!
                            UserDataManager.export(outputStream, exportTimestamp).getOrThrow()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        ctx.toast(e)
                    }
                }
            }
    }

    /** 恢复备份并重启应用；失败时把引擎重新开起来 */
    private suspend fun restore(ctx: Context, keepUndo: Boolean = true, open: suspend () -> InputStream) {
        try {
            val src = withContext(Dispatchers.IO) { open() }
            FcitxDaemon.stopFcitx()
            val metadata = withContext(Dispatchers.IO) {
                src.use { UserDataManager.import(it, keepUndo).getOrThrow() }
            }
            AppUtil.showRestartNotification(ctx)
            ctx.toast(getString(R.string.user_data_imported, formatDateTime(metadata.exportTime)))
            lifecycleScope.launch {
                delay(400L)
                AppUtil.exit()
            }
        } catch (e: Exception) {
            FcitxDaemon.startFcitx()
            ctx.importErrorDialog(e)
        }
    }

    private fun confirmRestore(ctx: Context, onYes: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle("用备份恢复？")
            .setMessage(
                "会换成备份里的设置、主题和词库。恢复前会自动存一份现在的，不满意可以换回来。\n\n" +
                    "本机的配对、密码和登录不变。开着同步的话，恢复后和云端逐个比较，保留较新的那份。"
            )
            .setPositiveButton("继续") { _, _ -> onYes() }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .showWarm()
    }

    private fun restoreFromCloud(ctx: Context) {
        lifecycleScope.withLoadingDialog(ctx) {
            val items = runCatching { CloudBackup.list(ctx) }.getOrElse {
                ctx.toast(it.message ?: "读取失败")
                return@withLoadingDialog
            }
            if (items.isEmpty()) {
                ctx.toast("云端还没有备份")
                return@withLoadingDialog
            }
            AlertDialog.Builder(ctx)
                .setTitle("选一份备份")
                .setItems(items.map { (if (it.mine) "本机 " else "") + it.label }.toTypedArray()) { _, i ->
                    confirmRestore(ctx) {
                        lifecycleScope.withLoadingDialog(ctx) { restore(ctx) { CloudBackup.load(ctx, items[i]).inputStream() } }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .create()
                .showWarm()
        }
    }

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        val ctx = screen.context
        val adv = AppPrefs.getInstance().advanced

        screen.addSection("备份与恢复") {
            addKeyedLongClickPreference(
                key = "ifb_adv_browse_data",
                titleRes = R.string.browse_user_data_dir,
                summary = "用系统文件管理器打开 Rime 词典与配置目录",
                onClick = {
                    try {
                        ctx.startActivity(buildDocumentsProviderIntent())
                    } catch (e: Exception) {
                        ctx.toast(e)
                    }
                },
                onLongClick = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ({
                    try {
                        ctx.startActivity(buildPrimaryStorageIntent())
                    } catch (e: Exception) {
                        ctx.toast(e)
                    }
                }) else null
            )
            addKeyedPreference(
                key = "ifb_adv_export_data",
                title = "备份到文件",
                summary = "设置、主题、词库和剪贴板历史打成一个压缩包。不含密码、配对信息和能重新下载的大模型"
            ) {
                lifecycleScope.withLoadingDialog(ctx) {
                    viewModel.fcitx.runOnReady { save() }
                    exportTimestamp = System.currentTimeMillis()
                    exportLauncher.launch("Ifboard_${iso8601UTCDateTime(exportTimestamp)}.zip")
                }
            }
            addKeyedPreference(
                key = "ifb_adv_import_data",
                title = "从文件恢复",
                summary = "选一个以前备份的压缩包"
            ) { confirmRestore(ctx) { importLauncher.launch("application/zip") } }
            if (CloudBackup.available(ctx)) {
                addKeyedPreference(
                    key = "ifb_adv_cloud_backup",
                    title = "备份到云端",
                    summary = "存到正在用的同步方式里，每台设备留最近 3 份。平时的同步不受影响，换手机或改坏了设置时用得上"
                ) {
                    lifecycleScope.withLoadingDialog(ctx) {
                        viewModel.fcitx.runOnReady { save() }
                        runCatching { CloudBackup.save(ctx) }
                            .onSuccess { ctx.toast("已备份到 $it") }
                            .onFailure { ctx.toast(it.message ?: "备份失败") }
                    }
                }
                addKeyedPreference(
                    key = "ifb_adv_cloud_restore",
                    title = "从云端恢复",
                    summary = "这台设备或别的安卓设备存过的备份"
                ) { restoreFromCloud(ctx) }
            }
            if (UserDataManager.undoFile.isFile) addKeyedPreference(
                key = "ifb_adv_undo_restore",
                title = "换回恢复之前的样子",
                summary = "撤销上一次恢复，" + formatDateTime(UserDataManager.undoFile.lastModified()) + " 自动存的"
            ) {
                confirmRestore(ctx) {
                    lifecycleScope.withLoadingDialog(ctx) { restore(ctx, keepUndo = false) { UserDataManager.undoFile.inputStream() } }
                }
            }
        }

        screen.addSection("兼容与系统集成") {
            addManaged(
                adv,
                "ignore_system_cursor",
                "hide_key_config",
                "vivo_keypress_workaround",
                "ignore_system_window_insets"
            )
        }

        screen.addSection("专家选项（Fcitx 引擎）") {
            addKeyedPreference(
                key = "ifb_adv_addons",
                titleRes = R.string.addons,
                summary = "Fcitx 各个模块的开关与设置"
            ) { navigateWithAnim(SettingsRoute.AddonList) }
            addKeyedPreference(
                key = "ifb_adv_plugins",
                titleRes = R.string.plugins,
                summary = "已安装的扩展插件"
            ) { navigateWithAnim(SettingsRoute.Plugin) }
        }

        screen.addSection("故障排查与开发者") {
            addKeyedPreference(
                key = "ifb_adv_log",
                titleRes = R.string.real_time_logs,
                summary = "查看运行日志，排查分词、滑行与同步问题"
            ) {
                ctx.startActivity<LogActivity>()
            }
            addKeyedPreference(
                key = "ifb_adv_restart_fcitx",
                titleRes = R.string.restart_fcitx_instance,
                summary = "重新加载底层输入引擎（保留个人配置与词库）"
            ) {
                AlertDialog.Builder(ctx)
                    .setTitle(R.string.restart_fcitx_instance)
                    .setMessage(R.string.restart_fcitx_instance_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        lifecycleScope.launch {
                            FcitxDaemon.restartFcitx()
                            this@CategoryAdvancedFragment.context?.toast(R.string.done)
                        }
                    }
                    .create()
                    .showWarm()
            }
            addKeyedPreference(
                key = "ifb_adv_developer",
                titleRes = R.string.developer,
                summary = "详细日志、EditorInfo 检查器、重置运行数据与堆内存转储"
            ) {
                navigateWithAnim(SettingsRoute.Developer)
            }
        }
    }
}
