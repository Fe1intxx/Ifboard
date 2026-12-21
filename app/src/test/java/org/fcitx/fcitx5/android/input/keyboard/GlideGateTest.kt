package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlideGateTest {
    private val w = 100f
    private val h = 140f

    private fun starts(
        dx: Float, along: Float, path: Float, t: Long = 120, over: Boolean = false, custom: Boolean = false,
        level: GlideSensitivity = GlideSensitivity.Standard
    ) = GlideGate.starts(dx, along, path, t, over, w, h, custom, level)

    @Test
    fun short_straight_flick_is_left_to_the_key() {
        assertFalse(starts(dx = 20f, along = 120f, path = 125f))
        assertFalse(starts(dx = 20f, along = 190f, path = 200f, over = true))
    }

    @Test
    fun sideways_stroke_is_a_glide() {
        assertTrue(starts(dx = 60f, along = 0f, path = 62f))
        assertTrue(starts(dx = 45f, along = 10f, path = 50f, over = true))
    }

    @Test
    fun custom_swipe_wins_over_slanted_glide() {
        // 斜着往下一划，手指已经到了下一行：设了动作的键当成下滑，没设的当成滑行
        assertFalse(starts(dx = 70f, along = 140f, path = 160f, over = true, custom = true))
        assertTrue(starts(dx = 70f, along = 140f, path = 160f, over = true, custom = false))
        // 划了很久、绕了远路：就算设了动作也是滑行
        assertTrue(starts(dx = 70f, along = 140f, path = 400f, over = true, custom = true))
        assertTrue(starts(dx = 60f, along = 140f, path = 180f, t = 600, over = true, custom = true))
    }

    @Test
    fun low_sensitivity_needs_a_longer_stroke() {
        assertTrue(starts(dx = 50f, along = 0f, path = 55f))
        assertFalse(starts(dx = 50f, along = 0f, path = 55f, level = GlideSensitivity.Low))
        assertFalse(starts(dx = 60f, along = 0f, path = 70f, over = true, level = GlideSensitivity.Low))
        assertTrue(starts(dx = 110f, along = 0f, path = 120f, over = true, level = GlideSensitivity.Low))
    }
}
