package com.bob.chengzi.ui.lianshi

/**
 * 「写小说」纯逻辑（不碰 Android，单测可直接跑）：
 * 小说/章节/大纲数据结构、行式文本编解码（字段转义，含换行也不怕）、
 * id 递进、字数统计、导出 TXT 文本。
 * 所有文稿只存本机私有目录 novels/<小说id>/，不写阅读书架数据库。
 */
object LianshiNovelLogic {

    /** 章节引用：标题 + 这一章要讲什么（summary）+ 更新时间；正文单独存 chapters/<id>.txt，上一版存 .prev。 */
    data class ChapterRef(
        val id: String,
        val title: String,
        val updatedAt: Long = 0L,
        val summary: String = ""
    )

    /** 旧版大纲条目（只用于兼容旧小说数据：新章节的要点直接存在 ChapterRef.summary 里）。 */
    data class OutlineItem(
        val title: String,
        val summary: String = ""
    )

    /**
     * 这一章的要点：优先用章节自带的 summary；旧小说章节没有 summary 时回退旧 outline 同下标的要点。
     */
    fun chapterPoint(novel: Novel, index: Int): String {
        val own = novel.chapters.getOrNull(index)?.summary?.trim().orEmpty()
        if (own.isNotEmpty()) return own
        return novel.outline.getOrNull(index)?.summary?.trim().orEmpty()
    }

    /** 一本小说（章节列表与大纲另存，读取时由 Store 拼回来）。 */
    data class Novel(
        val id: String,
        val title: String,
        val genre: String = "",
        val premise: String = "",
        val characters: String = "",
        val style: String = "",
        val createdAt: Long = 0L,
        val updatedAt: Long = 0L,
        val outline: List<OutlineItem> = emptyList(),
        val chapters: List<ChapterRef> = emptyList()
    )

    // ---------- id 递进 ----------

    fun nextNovelId(existing: Collection<String>): String {
        val max = existing.mapNotNull { it.trim().removePrefix("n").toIntOrNull() }.maxOrNull() ?: 0
        return "n" + (max + 1)
    }

    fun nextChapterId(existing: Collection<String>): String {
        val max = existing.mapNotNull { it.trim().removePrefix("c").toIntOrNull() }.maxOrNull() ?: 0
        return "c" + (max + 1)
    }

    /** 新章节默认名：第 1 章、第 2 章…（已有同名则往后顺延，不撞名）。 */
    fun defaultChapterTitle(existingTitles: Collection<String>): String {
        val used = existingTitles.map { it.trim() }.toSet()
        var n = existingTitles.size + 1
        while (true) {
            val t = "第${n}章"
            if (t !in used) return t
            n++
        }
    }

    // ---------- 字段转义（行式存储：一行一个字段，\t 分列） ----------

    fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\t' -> sb.append("\\t")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun unesc(s: String): String {
        if (!s.contains('\\')) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    't' -> { sb.append('\t'); i += 2; continue }
                    'n' -> { sb.append('\n'); i += 2; continue }
                    'r' -> { sb.append('\r'); i += 2; continue }
                    '\\' -> { sb.append('\\'); i += 2; continue }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    // ---------- 编解码 ----------

    /** novel.meta：每行 key\tvalue；未知 key 忽略，缺 key 取默认。 */
    fun encodeMeta(n: Novel): String = buildString {
        append("v\t1\n")
        append("title\t").append(esc(n.title)).append('\n')
        append("genre\t").append(esc(n.genre)).append('\n')
        append("premise\t").append(esc(n.premise)).append('\n')
        append("characters\t").append(esc(n.characters)).append('\n')
        append("style\t").append(esc(n.style)).append('\n')
        append("createdAt\t").append(n.createdAt).append('\n')
        append("updatedAt\t").append(n.updatedAt).append('\n')
    }

    /** 解析 novel.meta；空文本或没 title 行返回 null。 */
    fun parseMeta(id: String, text: String?): Novel? {
        if (text.isNullOrBlank()) return null
        var title: String? = null
        var genre = ""
        var premise = ""
        var characters = ""
        var style = ""
        var createdAt = 0L
        var updatedAt = 0L
        for (line in text.lineSequence()) {
            if (line.isEmpty()) continue
            val i = line.indexOf('\t')
            val k = if (i >= 0) line.substring(0, i) else line
            val v = if (i >= 0) line.substring(i + 1) else ""
            when (k) {
                "title" -> title = unesc(v)
                "genre" -> genre = unesc(v)
                "premise" -> premise = unesc(v)
                "characters" -> characters = unesc(v)
                "style" -> style = unesc(v)
                "createdAt" -> createdAt = v.trim().toLongOrNull() ?: 0L
                "updatedAt" -> updatedAt = v.trim().toLongOrNull() ?: 0L
            }
        }
        val t = title?.trim().orEmpty()
        if (t.isEmpty()) return null
        return Novel(
            id = id, title = t, genre = genre, premise = premise,
            characters = characters, style = style,
            createdAt = createdAt, updatedAt = updatedAt
        )
    }

    /** chapters/index：每行 id\ttitle\tupdatedAt\tsummary（summary 可为空；旧数据只有前三列）。 */
    fun encodeChapters(list: List<ChapterRef>): String = buildString {
        for (c in list) {
            append(c.id).append('\t')
                .append(esc(c.title)).append('\t')
                .append(c.updatedAt).append('\t')
                .append(esc(c.summary.trim())).append('\n')
        }
    }

    fun parseChapters(text: String?): List<ChapterRef> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<ChapterRef>()
        val seen = HashSet<String>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            val id = parts.getOrNull(0)?.trim().orEmpty()
            if (id.isEmpty() || !id.all { it.isLetterOrDigit() && it.code < 128 } || !seen.add(id)) continue
            val title = unesc(parts.getOrNull(1).orEmpty()).trim().ifEmpty { "未命名章节" }
            val at = parts.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L
            val summary = unesc(parts.getOrNull(3).orEmpty()).trim()
            out.add(ChapterRef(id, title, at, summary))
        }
        return out
    }

    /** outline：每行 title\tsummary。 */
    fun encodeOutline(items: List<OutlineItem>): String = buildString {
        for (it in items) {
            append(esc(it.title.trim())).append('\t').append(esc(it.summary.trim())).append('\n')
        }
    }

    fun parseOutline(text: String?): List<OutlineItem> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<OutlineItem>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val i = line.indexOf('\t')
            val title = unesc(if (i >= 0) line.substring(0, i) else line).trim()
            val summary = unesc(if (i >= 0) line.substring(i + 1) else "").trim()
            if (title.isEmpty() && summary.isEmpty()) continue
            out.add(OutlineItem(title.ifEmpty { "第${out.size + 1}章" }, summary))
        }
        return out
    }

    // ---------- 定位：光标所在段（「AI 改这段」用） ----------

    /** 光标所在的那一段（以换行为段边界）；空白返回 null。 */
    fun paragraphRangeAt(text: String, cursor: Int): IntRange? {
        if (text.isBlank()) return null
        var c = cursor.coerceIn(0, text.length - 1)
        if (text[c] == '\n') {
            while (c > 0 && text[c - 1] == '\n') c--
            c = (c - 1).coerceAtLeast(0)
        }
        if (text[c] == '\n') return null
        var s = c
        while (s > 0 && text[s - 1] != '\n') s--
        var e = c
        while (e < text.length && text[e] != '\n') e++
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (s >= e) return null
        return s until e
    }

    // ---------- 字数 ----------

    /** 字数：不计空白与换行（中文按字、英文按字符，和常见写作软件「字数」口径一致）。 */
    fun wordCount(text: String?): Int {
        if (text.isNullOrEmpty()) return 0
        var n = 0
        for (ch in text) if (!ch.isWhitespace()) n++
        return n
    }

    fun totalWords(contents: Collection<String?>): Int = contents.sumOf { wordCount(it) }

    // ---------- 导出 TXT ----------

    /** 导出全文：书名、设定、大纲（若有），然后逐章「标题 + 正文」，UTF-8 纯文本。 */
    fun exportText(novel: Novel, contents: Map<String, String>): String = buildString {
        append(novel.title.trim()).append("\n\n")
        if (novel.genre.isNotBlank()) append("题材：").append(novel.genre.trim()).append('\n')
        if (novel.premise.isNotBlank()) append("简介：").append(novel.premise.trim()).append('\n')
        if (novel.characters.isNotBlank()) append("人物设定：\n").append(novel.characters.trim()).append('\n')
        if (novel.style.isNotBlank()) append("文风：").append(novel.style.trim()).append('\n')
        if (novel.outline.isNotEmpty()) {
            append("\n【大纲】\n")
            novel.outline.forEachIndexed { i, o ->
                append(o.title.trim().ifEmpty { "第${i + 1}章" })
                if (o.summary.isNotBlank()) append("：").append(o.summary.trim())
                append('\n')
            }
        }
        append("\n")
        for (c in novel.chapters) {
            append("\n").append(c.title.trim()).append("\n\n")
            val body = contents[c.id].orEmpty().trim()
            append(body).append("\n")
        }
    }

    /** 导出文件名：去掉路径/非法字符，空则「未命名小说」。 */
    fun exportFileName(title: String): String {
        val bad = "\\/:*?\"<>|\r\n\t"
        val clean = title.map { if (it in bad) '_' else it }.joinToString("").trim().trim('.')
        return (clean.ifEmpty { "未命名小说" }) + ".txt"
    }
}
