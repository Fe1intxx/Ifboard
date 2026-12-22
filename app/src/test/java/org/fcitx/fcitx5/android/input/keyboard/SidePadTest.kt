/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class SidePadTest {
    @Test
    fun orders() {
        assertEquals(listOf(1..3, 4..6, 7..9), SideNumberPad.digits(SidePadOrder.Phone))
        assertEquals(listOf(7..9, 4..6, 1..3), SideNumberPad.digits(SidePadOrder.Computer))
    }
}
