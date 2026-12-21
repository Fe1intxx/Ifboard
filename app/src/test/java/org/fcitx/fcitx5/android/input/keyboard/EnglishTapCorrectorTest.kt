package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Random

class EnglishTapCorrectorTest {

    private val g = KeyboardGeometryForTest.qwerty()

    @Before
    fun setUp() = TypoCorrector.resetOffsets()

    private fun dict(vararg words: Pair<String, Float>) = GlideTyping.Dict(
        Array(words.size) { words[it].first.lowercase().filter { c -> c in 'a'..'z' } },
        Array(words.size) { words[it].first },
        FloatArray(words.size) { words[it].second }, HashMap()
    )

    /** [lean]：第几个字母往右偏多少个键宽 */
    private fun typed(word: String, vararg lean: Pair<Int, Float>): EnglishTapCorrector.Typed {
        val m = lean.toMap()
        return EnglishTapCorrector.Typed(word, Array(word.length) { i ->
            val k = word[i] - 'a'
            FloatArray(26) { TypoCorrector.tapScore(g.cx[k] + (m[i] ?: 0f) * g.keyW, g.cy[k], it, g) }
        })
    }

    private val words = dict("hello" to 12f, "cello" to 9f, "jello" to 8f, "the" to 14f, "don't" to 12f)

    @Test
    fun the_finger_decides_which_word() {
        assertEquals("hello", EnglishTapCorrector.pick(typed("gello", 0 to 0.42f), words))
        assertEquals("don't", EnglishTapCorrector.pick(typed("donr", 3 to 0.42f), words))
    }

    @Test
    fun a_key_hit_in_the_middle_is_not_forced_into_another_word() {
        assertNull(EnglishTapCorrector.pick(typed("gello"), words))
        assertNull(EnglishTapCorrector.pick(typed("hello"), words))
        assertNull(EnglishTapCorrector.pick(typed("zzzzz"), words))
    }

    @Test
    fun two_equally_likely_words_are_left_alone() {
        val d = dict("ban" to 10f, "bam" to 10f, "bats" to 10f, "bays" to 10f)
        // t 和 y 的正中间
        assertNull(EnglishTapCorrector.pick(typed("bats", 2 to 0.5f).let {
            EnglishTapCorrector.Typed("bars", it.scores)
        }, d))
    }

    @Test
    fun names_abbreviations_and_code_are_skipped() {
        assertTrue(EnglishTapCorrector.eligible("gello", "say "))
        assertTrue(EnglishTapCorrector.eligible("Gello", "Hi. "))
        assertFalse(EnglishTapCorrector.eligible("Gello", "ask "))
        assertFalse(EnglishTapCorrector.eligible("iPhone", "my "))
        assertFalse(EnglishTapCorrector.eligible("NASA", ""))
        assertFalse(EnglishTapCorrector.eligible("id", "my "))
        assertFalse(EnglishTapCorrector.eligible("idd", "user_"))
        assertFalse(EnglishTapCorrector.eligible("con", "example."))
        assertTrue(EnglishTapCorrector.strictAfter("我用 "))
        assertFalse(EnglishTapCorrector.strictAfter("I use "))
    }

    @Test
    fun benchmark() {
        val data = File("src/main/assets/usr/share/rime-data")
        assumeTrue(System.getenv("IFB_BENCH") != null && File(data, "cn_dicts/base.dict.yaml").exists())
        if (!GlideTyping.isReady(GlideTyping.Mode.English)) {
            GlideTyping.loadBlocking(GlideTyping.Mode.English) { File(data, it).inputStream() }
        }
        val d = GlideTyping.dictFor(GlideTyping.Mode.English)!!
        val all = d.codes.toHashSet()
        val model = SmartTarget.Model(false, d.codes, d.freq)
        val order = d.freq.indices.sortedByDescending { d.freq[it] }.filter { d.codes[it].length >= 3 }
        val sets = listOf("常用" to order.take(4000), "少见" to order.drop(15000).take(15000))
        // 故意打的、词典里没有的词（拼音人名之类）：改了就是帮倒忙
        val syl = listOf("wang", "zhang", "xiao", "ming", "hua", "qing", "liang", "yu", "chen", "bo", "jie", "rui")
        val names = syl.flatMap { a -> syl.map { a + it } }.filter { it !in all }
        for (freq in floatArrayOf(0.5f, 0.8f, 1.1f)) for (margin in floatArrayOf(0.6f, 1.2f, 2f)) {
            val t = EnglishTapCorrector.Tuning(freq = freq, margin = margin)
            val out = StringBuilder("[en] 词频=$freq 差距=$margin")
            for ((label, ids) in sets + listOf("名字" to emptyList())) {
                val rnd = Random(5)
                val list = if (ids.isEmpty()) names else ids.shuffled(Random(3)).take(1500).map { d.codes[it] }
                var wrong = 0; var fixed = 0; var bad = 0
                for (w in list) {
                    val sb = StringBuilder()
                    val sc = Array(w.length) { i ->
                        val (x, y) = KeyboardGeometryForTest.synthTap(w[i], g, rnd, 0.26f)
                        val raw = 'a' + (0 until 26).minByOrNull {
                            val dx = (x - g.cx[it]) / g.keyW; val dy = (y - g.cy[it]) / g.keyH; dx * dx + dy * dy
                        }!!
                        sb.append(SmartTarget.resolve(raw, x, y, g, sb, model, SmartTarget.standard))
                        FloatArray(26) { TypoCorrector.tapScore(x, y, it, g) }
                    }
                    val s = sb.toString()
                    if (s in all) continue
                    wrong++
                    val p = EnglishTapCorrector.pick(EnglishTapCorrector.Typed(s, sc), d, t = t)
                        ?.lowercase()?.filter { it in 'a'..'z' } ?: continue
                    if (p == w) fixed++ else bad++
                }
                out.append(" | %s 不成词 %d 改对 %.3f 改错 %.3f".format(label, wrong, fixed / wrong.toFloat(), bad / wrong.toFloat()))
            }
            println(out)
        }
    }
}
