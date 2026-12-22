/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 认各种来源的词库文本（纯逻辑，可单测）。
 *
 * 网上的词库写法很多：「词 pin'yin 词频」「词<Tab>pin yin<Tab>词频」「'pin'yin 词」、Rime 的 .dict.yaml、
 * 只有词没有拼音的词表。都整理成「词 + 一个个音节」；编码不是拼音的（音形、五笔码表）认得出来，不当成导入成功。
 */
package org.fcitx.fcitx5.android.ifboard

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** @param readings 每个字最常用的读音；只有词没有拼音时用它注音 */
class UserDictText(private val readings: Map<Int, String>, syllables: Set<String>) {

    data class Entry(val word: String, val syllables: List<String>)

    /** @param words 能用的词数；[bad] 是编码认不出来的条数 */
    data class Report(val words: Int, val bad: Int) {
        /** 大半都不是拼音：这是音形、五笔之类的码表，不是拼音词库 */
        val notPinyin: Boolean get() = bad > words
    }

    /** 不带元音的「音节」（m、ng 等）两边引擎认法不同，不用 */
    private val valid = syllables.filterTo(HashSet()) { s -> s.any { it in "aeiouv" } }

    fun isSyllable(s: String) = s in valid

    private fun fix(raw: String): String? {
        val s = raw.lowercase().replace("ü", "v").replace("u:", "v").trimEnd('0', '1', '2', '3', '4', '5')
        return when {
            s in valid -> s
            s == "lue" -> "lve"
            s == "nue" -> "nve"
            else -> null
        }
    }

    /** 没有分隔的「nihao」：按字数切成一个个音节 */
    private fun split(code: String, count: Int): List<String>? {
        if (count == 0) return if (code.isEmpty()) emptyList() else null
        for (n in minOf(6, code.length) downTo 1) {
            val head = fix(code.substring(0, n)) ?: continue
            split(code.substring(n), count - 1)?.let { return listOf(head) + it }
        }
        return null
    }

    private fun parseCode(tokens: List<String>, chars: Int): List<String>? {
        val parts = tokens.flatMap { it.split('\'') }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        if (parts.size == chars) parts.map { fix(it) ?: return null }.let { return it }
        return if (parts.size == 1) split(parts[0].lowercase(), chars) else null
    }

    private fun guess(word: String): List<String>? {
        val out = ArrayList<String>()
        word.codePoints().forEach { out += readings[it].orEmpty() }
        return out.takeIf { r -> r.all { it in valid } }
    }

    /** 一行里没有能认的词返回 null；有词但编码不是拼音，音节为空 */
    fun parseLine(line: String): Entry? {
        val tokens = line.trim().split(SPACES).filter { it.isNotEmpty() }
        val word = tokens.firstOrNull { isWord(it) } ?: return null
        val chars = word.codePointCount(0, word.length)
        // 数字（词频，可能写成 1e-05）不是编码
        val codes = tokens.filter { it !== word && (it[0].isLetter() || it[0] == '\'') && it.none { c -> c.code > 0x2E80 } }
        if (codes.isEmpty()) return Entry(word, guess(word).orEmpty())
        return Entry(word, parseCode(codes, chars).orEmpty())
    }

    /** 逐行整理，能用的交给 [sink] */
    fun convert(lines: Sequence<String>, sink: (Entry) -> Unit): Report {
        var ok = 0
        var bad = 0
        var header = false
        for ((i, raw) in lines.withIndex()) {
            val line = raw.removePrefix("\uFEFF").trimEnd()
            // Rime 词典开头的 --- … ... 是说明，不是词
            if (line == "---" && i < 200) header = true
            else if (line == "...") header = false
            else if (!header && line.isNotEmpty() && line[0] != '#') {
                val entry = parseLine(line) ?: continue
                if (entry.syllables.isEmpty()) bad++ else {
                    ok++
                    sink(entry)
                }
            }
        }
        return Report(ok, bad)
    }

    companion object {
        private val SPACES = Regex("[\\s,]+")

        private fun isHan(cp: Int) = Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN

        /** 全是汉字的才算词 */
        internal fun isWord(s: String): Boolean = s.isNotEmpty() && s.codePoints().allMatch { isHan(it) }

        /** 从雾凇字表读「字 → 最常用的读音」和全部音节 */
        fun from(charTable: Sequence<String>): UserDictText {
            val best = HashMap<Int, Pair<String, Long>>()
            val syllables = HashSet<String>()
            for (line in charTable) {
                val cols = line.split('\t')
                if (cols.size < 2 || !isWord(cols[0]) || cols[0].codePointCount(0, cols[0].length) != 1) continue
                val code = cols[1].trim()
                val weight = cols.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L
                syllables += code
                val cp = cols[0].codePointAt(0)
                val old = best[cp]
                if (old == null || weight > old.second) best[cp] = code to weight
            }
            return UserDictText(best.mapValues { it.value.first }, syllables)
        }

        /** 老词库常是 GBK 或 UTF-16，按内容认编码 */
        fun decode(bytes: ByteArray): String {
            if (bytes.size >= 2) {
                val a = bytes[0].toInt() and 0xFF
                val b = bytes[1].toInt() and 0xFF
                if (a == 0xFF && b == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                if (a == 0xFE && b == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            return try {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                String(bytes, Charset.forName("GB18030"))
            }
        }
    }
}
