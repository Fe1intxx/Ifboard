package org.fcitx.fcitx5.android.ui.common

import org.fcitx.fcitx5.android.data.theme.PlateColor
import org.fcitx.fcitx5.android.ui.main.settings.category.AccentPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAccentTest {

    @Test
    fun anyColorStaysUsable() {
        val steps = listOf(0, 51, 128, 204, 255)
        for (dark in listOf(true, false)) for (r in steps) for (g in steps) for (b in steps) {
            val seed = (0xff shl 24) or (r shl 16) or (g shl 8) or b
            val card = if (dark) WarmPaperUi.CARD_DARK else WarmPaperUi.CARD_LIGHT
            val t = AppAccent.tonesOf(seed, dark)
            val name = AccentPicker.format(seed) + " dark=$dark"
            assertTrue("按钮上的字看得清 $name", PlateColor.contrast(t.on, t.fill) >= 2.9)
            assertTrue("按钮和卡片分得开 $name", PlateColor.contrast(t.fill, card) >= 1.4)
            assertTrue("当文字看得清 $name", PlateColor.contrast(t.ink, card) >= 4.5)
        }
    }

    @Test
    fun springSettles() {
        val s = Spring.FAST
        assertEquals(0f, s.getInterpolation(0f), 0.001f)
        assertEquals("结束时不能跳一下", 1f, s.getInterpolation(0.999f), 0.006f)
        assertTrue("只轻轻回弹", (0..100).maxOf { s.getInterpolation(it / 100f) } in 1.02f..1.15f)
        assertTrue("够快", s.durationMs in 200..400)
    }

    @Test
    fun hexInput() {
        assertEquals(0xffcc785c.toInt(), AccentPicker.parse("#CC785C"))
        assertEquals(0xffcc785c.toInt(), AccentPicker.parse(" cc785c "))
        assertEquals("#0A0B0C", AccentPicker.format(0xff0a0b0c.toInt()))
        for (bad in listOf("", "#", "#12345", "#1234567", "zzzzzz")) assertNull(AccentPicker.parse(bad))
    }
}
