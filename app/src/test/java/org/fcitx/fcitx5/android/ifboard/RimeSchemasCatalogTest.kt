/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ifboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RimeSchemasCatalogTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun writeSchema(dir: File, id: String, name: String) {
        File(dir, "$id.schema.yaml").writeText("schema:\n  schema_id: $id\n  name: $name\n")
    }

    @Test
    fun parseCatalogJsonReadsFilesAndFiltersInvalidEntries() {
        val sample = """
            {
              "schemas": [
                {
                  "id": "wubi86",
                  "name": "五笔 86",
                  "category": "shape",
                  "note": "经典 86 版五笔",
                  "license": "LGPL-3.0",
                  "version": "3c3ae842",
                  "touchOnly": false,
                  "platforms": ["android", "windows"],
                  "files": [
                    {
                      "path": "wubi86.schema.yaml",
                      "url": "https://raw.githubusercontent.com/rime/rime-wubi/3c3ae842/wubi86.schema.yaml",
                      "mirror": "https://cdn.jsdelivr.net/gh/rime/rime-wubi@3c3ae842/wubi86.schema.yaml",
                      "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                      "size": 1542
                    }
                  ]
                },
                {
                  "id": "empty_broken",
                  "name": "空",
                  "category": "shape",
                  "files": []
                }
              ]
            }
        """.trimIndent()
        val parsed = RimeSchemas.parseCatalogJson(sample)
        assertEquals(1, parsed.size)
        assertEquals("wubi86", parsed[0].id)
        assertEquals(RimeSchemas.Category.Shape, parsed[0].resolvedCategory)
        assertEquals(1542L, parsed[0].totalSize)
    }

    @Test
    fun repoCatalogJsonIsValidAndContainsRequiredDownloadableSchemas() {
        val candidates = listOf(
            File("ifboard/data/catalog/schemas.json"),
            File("../ifboard/data/catalog/schemas.json")
        )
        val file = candidates.firstOrNull { it.isFile } ?: return
        val entries = RimeSchemas.parseCatalogJson(file.readText())
        val ids = entries.map { it.id }.toSet()
        assertTrue(setOf("wubi86", "wubi_pinyin", "cangjie5", "quick5", "bopomofo", "jyut6ping3").all { it in ids })
        val hex64 = Regex("^[0-9a-f]{64}$")
        for (e in entries) {
            assertTrue("${e.id} 许可证不能为空", e.license.isNotBlank())
            assertTrue("${e.id} 文件列表不能为空", e.files.isNotEmpty())
            for (f in e.files) {
                assertTrue("${e.id}/${f.path} 大小必须 > 0", f.size > 0L)
                assertTrue("${e.id}/${f.path} SHA-256 非法", hex64.matches(f.sha256))
                assertTrue("${e.id}/${f.path} 需要 jsDelivr 镜像", f.mirror?.startsWith("https://cdn.jsdelivr.net/gh/") == true)
            }
        }
    }

    @Test
    fun categorizedMergesInstalledDownloadableAndHidesHelpers() {
        val user = tmp.newFolder("user")
        val shared = tmp.newFolder("shared")
        writeSchema(shared, "rime_ice", "雾凇拼音")
        writeSchema(shared, "t9", "中文九键")
        writeSchema(shared, "ifb_pinyin_14", "14键拼音")
        writeSchema(shared, "ifb_pinyin_18", "18键拼音")
        writeSchema(shared, "double_pinyin_flypy", "小鹤双拼")
        writeSchema(shared, "ifb_moqi_xh", "墨奇音形")
        writeSchema(shared, "stroke", "五笔画")
        // 模拟已下载的 wubi86 + 其依赖 pinyin_simp + 自己导入的方案
        writeSchema(user, "wubi86", "五笔86")
        writeSchema(user, "pinyin_simp", "袖珍简化字拼音")
        writeSchema(user, "my_custom", "我的自制方案")

        val catalog = listOf(
            RimeSchemas.CatalogEntry(
                id = "wubi86",
                name = "五笔 86",
                category = "shape",
                note = "经典五笔",
                files = listOf(RimeSchemas.CatalogFile("wubi86.schema.yaml", "https://a", "https://b", "0".repeat(64), 100))
            ),
            RimeSchemas.CatalogEntry(
                id = "jyut6ping3",
                name = "粤语拼音",
                category = "bopomofo",
                note = "粤拼",
                files = listOf(RimeSchemas.CatalogFile("jyut6ping3.schema.yaml", "https://a", "https://b", "0".repeat(64), 200))
            )
        )

        val grouped = RimeSchemas.categorized(user, shared, catalog)
        assertEquals(listOf("rime_ice", "t9", "ifb_pinyin_14", "ifb_pinyin_18"), grouped[RimeSchemas.Category.FullPinyin]!!.map { it.id })
        assertEquals(listOf("double_pinyin_flypy"), grouped[RimeSchemas.Category.DoublePinyin]!!.map { it.id })
        // 形码里应包含墨奇与已安装的 wubi86（不重复出现未安装条目）
        val shape = grouped[RimeSchemas.Category.Shape]!!
        assertEquals(listOf("ifb_moqi_xh", "wubi86"), shape.map { it.id })
        assertTrue(shape.all { it.installed })
        // 注音与方言里应有未安装的 jyut6ping3
        val dialect = grouped[RimeSchemas.Category.BopomofoDialect]!!
        assertEquals(listOf("jyut6ping3"), dialect.map { it.id })
        assertFalse(dialect[0].installed)
        // 笔画
        assertEquals(listOf("stroke"), grouped[RimeSchemas.Category.Stroke]!!.map { it.id })
        // 自己导入的：只含 my_custom，不包含依赖 pinyin_simp 和已归入形码的 wubi86
        assertEquals(listOf("my_custom"), grouped[RimeSchemas.Category.Custom]!!.map { it.id })
    }

    @Test
    fun sanitizeRelativePathRejectsUnsafePaths() {
        assertEquals("opencc/t2hkf.json", RimeSchemas.sanitizeRelativePath("opencc\\t2hkf.json"))
        assertThrows(IllegalStateException::class.java) { RimeSchemas.sanitizeRelativePath("../evil.yaml") }
        assertThrows(IllegalStateException::class.java) { RimeSchemas.sanitizeRelativePath("default.custom.yaml") }
        assertThrows(IllegalStateException::class.java) { RimeSchemas.sanitizeRelativePath("installation.yaml") }
        assertThrows(IllegalStateException::class.java) { RimeSchemas.sanitizeRelativePath("build/x.bin") }
    }

    @Test
    fun removing_a_schema_keeps_dictionaries_others_still_use() {
        val dir = java.nio.file.Files.createTempDirectory("rimeRm").toFile()
        fun entry(id: String, vararg files: String) = RimeSchemas.CatalogEntry(
            id = id, name = id, category = "shape", files = files.map { RimeSchemas.CatalogFile(path = it, url = "https://x/$it", sha256 = "", size = 1L) }
        )
        val catalog = listOf(
            entry("wubi86", "wubi86.schema.yaml", "wubi86.dict.yaml", "pinyin_simp.dict.yaml"),
            entry("wubi_pinyin", "wubi_pinyin.schema.yaml", "wubi86.dict.yaml", "pinyin_simp.dict.yaml")
        )
        catalog.flatMap { it.files }.forEach { java.io.File(dir, it.path).writeText("x") }
        assertEquals(listOf("wubi86.schema.yaml"), RimeSchemas.removableFiles(dir, catalog, "wubi86").map { it.name })
        java.io.File(dir, "wubi_pinyin.schema.yaml").delete()
        assertEquals(3, RimeSchemas.removableFiles(dir, catalog, "wubi86").size)
        java.io.File(dir, "mine.schema.yaml").writeText("translator:\n  dictionary: wubi86\n")
        assertEquals(setOf("wubi86.schema.yaml", "pinyin_simp.dict.yaml"),
            RimeSchemas.removableFiles(dir, catalog, "wubi86").map { it.name }.toSet())
        dir.deleteRecursively()
    }
}
