/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 给其他设备用的「配对信息」= 配对码@中转地址，一次填好两样。只有配对码也认。
 * 与 Windows 端 SyncInvite.cs、iOS 端 SyncInvite.swift 一致。
 */
package org.fcitx.fcitx5.android.ifboard.clipsync

object SyncInvite {
    data class Parsed(val code: String, val relay: String?)

    fun format(code: String, relay: String?): String {
        val host = relay?.trim()?.trimEnd('/')?.removePrefix("wss://")?.removePrefix("https://").orEmpty()
        return if (host.isEmpty()) code else "$code@$host"
    }

    private val DeviceId = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

    /** 设备号（一串带横线的 UUID）也能在设置里复制，常被当成配对信息粘过来 */
    fun isDeviceId(input: String): Boolean = DeviceId.matches(input.trim())

    /** 格式不对返回 null */
    fun parse(input: String): Parsed? {
        val s = clean(input)
        val code = s.substringBefore('@')
        PairingCode.parse(code) ?: return null
        val relay = s.substringAfter('@', "").trimEnd('/')
        if (relay.isEmpty()) return Parsed(code, null)
        return ClipRelay.normalize(relay)?.let { Parsed(code, ClipRelay.web(it)) }
    }

    /** 聊天软件和备忘录会带进看不见的字符，或把 @ 和横线换成全角的 */
    internal fun clean(input: String): String = buildString {
        for (c in input) when {
            c.isWhitespace() || c in '\u200B'..'\u200F' || c == '\u2060' || c == '\uFEFF' -> {}
            c == '\uFF20' -> append('@')
            c in '\u2010'..'\u2015' || c == '\u2212' || c == '\uFF0D' -> append('-')
            else -> append(c)
        }
    }
}
