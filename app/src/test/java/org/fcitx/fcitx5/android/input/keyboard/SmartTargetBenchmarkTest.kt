/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 盲打纠正的离线评估：在常用词上模拟手指落点，比较「按到哪算哪」和「猜键」各错多少。
 * 需要 rime-data 和 IFB_BENCH=1，否则跳过。
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Random

class SmartTargetBenchmarkTest {

    private val dataDir = File("src/main/assets/usr/share/rime-data")

    private class Score(val raw: Float, val smart: Float, val broken: Float, val wordRaw: Float, val wordSmart: Float)

    private fun hit(x: Float, y: Float, g: GlideTyping.Geometry): Char {
        val k = (0 until 26).minByOrNull {
            val dx = (x - g.cx[it]) / g.keyW; val dy = (y - g.cy[it]) / g.keyH
            dx * dx + dy * dy
        }!!
        return 'a' + k
    }

    private fun run(mode: GlideTyping.Mode, codes: List<String>, noise: Float, t: SmartTarget.Tuning): Score {
        val d = GlideTyping.dictFor(mode)!!
        val model = SmartTarget.Model(mode == GlideTyping.Mode.Flypy, d.codes, d.freq)
        val g = KeyboardGeometryForTest.qwerty()
        val rnd = Random(11)
        var n = 0; var rawErr = 0; var smartErr = 0; var broken = 0; var wr = 0; var ws = 0
        for (code in codes) {
            val typed = StringBuilder()
            var okR = true; var okS = true
            for (ch in code) {
                val (x, y) = KeyboardGeometryForTest.synthTap(ch, g, rnd, noise)
                val raw = hit(x, y, g)
                val smart = SmartTarget.resolve(raw, x, y, g, typed, model, t)
                n++
                if (raw != ch) { rawErr++; okR = false }
                if (smart != ch) { smartErr++; okS = false }
                if (raw == ch && smart != ch) broken++
                typed.append(smart)
            }
            if (!okR) wr++
            if (!okS) ws++
        }
        return Score(rawErr / n.toFloat(), smartErr / n.toFloat(), broken / n.toFloat(), wr / codes.size.toFloat(), ws / codes.size.toFloat())
    }

    @Test
    fun smart_target_reduces_mistyped_letters() {
        assumeTrue(System.getenv("IFB_BENCH") != null && File(dataDir, "cn_dicts/base.dict.yaml").exists())
        TypoCorrector.resetOffsets()
        for (mode in listOf(GlideTyping.Mode.Flypy, GlideTyping.Mode.Pinyin, GlideTyping.Mode.English)) {
            if (!GlideTyping.isReady(mode)) GlideTyping.loadBlocking(mode) { File(dataDir, it).inputStream() }
            val d = GlideTyping.dictFor(mode)!!
            val order = d.freq.indices.sortedByDescending { d.freq[it] }
            val common = order.filter { d.codes[it].length >= 2 }.take(4000).shuffled(Random(3)).take(800).map { d.codes[it] }
            // 少见的词最容易被「猜」坏，单独看
            val rare = order.filter { d.codes[it].length >= 4 }.drop(40000).take(20000).shuffled(Random(4)).take(800).map { d.codes[it] }
            for ((label, t) in listOf("standard" to SmartTarget.standard, "strong" to SmartTarget.strong)) {
                for ((set, codes) in listOf("common" to common, "rare" to rare)) {
                    if (codes.isEmpty()) continue
                    for (noise in floatArrayOf(0.20f, 0.26f, 0.32f)) {
                        val s = run(mode, codes, noise, t)
                        println("[smart] $mode $label $set noise=$noise 错键 %.3f -> %.3f (改坏 %.4f) 错词 %.3f -> %.3f"
                            .format(s.raw, s.smart, s.broken, s.wordRaw, s.wordSmart))
                        if (set == "common") assertTrue("$mode $label $noise", s.smart < s.raw)
                    }
                }
            }
            if (System.getenv("IFB_SWEEP") != null) {
                for (core in floatArrayOf(0.18f, 0.24f, 0.30f)) for (w in floatArrayOf(0.5f, 0.8f, 1.1f)) for (m in floatArrayOf(0f, 0.3f, 0.6f)) {
                    val t = SmartTarget.Tuning(core, core, w, m)
                    val a = run(mode, common, 0.26f, t); val b = run(mode, rare, 0.26f, t)
                    println("[sweep] $mode core=$core w=$w m=$m common %.3f->%.3f broken %.4f | rare %.3f->%.3f broken %.4f"
                        .format(a.raw, a.smart, a.broken, b.raw, b.smart, b.broken))
                }
            }
        }
    }
}
