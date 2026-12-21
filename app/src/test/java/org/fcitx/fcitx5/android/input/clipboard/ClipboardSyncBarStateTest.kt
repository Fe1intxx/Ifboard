/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.clipboard

import org.fcitx.fcitx5.android.ifboard.SyncPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardSyncBarStateTest {

    private fun base() = ClipboardSyncBarState.Snapshot(
        syncFeatureEnabled = true,
        panelSyncEnabled = true,
        clipSyncEnabled = true,
        paired = true,
        connectedHubName = null,
        onlinePeerNames = emptyList(),
        relayConnected = false,
        pcTooOld = false,
        configuredMethod = SyncPlan.Method.Cloudflare
    )

    @Test
    fun hidesWhenGlobalSyncDisabledOrPanelToggleOff() {
        assertFalse(ClipboardSyncBarState.render(base().copy(syncFeatureEnabled = false)).visible)
        assertFalse(ClipboardSyncBarState.render(base().copy(panelSyncEnabled = false)).visible)
    }

    @Test
    fun rendersLanPeersAndAllFourChannels() {
        val lanOne = ClipboardSyncBarState.render(
            base().copy(connectedHubName = "我的电脑", onlinePeerNames = listOf("我的电脑"))
        )
        assertTrue(lanOne.visible)
        assertTrue(lanOne.active)
        assertEquals("我的电脑 · 局域网", lanOne.statusText)

        val lanMany = ClipboardSyncBarState.render(
            base().copy(connectedHubName = "我的电脑", onlinePeerNames = listOf("我的电脑", "iPad"))
        )
        assertEquals("我的电脑 等 2 台 · 局域网", lanMany.statusText)

        val cf = ClipboardSyncBarState.render(base().copy(relayConnected = true))
        assertTrue(cf.active)
        assertEquals("已连接 · Cloudflare", cf.statusText)

        val dav = ClipboardSyncBarState.render(base().copy(configuredMethod = SyncPlan.Method.WebDav))
        assertTrue(dav.active)
        assertEquals("WebDAV", dav.statusText)

        val od = ClipboardSyncBarState.render(base().copy(configuredMethod = SyncPlan.Method.OneDrive))
        assertTrue(od.active)
        assertEquals("OneDrive", od.statusText)

        val lanIdle = ClipboardSyncBarState.render(base().copy(configuredMethod = SyncPlan.Method.Lan))
        assertFalse(lanIdle.active)
        assertEquals("局域网未连接", lanIdle.statusText)
    }

    @Test
    fun handlesUnpairedPausedAndInferMethod() {
        val unpaired = ClipboardSyncBarState.render(base().copy(paired = false))
        assertTrue(unpaired.visible)
        assertEquals("未配对", unpaired.statusText)

        val paused = ClipboardSyncBarState.render(base().copy(clipSyncEnabled = false))
        assertEquals("同步已暂停", paused.statusText)

        assertEquals(
            SyncPlan.Method.Cloudflare,
            ClipboardSyncBarState.inferMethodNoDecrypt(null, relayUrlFilled = true, webdavUserFilled = true, oneDriveLoggedIn = true)
        )
        assertEquals(
            SyncPlan.Method.WebDav,
            ClipboardSyncBarState.inferMethodNoDecrypt(null, relayUrlFilled = false, webdavUserFilled = true, oneDriveLoggedIn = true)
        )
        assertEquals(
            SyncPlan.Method.OneDrive,
            ClipboardSyncBarState.inferMethodNoDecrypt(null, relayUrlFilled = false, webdavUserFilled = false, oneDriveLoggedIn = true)
        )
        assertEquals(
            SyncPlan.Method.Lan,
            ClipboardSyncBarState.inferMethodNoDecrypt(null, relayUrlFilled = false, webdavUserFilled = false, oneDriveLoggedIn = false)
        )
        assertEquals(
            SyncPlan.Method.WebDav,
            ClipboardSyncBarState.inferMethodNoDecrypt("webdav", relayUrlFilled = true, webdavUserFilled = false, oneDriveLoggedIn = false)
        )
    }
}
