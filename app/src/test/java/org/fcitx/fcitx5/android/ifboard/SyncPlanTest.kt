package org.fcitx.fcitx5.android.ifboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

class SyncPlanTest {
    private val zone = TimeZone.getTimeZone("Europe/Budapest")

    private fun at(day: Int, h: Int, m: Int = 0) =
        GregorianCalendar(zone).apply { clear(); set(2026, Calendar.DECEMBER, day, h, m) }.timeInMillis

    private fun due(now: Long, last: Long, vararg times: Int) =
        SyncPlan.due(now, last, fixedTimes = true, intervalMin = 1440, times = times.toList(), cal = GregorianCalendar(zone))

    @Test
    fun times_are_parsed_sorted_and_limited() {
        assertEquals(listOf(480, 1290), SyncPlan.parseTimes("21:30, 08:00,21:30,25:00,abc,9"))
        assertEquals("08:00,21:30", SyncPlan.formatTimes(listOf(1290, 480, 480)))
        assertEquals(SyncPlan.MAX_TIMES, SyncPlan.parseTimes((0..9).joinToString(",") { "$it:00" }).size)
        assertEquals(emptyList<Int>(), SyncPlan.parseTimes(null))
    }

    @Test
    fun interval_mode_waits_for_the_interval() {
        val last = at(20, 10)
        assertFalse(SyncPlan.due(at(20, 10, 59), last, false, 60, emptyList()))
        assertTrue(SyncPlan.due(at(20, 11), last, false, 60, emptyList()))
        // 固定时间一个都没设时按间隔算
        assertTrue(SyncPlan.due(at(21, 10), last, true, 1440, emptyList()))
    }

    @Test
    fun fixed_times_fire_once_and_catch_up() {
        val t = intArrayOf(8 * 60, 21 * 60)
        assertFalse(due(at(20, 12), at(20, 8, 1), *t)) // 早上那次做过了，晚上的还没到
        assertTrue(due(at(20, 21, 5), at(20, 8, 1), *t))
        assertTrue(due(at(20, 23), at(18, 9), *t)) // 错过好几次，只要补一次
        assertFalse(due(at(20, 23, 1), at(20, 23), *t))
        // 第二天早上第一个时间还没到：看昨晚那次做了没有
        assertFalse(due(at(21, 6), at(20, 21, 10), *t))
        assertTrue(due(at(21, 6), at(20, 20), *t))
    }

    @Test
    fun clock_moved_back_does_not_block_sync_forever() {
        assertTrue(due(at(20, 12), at(25, 12), 480))
    }

    @Test
    fun only_private_addresses_may_use_plain_http() {
        for (h in listOf("192.168.1.5", "10.0.0.2", "172.20.1.1", "100.100.3.4", "127.0.0.1", "nas", "nas.local", "[fe80::1]", "[fd00::2]", "localhost"))
            assertTrue(h, IfboardHttp.isLanHost(h))
        for (h in listOf("8.8.8.8", "172.32.0.1", "100.128.0.1", "example.com", "192.168.1.5.example.com", "[2001:db8::1]", "fdn.example.org"))
            assertFalse(h, IfboardHttp.isLanHost(h))
    }
}
