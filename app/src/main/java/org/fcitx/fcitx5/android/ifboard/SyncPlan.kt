/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 同步总开关、用哪种方式同步、备用方式，以及自动同步的时间安排。
 * 换方式只改这里的选择，各方式自己的地址和账号都留着，换回来不用重填。
 */
package org.fcitx.fcitx5.android.ifboard

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync
import org.fcitx.fcitx5.android.ifboard.clipsync.CloudDrive
import java.util.Calendar

object SyncPlan {
    const val PREF_METHOD = "ifb_sync_method"
    const val PREF_BACKUP = "ifb_sync_backup"

    const val PREF_AUTO = "ifb_auto_sync_daily"
    const val PREF_AUTO_MODE = "ifb_auto_sync_mode"
    const val PREF_AUTO_INTERVAL = "ifb_auto_sync_interval_min"
    const val PREF_AUTO_TIMES = "ifb_auto_sync_times"
    const val PREF_AUTO_WIFI = "ifb_auto_sync_wifi_only"
    const val DEFAULT_INTERVAL_MIN = 1440
    const val MAX_TIMES = 6

    enum class Method(val key: String, val label: String) {
        Cloudflare("cloudflare", "Cloudflare"),
        WebDav("webdav", "WebDAV"),
        OneDrive("onedrive", "OneDrive"),
        Lan("lan", "同一个 Wi-Fi");

        companion object {
            fun of(key: String?): Method? = entries.firstOrNull { it.key == key }
        }
    }

    private val app: Context get() = FcitxApplication.getInstance()
    private val sp: SharedPreferences get() = PreferenceManager.getDefaultSharedPreferences(app)

    /** 用户在新版里亲自选过方式；没选过的老用户按原来的行为走 */
    val chosen: Boolean get() = Method.of(sp.getString(PREF_METHOD, null)) != null

    fun relayFilled(): Boolean = !sp.getString(ClipSync.PREF_RELAY_URL, null).isNullOrBlank()

    /** WebDAV 的账号和密码都填过（先看账号，没填就不用碰 Keystore） */
    fun webdavFilled(): Boolean =
        !sp.getString("ifb_webdav_user", null).isNullOrBlank() && WebDavSecret.get(sp).isNotBlank()

    /** 现在的主同步方式 */
    fun method(): Method = Method.of(sp.getString(PREF_METHOD, null)) ?: when {
        relayFilled() -> Method.Cloudflare
        webdavFilled() -> Method.WebDav
        CloudDrive.isLoggedIn() -> Method.OneDrive
        else -> Method.Lan
    }

    /** 备用方式；null 表示不用 */
    fun backup(): Method? {
        val main = method()
        val raw = sp.getString(PREF_BACKUP, null)
        val m = if (raw != null) Method.of(raw) else when {
            main != Method.WebDav && webdavFilled() -> Method.WebDav
            main != Method.OneDrive && CloudDrive.isLoggedIn() -> Method.OneDrive
            else -> null
        }
        return m?.takeIf { it != main && (it == Method.WebDav || it == Method.OneDrive) }
    }

    /** 这种方式现在用不用：主方式或备用方式 */
    fun uses(m: Method): Boolean = method() == m || backup() == m

    fun oneDriveOn(): Boolean = CloudDrive.isLoggedIn() && (!chosen || uses(Method.OneDrive))

    /** 只在新方式已经连通之后调用 */
    fun setMethod(m: Method) {
        val old = backup()
        sp.edit()
            .putString(PREF_METHOD, m.key)
            .putString(PREF_BACKUP, old?.takeIf { it != m }?.key ?: "none")
            .apply()
    }

    fun setBackup(m: Method?) {
        val main = method()
        sp.edit().putString(PREF_METHOD, main.key).putString(PREF_BACKUP, m?.takeIf { it != main }?.key ?: "none").apply()
    }

    // ---------------------------------------------------------------- 自动同步

    /** 「08:00,21:30」→ 一天里的分钟数，从小到大、去重，写错的忽略 */
    fun parseTimes(raw: String?): List<Int> = raw.orEmpty().split(',').mapNotNull { part ->
        val bits = part.trim().split(':')
        val h = bits.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
        val m = bits.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
        if (bits.size == 2 && h in 0..23 && m in 0..59) h * 60 + m else null
    }.distinct().sorted().take(MAX_TIMES)

    fun formatTimes(times: List<Int>): String =
        times.distinct().sorted().take(MAX_TIMES).joinToString(",") { "%02d:%02d".format(java.util.Locale.ROOT, it / 60, it % 60) }

    /**
     * 现在该不该自动同步。固定时间的错过了就在下次有机会时补一次，连着错过几个也只补一次。
     */
    fun due(nowMs: Long, lastOkMs: Long, fixedTimes: Boolean, intervalMin: Int, times: List<Int>, cal: Calendar = Calendar.getInstance()): Boolean {
        if (lastOkMs > nowMs) return true // 手机时间往回调过
        if (!fixedTimes || times.isEmpty()) return nowMs - lastOkMs >= intervalMin.coerceAtLeast(15) * 60_000L
        cal.timeInMillis = nowMs
        val today = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val slot = times.lastOrNull { it <= today }
        if (slot == null) cal.add(Calendar.DAY_OF_YEAR, -1)
        val at = slot ?: times.last()
        cal.set(Calendar.HOUR_OF_DAY, at / 60)
        cal.set(Calendar.MINUTE, at % 60)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return lastOkMs < cal.timeInMillis
    }

    fun autoDue(nowMs: Long, lastOkMs: Long): Boolean = due(
        nowMs, lastOkMs,
        fixedTimes = sp.getString(PREF_AUTO_MODE, null) == "times",
        intervalMin = sp.getString(PREF_AUTO_INTERVAL, null)?.toIntOrNull() ?: DEFAULT_INTERVAL_MIN,
        times = parseTimes(sp.getString(PREF_AUTO_TIMES, null))
    )

    fun wifiOnly(): Boolean = sp.getBoolean(PREF_AUTO_WIFI, false)

    val INTERVALS = listOf(
        30 to "每 30 分钟", 60 to "每小时", 180 to "每 3 小时", 360 to "每 6 小时",
        720 to "每 12 小时", 1440 to "每天", 4320 to "每 3 天", 10080 to "每周"
    )

    /** 给界面看的一句话 */
    fun autoSummary(): String {
        if (!sp.getBoolean(PREF_AUTO, true)) return "已关闭，只在点「立即同步」时同步"
        val wifi = if (wifiOnly()) "，只在 Wi-Fi 下" else ""
        val times = parseTimes(sp.getString(PREF_AUTO_TIMES, null))
        if (sp.getString(PREF_AUTO_MODE, null) == "times" && times.isNotEmpty()) {
            return "每天 " + formatTimes(times).replace(",", "、") + wifi
        }
        val min = sp.getString(PREF_AUTO_INTERVAL, null)?.toIntOrNull() ?: DEFAULT_INTERVAL_MIN
        return (INTERVALS.firstOrNull { it.first == min }?.second ?: "每 $min 分钟") + "一次" + wifi
    }
}
