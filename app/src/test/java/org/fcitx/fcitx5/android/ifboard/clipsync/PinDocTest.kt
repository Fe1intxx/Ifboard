/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ifboard.clipsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinDocTest {
    /** 和 Windows、iOS 测试里的向量一样 */
    @Test
    fun sameFormatOnEveryPlatform() {
        assertEquals("670d9743542cae3ea7ebe36af56bd536", PinDoc.key("你好"))
        val doc = PinDoc(
            mapOf(
                PinDoc.key("你好") to PinDoc.Record("你好", pinned = true, deleted = false, ts = 1000),
                PinDoc.key("abc") to PinDoc.Record(null, pinned = false, deleted = true, ts = 2000)
            )
        )
        assertEquals("f30b90f743c7ea3b", doc.digest)
        assertEquals(doc.digest, PinDoc.decode(doc.encode())!!.digest)
    }

    @Test
    fun newerChangeWinsBothWays() {
        val a = PinDoc().pin("x", 100)
        val b = PinDoc.merge(PinDoc(), a, 200).unpin("x", deleted = true, nowMs = 150)
        for (m in listOf(PinDoc.merge(a, b, 200), PinDoc.merge(b, a, 200))) {
            assertTrue(m.live.isEmpty())
            assertEquals(b.digest, m.digest)
        }
        // 删掉以后又固定：时钟慢的设备也算数
        val c = b.pin("x", 10)
        assertEquals("x", PinDoc.merge(b, c, 200).live.single().text)
    }

    @Test
    fun oldPinsDoNotReviveDeletedOnes() {
        val gone = PinDoc().pin("x", 100).unpin("x", deleted = false, nowMs = 200)
        assertTrue(gone.adopt("x", 50).live.isEmpty())
        assertTrue(PinDoc().unpin("y", deleted = true, nowMs = 5).items.isEmpty())
        assertTrue(PinDoc.merge(gone, PinDoc(), 200 + PinDoc.TOMBSTONE_MS).items.isEmpty())
    }

    @Test
    fun badDataIsRefused() {
        assertNull(PinDoc.decode("oops".toByteArray()))
        assertTrue(PinDoc.decode("""{"v":1,"items":{"k":{"p":true,"ts":1}}}""".toByteArray())!!.items.isEmpty())
        assertFalse(PinDoc.syncable("a".repeat(PinDoc.MAX_TEXT_BYTES + 1)))
    }
}
