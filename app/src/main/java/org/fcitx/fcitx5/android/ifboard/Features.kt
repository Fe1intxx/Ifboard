/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 功能是否可用。关掉或还没配置的功能，菜单栏、磁贴、设置和分享菜单里都不出现。
 */
package org.fcitx.fcitx5.android.ifboard

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.preference.PreferenceManager
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync
import org.fcitx.fcitx5.android.ifboard.clipsync.FileSendActivity
import org.fcitx.fcitx5.android.ifboard.clipsync.ClipSyncTile
import org.fcitx.fcitx5.android.ifboard.clipsync.ReceiveTileService

object Features {
    const val PREF_TRANSFER = "ifb_feature_transfer"
    const val PREF_SYNC = "ifb_feature_sync"

    private val app: Context get() = FcitxApplication.getInstance()

    /** 同步总开关：关掉后剪贴板同步、词库同步和文件传输都停，入口也都不出现；已经填好的内容留着 */
    val syncEnabled: Boolean
        get() = PreferenceManager.getDefaultSharedPreferences(app).getBoolean(PREF_SYNC, true)

    fun setSyncEnabled(on: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(app).edit().putBoolean(PREF_SYNC, on).apply()
        if (!on) IfboardSync.cancelPending()
        ClipSync.applyEnabled()
        applyShareTarget()
    }

    /** 文件传输的开关：关掉后不发也不收 */
    val transferEnabled: Boolean
        get() = syncEnabled && PreferenceManager.getDefaultSharedPreferences(app).getBoolean(PREF_TRANSFER, true)

    /** 总开关开着，而且已经和别的设备配对 */
    val transferAvailable: Boolean get() = transferEnabled && ClipSync.isPaired()

    /** 剪贴板历史关掉后没有内容可同步，入口也一起收起 */
    val clipSyncAvailable: Boolean get() = syncEnabled && clipboardAvailable && ClipSync.isPaired()

    val clipboardAvailable: Boolean get() = AppPrefs.getInstance().clipboard.clipboardListening.getValue()

    val dictSyncAvailable: Boolean get() = syncEnabled && IfboardSync.configured(app)

    /** 系统分享菜单里的「Ifboard 传输」和下拉栏的「传输文件」、剪贴板磁贴跟着开关和配对状态走 */
    fun applyShareTarget() {
        val transfer = transferAvailable
        val clip = clipSyncAvailable && ClipSync.isEnabled()
        val pm = app.packageManager
        for ((cls, on) in listOf(
            FileSendActivity::class.java to transfer, ReceiveTileService::class.java to transfer,
            ClipSyncTile::class.java to clip
        )) {
            val want = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            val name = ComponentName(app, cls)
            if (pm.getComponentEnabledSetting(name) != want) {
                pm.setComponentEnabledSetting(name, want, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
