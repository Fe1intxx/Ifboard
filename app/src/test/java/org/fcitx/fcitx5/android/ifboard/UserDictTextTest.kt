/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ifboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserDictTextTest {
    private val t = UserDictText.from(
        sequenceOf("你\tni\t100", "好\thao\t90", "好\thao4\t1", "西\txi\t5", "安\tan\t5", "先\txian\t9", "绿\tlv\t3", "略\tlve\t3", "嗯\tng\t3")
    )

    private fun read(line: String) = t.parseLine(line)?.let { it.word to it.syllables.joinToString(" ") }

    @Test
    fun readsTheUsualFormats() {
        val want = "你好" to "ni hao"
        listOf("你好 ni'hao 1000", "你好\tni hao\t5", "'ni'hao 你好", "你好 nihao", "你好,ni hao,3", "你好", "你好\tNi Hao\t1e-05", "你好 ni3 hao3")
            .forEach { assertEquals(it, want, read(it)) }
        assertEquals("西安" to "xi an", read("西安 xian 1"))
        assertEquals("绿" to "lv", read("绿 lü"))
        assertEquals("略" to "lve", read("略 lue"))
    }

    @Test
    fun shapeCodesAreNotPinyin() {
        val got = ArrayList<UserDictText.Entry>()
        val r = t.convert(sequenceOf("你 nirx", "好 hcnz", "西 xifk"), got::add)
        assertTrue(r.notPinyin)
        assertTrue(got.isEmpty())
    }

    @Test
    fun yamlHeaderIsSkipped() {
        val got = ArrayList<UserDictText.Entry>()
        val r = t.convert(sequenceOf("# 说明", "---", "name: 你好", "...", "你好\tni hao\t1", "abc 1"), got::add)
        assertEquals(1, r.words)
        assertFalse(r.notPinyin)
        assertEquals("你好", got.single().word)
    }

    @Test
    fun decodesOldEncodings() {
        assertEquals("你好", UserDictText.decode("你好".toByteArray(charset("GBK"))))
        assertEquals("你好", UserDictText.decode("你好".toByteArray()))
        assertEquals("你好", UserDictText.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "你好".toByteArray(Charsets.UTF_16LE)))
    }
}
