package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 橙子自写本地书格式解析：TXT/HTML/DOCX/ODT/FB2/RTF/ZIP + 分章。 */
class LianshiBookTextTest {

    private fun tempDir(): File =
        File(System.getProperty("java.io.tmpdir"), "chengzi_book_test_${System.nanoTime()}").apply { mkdirs() }

    private fun zipOf(vararg files: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            for ((name, data) in files) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    @Test
    fun supportedFormatsListed() {
        val exts = LianshiBookText.SUPPORTED_EXTS
        for (e in listOf("txt", "epub", "pdf", "docx", "html", "htm", "xhtml", "shtml", "rtf", "fb2", "odt", "md")) {
            assertTrue("缺格式 $e", e in exts)
        }
        // 旧阅读引擎的 UMD/MOBI/AZW 不再支持
        assertFalse("umd" in exts)
        assertFalse("mobi" in exts)
        assertFalse("azw3" in exts)
    }

    @Test
    fun txtUtf8AndGbk() {
        val dir = tempDir()
        val utf = File(dir, "a.txt").apply { writeBytes("第一章 起\n你好，世界。".toByteArray(Charsets.UTF_8)) }
        assertEquals("第一章 起\n你好，世界。", LianshiBookText.extractTextOnly(utf).trim())

        val gbk = File(dir, "b.txt").apply { writeBytes("橙子很甜".toByteArray(charset("GBK"))) }
        assertEquals("橙子很甜", LianshiBookText.extractTextOnly(gbk).trim())
        dir.deleteRecursively()
    }

    @Test
    fun htmlStripsScriptStyleAndKeepsParagraphs() {
        val dir = tempDir()
        val f = File(dir, "page.html")
        f.writeText(
            "<html><head><title>标题</title><style>p{color:red}</style>" +
                "<script>alert('x')</script></head><body>" +
                "<h1>第一章 春</h1><p>第一段 <b>重点</b>&amp; 其他</p>" +
                "<div>第二段<br>换行后</div></body></html>"
        )
        val text = LianshiBookText.extractTextOnly(f)
        assertTrue(text.contains("第一章 春"))
        assertTrue(text.contains("第一段 重点& 其他"))
        assertTrue(text.contains("第二段"))
        assertTrue(text.contains("换行后"))
        assertFalse(text.contains("alert"))
        assertFalse(text.contains("color:red"))
        dir.deleteRecursively()
    }

    @Test
    fun docxExtractsParagraphsAndEntities() {
        val dir = tempDir()
        val xml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p><w:r><w:t>第一段：</w:t></w:r><w:r><w:t>你好 &amp; 世界</w:t></w:r></w:p>
                <w:p><w:r><w:t>第二段</w:t><w:br/><w:t>换行后</w:t></w:r></w:p>
                <w:p><w:r><w:instrText>PAGE</w:instrText><w:t>第三段</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()
        val f = File(dir, "book.docx").apply {
            writeBytes(zipOf("word/document.xml" to xml.toByteArray(Charsets.UTF_8)))
        }
        val text = LianshiBookText.extractTextOnly(f)
        assertTrue(text.contains("第一段：你好 & 世界"))
        assertTrue(text.contains("第二段"))
        assertTrue(text.contains("换行后"))
        assertTrue(text.contains("第三段"))
        assertFalse(text.contains("PAGE"))
        dir.deleteRecursively()
    }

    @Test
    fun odtExtractsParagraphsHeadingsAndSpaces() {
        val dir = tempDir()
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <office:document-content xmlns:office="urn:oasis" xmlns:text="urn:oasis:names">
              <office:automatic-styles><style:style style:name="P1"/></office:automatic-styles>
              <office:body><office:text>
                <text:h>第一章 序</text:h>
                <text:p>正文<text:s text:c="2"/>第二句<text:tab/>尾</text:p>
              </office:text></office:body>
            </office:document-content>
        """.trimIndent()
        val f = File(dir, "book.odt").apply {
            writeBytes(zipOf("content.xml" to xml.toByteArray(Charsets.UTF_8)))
        }
        val text = LianshiBookText.extractTextOnly(f)
        assertTrue(text.contains("第一章 序"))
        assertTrue(text.contains("正文"))
        assertTrue(text.contains("第二句"))
        assertTrue(text.contains("尾"))
        assertFalse(text.contains("style:name"))
        dir.deleteRecursively()
    }

    @Test
    fun fb2SkipsBinaryAndExtractsText() {
        val dir = tempDir()
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <body><title><p>书名</p></title>
                <section><title><p>第一章</p></title><p>正文一</p><p>正文二</p></section>
              </body>
              <binary id="cover" content-type="image/jpeg">QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo=</binary>
            </FictionBook>
        """.trimIndent()
        val f = File(dir, "book.fb2").apply { writeText(xml) }
        val text = LianshiBookText.extractTextOnly(f)
        assertTrue(text.contains("书名"))
        assertTrue(text.contains("第一章"))
        assertTrue(text.contains("正文一"))
        assertTrue(text.contains("正文二"))
        assertFalse(text.contains("QUJD"))
        dir.deleteRecursively()
    }

    @Test
    fun rtfHandlesHexGbkWideCharsAndSkipsFontTable() {
        val dir = tempDir()
        // \'C4\'E3 \'BA\'C3 = GBK 的「你好」；\u20320? 也是「你」
        val body = "{\\rtf1\\ansi\\ansicpg936{\\fonttbl{\\f0 SimSun;}}\\f0 " +
            "\\'C4\\'E3\\'BA\\'C3\\par Second \\u20320?line\\par}"
        val f = File(dir, "book.rtf").apply { writeBytes(body.toByteArray(Charsets.ISO_8859_1)) }
        val text = LianshiBookText.extractTextOnly(f)
        assertTrue(text.contains("你好"))
        assertTrue(text.contains("Second"))
        assertTrue(text.contains("line"))
        assertFalse(text.contains("SimSun"))
        dir.deleteRecursively()
    }

    @Test
    fun mdKeepsRawText() {
        val dir = tempDir()
        val f = File(dir, "notes.md").apply { writeText("# 标题\n\n正文内容") }
        val text = LianshiBookText.extractTextOnly(f)
        assertTrue(text.contains("# 标题"))
        assertTrue(text.contains("正文内容"))
        dir.deleteRecursively()
    }

    @Test
    fun zipExtractsOnlySupportedBooksAndFlattens() {
        val dir = tempDir()
        val zip = File(dir, "pack.zip")
        zip.writeBytes(
            zipOf(
                "sub/书一.txt" to "第一本".toByteArray(Charsets.UTF_8),
                "deep/书二.docx" to zipOf("word/document.xml" to "<w:document><w:p><w:r><w:t>第二本</w:t></w:r></w:p></w:document>".toByteArray()),
                "cover.jpg" to byteArrayOf(1, 2, 3),
                ".hidden.txt" to "忽略".toByteArray()
            )
        )
        val out = File(dir, "out")
        val books = LianshiBookText.extractZipBooks(zip, out)
        assertEquals(2, books.size)
        val names = books.map { it.name }.sorted()
        assertTrue(names.any { it.endsWith(".txt") })
        assertTrue(names.any { it.endsWith(".docx") })
        // 全部扁平落在 out 目录
        assertTrue(books.all { it.parentFile == out })
        val txt = books.first { it.extension == "txt" }
        assertEquals("第一本", txt.readText())
        dir.deleteRecursively()
    }

    @Test
    fun zipRejectsUnsupportedOnly() {
        val dir = tempDir()
        val zip = File(dir, "bad.zip").writeBytes(zipOf("a.exe" to byteArrayOf(1), "b.jpg" to byteArrayOf(2)))
        val books = LianshiBookText.extractZipBooks(File(dir, "bad.zip"), File(dir, "out"))
        assertTrue(books.isEmpty())
        dir.deleteRecursively()
    }

    @Test
    fun splitSectionsByChapterHeadingAndFallback() {
        val text = "前言内容\n第一章 初遇\n正文一\n第二章 再会\n正文二"
        val sections = LianshiBookText.splitSections(text)
        assertEquals(3, sections.size)
        // “前言内容”是正文，不是“前言”章名，归到开篇
        assertEquals("开篇", sections[0].first)
        assertEquals("前言内容", sections[0].second)
        assertEquals("第一章 初遇", sections[1].first)
        assertEquals("正文一", sections[1].second)
        assertEquals("第二章 再会", sections[2].first)
        assertEquals("正文二", sections[2].second)

        val longText = ("无章节名的一段文字。\n").repeat(600)
        val fallback = LianshiBookText.splitSections(longText)
        assertTrue(fallback.size >= 2)
        assertTrue(fallback.all { it.first.startsWith("第 ") || it.first == "开篇" })
        assertTrue(fallback.all { it.second.isNotBlank() })
        assertTrue(LianshiBookText.splitSections("   ").isEmpty())
    }
}
