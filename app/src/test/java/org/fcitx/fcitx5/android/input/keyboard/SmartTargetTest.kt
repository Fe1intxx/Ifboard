/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 猜错后退格重打，就不再猜第二次。
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartTargetTest {

    @Test
    fun a_guess_that_was_deleted_is_not_made_again() {
        val m = SmartTarget.GuessMemory()
        assertFalse(m.trusts('b'))
        m.typed('n', 'b') // 按在 b 上，猜成 n
        assertFalse(m.trusts('b'))
        m.erased()
        assertTrue(m.trusts('b'))
        assertFalse(m.trusts('n'))
        // 只认这一次
        m.typed('b', 'b')
        assertFalse(m.trusts('b'))
    }

    @Test
    fun deleting_back_to_an_older_guess_trusts_that_key() {
        val m = SmartTarget.GuessMemory()
        m.typed('n', 'b')
        m.typed('i', 'i')
        m.erased()
        assertFalse("删掉的是没猜过的字母", m.trusts('b') || m.trusts('i'))
        m.erased()
        assertTrue(m.trusts('b'))
    }

    @Test
    fun nothing_is_trusted_after_commit_or_without_guessing() {
        val m = SmartTarget.GuessMemory()
        m.typed('n', 'b')
        m.reset()
        m.erased()
        assertFalse(m.trusts('b'))
        // 盲打纠正关着时没有记录
        m.typed('n', SmartTarget.NO_HIT)
        m.erased()
        assertFalse(m.trusts(SmartTarget.NO_HIT))
        assertFalse(m.trusts('n'))
    }
}
