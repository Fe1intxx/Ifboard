/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input

import org.fcitx.fcitx5.android.input.AutoPair.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoPairTest {

    /** 一个最简单的输入框，| 是光标 */
    private class Field(text: String = "|") {
        val pair = AutoPair()
        var before = text.substringBefore('|')
        var after = text.substringAfter('|')

        fun type(s: String) = apply {
            s.forEach { c ->
                when (val step = if (AutoPair.concerns(c)) pair.onType(c, before, after) else Step.Plain) {
                    Step.Plain -> before += c
                    is Step.Open -> { before += step.open; after = step.close + after }
                    is Step.Close -> { after = after.drop(1); before += step.close }
                }
            }
        }

        fun backspace() = apply {
            if (pair.onBackspace(before.lastOrNull(), after.firstOrNull())) after = after.drop(1)
            before = before.dropLast(1)
        }

        override fun toString() = "$before|$after"
    }

    private fun check(expected: String, typed: String, start: String = "|") =
        assertEquals(expected, Field(start).type(typed).toString())

    @Test
    fun opensAndPutsCursorInside() {
        check("（|）", "（")
        check("他说（好|）", "他说（好")
        check("([{|}])", "([{")
        check("《|》", "《")
    }

    @Test
    fun typingTheRightHalfStepsOver() {
        check("（好）|", "（好）")
        check("f(a[1])|", "f(a[1])")
        check("say \"hi\"|", "say \"hi\"")
    }

    @Test
    fun aRightHalfTheUserAlreadyHadIsNotEaten() {
        check(")|)", ")", "|)")
    }

    @Test
    fun wrappingExistingTextIsLeftAlone() {
        check("（|你好", "（", "|你好")
        check("“|你好", "“", "|你好")
    }

    @Test
    fun rimeAlternatesQuotesButDirectionFollowsTheText() {
        // Rime 依次给出 “ ” “ ”
        check("“好”|", "“好”")
        // 用方向键走出去以后，下一次按键 Rime 给的是 ”，实际要的是左引号
        check("“好”说“|”", "”", "“好”说|")
        // 反过来：里面还没关上，Rime 给了 “
        assertEquals("“好”|", Field().type("“好“").toString())
    }

    @Test
    fun apostrophesInchesAndFacesAreNotPairs() {
        check("don’|", "don’")
        check("27\"|", "27\"")
        check(":(|", ":(")
    }

    @Test
    fun backspaceRemovesAnEmptyPair() {
        assertEquals("|", Field().type("（").backspace().toString())
        assertEquals("（|）", Field().type("（（").backspace().toString())
        assertEquals("（|）", Field().type("（好").backspace().toString())
        assertEquals("|）", Field("（|）").backspace().toString())
    }

    @Test
    fun forgetsAfterChangingField() {
        val f = Field().type("（")
        f.pair.reset()
        assertEquals("（）|）", f.type("）").toString())
    }
}
