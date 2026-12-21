/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ifboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletionsStoreTest {

    @Test
    fun parseAndSerializePreservesCommentsBlankAndUnknownLines() {
        val raw = """
            # 我的注释
            # 第二行注释

            mail = someone@example.com
            addr	上海市浦东新区
            https://example.com/docs
            = strange_unknown_line
            bad	extra	columns
        """.trimIndent() + "\n"

        val doc = CompletionsStore.parse(raw)
        assertEquals(3, doc.entries.size)
        assertEquals("mail", doc.entries[0].trigger)
        assertEquals("someone@example.com", doc.entries[0].value)
        assertEquals(CompletionsStore.Separator.EQUALS, doc.entries[0].separator)
        assertEquals("addr", doc.entries[1].trigger)
        assertEquals(CompletionsStore.Separator.TAB, doc.entries[1].separator)
        assertEquals("", doc.entries[2].trigger)
        assertEquals("https://example.com/docs", doc.entries[2].value)

        // 原样写回完全一致
        assertEquals(raw, doc.serialize())

        // 删除一条并新增一条，注释和不认识行都保留
        val updated = doc
            .removeByIds(setOf(doc.entries[0].id))
            .upsert(CompletionsStore.Entry(0L, value = "收到，谢谢！", trigger = "ty"))
        val out = updated.serialize()
        assertTrue(out.contains("# 我的注释"))
        assertTrue(out.contains("= strange_unknown_line"))
        assertTrue(out.contains("bad\textra\tcolumns"))
        assertTrue(!out.contains("mail = someone@example.com"))
        assertTrue(out.contains("ty = 收到，谢谢！"))
    }

    @Test
    fun validationCatchesBlankShortChineseWithoutTriggerAndDuplicates() {
        val existing = listOf(
            CompletionsStore.Entry(1L, value = "someone@example.com", trigger = "mail"),
            CompletionsStore.Entry(2L, value = "ifboard.dev", trigger = "")
        )

        assertTrue(CompletionsStore.validate("", "ab", existing) is CompletionsStore.Validation.Invalid)
        assertTrue(CompletionsStore.validate("hello@a.com", "a", existing) is CompletionsStore.Validation.Invalid)
        assertTrue(CompletionsStore.validate("abcd", "", existing) is CompletionsStore.Validation.Invalid)
        assertTrue(CompletionsStore.validate("上海市浦东新区", "", existing) is CompletionsStore.Validation.Invalid)
        assertTrue(CompletionsStore.validate("someone@example.com", "mail", existing) is CompletionsStore.Validation.Invalid)

        // 编辑自身不算重复
        assertTrue(CompletionsStore.validate("someone@example.com", "mail", existing, editingId = 1L) is CompletionsStore.Validation.Valid)

        // 中文填了触发字母就合法
        val validAlias = CompletionsStore.validate("上海市浦东新区", "dz", existing)
        assertTrue(validAlias is CompletionsStore.Validation.Valid)
        assertTrue((validAlias as CompletionsStore.Validation.Valid).hint.contains("dz"))

        // 5 字符以上纯 ASCII 直接词条合法
        val validDirect = CompletionsStore.validate("github.com/wlaina", "", existing)
        assertTrue(validDirect is CompletionsStore.Validation.Valid)
        assertTrue((validDirect as CompletionsStore.Validation.Valid).hint.contains("gith"))
    }

    @Test
    fun batchImportDeduplicatesAndReportsStats() {
        val doc = CompletionsStore.parse("# 注释\nmail = a@b.com\n")
        val block = """
            # 忽略注释
            mail = a@b.com
            dz = 上海市浦东新区
            abc
            hello@world.com
            x = 短触发
        """.trimIndent()

        val report = CompletionsStore.batchImport(doc, block)
        assertEquals(2, report.addedCount)
        assertEquals(1, report.duplicateCount)
        assertEquals(2, report.invalidCount)
        assertEquals(3, report.document.entries.size)
        assertTrue(report.document.serialize().startsWith("# 注释\n"))
    }

    @Test
    fun filterAndSortWorksForAllModes() {
        val list = listOf(
            CompletionsStore.Entry(1L, value = "zeta@test.com", trigger = "zz"),
            CompletionsStore.Entry(2L, value = "alpha@test.com", trigger = "aa"),
            CompletionsStore.Entry(3L, value = "beta@test.com", trigger = "")
        )
        val counts = mapOf("beta@test.com" to 12, "zeta@test.com" to 3)

        assertEquals(listOf(2L, 3L, 1L), CompletionsStore.filterAndSort(list, "", CompletionsStore.SortMode.VALUE_ASC, counts).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), CompletionsStore.filterAndSort(list, "", CompletionsStore.SortMode.TRIGGER_ASC, counts).map { it.id })
        assertEquals(listOf(3L, 1L, 2L), CompletionsStore.filterAndSort(list, "", CompletionsStore.SortMode.USAGE_DESC, counts).map { it.id })
        assertEquals(listOf(1L), CompletionsStore.filterAndSort(list, "zz", CompletionsStore.SortMode.DEFAULT, counts).map { it.id })
    }

    @Test
    fun mergeKeepsBothSidesEdits() {
        val base = "# 说明\nmail = a@x.com\nhello world one\nold = gone\n"
        val mine = "# 说明\nmail = b@x.com\nhello world one\nold = gone\nnew1 = mine\n"
        val disk = "# 说明\nmail = a@x.com\nold = gone\nnew2 = cloud\n"
        val lines = CompletionsStore.merge(base, mine, disk).trim().lines()
        // 我改的、我加的、云端加的都在；云端删的 hello world one 和我改掉的旧 mail 不回来
        assertEquals(setOf("# 说明", "mail = b@x.com", "old = gone", "new1 = mine", "new2 = cloud"), lines.toSet())
        assertEquals(lines.size, lines.toSet().size)
    }

    @Test
    fun mergeWithoutBaseOnlyAdds() {
        val r = CompletionsStore.merge(null, "# a\nmail = a@x.com\n", "# a\naddr = 上海\n").trim().lines().toSet()
        assertEquals(setOf("# a", "mail = a@x.com", "addr = 上海"), r)
    }

    @Test
    fun validateBlocksCommentLikeAndUntypableTriggers() {
        fun bad(v: String, t: String) = CompletionsStore.validate(v, t, emptyList()) is CompletionsStore.Validation.Invalid
        assertTrue(bad("#hashtag", ""))
        assertTrue(bad("someone@example.com", "#ma"))
        assertTrue(bad("someone@example.com", "邮箱"))
        assertTrue(!bad("#hashtag", "tag"))
    }
}
