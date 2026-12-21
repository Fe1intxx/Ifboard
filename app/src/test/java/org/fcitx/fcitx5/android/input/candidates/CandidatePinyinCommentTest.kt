/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * 「候选词后面显示拼音」关掉时只藏纯拼音的注释
 */
package org.fcitx.fcitx5.android.input.candidates

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidatePinyinCommentTest {
    private fun pinyin(s: String) = CandidateItemUi.looksLikePinyin(s)

    @Test
    fun pinyinCommentsAreHidden() {
        assertTrue(pinyin("yi yang"))
        assertTrue(pinyin("~ang"))
        assertTrue(pinyin("nǐ hǎo"))
        assertTrue(pinyin("lǜ"))
        assertTrue(pinyin("xi'an"))
        assertTrue(pinyin(" yi "))
    }

    @Test
    fun otherCommentsStay() {
        assertFalse(pinyin("〔错音〕"))
        assertFalse(pinyin("❌"))
        assertFalse(pinyin("u+4e00"))
        assertFalse(pinyin("一"))
        assertFalse(pinyin("2"))
        assertFalse(pinyin("~"))
    }
}
