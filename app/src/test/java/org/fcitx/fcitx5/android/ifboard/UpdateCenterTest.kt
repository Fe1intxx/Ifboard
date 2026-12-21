/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ifboard

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class UpdateCenterTest {

    private class FakeItem(
        override val id: String,
        override val name: String,
        override val category: UpdateCenter.Category,
        override val order: Int,
        private var version: String = "1.0",
        private val onCheck: suspend () -> UpdateCenter.CheckResult,
        private val onUpdate: (suspend ((UpdateCenter.Progress) -> Unit) -> Unit)? = null
    ) : UpdateCenter.UpdateItem {
        override fun currentVersion(): String = version
        fun setVersion(v: String) {
            version = v
        }
        override suspend fun check(): UpdateCenter.CheckResult = onCheck()
        override suspend fun update(onProgress: (UpdateCenter.Progress) -> Unit) {
            onUpdate?.invoke(onProgress) ?: super.update(onProgress)
        }
    }

    @Test
    fun concurrentCheckIsolatesFailuresAndRunsSyncAfterChecks() = runBlocking {
        val activeChecks = AtomicInteger(0)
        val peakConcurrency = AtomicInteger(0)
        val events = CopyOnWriteArrayList<String>()

        fun trackOverlap() {
            val cur = activeChecks.incrementAndGet()
            peakConcurrency.updateAndGet { maxOf(it, cur) }
        }

        val itemA = FakeItem(
            id = "a",
            name = "雾凇词库",
            category = UpdateCenter.Category.DICTIONARY,
            order = 10,
            onCheck = {
                trackOverlap()
                delay(80)
                activeChecks.decrementAndGet()
                events += "check:a"
                UpdateCenter.CheckResult(
                    status = UpdateCenter.CheckStatus.UPDATE_AVAILABLE,
                    currentVersion = "2026-10-01",
                    latestVersion = "2026-12-01",
                    detail = "有新版",
                    downloadSizeBytes = 20L * 1024 * 1024,
                    canAutoUpdate = true
                )
            }
        )
        val itemBroken = FakeItem(
            id = "b",
            name = "坏掉的源",
            category = UpdateCenter.Category.DICTIONARY,
            order = 20,
            onCheck = {
                trackOverlap()
                delay(40)
                activeChecks.decrementAndGet()
                events += "check:b"
                error("模拟网络超时")
            }
        )
        val itemSync = FakeItem(
            id = "sync",
            name = "词库与设置同步",
            category = UpdateCenter.Category.SYNC,
            order = 90,
            onCheck = {
                events += "sync"
                UpdateCenter.CheckResult(
                    status = UpdateCenter.CheckStatus.SYNCED,
                    currentVersion = "Cloudflare",
                    detail = "已完成"
                )
            }
        )

        val result = UpdateCenter.runCheckAll(listOf(itemSync, itemBroken, itemA)) {}

        // 输出按 order 稳定排序
        assertEquals(listOf("a", "b", "sync"), result.map { it.id })
        // 并发检查生效（a 与 b 存在重叠）
        assertTrue("expected concurrent checks, peak=${peakConcurrency.get()}", peakConcurrency.get() >= 2)
        // 同步在所有检查结束后运行
        assertEquals("sync", events.last())
        // 单项异常不影响其他项和同步
        assertEquals(UpdateCenter.CheckStatus.UPDATE_AVAILABLE, result[0].status)
        assertEquals(UpdateCenter.CheckStatus.FAILED, result[1].status)
        assertEquals("模拟网络超时", result[1].detail)
        assertEquals(UpdateCenter.CheckStatus.SYNCED, result[2].status)
    }

    @Test
    fun updateAllIsolatesFailureAndReportsProgress() = runBlocking {
        val progressEvents = mutableListOf<Int?>()
        lateinit var okItem: FakeItem
        okItem = FakeItem(
            id = "ice",
            name = "雾凇词库",
            category = UpdateCenter.Category.DICTIONARY,
            order = 10,
            version = "2026-10-01",
            onCheck = { error("unused") },
            onUpdate = { cb ->
                cb(UpdateCenter.Progress(50, 100, "下载中"))
                cb(UpdateCenter.Progress(100, 100, "部署中"))
                okItem.setVersion("2026-12-01")
            }
        )
        val failItem = FakeItem(
            id = "wx",
            name = "万象词库",
            category = UpdateCenter.Category.DICTIONARY,
            order = 20,
            version = "18.4.1",
            onCheck = { error("unused") },
            onUpdate = { error("摘要不匹配") }
        )
        val appItem = FakeItem(
            id = "app",
            name = "软件",
            category = UpdateCenter.Category.APP,
            order = 5,
            version = "1.6.0",
            onCheck = { error("unused") }
        )

        val snapshots = linkedMapOf(
            "app" to UpdateCenter.ItemSnapshot(
                id = "app",
                name = "软件",
                category = UpdateCenter.Category.APP,
                order = 5,
                currentVersion = "1.6.0",
                status = UpdateCenter.CheckStatus.UPDATE_AVAILABLE,
                externalUrl = "https://example.com/app.apk",
                canAutoUpdate = false
            ),
            "ice" to UpdateCenter.ItemSnapshot(
                id = "ice",
                name = "雾凇词库",
                category = UpdateCenter.Category.DICTIONARY,
                order = 10,
                currentVersion = "2026-10-01",
                latestVersion = "2026-12-01",
                status = UpdateCenter.CheckStatus.UPDATE_AVAILABLE,
                downloadSizeBytes = 22_000_000L,
                canAutoUpdate = true
            ),
            "wx" to UpdateCenter.ItemSnapshot(
                id = "wx",
                name = "万象词库",
                category = UpdateCenter.Category.DICTIONARY,
                order = 20,
                currentVersion = "18.4.1",
                latestVersion = "19.0.0",
                status = UpdateCenter.CheckStatus.UPDATE_AVAILABLE,
                downloadSizeBytes = 26_000_000L,
                canAutoUpdate = true
            )
        )

        assertEquals(2, UpdateCenter.updatableCount(snapshots.values.toList()))
        assertEquals(48_000_000L, UpdateCenter.totalAutoUpdateBytes(snapshots.values.toList()))

        val latest = HashMap(snapshots)
        val summary = UpdateCenter.runUpdateAll(listOf(appItem, okItem, failItem), snapshots) { snap ->
            latest[snap.id] = snap
            if (snap.id == "ice" && snap.status == UpdateCenter.CheckStatus.UPDATING) {
                progressEvents += snap.progress?.percent
            }
        }

        assertEquals(UpdateCenter.UpdateSummary(succeeded = 1, failed = 1), summary)
        assertEquals(UpdateCenter.CheckStatus.UP_TO_DATE, latest["ice"]?.status)
        assertEquals("2026-12-01", latest["ice"]?.currentVersion)
        assertTrue(progressEvents.contains(50))
        assertTrue(progressEvents.contains(100))
        assertEquals(UpdateCenter.CheckStatus.FAILED, latest["wx"]?.status)
        assertTrue(latest["wx"]?.detail?.contains("摘要不匹配") == true)
        // 外链软件更新不参与自动更新
        assertEquals(UpdateCenter.CheckStatus.UPDATE_AVAILABLE, latest["app"]?.status)
        assertNull(UpdateCenter.totalAutoUpdateBytes(latest.values.toList()))
    }
}
