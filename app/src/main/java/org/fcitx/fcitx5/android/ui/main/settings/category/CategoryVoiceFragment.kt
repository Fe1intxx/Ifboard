/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「语音输入」分类页
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ifboard.voice.OfflineVoiceModel
import org.fcitx.fcitx5.android.ui.common.showWarm
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.lazyRoute

class CategoryVoiceFragment : CategoryPreferenceFragment(AppPrefs.getInstance().keyboard) {

    private val args by lazyRoute<SettingsRoute.CategoryVoice>()

    private var voiceStatusPref: Preference? = null
    private var voiceDeletePref: Preference? = null

    override fun highlightTargetKey(): String? = args.highlightKey

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        val ctx = screen.context

        screen.addSection("语音输入") {
            addManaged(
                AppPrefs.getInstance().keyboard,
                "show_voice_input_button",
                "preferred_voice_input"
            )
            voiceStatusPref = addKeyedPreference(
                key = "ifb_offline_voice_status",
                title = "中英离线语音模型"
            ) { onVoiceStatusClick() }
            addPreference(SwitchPreferenceCompat(ctx).apply {
                key = OfflineVoiceModel.PREF_ENABLED
                title = "语音输入优先用离线识别"
                summary = "已下载模型时，中文 / 英文语音在手机本地识别：不联网、声音不离开手机，边说边出字"
                isIconSpaceReserved = false
                isSingleLineTitle = false
                setDefaultValue(true)
            })
            voiceDeletePref = addKeyedPreference(
                key = "ifb_offline_voice_delete",
                title = "删除离线语音模型",
                summary = "释放空间，语音输入改回系统识别服务"
            ) {
                AlertDialog.Builder(ctx)
                    .setTitle("删除离线语音模型？")
                    .setMessage("删除后需要重新下载才能离线识别。")
                    .setPositiveButton("删除") { _, _ ->
                        OfflineVoiceModel.delete(ctx)
                        disk = false to 0L
                        renderVoice(OfflineVoiceModel.state.value)
                    }
                    .setNegativeButton("取消", null)
                    .create()
                    .showWarm(destructive = true)
            }
        }

        renderVoice(OfflineVoiceModel.state.value)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                OfflineVoiceModel.state.collect {
                    // 下载完、失败或删掉后，磁盘上的东西变了
                    if (it !is OfflineVoiceModel.State.Downloading && it !is OfflineVoiceModel.State.Unpacking) refreshDisk()
                    renderVoice(it)
                }
            }
        }
    }

    /** 模型装没装、占多大：在后台读好再显示，下载进度刷新时不去扫目录 */
    private var disk: Pair<Boolean, Long>? = null
    private var diskJob: kotlinx.coroutines.Job? = null

    private fun refreshDisk() {
        val app = context?.applicationContext ?: return
        diskJob?.cancel()
        diskJob = lifecycleScope.launch {
            disk = withContext(Dispatchers.IO) {
                val ok = OfflineVoiceModel.installed(app)
                ok to (if (ok) OfflineVoiceModel.sizeOnDisk(app) else 0L)
            }
            renderVoice(OfflineVoiceModel.state.value)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDisk()
    }

    private fun renderVoice(state: OfflineVoiceModel.State) {
        val d = disk
        val installed = d?.first == true
        voiceStatusPref?.summary = when (state) {
            is OfflineVoiceModel.State.Downloading ->
                "正在下载 ${OfflineVoiceModel.mb(state.done)} / ${OfflineVoiceModel.mb(state.total)}（${state.done * 100 / state.total.coerceAtLeast(1)}%），点按可取消"
            is OfflineVoiceModel.State.Unpacking -> "正在校验并解压…"
            is OfflineVoiceModel.State.Failed -> "下载失败：${state.message}。点按重试（会接着上次的进度）"
            else -> if (d == null) {
                "正在读取…"
            } else if (installed) {
                "已安装（${OfflineVoiceModel.mb(d.second)}，sherpa-onnx 中英混合流式模型）"
            } else {
                "未下载。点按下载（约 ${OfflineVoiceModel.mb(OfflineVoiceModel.SIZE)}，建议连接 Wi-Fi）"
            }
        }
        voiceDeletePref?.isEnabled = installed && !OfflineVoiceModel.busy
    }

    private fun onVoiceStatusClick() {
        val ctx = requireContext()
        when {
            OfflineVoiceModel.busy -> AlertDialog.Builder(ctx)
                .setTitle("取消下载？")
                .setMessage("已下载的部分会保留，下次接着下载。")
                .setPositiveButton("取消下载") { _, _ -> OfflineVoiceModel.cancel() }
                .setNegativeButton("继续下载", null)
                .create()
                .showWarm(destructive = true)
            disk?.first ?: OfflineVoiceModel.installed(ctx) ->
                Toast.makeText(ctx, "离线语音模型已安装", Toast.LENGTH_SHORT).show()
            else -> AlertDialog.Builder(ctx)
                .setTitle("下载离线语音模型")
                .setMessage(
                    "k2-fsa/sherpa-onnx 官方发布的中英混合流式识别模型（带标点），约 ${OfflineVoiceModel.mb(OfflineVoiceModel.SIZE)}，" +
                        "下载后会校验 SHA-256 再解压。\n\n识别完全在手机上进行，声音不会上传。建议连接 Wi-Fi 后下载。"
                )
                .setPositiveButton("下载") { _, _ -> OfflineVoiceModel.start(ctx) }
                .setNegativeButton("以后再说", null)
                .create()
                .showWarm()
        }
    }
}
