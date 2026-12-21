/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ifboard

import org.fcitx.fcitx5.android.input.keyboard.KeyboardCatalog
import org.fcitx.fcitx5.android.input.keyboard.KeyboardScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Locale

class LanguagePacksTest {

    @Test
    fun everyNonEnglishCatalogLanguageHasValidPinnedPack() {
        val hex64 = Regex("^[0-9a-f]{64}$")
        for (lang in KeyboardCatalog.languages) {
            val code = lang.dictCode ?: continue
            val pack = LanguagePacks.PACKS[code]
            assertNotNull("${lang.code} 缺少词典包 $code", pack)
            assertTrue("${code} 大小必须为正", pack!!.size > 0L)
            assertTrue("${code} SHA-256 格式合法", hex64.matches(pack.sha256))
            assertTrue(pack.primaryUrl.contains(LanguagePacks.COMMIT))
            assertTrue(pack.fallbackUrl.startsWith("https://cdn.jsdelivr.net/gh/hermitdave/FrequencyWords@${LanguagePacks.COMMIT}/"))
        }
    }

    @Test
    fun diacriticFoldingHandlesNfdAndSpecialLatinCharacters() {
        assertEquals("szo", LanguagePacks.foldDiacritics("szó"))
        assertEquals("uber", LanguagePacks.foldDiacritics("über"))
        assertEquals("lodz", LanguagePacks.foldDiacritics("Łódź"))
        assertEquals("strasse", LanguagePacks.foldDiacritics("Straße"))
        assertEquals("istanbul", LanguagePacks.foldDiacritics("İstanbul"))
        assertEquals("coeur", LanguagePacks.foldDiacritics("cœur"))
        assertEquals("dien", LanguagePacks.foldDiacritics("điện"))
        assertEquals("szo", LanguagePacks.foldAsciiCode("szó-123"))
    }

    @Test
    fun cleaningFiltersNoiseAndMergesDuplicates() {
        val raw = """
            szó 12000
            Szó 3000
            szól 8000
            12345 99999
            http://x 5000
            aaaa 4000
            привет 9000
            a 50000
            rareword 1
            jó 6000
        """.trimIndent()
        val out = ByteArrayOutputStream()
        val count = LanguagePacks.cleanFrequencyStream("hu", KeyboardScript.Latin, raw.byteInputStream(), out)
        val text = out.toString("UTF-8")
        assertEquals(3, count)
        val lines = text.trim().lines()
        assertEquals("szó\t15000", lines[0])
        assertEquals("szól\t8000", lines[1])
        assertEquals("jó\t6000", lines[2])
        assertFalse(text.contains("12345"))
        assertFalse(text.contains("aaaa"))
        assertFalse(text.contains("привет"))
        assertFalse(text.contains("rareword"))
    }

    @Test
    fun completionIgnoresDiacriticsMergesLearnedWordsAndRespectsCase() {
        val tsv = "szó\t15000\nszól\t8000\nszóval\t5000\nszoba\t4000\n"
        val dict = LanguagePacks.parseCleanedTsv("hu", tsv.byteInputStream())

        // 打 szo 优先出带变音的 szó，再合并学到的词，再出高频前缀词
        val res = LanguagePacks.completeFromDict(
            dict = dict,
            prefix = "szo",
            limit = 5,
            locale = Locale.forLanguageTag("hu-HU"),
            learnedWords = listOf("Szolnok", "szó")
        )
        assertEquals("szó", res[0])
        assertEquals("Szolnok", res[1])
        assertTrue("szól" in res)
        assertTrue("szóval" in res)
        assertEquals(res.size, res.map { it.lowercase() }.toSet().size)

        // 首字母大写跟随
        val cap = LanguagePacks.completeFromDict(dict, "Szo", limit = 3, locale = Locale.forLanguageTag("hu-HU"))
        assertEquals("Szó", cap[0])
        assertEquals("Szól", cap[1])

        // 全大写跟随
        val upper = LanguagePacks.completeFromDict(dict, "SZO", limit = 2, locale = Locale.forLanguageTag("hu-HU"))
        assertEquals("SZÓ", upper[0])
    }

    @Test
    fun extractTrailingWordSupportsLatinCyrillicAndGreek() {
        assertEquals("szó", LanguagePacks.extractTrailingWord("ez egy szó", KeyboardScript.Latin))
        assertEquals("привет", LanguagePacks.extractTrailingWord("скажи привет", KeyboardScript.Cyrillic))
        assertEquals("καλημέρα", LanguagePacks.extractTrailingWord("ειπε καλημέρα", KeyboardScript.Greek))
        assertEquals(null, LanguagePacks.extractTrailingWord("hello ", KeyboardScript.Latin))
        // 返回的一定是光标前的原样文字，点选补全时才换得掉
        assertEquals(null, LanguagePacks.extractTrailingWord("c'", KeyboardScript.Latin))
        assertEquals("homme", LanguagePacks.extractTrailingWord("'homme", KeyboardScript.Latin))
    }
}
