package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.input.keyboard.SideInsets.Hole
import org.junit.Assert.assertEquals
import org.junit.Test

class SideInsetsTest {
    private val left = listOf(Hole(0, 505, 93, 575))
    private val right = listOf(Hole(2283, 505, 2376, 575))

    @Test
    fun onlyTheCoveredRowMoves() {
        assertEquals(SideInsets(93, 0), SideInsets.of(left, 472, 590, 2376))
        assertEquals(SideInsets.NONE, SideInsets.of(left, 590, 1080, 2376))
        assertEquals(SideInsets(0, 93), SideInsets.of(right, 472, 590, 2376))
    }

    @Test
    fun grazingTheEdgeDoesNotCount() {
        assertEquals(SideInsets.NONE, SideInsets.of(left, 565, 1080, 2376))
        assertEquals(SideInsets(93, 0), SideInsets.of(left, 430, 565, 2376))
    }

    @Test
    fun navigationButtonsAlwaysCount() {
        assertEquals(SideInsets(0, 126), SideInsets.of(left, 590, 1080, 2376, SideInsets(0, 126)))
    }

    @Test
    fun ignoresHoleInTheMiddle() {
        assertEquals(SideInsets.NONE, SideInsets.of(listOf(Hole(505, 0, 575, 93)), 0, 500, 1080))
        assertEquals(SideInsets.NONE, SideInsets.of(listOf(Hole(0, 0, 0, 0)), 0, 500, 1080))
    }
}
