/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppPageTest {
    private fun c(v: Long) = v.toInt()

    private fun windows(vararg colors: Pair<Long?, Int>) = colors.flatMap { (v, n) -> List(n) { v?.let(::c) } }

    @Test
    fun takesTheColourMostPagesDeclare() {
        val day = windows(0xfff1f2f3 to 423, 0L to 150, null to 31, 0xffffffff to 24)
        assertEquals(c(0xfff1f2f3), AppPage.pick(day, false))
        val night = windows(0xff0a0b0c to 353, 0xff232527 to 60, 0L to 147)
        assertEquals(c(0xff0a0b0c), AppPage.pick(night, true))
    }

    @Test
    fun showsTheAppItselfOnlyWhenItsWindowsAreReliable() {
        val translate = windows(0xffffffff to 14)
        assertEquals(AppPage.SHOW_THROUGH, AppPage.decide(translate, false))
        assertNull("系统深色、应用浅色", AppPage.decide(translate, true))
        // 淘宝：一半页面写的底色和画面对不上，露出来会是一块白
        assertEquals(c(0xfff4f4f4), AppPage.decide(windows(0xfff4f4f4 to 139, null to 120, 0xff000000 to 96), false))
        assertNull("一个页面都没有", AppPage.decide(emptyList(), false))
    }

    @Test
    fun neverMixesUpLightAndDark() {
        // 系统是深色，应用一直是浅色：不能拿浅色去补深色的角，反过来也一样
        val light = windows(0xfff3f3f3 to 40)
        assertNull(AppPage.pick(light, true))
        assertEquals(c(0xfff3f3f3), AppPage.pick(light, false))
    }

    @Test
    fun ignoresWhatTheAppNeverChose() {
        assertNull("兼容库的默认灰", AppPage.pick(windows(0xff303030 to 1490), true))
        assertNull("都没写明", AppPage.pick(windows(null to 353, 0L to 227), false))
        assertNull("半透明的弹窗", AppPage.pick(windows(0x99ffffff to 10), false))
        assertNull("只有零星几页", AppPage.pick(windows(0xffffee88 to 5, 0xff102030 to 40), false))
    }
}
