/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「按下时猜键」和「整词纠错」叠在一起的离线评估：打完一个词，首位是不是想要的那个。
 * 需要 rime-data 和 IFB_BENCH=1，否则跳过。
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.core.CandidateWord
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Random

class CombinedCorrectionBenchmarkTest {

    private val dataDir = File("src/main/assets/usr/share/rime-data")
    private val g = KeyboardGeometryForTest.qwerty()
    private val models = HashMap<GlideTyping.Mode, SmartTarget.Model>()

    private class R(val first: Float, val shown: Float, val broken: Float)

    private fun hit(x: Float, y: Float): Char = 'a' + (0 until 26).minByOrNull {
        val dx = (x - g.cx[it]) / g.keyW; val dy = (y - g.cy[it]) / g.keyH
        dx * dx + dy * dy
    }!!

    /** Rime 对这一串会先给什么：词典里的词、拼出来的句子，或者凑不齐 */
    private fun rime(mode: GlideTyping.Mode, d: GlideTyping.Dict, lit: String): Array<CandidateWord> {
        d.codeToIdx!![lit]?.let { return arrayOf(CandidateWord("", d.outputs[it], "")) }
        val syl = if (mode == GlideTyping.Mode.Flypy) {
            if (lit.length % 2 == 0 && (0 until lit.length / 2).all { lit.substring(2 * it, 2 * it + 2) in d.validSyllables!! }) lit.length / 2 else 0
        } else TypoCorrector.pinyinSyllableCount(lit)
        return if (syl > 0) arrayOf(CandidateWord("", "啊".repeat(syl), "")) else emptyArray()
    }

    /** @param aware 整词纠错知不知道哪些字母是猜的 */
    private fun run(
        mode: GlideTyping.Mode, codes: List<String>, noise: Float,
        smart: SmartTarget.Tuning?, corrector: Boolean, aware: Boolean
    ): R {
        val d = GlideTyping.dictFor(mode)!!
        val model = models.getOrPut(mode) { SmartTarget.Model(mode == GlideTyping.Mode.Flypy, d.codes, d.freq) }
        val rnd = Random(11)
        var first = 0; var shown = 0; var clean = 0; var broken = 0
        for (code in codes) {
            TypoCorrector.clear()
            val typed = StringBuilder()
            var isClean = true
            for (ch in code) {
                val (x, y) = KeyboardGeometryForTest.synthTap(ch, g, rnd, noise)
                val raw = hit(x, y)
                if (raw != ch) isClean = false
                val c = if (smart != null) SmartTarget.resolve(raw, x, y, g, typed, model, smart) else raw
                typed.append(c)
                TypoCorrector.recordTap(c, x, y, g, if (aware) raw else c)
            }
            val lit = typed.toString()
            val sugs = if (corrector) TypoCorrector.suggest(rime(mode, d, lit)) else emptyList()
            val top = sugs.firstOrNull()?.takeIf { it.promotePrimary }?.code ?: lit
            if (top == code) first++
            if (lit == code || sugs.any { it.code == code }) shown++
            if (isClean) { clean++; if (top != code) broken++ }
        }
        return R(first / codes.size.toFloat(), shown / codes.size.toFloat(), broken / clean.coerceAtLeast(1).toFloat())
    }

    private fun sets(mode: GlideTyping.Mode): Map<String, List<String>> {
        val d = GlideTyping.dictFor(mode)!!
        val flypy = mode == GlideTyping.Mode.Flypy
        val okLen = { c: String -> if (flypy) c.length in 4..8 else c.length in 4..12 }
        val order = d.freq.indices.sortedByDescending { d.freq[it] }.filter { d.codeToIdx!![d.codes[it]] == it }
        val top = order.filter { okLen(d.codes[it]) }.take(4000)
        val common = top.shuffled(Random(3)).take(800).map { d.codes[it] }
        val rare = order.filter { okLen(d.codes[it]) }.drop(40000).take(20000).shuffled(Random(4)).take(800).map { d.codes[it] }
        val singles = order.filter { if (flypy) d.codes[it].length == 2 else TypoCorrector.pinyinSyllableCount(d.codes[it]) == 1 }
            .take(300).map { d.codes[it] }
        val sr = Random(9)
        val pairs = (0 until 900).map { singles[sr.nextInt(singles.size)] + singles[sr.nextInt(singles.size)] }
            .filter { d.codeToIdx!![it] == null }.take(600)
        // 更像真话的句子：常用词和单字接着打
        val short = top.filter { d.codes[it].length <= (if (flypy) 4 else 7) }.take(1500).map { d.codes[it] }
        val sentences = (0 until 900).map {
            when (sr.nextInt(3)) {
                0 -> short[sr.nextInt(short.size)] + short[sr.nextInt(short.size)]
                1 -> singles[sr.nextInt(100)] + short[sr.nextInt(short.size)]
                else -> short[sr.nextInt(short.size)] + singles[sr.nextInt(100)]
            }
        }.filter { d.codeToIdx!![it] == null && it.length <= 14 }.take(600)
        return linkedMapOf("common" to common, "rare" to rare, "single" to singles, "pairs" to pairs, "sentence" to sentences)
    }

    private fun load(mode: GlideTyping.Mode) {
        if (!GlideTyping.isReady(mode)) GlideTyping.loadBlocking(mode) { File(dataDir, it).inputStream() }
        TypoCorrector.setModeForTest(mode)
    }

    @Test
    fun smart_target_and_word_correction_work_together() {
        assumeTrue(System.getenv("IFB_BENCH") != null && File(dataDir, "cn_dicts/base.dict.yaml").exists())
        TypoCorrector.resetOffsets()
        for (mode in listOf(GlideTyping.Mode.Flypy, GlideTyping.Mode.Pinyin)) {
            load(mode)
            for ((set, codes) in sets(mode)) for (noise in floatArrayOf(0.20f, 0.26f, 0.32f)) {
                fun show(label: String, r: R) = println(
                    "[both] $mode $set noise=$noise $label 首位 %.3f 可见 %.3f 打对被改 %.4f".format(r.first, r.shown, r.broken)
                )
                show("都关", run(mode, codes, noise, null, false, false))
                show("只整词", run(mode, codes, noise, null, true, false))
                val old = run(mode, codes, noise, SmartTarget.standard, true, false)
                show("叠加旧", old)
                val now = run(mode, codes, noise, SmartTarget.standard, true, true)
                show("叠加新", now)
                assertTrue("$mode $set $noise", now.shown >= old.shown - 0.005f)
            }
        }
        TypoCorrector.setModeForTest(GlideTyping.Mode.Flypy)
    }

    /** 挑接续概率的配比和强度：IFB_SWEEP=1 才跑 */
    @Test
    fun letter_mix_sweep() {
        assumeTrue(System.getenv("IFB_SWEEP") != null && File(dataDir, "cn_dicts/base.dict.yaml").exists())
        TypoCorrector.resetOffsets()
        val keep = Triple(SmartTarget.initialMix, SmartTarget.finalMix, SmartTarget.letterMix)
        fun line(mode: GlideTyping.Mode, label: String, sets: Map<String, List<String>>, t: SmartTarget.Tuning) {
            val sb = StringBuilder("[mix] $mode $label")
            var sum = 0f
            for ((name, codes) in sets) {
                val r = run(mode, codes, 0.26f, t, true, true)
                sum += r.first
                sb.append(" | $name %.3f 改坏 %.3f".format(r.first, r.broken))
            }
            println(sb.append(" | 平均 %.4f".format(sum / sets.size)))
        }
        load(GlideTyping.Mode.Flypy)
        val fs = sets(GlideTyping.Mode.Flypy)
        for (first in floatArrayOf(0.05f, 0.3f, 0.5f, 0.7f)) for (fin in listOf(SmartTarget.Mix(0.55f, 0.30f, 0.15f, 0f), SmartTarget.Mix(0.3f, 0.6f, 0.1f, 0f))) {
            val rest = 0.95f - first
            SmartTarget.initialMix = SmartTarget.Mix(rest * 0.62f, rest * 0.38f, 0.05f, first)
            SmartTarget.finalMix = fin
            for (w in floatArrayOf(0.55f, 0.8f)) {
                val t = SmartTarget.Tuning(SmartTarget.standard.coreX, SmartTarget.standard.coreY, w, SmartTarget.standard.margin)
                line(GlideTyping.Mode.Flypy, "词首$first 韵母三元${fin.tri} w=$w", fs, t)
            }
        }
        load(GlideTyping.Mode.Pinyin)
        val ps = sets(GlideTyping.Mode.Pinyin)
        for (first in floatArrayOf(0.05f, 0.12f, 0.2f)) for (w in floatArrayOf(0.55f, 0.8f)) {
            val rest = 0.95f - first
            SmartTarget.letterMix = SmartTarget.Mix(rest * 0.65f, rest * 0.35f, 0.05f, first)
            val t = SmartTarget.Tuning(SmartTarget.standard.coreX, SmartTarget.standard.coreY, w, SmartTarget.standard.margin)
            line(GlideTyping.Mode.Pinyin, "词首$first w=$w", ps, t)
        }
        SmartTarget.initialMix = keep.first; SmartTarget.finalMix = keep.second; SmartTarget.letterMix = keep.third
        TypoCorrector.setModeForTest(GlideTyping.Mode.Flypy)
    }
}
