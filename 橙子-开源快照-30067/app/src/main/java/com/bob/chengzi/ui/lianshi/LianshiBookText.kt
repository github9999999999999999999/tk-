package com.bob.chengzi.ui.lianshi

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipFile

/**
 * 本地书纯文字提取（橙子自写，不依赖任何第三方阅读引擎）：
 * TXT / MD、EPUB、PDF（PDFBox 提文字层）、DOCX、HTML、RTF、FB2、ODT；
 * 另外提供 ZIP 压缩包内书籍解压（只认上面的格式）。
 * 只读文件，不写任何阅读数据库。
 */
object LianshiBookText {

    const val SUPPORTED_LABEL = "TXT、EPUB、PDF、DOCX、HTML、RTF、FB2、ODT、MD"
    const val ARCHIVE_LABEL = "ZIP 压缩包"

    val SUPPORTED_EXTS = setOf(
        "txt", "epub", "pdf", "docx", "html", "htm", "xhtml", "shtml", "rtf", "fb2", "odt", "md"
    )
    val ARCHIVE_EXTS = setOf("zip")

    private val BLOCK_TAGS = setOf(
        "p", "div", "section", "article", "header", "footer", "main", "aside",
        "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "table", "blockquote",
        "pre", "dd", "dt", "dl", "figure", "figcaption", "hr", "title", "td"
    )

    /** 带 Context 的入口：PDF 解析需要初始化 PDFBox 资源。 */
    fun extract(context: Context, file: File): String {
        val ext = file.extension.lowercase()
        return if (ext == "pdf") loadPdf(context, file) else extractTextOnly(file)
    }

    /** 纯 JVM 可调用的文字提取（不处理 PDF；供单测与常规格式使用）。 */
    fun extractTextOnly(file: File): String = when (val ext = file.extension.lowercase()) {
        "txt", "md" -> decodeText(file.readBytes())
        "epub" -> loadEpub(file)
        "docx" -> loadDocx(file)
        "html", "htm", "xhtml", "shtml" -> loadHtml(file)
        "rtf" -> loadRtf(file)
        "fb2" -> loadFb2(file)
        "odt" -> loadOdt(file)
        else -> throw IllegalStateException("不支持 .$ext 格式")
    }

    /** 把一段纯文字按「第N章/回/节…」切成章节；没有章名按约 3200 字分段。 */
    fun splitSections(text: String): List<Pair<String, String>> {
        val clean = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (clean.isEmpty()) return emptyList()
        val heading = Regex(
            "(?m)^[ \\t]*(?:(?:第[0-9零一二三四五六七八九十百千万两〇○]{1,10}[章回节卷部篇集]|序章|楔子|引子|番外)[^\\n]{0,30}|(?:前言|后记|尾声)(?:[ \\t:：·—\\-][^\\n]{0,30})?)$"
        )
        val matches = heading.findAll(clean).toList()
        val out = ArrayList<Pair<String, String>>()
        if (matches.isNotEmpty()) {
            val first = matches.first().range.first
            if (clean.substring(0, first).isNotBlank()) {
                out.add("开篇" to clean.substring(0, first).trim())
            }
            matches.forEachIndexed { i, m ->
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else clean.length
                val start = m.range.last + 1
                if (start <= end) {
                    val body = clean.substring(start, end).trim()
                    if (body.isNotEmpty()) out.add(m.value.trim() to body)
                }
            }
        } else {
            val chunk = 3200
            var pos = 0
            var n = 1
            while (pos < clean.length) {
                var end = minOf(pos + chunk, clean.length)
                if (end < clean.length) {
                    val nl = clean.lastIndexOf('\n', end - 1)
                    if (nl > pos + chunk / 2) end = nl
                }
                val part = clean.substring(pos, end).trim()
                if (part.isNotEmpty()) out.add("第 $n 节" to part)
                pos = end
                while (pos < clean.length && clean[pos] == '\n') pos++
                n++
            }
        }
        return out
    }

    /**
     * 解压 ZIP 里的书（只解出支持的格式，跳过目录/隐藏文件/超大文件）。
     * 每本书直接落在 outDir 下（扁平化，重名自动加序号），返回解出来的文件。
     */
    fun extractZipBooks(zipFile: File, outDir: File): List<File> {
        outDir.mkdirs()
        val result = ArrayList<File>()
        var total = 0L
        val maxEntry = 150L * 1024 * 1024
        val maxTotal = 500L * 1024 * 1024
        ZipFile(zipFile).use { zip ->
            for (entry in zip.entries()) {
                if (entry.isDirectory) continue
                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                if (name.isBlank() || name.startsWith(".")) continue
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in SUPPORTED_EXTS) continue
                if (entry.size > maxEntry) continue
                val dest = uniqueFile(outDir, safeFileName(name))
                var copied = 0L
                var overflow = false
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(dest).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            copied += n
                            if (total + copied > maxTotal) {
                                overflow = true
                                break
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
                total += copied
                if (overflow || dest.length() == 0L) {
                    dest.delete()
                } else {
                    result.add(dest)
                }
            }
        }
        return result
    }

    private fun uniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        var n = 2
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
            n++
        }
        return candidate
    }

    private fun safeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.')
        return cleaned.ifBlank { "未命名书籍.txt" }.take(120)
    }

    // ---------- TXT / MD ----------

    private fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        fun strict(cs: Charset): String? = try {
            cs.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: Exception) { null }
        return strict(Charsets.UTF_8)
            ?: strict(Charset.forName("GB18030"))
            ?: String(bytes, Charsets.UTF_8)
    }

    // ---------- EPUB ----------

    private fun loadEpub(file: File): String {
        ZipFile(file).use { zip ->
            val container = entryBytes(zip, "META-INF/container.xml")?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("EPUB 缺少 container.xml")
            val opfPath = attr(container, "full-path")
                ?: Regex("full-path\\s*=\\s*\"([^\"]+)\"").find(container)?.groupValues?.get(1)
                ?: throw IllegalStateException("EPUB 读不到 OPF 路径")
            val opfDir = opfPath.substringBeforeLast('/', "")
            val opf = entryBytes(zip, opfPath)?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("EPUB 读不到 OPF 内容")

            val manifest = HashMap<String, String>()
            Regex("<item\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(opf).forEach { m ->
                val tag = m.value
                val id = attr(tag, "id") ?: return@forEach
                val href = attr(tag, "href") ?: return@forEach
                manifest[id] = resolveZipPath(opfDir, href)
            }

            val sb = StringBuilder()
            Regex("<itemref\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(opf).forEach { m ->
                val idref = attr(m.value, "idref") ?: return@forEach
                val href = manifest[idref] ?: return@forEach
                val raw = entryBytes(zip, href)?.toString(Charsets.UTF_8) ?: return@forEach
                val plain = htmlToPlain(raw)
                if (plain.isNotBlank()) sb.append(plain).append("\n\n")
            }
            val text = sb.toString().trim()
            if (text.isBlank()) throw IllegalStateException("EPUB 里没有可读文字")
            return text
        }
    }

    private fun entryBytes(zip: ZipFile, path: String): ByteArray? {
        val name = path.trimStart('/')
        val entry = zip.getEntry(name)
            ?: zip.entries().asSequence().firstOrNull {
                it.name.trimStart('/').equals(name, ignoreCase = true)
            }
            ?: return null
        return zip.getInputStream(entry).use { ins -> ins.readBytes() }
    }

    private fun attr(tag: String, name: String): String? {
        val m = Regex("$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE)
            .find(tag) ?: return null
        return m.groupValues[2].ifEmpty { m.groupValues[3] }
    }

    private fun resolveZipPath(dir: String, href: String): String {
        val clean = URLDecoder.decode(href.substringBefore('#'), "UTF-8")
        val raw = when {
            clean.startsWith("/") -> clean.trimStart('/')
            dir.isBlank() -> clean
            else -> "$dir/$clean"
        }
        val parts = ArrayList<String>()
        for (seg in raw.split('/')) {
            when (seg) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    // ---------- HTML（网页/保存的网页/XHTML） ----------

    private fun loadHtml(file: File): String {
        val text = htmlToPlain(decodeText(file.readBytes()))
        if (text.isBlank()) throw IllegalStateException("HTML 里没有可读文字")
        return text
    }

    private fun htmlToPlain(html: String): String {
        val doc = Jsoup.parse(html)
        doc.select("script, style, noscript, head, title, svg").remove()
        val body = doc.body()
        val sb = StringBuilder()
        appendNode(body, sb)
        return tidyLines(sb.toString())
    }

    private fun appendNode(node: Node, sb: StringBuilder) {
        when (node) {
            is TextNode -> {
                val t = node.wholeText.replace(Regex("[\\t\\r\\n ]+"), " ")
                sb.append(t)
            }
            is Element -> {
                val tag = node.tagName().lowercase()
                if (tag == "br") {
                    sb.append('\n')
                    return
                }
                val block = tag in BLOCK_TAGS
                if (block) sb.append('\n')
                for (child in node.childNodes()) appendNode(child, sb)
                if (block) sb.append('\n')
            }
        }
    }

    // ---------- DOCX ----------

    private fun loadDocx(file: File): String {
        ZipFile(file).use { zip ->
            val xml = entryBytes(zip, "word/document.xml")?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("DOCX 缺少正文（document.xml）")
            val prepared = xml
                .replace(Regex("<w:instrText[^>]*>.*?</w:instrText>", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("<w:delText[^>]*>.*?</w:delText>", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("<w:tab\\s*/>"), "\t")
                .replace(Regex("<w:br\\s*/>|<w:cr\\s*/>"), "\n")
                .replace(Regex("</w:p>|</w:tr>"), "\n")
            val text = tidyLines(unescapeXml(prepared.replace(Regex("<[^>]+>"), "")))
            if (text.isBlank()) throw IllegalStateException("DOCX 里没有可读文字")
            return text
        }
    }

    // ---------- ODT ----------

    private fun loadOdt(file: File): String {
        ZipFile(file).use { zip ->
            val xml = entryBytes(zip, "content.xml")?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("ODT 缺少 content.xml")
            val prepared = xml
                .replace(Regex("<office:automatic-styles[\\s\\S]*?</office:automatic-styles>"), "")
                .replace(Regex("<office:scripts[\\s\\S]*?</office:scripts>"), "")
                .replace(Regex("<text:tab\\s*/>"), "\t")
                .replace(Regex("<text:s(?:\\s+text:c=\"(\\d+)\")?\\s*/>")) { m ->
                    val n = m.groupValues[1].toIntOrNull() ?: 1
                    " ".repeat(n.coerceIn(1, 20))
                }
                .replace(Regex("</text:p>|</text:h>"), "\n")
            val text = tidyLines(unescapeXml(prepared.replace(Regex("<[^>]+>"), "")))
            if (text.isBlank()) throw IllegalStateException("ODT 里没有可读文字")
            return text
        }
    }

    // ---------- FB2 ----------

    private fun loadFb2(file: File): String {
        val xml = decodeText(file.readBytes())
        val prepared = xml
            .replace(Regex("<binary[\\s\\S]*?</binary>", RegexOption.IGNORE_CASE), "")
            .replace(
                Regex("</(p|title|subtitle|v|section|poem|stanza|epigraph|cite)>", RegexOption.IGNORE_CASE),
                "\n"
            )
        val text = tidyLines(unescapeXml(prepared.replace(Regex("<[^>]+>"), "")))
        if (text.isBlank()) throw IllegalStateException("FB2 里没有可读文字")
        return text
    }

    // ---------- RTF ----------

    private fun loadRtf(file: File): String {
        val text = tidyLines(rtfToText(file.readBytes()))
        if (text.isBlank()) throw IllegalStateException("RTF 里没有可读文字")
        return text
    }

    private fun rtfToText(data: ByteArray): String {
        val out = StringBuilder()
        val stack = ArrayDeque<Boolean>()
        var ignore = false
        var codepage = 936
        val ascii = String(data, Charsets.ISO_8859_1)
        Regex("\\\\ansicpg(\\d+)").find(ascii)?.groupValues?.get(1)?.toIntOrNull()?.let { codepage = it }
        val charset = charsetForCodePage(codepage)
        var i = 0
        var pending = ByteArrayOutputStream()
        fun flush() {
            if (pending.size() > 0) {
                out.append(decodeRtfBytes(pending.toByteArray(), charset))
                pending = ByteArrayOutputStream()
            }
        }
        fun emit(s: String) {
            flush()
            out.append(s)
        }
        while (i < data.size) {
            val b = data[i].toInt() and 0xFF
            when (b) {
                '{'.code -> {
                    stack.addLast(ignore)
                    i++
                }
                '}'.code -> {
                    flush()
                    ignore = if (stack.isNotEmpty()) stack.removeLast() else false
                    i++
                }
                '\\'.code -> {
                    i++
                    if (i >= data.size) break
                    val c = data[i].toInt() and 0xFF
                    when {
                        c == '*'.code -> {
                            ignore = true
                            i++
                        }
                        c == '\''.code -> {
                            if (i + 2 < data.size) {
                                val v = String(data, i + 1, 2, Charsets.ISO_8859_1).toIntOrNull(16)
                                if (v != null && !ignore) pending.write(v)
                                i += 3
                            } else {
                                i += 2
                            }
                        }
                        c == '\\'.code || c == '{'.code || c == '}'.code -> {
                            if (!ignore) emit(c.toChar().toString())
                            i++
                        }
                        c == '~'.code -> {
                            if (!ignore) emit(" ")
                            i++
                        }
                        c == '-'.code -> i++
                        c == '_'.code -> {
                            if (!ignore) emit("-")
                            i++
                        }
                        (c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) -> {
                            val start = i
                            while (i < data.size && isAsciiLetter(data[i].toInt() and 0xFF)) i++
                            val word = String(data, start, i - start, Charsets.ISO_8859_1)
                            var sign = 1
                            val numStart = i
                            if (i < data.size && data[i].toInt().toChar() == '-') {
                                sign = -1
                                i++
                            }
                            while (i < data.size && (data[i].toInt() and 0xFF) in '0'.code..'9'.code) i++
                            val num = if (i > numStart) {
                                String(data, numStart, i - numStart, Charsets.ISO_8859_1).toIntOrNull()
                            } else null
                            if (i < data.size && data[i] == ' '.code.toByte()) i++
                            when (word) {
                                "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
                                "header", "footer", "headerl", "headerr", "footerl", "footerr",
                                "listtable", "listoverridetable", "revtbl", "rsidtbl",
                                "generator", "themedata", "colorschememapping", "latentstyles",
                                "datastore", "xmlnstbl", "fldinst" -> ignore = true
                                "par", "line", "sect", "page" -> if (!ignore) emit("\n")
                                "tab" -> if (!ignore) emit("\t")
                                "emdash" -> if (!ignore) emit("—")
                                "endash" -> if (!ignore) emit("–")
                                "lquote", "ldblquote" -> if (!ignore) emit("“")
                                "rquote", "rdblquote" -> if (!ignore) emit("”")
                                "bullet" -> if (!ignore) emit("•")
                                "u" -> if (num != null && !ignore) {
                                    var code = num + if (sign < 0) 65536 else 0
                                    if (code < 0) code += 65536
                                    if (code in 0..0xFFFF) emit(code.toChar().toString())
                                    if (i < data.size) {
                                        val next = data[i].toInt() and 0xFF
                                        if (next != ' '.code && next != '\\'.code && next != '{'.code && next != '}'.code) i++
                                    }
                                }
                                "bin" -> if (num != null && num > 0) {
                                    i = minOf(data.size.toLong(), (i.toLong() + num.toLong())).toInt()
                                }
                                else -> {}
                            }
                        }
                        c == '\r'.code || c == '\n'.code -> i++
                        else -> i++
                    }
                }
                '\r'.code, '\n'.code -> i++
                else -> {
                    if (!ignore) pending.write(b)
                    i++
                }
            }
        }
        flush()
        return out.toString()
    }

    private fun isAsciiLetter(c: Int): Boolean =
        (c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code)

    private fun charsetForCodePage(cp: Int): Charset = try {
        when (cp) {
            936 -> Charset.forName("GB18030")
            950 -> Charset.forName("Big5")
            932 -> Charset.forName("Shift_JIS")
            949 -> Charset.forName("EUC-KR")
            65001 -> Charsets.UTF_8
            1252, 1250, 1251, 1253, 1254, 1255, 1256, 1257, 1258 -> Charset.forName("windows-$cp")
            else -> Charsets.UTF_8
        }
    } catch (_: Exception) {
        Charsets.UTF_8
    }

    private fun decodeRtfBytes(bytes: ByteArray, cs: Charset): String = try {
        cs.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: Exception) {
        String(bytes, Charsets.UTF_8)
    }

    // ---------- XML 通用处理 ----------

    private fun unescapeXml(s: String): String {
        if (!s.contains('&')) return s
        return Regex("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos|nbsp);").replace(s) { m ->
            when (val v = m.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> {
                    val code = try {
                        if (v.startsWith("#x", true)) v.substring(2).toInt(16)
                        else v.substring(1).toInt()
                    } catch (_: Exception) {
                        0
                    }
                    if (code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
                }
            }
        }
    }

    private fun tidyLines(raw: String): String {
        val out = StringBuilder()
        var blank = 0
        for (rawLine in raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val line = rawLine.replace(Regex("[ \\t\\u00a0\\u3000]+"), " ").trim()
            if (line.isEmpty()) {
                blank++
                continue
            }
            if (out.isNotEmpty()) {
                if (blank >= 1) {
                    if (!out.endsWith("\n\n")) out.append(if (out.endsWith("\n")) "\n" else "\n\n")
                } else if (!out.endsWith("\n")) {
                    out.append('\n')
                }
            }
            out.append(line)
            blank = 0
        }
        return out.toString().trim()
    }

    // ---------- PDF（PDFBox 文字层；扫描版会返回空） ----------

    private fun loadPdf(context: Context, file: File): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        val memory = MemoryUsageSetting.setupTempFileOnly()
            .setTempDir(context.cacheDir)
        PDDocument.load(file, memory).use { doc ->
            val stripper = PDFTextStripper()
            stripper.setSortByPosition(true)
            return stripper.getText(doc).orEmpty()
        }
    }
}
