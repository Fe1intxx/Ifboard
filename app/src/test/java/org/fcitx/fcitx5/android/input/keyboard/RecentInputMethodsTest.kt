package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RecentInputMethodsTest {
    private val en = ImeRef("keyboard-us")
    private val ice = ImeRef("rime", "雾凇拼音")
    private val flypy = ImeRef("rime", "小鹤双拼")
    private val ja = ImeRef("japanese")

    @Test
    fun togglesBetweenTwo() {
        val r = RecentInputMethods()
        r.onSwitched(en, 0)
        assertNull(r.previous)
        r.onSwitched(ice, 5_000)
        assertEquals(en, r.previous)
        r.onSwitched(r.previous!!, 10_000)
        assertEquals(ice, r.previous)
        // 连点也不会乱
        r.onSwitched(ice, 10_100)
        assertEquals(en, r.previous)
        r.onSwitched(en, 10_200)
        assertEquals(ice, r.previous)
        assertEquals(en, r.current)
    }

    @Test
    fun passingThroughAnotherSchemaIsNotRemembered() {
        val r = RecentInputMethods()
        r.onSwitched(ice, 0)
        r.onSwitched(en, 5_000)
        // 选小鹤：先回到雾凇，马上又换成小鹤
        r.onSwitched(ice, 10_000)
        r.onSwitched(flypy, 10_120)
        assertEquals(flypy, r.current)
        assertEquals(en, r.previous)
    }

    @Test
    fun cyclingFastKeepsWhereItStarted() {
        val r = RecentInputMethods()
        r.onSwitched(en, 0)
        r.onSwitched(ice, 5_000)
        r.onSwitched(en, 10_000)
        r.onSwitched(ja, 10_200)
        assertEquals(ja, r.current)
        assertEquals(ice, r.previous)
    }

    @Test
    fun sameEntryIsIgnoredAndStateSurvivesRestart() {
        val r = RecentInputMethods()
        r.onSwitched(en, 0)
        r.onSwitched(flypy, 5_000)
        assertFalse(r.onSwitched(flypy, 6_000))
        val again = RecentInputMethods(r.encode())
        assertEquals(flypy, again.current)
        assertEquals(en, again.previous)
        assertNull(RecentInputMethods("乱写的").current)
    }
}
