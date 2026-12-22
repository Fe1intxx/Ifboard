/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.input.picker.PickerListAdapter.Companion.columnsFor
import org.fcitx.fcitx5.android.input.picker.PickerPageUi.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class EmojiColumnsTest {
    @Test
    fun widerKeyboardsFitMorePerRow() {
        assertEquals("手机竖屏", 8, columnsFor(Density.EmojiRow, 411f))
        assertEquals("单手、悬浮再窄也不减", 8, columnsFor(Density.EmojiRow, 300f))
        assertEquals("手机横屏", 14, columnsFor(Density.EmojiRow, 890f))
        assertEquals("平板竖屏", 13, columnsFor(Density.EmojiRow, 800f))
        assertEquals("平板横屏", 20, columnsFor(Density.EmojiRow, 1280f))
        assertEquals("颜文字手机", 4, columnsFor(Density.EmoticonRow, 411f))
        assertEquals("颜文字平板横屏", 9, columnsFor(Density.EmoticonRow, 1280f))
    }
}
