package com.bob.chengzi.ui.lianshi

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.Html
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.headerBar
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import org.jsoup.Jsoup
import java.io.File
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipFile
import kotlin.math.sqrt

/**
 * 医书独立阅读页（橙子书房版式）：只读对应本地库目录里的书，不写数据库、
 * 不启动阅读模块书架、不跳别的包。
 * TXT / MD 自解码分章；EPUB 自解析 spine；PDF 用系统 PdfRenderer 逐页渲染；
 * DOCX / HTML / RTF / FB2 / ODT 由橙子自写的提取器转成文字后分章显示。
 * 不依赖任何第三方阅读引擎。
 */
class LianshiMedicalReaderActivity : LianshiToolActivity() {

    private data class ReaderChapter(val title: String, val content: String, val html: Boolean)

    private var chapters: List<ReaderChapter> = emptyList()
    private var current = 0

    private var isPdf = false
    private var pdfRenderer: PdfRenderer? = null
    private var pdfDescriptor: ParcelFileDescriptor? = null
    private var pdfPages = 0
    private var pdfSeq = 0

    private var contentScroll: ScrollView? = null
    private lateinit var contentBox: LinearLayout
    private lateinit var pdfZoomView: ZoomablePdfView
    private lateinit var footer: LinearLayout
    private lateinit var prevBtn: TextView
    private lateinit var nextBtn: TextView
    private lateinit var indicator: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPaperBars()
        val fileName = intent.getStringExtra("fileName") ?: ""
        val title = intent.getStringExtra("title")?.takeIf { it.isNotBlank() }
            ?: fileName.substringBeforeLast('.', fileName)
        // 两种来源：① 书房医书（我的医书 / 读经典 4 个库）；② 橙子书房分类书库（brain_libs/<分类 id>）
        val brainCategoryId = intent.getStringExtra(LianshiBrainStore.EXTRA_BRAIN_CATEGORY_ID)
            ?.takeIf { LianshiBrainLogic.isValidCategoryId(it) }
        val libraryId = LianshiMedicalBooksActivity.normalizeLibraryId(
            intent.getStringExtra(LianshiMedicalBooksActivity.EXTRA_LIBRARY_ID))
        val libraryTitle = intent.getStringExtra(LianshiMedicalBooksActivity.EXTRA_LIBRARY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: LianshiMedicalBooksActivity.LIBRARY_TITLES[libraryId] ?: "我的医书"
        val file: File
        val subtitle: String
        if (brainCategoryId != null) {
            val catName = LianshiBrainStore.findCategory(this, brainCategoryId)?.name ?: "书库"
            file = File(LianshiBrainStore.categoryDir(filesDir, brainCategoryId), fileName)
            subtitle = "橙子书房 · $catName"
        } else {
            file = File(LianshiMedicalBooksActivity.libraryDirFor(filesDir, libraryId), fileName)
            subtitle = "橙子书房 · $libraryTitle"
        }
        if (!file.exists()) {
            toast("文件不在了，请重新导入")
            finish()
            return
        }

        val root = pageRoot()
        root.addView(headerBar(title, subtitle, compact = true) { finish() })
        val host = FrameLayout(this)
        val scroll = ScrollView(this)
        contentScroll = scroll
        contentBox = vbox(this).apply { setPadding(dp(2), 0, dp(2), dp(16)) }
        scroll.addView(contentBox)
        host.addView(scroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        pdfZoomView = ZoomablePdfView(this).apply { visibility = View.GONE }
        host.addView(pdfZoomView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        root.addView(host, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })
        footer = buildFooter()
        root.addView(footer)
        applyNavInset(root)
        setContentView(root)

        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext == "pdf") startPdf(file) else startText(file, ext)
    }

    override fun onDestroy() {
        if (::pdfZoomView.isInitialized) pdfZoomView.release()
        synchronized(this) {
            runCatching { pdfRenderer?.close() }
            pdfRenderer = null
            runCatching { pdfDescriptor?.close() }
            pdfDescriptor = null
        }
        super.onDestroy()
    }

    // ---------- 通用 UI ----------

    private fun buildFooter(): LinearLayout {
        val bar = hbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        prevBtn = navBtn("上一章") {
            if (isPdf) showPdfPage(current - 1) else showChapter(current - 1)
        }
        nextBtn = navBtn("下一章") {
            if (isPdf) showPdfPage(current + 1) else showChapter(current + 1)
        }
        indicator = tv("", 13f, muted).apply { gravity = Gravity.CENTER }
        bar.addView(prevBtn)
        bar.addView(indicator, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        bar.addView(nextBtn)
        return bar
    }

    private fun navBtn(text: String, onClick: () -> Unit): TextView = tv(text, 14f, maroon, bold = true).apply {
        background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
        setPadding(dp(14), dp(9), dp(14), dp(9))
        gravity = Gravity.CENTER
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun setFooterLabels(prev: String, next: String) {
        prevBtn.text = prev
        nextBtn.text = next
        footer.visibility = View.VISIBLE
        updateFooterEnabled()
    }

    private fun updateFooterEnabled() {
        val count = if (isPdf) pdfPages else chapters.size
        val hasPrev = current > 0 && count > 0
        val hasNext = count > 0 && current < count - 1
        prevBtn.isEnabled = hasPrev
        nextBtn.isEnabled = hasNext
        prevBtn.alpha = if (hasPrev) 1f else 0.35f
        nextBtn.alpha = if (hasNext) 1f else 0.35f
    }

    private fun showLoading() {
        if (::pdfZoomView.isInitialized) pdfZoomView.visibility = View.GONE
        contentScroll?.visibility = View.VISIBLE
        contentBox.removeAllViews()
        contentBox.addView(tv("正在打开…", 15f, muted).apply {
            setPadding(dp(2), dp(24), dp(2), 0)
        })
        footer.visibility = View.GONE
    }

    private fun showError(msg: String) {
        if (::pdfZoomView.isInitialized) pdfZoomView.visibility = View.GONE
        contentScroll?.visibility = View.VISIBLE
        contentBox.removeAllViews()
        contentBox.addView(tv(msg, 15f, maroon).apply {
            setLineSpacing(dp(6).toFloat(), 1.25f)
            setPadding(dp(2), dp(16), dp(2), dp(16))
            setTextIsSelectable(true)
        })
        footer.visibility = View.GONE
    }

    // ---------- 文本类书籍 ----------

    private fun startText(file: File, ext: String) {
        showLoading()
        async(work = { loadChapters(file, ext) }) { list, err ->
            if (err != null || list.isNullOrEmpty()) {
                showError("打不开这本书：${err?.localizedMessage ?: "没有可读文字"}")
                return@async
            }
            chapters = list
            current = 0
            setFooterLabels("上一章", "下一章")
            showChapter(0)
        }
    }

    private fun loadChapters(file: File, ext: String): List<ReaderChapter> = when (ext) {
        "txt" -> loadTxt(file)
        "epub" -> loadEpub(file)
        else -> loadConverted(file, ext)
    }

    /** DOCX / HTML / RTF / FB2 / ODT / MD：橙子自写提取器转纯文字，按章名或字数分节。 */
    private fun loadConverted(file: File, ext: String): List<ReaderChapter> {
        val text = LianshiBookText.extractTextOnly(file)
        val sections = LianshiBookText.splitSections(text)
        if (sections.isEmpty()) throw IllegalStateException("${ext.uppercase()} 里没有可读文字")
        return sections.map { ReaderChapter(it.first, it.second, false) }
    }

    private fun showChapter(index: Int) {
        if (index !in chapters.indices) return
        current = index
        val ch = chapters[index]
        contentBox.removeAllViews()
        if (ch.title.isNotBlank()) {
            contentBox.addView(tv(ch.title, 16f, maroon, bold = true).apply {
                setLineSpacing(dp(4).toFloat(), 1.2f)
                setPadding(dp(2), dp(6), dp(2), dp(12))
            })
        }
        val body = tv("", 18f, ink).apply {
            setLineSpacing(dp(9).toFloat(), 1.5f)
            setTextIsSelectable(true)
            setPadding(dp(2), 0, dp(2), dp(16))
            text = if (ch.html) Html.fromHtml(ch.content, Html.FROM_HTML_MODE_LEGACY) else ch.content
        }
        contentBox.addView(body)
        indicator.text = "${index + 1} / ${chapters.size}"
        updateFooterEnabled()
        contentScroll?.scrollTo(0, 0)
    }

    // ---------- TXT ----------

    private fun loadTxt(file: File): List<ReaderChapter> {
        val text = decodeText(file.readBytes())
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (text.isBlank()) throw IllegalStateException("TXT 里没有可读文字")
        val heading = Regex(
            "(?m)^[ \\t]*(?:(?:第[0-9零一二三四五六七八九十百千万两〇○]{1,10}[章回节卷部篇集]|序章|楔子|引子|番外)[^\\n]{0,30}|(?:前言|后记|尾声)(?:[ \\t:：·—\\-][^\\n]{0,30})?)$"
        )
        val matches = heading.findAll(text).toList()
        val out = ArrayList<ReaderChapter>()
        if (matches.isNotEmpty()) {
            val first = matches.first().range.first
            if (text.substring(0, first).isNotBlank()) {
                out.add(ReaderChapter("开篇", text.substring(0, first).trim(), false))
            }
            matches.forEachIndexed { i, m ->
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
                val start = m.range.last + 1
                if (start <= end) {
                    out.add(ReaderChapter(m.value.trim(), text.substring(start, end).trim(), false))
                }
            }
        } else {
            val chunk = 3200
            var pos = 0
            var n = 1
            while (pos < text.length) {
                var end = minOf(pos + chunk, text.length)
                if (end < text.length) {
                    val nl = text.lastIndexOf('\n', end - 1)
                    if (nl > pos + chunk / 2) end = nl
                }
                val part = text.substring(pos, end).trim()
                if (part.isNotEmpty()) out.add(ReaderChapter("第 $n 节", part, false))
                pos = end
                while (pos < text.length && text[pos] == '\n') pos++
                n++
            }
        }
        if (out.isEmpty()) throw IllegalStateException("TXT 里没有可读文字")
        return out
    }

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

    // ---------- EPUB（自解析，不碰阅读库） ----------

    private fun loadEpub(file: File): List<ReaderChapter> {
        ZipFile(file).use { zip ->
            fun entryBytes(path: String): ByteArray? {
                val name = path.trimStart('/')
                val entry = zip.getEntry(name)
                    ?: zip.entries().asSequence().firstOrNull { it.name.trimStart('/') == name }
                    ?: return null
                return zip.getInputStream(entry).use { ins -> ins.readBytes() }
            }

            val container = entryBytes("META-INF/container.xml")?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("EPUB 缺少 container.xml")
            val opfPath = attr(container, "full-path")
                ?: Regex("full-path\\s*=\\s*\"([^\"]+)\"").find(container)?.groupValues?.get(1)
                ?: throw IllegalStateException("EPUB 读不到 OPF 路径")
            val opfDir = opfPath.substringBeforeLast('/', "")
            val opf = entryBytes(opfPath)?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("EPUB 读不到 OPF 内容")

            val manifest = HashMap<String, String>()
            Regex("<item\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(opf).forEach { m ->
                val tag = m.value
                val id = attr(tag, "id") ?: return@forEach
                val href = attr(tag, "href") ?: return@forEach
                manifest[id] = resolveZipPath(opfDir, href)
            }

            val out = ArrayList<ReaderChapter>()
            Regex("<itemref\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(opf).forEach { m ->
                val idref = attr(m.value, "idref") ?: return@forEach
                val href = manifest[idref] ?: return@forEach
                val raw = entryBytes(href)?.toString(Charsets.UTF_8) ?: return@forEach
                val doc = Jsoup.parse(raw)
                val title = doc.select("title").firstOrNull()?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: doc.select("h1, h2, h3").firstOrNull()?.text()?.trim()
                    ?: ""
                val bodyEl = doc.body()
                if (bodyEl == null) return@forEach
                bodyEl.select("script, style, head, title").remove()
                val body = bodyEl.html()
                val plain = Jsoup.parse(body).text().trim()
                if (plain.isNotEmpty()) {
                    out.add(ReaderChapter(title.ifBlank { "第 ${out.size + 1} 章" }, body, true))
                }
            }
            if (out.isEmpty()) throw IllegalStateException("EPUB 里没有可读文字")
            return out
        }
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

    // ---------- PDF ----------

    private fun startPdf(file: File) {
        try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pdfDescriptor = pfd
            pdfRenderer = renderer
            pdfPages = renderer.pageCount
        } catch (e: Exception) {
            showError("PDF 打不开：${e.localizedMessage ?: "未知错误"}")
            return
        }
        if (pdfPages <= 0) {
            showError("PDF 没有页面")
            return
        }
        isPdf = true
        current = 0
        setFooterLabels("上一页", "下一页")
        showPdfPage(0)
    }

    private fun showPdfPage(index: Int) {
        if (index !in 0 until pdfPages) return
        current = index
        val seq = ++pdfSeq
        indicator.text = "${index + 1} / $pdfPages"
        updateFooterEnabled()
        if (pdfZoomView.visibility != View.VISIBLE) {
            contentBox.removeAllViews()
            contentBox.addView(tv("正在渲染第 ${index + 1} 页…", 14f, muted).apply {
                setPadding(dp(2), dp(16), dp(2), 0)
            })
            if (index == 0) {
                contentBox.addView(tv("双指缩放 · 双击放大/还原 · 放大后拖动查看", 12.5f, muted).apply {
                    setPadding(dp(2), dp(6), dp(2), 0)
                })
            }
        }
        async(work = { renderPdfPage(index) }) { bmp, err ->
            if (seq != pdfSeq) {
                bmp?.let { if (!it.isRecycled) it.recycle() }
                return@async
            }
            if (err != null || bmp == null) {
                val msg = "这一页渲染失败：${err?.localizedMessage ?: "未知错误"}"
                if (pdfZoomView.visibility == View.VISIBLE) toast(msg) else showError(msg)
                return@async
            }
            contentScroll?.visibility = View.GONE
            pdfZoomView.visibility = View.VISIBLE
            pdfZoomView.contentDescription = "第 ${index + 1} 页，共 $pdfPages 页，可双指缩放"
            pdfZoomView.setPageBitmap(bmp)
        }
    }

    /** 按约 2 倍屏宽渲染 PDF 页，像素总量设上限，保证放大后清晰又不会内存溢出。 */
    private fun renderPdfPage(index: Int): Bitmap {
        val renderer = pdfRenderer ?: throw IllegalStateException("PDF 已关闭")
        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(360)
        synchronized(this) {
            val page = renderer.openPage(index)
            try {
                var w = (screenW * 2).coerceIn(720, 2160)
                var h = (w.toLong() * page.height / page.width).toInt().coerceAtLeast(1)
                val maxPixels = 8_000_000L
                if (w.toLong() * h > maxPixels) {
                    val f = sqrt(maxPixels.toDouble() / (w.toDouble() * h))
                    w = (w * f).toInt().coerceAtLeast(360)
                    h = (h * f).toInt().coerceAtLeast(200)
                }
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bmp
            } finally {
                page.close()
            }
        }
    }
}
