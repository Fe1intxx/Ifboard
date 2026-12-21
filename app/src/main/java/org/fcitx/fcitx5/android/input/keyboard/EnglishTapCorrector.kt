/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 英文整词盲打纠错。系统拼写检查决定「该不该改」，这里用手指的真实落点决定「改成哪个」：
 * 打出 gello 时，落点偏向 h 就改成 hello，按在 g 正中间就不硬改。只处理按错键，多打、漏打仍由拼写检查负责。
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.os.SystemClock

internal object EnglishTapCorrector {

    /** 一个刚打完的词：[scores] 按 [字母位置][键 a..z] 存落点似然 */
    class Typed(val letters: String, val scores: Array<FloatArray>, val at: Long = 0L)

    class Tuning(
        /** 词频相对落点的权重 */
        val freq: Float = 0.8f,
        /** 单个字母比最可能的键差这么多就排除：手指明明按在别的键中间 */
        val letterGap: Float = 4.5f,
        /** 第一名至少要比第二名好这么多 */
        val margin: Float = 1.2f,
        /** 只有三个字母、跟在中文后面，或手机没有拼写检查时用这个更严的差距 */
        val strictMargin: Float = 2.5f
    )

    @JvmField
    var tuning = Tuning()

    private const val MIN_LETTERS = 3
    private const val MAX_LETTERS = 20
    private const val FRESH_MS = 1500L

    private val letters = StringBuilder()
    private val scores = ArrayList<FloatArray?>()

    @Volatile
    private var sealed: Typed? = null

    // ---------------------------------------------------------------- 记录落点（只在主线程）

    fun tap(c: Char, x: Float, y: Float, g: GlideTyping.Geometry?) {
        if (letters.length > MAX_LETTERS) return
        letters.append(c)
        scores += if (g == null || x.isNaN() || y.isNaN() || g.keyW <= 0f || g.keyH <= 0f) null
        else FloatArray(26) { TypoCorrector.tapScore(x, y, it, g) }
    }

    fun erase() {
        if (letters.isEmpty()) return
        letters.setLength(letters.length - 1)
        scores.removeAt(scores.size - 1)
    }

    fun reset() {
        letters.setLength(0)
        scores.clear()
    }

    /** 按下空格：把刚打完的词封存起来，等拼写检查的结果 */
    fun seal() {
        val known = scores.filterNotNull()
        sealed = if (letters.length in MIN_LETTERS..MAX_LETTERS && known.size == letters.length) {
            Typed(letters.toString(), known.toTypedArray(), SystemClock.uptimeMillis())
        } else null
        reset()
    }

    /** 取出封存的词；和输入框里的 [word] 对不上（移过光标、滑行、粘贴）就当没有 */
    fun take(word: String): Typed? {
        val t = sealed ?: return null
        sealed = null
        return t.takeIf { it.letters.equals(word, ignoreCase = true) && SystemClock.uptimeMillis() - it.at < FRESH_MS }
    }

    // ---------------------------------------------------------------- 判断（纯函数）

    /** 人名、缩写、代码和网址里的词不猜 */
    fun eligible(word: String, before: String): Boolean {
        if (word.length < MIN_LETTERS || word.any { it !in 'a'..'z' && it !in 'A'..'Z' }) return false
        if (word.drop(1).any { it.isUpperCase() }) return false
        val prev = before.lastOrNull()
        if (prev != null && (prev.isDigit() || prev in "_/\\@#.-:=&$~")) return false
        if (word[0].isUpperCase()) {
            val head = before.trimEnd(' ')
            return head.isEmpty() || head.last() in ".!?\n。！？"
        }
        return true
    }

    /** 紧跟在中文后面的多半是专有名词，门槛放严 */
    fun strictAfter(before: String): Boolean =
        before.trimEnd(' ').lastOrNull()?.let { it.code in 0x3400..0x9FFF } == true

    private class ByLength(val dict: GlideTyping.Dict, val ids: Array<IntArray>)

    @Volatile
    private var byLength: ByLength? = null

    private fun idsFor(dict: GlideTyping.Dict, len: Int): IntArray {
        val cached = byLength?.takeIf { it.dict === dict } ?: run {
            val lists = Array(MAX_LETTERS + 1) { ArrayList<Int>() }
            dict.codes.forEachIndexed { i, c -> if (c.length <= MAX_LETTERS) lists[c.length].add(i) }
            ByLength(dict, Array(lists.size) { lists[it].toIntArray() }).also { byLength = it }
        }
        return cached.ids.getOrElse(len) { IntArray(0) }
    }

    /**
     * 在 [dict] 里找一个和落点最相符的同长度单词；拿不准返回 null。
     * 调用前应已确认 [typed] 不是正确的单词。
     */
    fun pick(typed: Typed, dict: GlideTyping.Dict, strict: Boolean = false, t: Tuning = tuning): String? {
        val n = typed.letters.length
        if (n < MIN_LETTERS || typed.scores.size != n) return null
        val floor = FloatArray(n) { i -> typed.scores[i].max() - t.letterGap }
        val maxEdits = if (n >= 7) 3 else if (n >= 4) 2 else 1
        var best = Float.NEGATIVE_INFINITY
        var second = Float.NEGATIVE_INFINITY
        var bestId = -1
        next@ for (id in idsFor(dict, n)) {
            val code = dict.codes[id]
            var sum = 0f
            var edits = 0
            for (i in 0 until n) {
                val k = code[i] - 'a'
                if (k !in 0..25) continue@next
                val s = typed.scores[i][k]
                if (code[i] != typed.letters[i] && (++edits > maxEdits || s < floor[i])) continue@next
                sum += s
            }
            if (edits == 0) return null
            val score = sum + t.freq * dict.prior(id)
            if (score > best) {
                second = best; best = score; bestId = id
            } else if (score > second) second = score
        }
        if (bestId < 0) return null
        val need = if (strict || n == MIN_LETTERS) t.strictMargin else t.margin
        if (best - second < need) return null
        return dict.outputs[bestId].takeIf { out -> out.none { it == ' ' } }
    }
}
