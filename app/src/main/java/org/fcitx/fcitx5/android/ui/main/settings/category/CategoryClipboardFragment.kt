/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「剪贴板」分类页 —— 本机剪贴板历史与短信验证码。跨设备同步在「同步与传输」
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import org.fcitx.fcitx5.android.data.clipboard.ClipboardManager
import org.fcitx.fcitx5.android.utils.toast
import android.Manifest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ifboard.Features
import org.fcitx.fcitx5.android.ifboard.SmsCodeHelper
import org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync
import org.fcitx.fcitx5.android.input.clipboard.ClipboardSyncBarState
import org.fcitx.fcitx5.android.ui.common.showWarm
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.lazyRoute

class CategoryClipboardFragment : CategoryPreferenceFragment(AppPrefs.getInstance().clipboard) {

    private val args by lazyRoute<SettingsRoute.CategoryClipboard>()

    private var smsOtpPref: SwitchPreferenceCompat? = null
    private var historySection: PreferenceCategory? = null
    private var panelSyncPref: SwitchPreferenceCompat? = null
    private var masterPref: SwitchPreferenceCompat? = null

    private val smsPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val ctx = context
            if (ctx != null && !SmsCodeHelper.hasSmsPermission(ctx)) {
                // 没有权限就用不了，开关不能停在打开；系统不再弹窗询问时带去权限页
                SmsCodeHelper.setEnabled(ctx, false)
                if (!shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS)) AlertDialog.Builder(ctx)
                    .setTitle("需要短信权限")
                    .setMessage("没有「短信」权限就读不到验证码。在应用的权限页里打开它，再回来打开这个开关。")
                    .setPositiveButton("去设置") { _, _ ->
                        runCatching {
                            startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", ctx.packageName, null)
                                )
                            )
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .create()
                    .showWarm()
            }
            refreshSmsSummary()
        }

    override fun highlightTargetKey(): String? = args.highlightKey

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        val ctx = screen.context

        screen.addSection("剪贴板") {
            masterPref = SwitchPreferenceCompat(ctx).apply {
                key = AppPrefs.getInstance().clipboard.clipboardListening.key
                title = "剪贴板"
                summary = "关掉后不再记录，键盘菜单里的剪贴板、粘贴提示和剪贴板同步也都收起来"
                isIconSpaceReserved = false
                isSingleLineTitle = false
                isPersistent = false
                isChecked = Features.clipboardAvailable
                setOnPreferenceChangeListener { _, on ->
                    AppPrefs.getInstance().clipboard.clipboardListening.setValue(on as Boolean)
                    ClipSync.applyEnabled()
                    render()
                    true
                }
            }.also { addPreference(it) }
        }

        historySection = screen.addSection("历史记录") {
            val clip = AppPrefs.getInstance().clipboard
            addManaged(clip, *clip.managedPreferencesUi.map { it.key }
                .filter { it != clip.clipboardListening.key }.toTypedArray())
            panelSyncPref = SwitchPreferenceCompat(ctx).apply {
                key = ClipboardSyncBarState.PREF_SHOW_PANEL_SYNC
                title = "键盘剪贴板里显示连接信息"
                summary = "在「剪贴板」标题旁显示连着哪台设备，点一下马上同步"
                setDefaultValue(true)
                isIconSpaceReserved = false
                isSingleLineTitle = false
            }.also { addPreference(it) }
            addKeyedPreference(
                key = "ifb_sync_clear_clipboard",
                titleRes = R.string.clear_clb_db,
                summary = "永久删除本机已保存的全部剪贴板历史记录"
            ) {
                AlertDialog.Builder(ctx)
                    .setTitle(R.string.clear_clb_db)
                    .setMessage(R.string.clear_clp_db_confirm)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) { ClipboardManager.nukeTable() }
                            this@CategoryClipboardFragment.context?.toast(R.string.done)
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .create()
                    .showWarm(destructive = true)
            }
        }

        screen.addSection("短信验证码") {
            smsOtpPref = SwitchPreferenceCompat(ctx).apply {
                key = "ifb_sms_otp_ctrl"
                title = "短信验证码自动复制"
                isIconSpaceReserved = false
                isSingleLineTitle = false
                isPersistent = false
                isChecked = SmsCodeHelper.isEnabled(ctx)
                setOnPreferenceChangeListener { _, newValue ->
                    val on = newValue == true
                    SmsCodeHelper.setEnabled(ctx, on)
                    if (on && !SmsCodeHelper.hasSmsPermission(ctx)) {
                        smsPermissionLauncher.launch(
                            arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
                        )
                    }
                    refreshSmsSummary()
                    true
                }
            }.also { addPreference(it) }
        }

        refreshSmsSummary()
        render()
    }

    /** 总开关关着时只留开关本身；短信验证码不靠剪贴板历史，一直在 */
    private fun render() {
        val on = Features.clipboardAvailable
        masterPref?.isChecked = on // 键盘的剪贴板面板里也能改
        historySection?.isVisible = on
        panelSyncPref?.isVisible = on && Features.syncEnabled
    }

    override fun onResume() {
        super.onResume()
        render()
        refreshSmsSummary()
    }

    private fun refreshSmsSummary() {
        val ctx = context ?: return
        val enabled = SmsCodeHelper.isEnabled(ctx)
        smsOtpPref?.isChecked = enabled
        smsOtpPref?.summary = when {
            !enabled -> "已关闭；开启后可自动提取短信验证码并显示在工具栏"
            SmsCodeHelper.hasSmsPermission(ctx) -> "已就绪 · 收到验证码短信将自动复制并在工具栏一键粘贴"
            else -> "已开启，等待授予「读取/接收短信」权限（重新开关一次或前往系统权限页授权）"
        }
    }
}
