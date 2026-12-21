package org.fcitx.fcitx5.android.input.keyboard

import android.view.MotionEvent
import org.fcitx.fcitx5.android.input.keyboard.TwoFingerPad.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletGestureTest {

    private fun pad() = TwoFingerPad(1f).apply {
        onEvent(MotionEvent.ACTION_DOWN, floatArrayOf(300f), floatArrayOf(100f), 0)
        onEvent(MotionEvent.ACTION_POINTER_DOWN, floatArrayOf(300f, 500f), floatArrayOf(100f, 100f), 60)
    }

    private fun TwoFingerPad.move(x1: Float, y1: Float, x2: Float, y2: Float) =
        onEvent(MotionEvent.ACTION_MOVE, floatArrayOf(x1, x2), floatArrayOf(y1, y2), 120)

    @Test
    fun same_direction_moves_cursor() {
        val p = pad()
        assertEquals(Result.Ignore, p.move(305f, 100f, 505f, 100f))
        assertEquals(Result.Start, p.move(320f, 100f, 520f, 100f))
        assertEquals(Result.Move, p.move(350f, 100f, 550f, 100f))
        assertEquals(2, p.dx)
        assertEquals(Result.End, p.onEvent(MotionEvent.ACTION_POINTER_UP, floatArrayOf(350f, 550f), floatArrayOf(100f, 100f), 300))
        assertEquals(Result.Swallow, p.onEvent(MotionEvent.ACTION_UP, floatArrayOf(350f), floatArrayOf(100f), 320))
    }

    @Test
    fun spreading_splits_and_pinching_merges() {
        assertEquals(Result.Split, pad().move(270f, 102f, 530f, 98f))
        assertEquals(Result.Merge, pad().move(330f, 102f, 470f, 98f))
    }

    @Test
    fun after_split_the_same_touch_does_nothing_else() {
        val p = pad()
        assertEquals(Result.Split, p.move(270f, 100f, 530f, 100f))
        assertEquals(Result.Swallow, p.move(200f, 100f, 460f, 100f))
        assertFalse(p.onHold())
    }

    @Test
    fun disabled_gestures_are_left_to_the_keys() {
        val a = pad().apply { splitEnabled = false }
        assertEquals(Result.Ignore, a.move(270f, 100f, 530f, 100f))
        val b = pad().apply { cursorEnabled = false }
        assertEquals(Result.Ignore, b.move(330f, 100f, 530f, 100f))
        assertFalse(b.onHold())
    }

    @Test
    fun holding_two_fingers_starts_the_cursor() {
        val p = pad()
        p.move(302f, 101f, 499f, 100f)
        assertTrue(p.onHold())
        assertEquals(Result.Move, p.move(330f, 100f, 530f, 100f))
    }

    @Test
    fun late_second_finger_is_typing() {
        val p = TwoFingerPad(1f)
        p.onEvent(MotionEvent.ACTION_DOWN, floatArrayOf(300f), floatArrayOf(100f), 0)
        p.onEvent(MotionEvent.ACTION_POINTER_DOWN, floatArrayOf(300f, 500f), floatArrayOf(100f, 100f), 400)
        assertEquals(Result.Ignore, p.move(330f, 100f, 530f, 100f))
    }

    @Test
    fun split_falls_between_t_and_y() {
        assertEquals(5, SplitLayout.splitIndex(FloatArray(10) { 0.1f }))
        assertEquals(5, SplitLayout.splitIndex(FloatArray(9) { 0.1f })) // A S D F G | H J K L
        assertEquals(5, SplitLayout.splitIndex(floatArrayOf(.15f, .1f, .1f, .1f, .1f, .1f, .1f, .1f, .15f))) // ⇧ Z X C V | B N M ⌫
        assertEquals(-1, SplitLayout.splitIndex(floatArrayOf(.15f, .1f, .1f, 0f, .1f, .15f)))
    }
}
