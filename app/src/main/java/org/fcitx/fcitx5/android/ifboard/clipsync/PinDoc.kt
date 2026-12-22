/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 剪贴板固定条目的同步文档。必须与 windows/IfboardWin/Services/PinDoc.cs、ios/Shared/PinDoc.swift 一致。
 *
 * 每条固定的文字记一行：内容、固定还是取消、最后改动时间。两份合并时逐条取较新的一方，
 * 取消固定和删除也留下记号，否则别的设备会把它又带回来。
 *   {"v":1,"items":{"<键>":{"t":"文字","p":true,"ts":毫秒},"<键>":{"p":false,"d":true,"ts":毫秒}}}
 *   键 = SHA-256(文字 UTF-8) 的前 32 位小写十六进制
 */
package org.fcitx.fcitx5.android.ifboard.clipsync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest

class PinDoc(val items: Map<String, Record> = emptyMap()) {
    /** [text] 取消固定后不再保留；[deleted] 不只是取消固定，而是删掉了 */
    data class Record(val text: String?, val pinned: Boolean, val deleted: Boolean, val ts: Long)

    companion object {
        /** 太长的不同步（一般是整篇文章），只留在本机 */
        const val MAX_TEXT_BYTES = 64 * 1024
        const val MAX_LIVE = 500
        /** 取消 / 删除的记号保留多久 */
        const val TOMBSTONE_MS = 180L * 24 * 60 * 60 * 1000

        private fun sha(b: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

        fun key(text: String): String = sha(text.toByteArray(Charsets.UTF_8)).take(32)

        fun syncable(text: String) = text.isNotEmpty() && text.toByteArray(Charsets.UTF_8).size <= MAX_TEXT_BYTES

        /** 逐条取较新的；时间相同时固定优先。过期的记号顺便丢掉 */
        fun merge(a: PinDoc, b: PinDoc, nowMs: Long): PinDoc {
            val out = HashMap(a.items)
            for ((k, rb) in b.items) {
                val ra = out[k]
                if (ra == null || rb.ts > ra.ts || (rb.ts == ra.ts && rb.pinned && !ra.pinned)) out[k] = rb
            }
            return PinDoc(out.filterValues { it.pinned || nowMs - it.ts < TOMBSTONE_MS })
        }

        fun decode(bytes: ByteArray?): PinDoc? = runCatching {
            val root = Json.parseToJsonElement(String(bytes ?: return null, Charsets.UTF_8)) as? JsonObject ?: return null
            val items = root["items"] as? JsonObject ?: return null
            val out = HashMap<String, Record>()
            for ((k, v) in items) {
                val o = v as? JsonObject ?: continue
                fun prim(name: String) = o[name] as? JsonPrimitive
                val pinned = prim("p")?.booleanOrNull ?: continue
                val ts = prim("ts")?.longOrNull ?: continue
                val text = prim("t")?.contentOrNull
                // 固定着却没有文字的是坏数据
                if (pinned && text.isNullOrEmpty()) continue
                out[k] = Record(text, pinned, prim("d")?.booleanOrNull == true, ts)
            }
            PinDoc(out)
        }.getOrNull()
    }

    val live: List<Record> get() = items.values.filter { it.pinned }

    private fun with(key: String, r: Record) = PinDoc(items + (key to r))

    fun pin(text: String, nowMs: Long): PinDoc {
        if (!syncable(text) || live.size >= MAX_LIVE) return this
        val k = key(text)
        return with(k, Record(text, pinned = true, deleted = false, ts = maxOf(nowMs, (items[k]?.ts ?: 0L) + 1)))
    }

    /** 没固定过的不用记 */
    fun unpin(text: String, deleted: Boolean, nowMs: Long): PinDoc {
        val k = key(text)
        val old = items[k]?.takeIf { it.pinned } ?: return this
        return with(k, Record(null, pinned = false, deleted = deleted, ts = maxOf(nowMs, old.ts + 1)))
    }

    /** 加进本来就固定着、但文档里还没有的（升级前固定的） */
    fun adopt(text: String, ts: Long): PinDoc {
        val k = key(text)
        if (k in items || !syncable(text) || live.size >= MAX_LIVE) return this
        return with(k, Record(text, pinned = true, deleted = false, ts = ts))
    }

    /** 两台设备连上时先比这个，一样就不用再发整份 */
    val digest: String by lazy {
        sha(items.toSortedMap().map { (k, r) ->
            "$k|${if (r.pinned) 1 else 0}|${if (r.deleted) 1 else 0}|${r.ts}"
        }.joinToString("\n").toByteArray(Charsets.UTF_8)).take(16)
    }

    fun encode(): ByteArray = buildJsonObject {
        put("v", 1)
        put("items", buildJsonObject {
            for ((k, r) in items) put(k, buildJsonObject {
                r.text?.let { put("t", it) }
                put("p", r.pinned)
                if (r.deleted) put("d", true)
                put("ts", r.ts)
            })
        })
    }.toString().toByteArray(Charsets.UTF_8)
}
