/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 键盘内剪贴板面板标题旁连接信息的纯内存状态格式化（不触碰网络与 Keystore 解密）。
 */
package org.fcitx.fcitx5.android.input.clipboard

import org.fcitx.fcitx5.android.ifboard.SyncPlan

object ClipboardSyncBarState {

    /** 剪贴板面板标题旁是否显示连接信息（默认开） */
    const val PREF_SHOW_PANEL_SYNC = "ifb_clip_panel_sync"

    /** PairingStore 密文键名：只判空不解密，避免在键盘首帧触发 AndroidKeyStore */
    internal const val PREF_PAIR_V3 = "ifb_clip_pair_v3"

    data class Snapshot(
        val syncFeatureEnabled: Boolean,
        val panelSyncEnabled: Boolean,
        val clipSyncEnabled: Boolean,
        val paired: Boolean,
        val connectedHubName: String?,
        val onlinePeerNames: List<String>,
        val relayConnected: Boolean,
        val pcTooOld: Boolean,
        val configuredMethod: SyncPlan.Method,
        val syncing: Boolean = false
    )

    data class Display(
        val visible: Boolean,
        val active: Boolean,
        val statusText: String
    )

    /** 按纯内存字段推断当前主同步方式（不触碰 WebDavSecret / Keystore） */
    fun inferMethodNoDecrypt(
        savedMethodKey: String?,
        relayUrlFilled: Boolean,
        webdavUserFilled: Boolean,
        oneDriveLoggedIn: Boolean
    ): SyncPlan.Method = SyncPlan.Method.of(savedMethodKey) ?: when {
        relayUrlFilled -> SyncPlan.Method.Cloudflare
        webdavUserFilled -> SyncPlan.Method.WebDav
        oneDriveLoggedIn -> SyncPlan.Method.OneDrive
        else -> SyncPlan.Method.Lan
    }

    fun render(s: Snapshot): Display {
        if (!s.syncFeatureEnabled || !s.panelSyncEnabled) {
            return Display(
                visible = false,
                active = false,
                statusText = ""
            )
        }
        if (!s.paired) {
            return Display(
                visible = true,
                active = false,
                statusText = "未配对"
            )
        }
        if (!s.clipSyncEnabled) {
            return Display(
                visible = true,
                active = false,
                statusText = "同步已暂停"
            )
        }
        if (s.syncing) {
            return Display(
                visible = true,
                active = true,
                statusText = "同步中…"
            )
        }
        if (s.pcTooOld) {
            return Display(
                visible = true,
                active = false,
                statusText = "电脑端需升级"
            )
        }
        val hub = s.connectedHubName?.takeIf { it.isNotBlank() }
        if (hub != null) {
            val count = maxOf(1, s.onlinePeerNames.size)
            val peerPart = if (count > 1) "$hub 等 $count 台" else hub
            return Display(
                visible = true,
                active = true,
                statusText = "$peerPart · 局域网"
            )
        }
        if (s.relayConnected) {
            val peerPart = when (s.onlinePeerNames.size) {
                0 -> "已连接"
                1 -> s.onlinePeerNames[0]
                else -> "${s.onlinePeerNames.size} 台设备"
            }
            return Display(
                visible = true,
                active = true,
                statusText = "$peerPart · Cloudflare"
            )
        }
        val standby = when (s.configuredMethod) {
            SyncPlan.Method.Cloudflare -> "Cloudflare 待机"
            SyncPlan.Method.WebDav -> "WebDAV"
            SyncPlan.Method.OneDrive -> "OneDrive"
            SyncPlan.Method.Lan -> "局域网未连接"
        }
        return Display(
            visible = true,
            active = s.configuredMethod == SyncPlan.Method.WebDav || s.configuredMethod == SyncPlan.Method.OneDrive,
            statusText = standby
        )
    }
}
