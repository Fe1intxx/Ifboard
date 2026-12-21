/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 盲打纠正。手指落在两个键的交界附近时，按「落点离哪个键近 × 接下来打哪个字母更可能」
 * 猜真正想按的键；落在键的中间一带时从不改。按下的瞬间就定下来，气泡和上屏的字母一致。
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

enum class SmartTargetLevel(override val stringRes: Int) : ManagedPreferenceEnum {
    Off(R.string.ifb_level_off),
    Standard(R.string.ifb_level_standard),
    Strong(R.string.ifb_level_strong)
}

object SmartTarget {

    /** 落点在键中心这么近以内（单位：键宽 / 键高）就认定是想按它 */
    internal class Tuning(val coreX: Float, val coreY: Float, val weight: Float, val margin: Float)

    internal var standard = Tuning(0.26f, 0.28f, 0.80f, 0.30f)
    internal var strong = Tuning(0.22f, 0.24f, 0.90f, 0.15f)

    /** 四份统计各占多少：前两个字母、前一个字母、这个位置的总体、词首 */
    internal class Mix(val tri: Float, val bi: Float, val uni: Float, val first: Float)

    // 配比由 CombinedCorrectionBenchmarkTest.letter_mix_sweep 离线挑出
    /** 小鹤的声母位 */
    internal var initialMix = Mix(0.56f, 0.34f, 0.05f, 0.0499f)
    /** 小鹤的韵母位：主要看声母 */
    internal var finalMix = Mix(0.30f, 0.60f, 0.0999f, 0f)
    /** 全拼和英文 */
    internal var letterMix = Mix(0.58f, 0.32f, 0.05f, 0.0499f)

    /** 只和紧挨着的键比：中心相距超过这么多就不考虑 */
    private const val REACH_X = 0.95f
    private const val REACH_Y = 0.90f

    /**
     * 字母接续概率：前面两个字母（小鹤还分声母位 / 韵母位）→ 下一个字母。
     * 由滑行输入同一份词典统计得来，不另占词库。
     */
    internal class Model(private val flypy: Boolean, codes: Array<String>, freq: FloatArray) {
        private val tri = FloatArray(2 * N * N * 26)
        private val bi = FloatArray(2 * N * 26)
        private val uni = FloatArray(2 * 26)

        init {
            for (i in codes.indices) {
                val w = exp(0.6f * freq[i])
                var a = START
                var b = START
                val code = codes[i]
                for (p in code.indices) {
                    val c = code[p] - 'a'
                    if (c !in 0..25) break
                    val s = side(p)
                    tri[((s * N + a) * N + b) * 26 + c] += w
                    bi[(s * N + b) * 26 + c] += w
                    uni[s * 26 + c] += w
                    a = b
                    b = c
                }
            }
            // 一句话里词和词相接：词首字母也会接在任意字母后面
            normalize(tri)
            normalize(bi)
            normalize(uni)
        }

        private fun side(pos: Int) = if (flypy) pos % 2 else 0

        private fun normalize(t: FloatArray) {
            for (r in t.indices step 26) {
                var sum = 0f
                for (c in 0 until 26) sum += t[r + c]
                if (sum > 0f) for (c in 0 until 26) t[r + c] /= sum
            }
        }

        /** ln P(c | 已经打的字母)；[typed] 是这一串编码里前面的字母 */
        fun lnP(typed: CharSequence, c: Int): Float {
            val n = typed.length
            val s = side(n)
            val b = typed.getOrNull(n - 1)?.let { it - 'a' }?.takeIf { it in 0..25 } ?: START
            val a = typed.getOrNull(n - 2)?.let { it - 'a' }?.takeIf { it in 0..25 } ?: START
            val m = if (!flypy) letterMix else if (s == 0) initialMix else finalMix
            val first = if (s == 0) uni[c] else 0f // 词首只可能出现在 side 0
            val p = m.tri * tri[((s * N + a) * N + b) * 26 + c] + m.bi * bi[(s * N + b) * 26 + c] +
                m.uni * uni[s * 26 + c] + m.first * first + 1e-4f / 26f
            return ln(p)
        }

        private companion object {
            const val START = 26
            const val N = 27
        }
    }

    @Volatile
    private var cache: Triple<GlideTyping.Mode, GlideTyping.Dict, Model>? = null

    @Volatile
    private var building = false

    /** 密码、网址、邮箱这类框里按什么就是什么，不猜 */
    @Volatile
    var allowed = true
        private set

    fun onStartInput(info: EditorInfo) {
        val type = info.inputType
        allowed = type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            when (type and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> false
                else -> true
            }
    }

    /**
     * 记住最近哪些字母是猜的。猜错了退格重打时，手指多半还落在同一个地方，
     * 这时就照手指按到的键来，不再猜第二次，否则永远打不出想要的字母。
     */
    internal class GuessMemory {
        private val hits = StringBuilder()
        private var trusted = NO_HIT

        /** 打出了字母 [ch]，手指实际按在 [hit] 上（没有猜键时传 [NO_HIT]） */
        fun typed(ch: Char, hit: Char) {
            hits.append(if (hit != ch) hit else NO_HIT)
            if (hits.length > 32) hits.deleteCharAt(0)
            trusted = NO_HIT
        }

        /** 退格删掉了最后一个字母 */
        fun erased() {
            trusted = hits.lastOrNull() ?: NO_HIT
            if (hits.isNotEmpty()) hits.setLength(hits.length - 1)
        }

        fun reset() {
            hits.setLength(0)
            trusted = NO_HIT
        }

        fun trusts(hit: Char) = hit != NO_HIT && hit == trusted
    }

    internal const val NO_HIT = '\u0000'

    /** 词典还没加载好时返回 null；第一次在后台算表，不耽误这次按键 */
    internal fun model(mode: GlideTyping.Mode): Model? {
        val dict = GlideTyping.dictFor(mode) ?: return null
        cache?.let { if (it.first == mode && it.second === dict) return it.third }
        if (!building) {
            building = true
            Thread({
                try {
                    cache = Triple(mode, dict, Model(mode == GlideTyping.Mode.Flypy, dict.codes, dict.freq))
                } finally {
                    building = false
                }
            }, "smart-target").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
        }
        return null
    }

    /**
     * 这一下真正想按的字母。
     * @param hit 手指实际落在哪个键上
     * @param typed 前面已经打的字母（含还没松手的）
     */
    internal fun resolve(
        hit: Char, x: Float, y: Float, g: GlideTyping.Geometry, typed: CharSequence, model: Model, t: Tuning
    ): Char {
        val h = hit - 'a'
        if (h !in 0..25 || !g.present[h] || g.keyW <= 0f || g.keyH <= 0f) return hit
        if (abs(x - g.cx[h]) <= t.coreX * g.keyW && abs(y - g.cy[h]) <= t.coreY * g.keyH) return hit
        val base = TypoCorrector.tapScore(x, y, h, g) + t.weight * model.lnP(typed, h)
        var best = h
        var bestScore = base + t.margin
        for (k in 0 until 26) {
            if (k == h || !g.present[k]) continue
            if (abs(x - g.cx[k]) > REACH_X * g.keyW || abs(y - g.cy[k]) > REACH_Y * g.keyH) continue
            val s = TypoCorrector.tapScore(x, y, k, g) + t.weight * model.lnP(typed, k)
            if (s > bestScore) {
                bestScore = s
                best = k
            }
        }
        return 'a' + best
    }

    internal fun tuning(level: SmartTargetLevel): Tuning? = when (level) {
        SmartTargetLevel.Off -> null
        SmartTargetLevel.Standard -> standard
        SmartTargetLevel.Strong -> strong
    }
}
