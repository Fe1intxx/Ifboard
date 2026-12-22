/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.candidates

import org.fcitx.fcitx5.android.core.CandidateWord
import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateTextTest {
    private val pinyin = CandidateWord("", "你", "wq wqi wqiy", true)
    private val hint = CandidateWord("", "角色", "(jué sè)", true)

    @Test
    fun hiddenPinyinTakesNoSpace() {
        assertEquals("你", CandidateItemUi.visibleText(pinyin, showPinyin = false))
        assertEquals("你 wq wqi wqiy", CandidateItemUi.visibleText(pinyin, showPinyin = true))
    }

    @Test
    fun otherHintsAreStillMeasured() {
        assertEquals("角色 (jué sè)", CandidateItemUi.visibleText(hint, showPinyin = false))
    }
}
