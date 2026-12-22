/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class BottomInsetTest {
    private fun inset(
        reported: Int, tappable: Int = 0, landscape: Boolean = true, buttons: Boolean = false, overlaid: Boolean = false
    ) = KeyboardLayoutMetrics.bottomInsetPx(reported, tappable, landscape, buttons, overlaid, 3f)

    @Test
    fun landscapeLeavesOnlyTheHandle() {
        assertEquals(60, inset(144)) // 系统报 48dp
        assertEquals(60, inset(60)) // 小米报 20dp，不变
        assertEquals(0, inset(0)) // 用户隐藏了小白条
        assertEquals(42, inset(0, overlaid = true)) // vivo
        assertEquals(42, inset(0, overlaid = true, buttons = true))
    }

    @Test
    fun realButtonsKeepTheirRoom() {
        assertEquals(144, inset(144, tappable = 144))
        assertEquals(144, inset(144, buttons = true))
        assertEquals(144, inset(144, landscape = false))
    }
}
