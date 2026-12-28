package com.bob.chengzi.ui.lianshi

import android.content.Context
import java.io.File

/**
 * 「写小说」本机存储：全部在 App 私有目录 filesDir/novels/<小说id>/ 下。
 * - novel.meta   小说信息（书名/题材/简介/人物设定/文风/时间）
 * - outline.txt  大纲（一行一条：标题\t要点）
 * - ledger.txt   设定账本（一行一条：类型\t名称\t内容\t首现章节）
 * - notes.txt    作者手记（一行一条写作规则，上限 30）
 * - chapters/index.txt  章节顺序与标题（id\t标题\t更新时间）
 * - chapters/<id>.txt   章节正文；chapters/<id>.prev.txt 上一版（重写前自动备份，可恢复）
 * 与阅读书架 / 阅读数据库完全无关；覆盖安装不丢，卸载即清（所以提供导出 TXT）。
 */
object LianshiNovelStore {

    private const val DIR = "novels"

    fun root(context: Context): File = File(context.filesDir, DIR)

    private fun safeId(id: String): String = id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }

    fun novelDir(context: Context, novelId: String): File =
        File(root(context), safeId(novelId))

    fun chaptersDir(context: Context, novelId: String): File =
        File(novelDir(context, novelId), "chapters")

    private fun metaFile(context: Context, novelId: String) = File(novelDir(context, novelId), "novel.meta")
    private fun outlineFile(context: Context, novelId: String) = File(novelDir(context, novelId), "outline.txt")
    private fun indexFile(context: Context, novelId: String) = File(chaptersDir(context, novelId), "index.txt")
    fun chapterFile(context: Context, novelId: String, chapterId: String) =
        File(chaptersDir(context, novelId), safeId(chapterId) + ".txt")
    private fun prevFile(context: Context, novelId: String, chapterId: String) =
        File(chaptersDir(context, novelId), safeId(chapterId) + ".prev.txt")
    private fun ledgerFile(context: Context, novelId: String) = File(novelDir(context, novelId), "ledger.txt")
    private fun notesFile(context: Context, novelId: String) = File(novelDir(context, novelId), "notes.txt")
    private fun rulesFile(context: Context, novelId: String) = File(novelDir(context, novelId), "rules.txt")
    private fun rulesPrevFile(context: Context, novelId: String) = File(novelDir(context, novelId), "rules.prev.txt")
    private fun errorsFile(context: Context, novelId: String) = File(novelDir(context, novelId), "errors.txt")
    private fun promptsFile(context: Context, novelId: String) = File(novelDir(context, novelId), "prompts.txt")
    private fun promptsPrevFile(context: Context, novelId: String) = File(novelDir(context, novelId), "prompts.prev.txt")

    // ---------- 设定账本 / 作者手记 ----------

    fun readLedger(context: Context, novelId: String): List<LianshiNovelBible.LedgerEntry> {
        val f = ledgerFile(context, novelId)
        if (!f.isFile) return emptyList()
        return LianshiNovelBible.parseLedger(runCatching { f.readText(Charsets.UTF_8) }.getOrNull())
    }

    fun saveLedger(context: Context, novelId: String, list: List<LianshiNovelBible.LedgerEntry>) {
        val dir = novelDir(context, novelId)
        if (!dir.exists()) return
        runCatching { ledgerFile(context, novelId).writeText(LianshiNovelBible.encodeLedger(list), Charsets.UTF_8) }
        loadNovel(context, novelId)?.let { saveNovel(context, it) }
    }

    fun readNotes(context: Context, novelId: String): List<String> {
        val f = notesFile(context, novelId)
        if (!f.isFile) return emptyList()
        return LianshiNovelBible.parseNotes(runCatching { f.readText(Charsets.UTF_8) }.getOrNull())
    }

    fun saveNotes(context: Context, novelId: String, list: List<String>) {
        val dir = novelDir(context, novelId)
        if (!dir.exists()) return
        runCatching { notesFile(context, novelId).writeText(LianshiNovelBible.encodeNotes(list), Charsets.UTF_8) }
        loadNovel(context, novelId)?.let { saveNovel(context, it) }
    }

    // ---------- v2：总原则 / 错题本 / 提示词 ----------

    /** 读总原则；没有 rules.txt 但旧 notes.txt 有内容时，自动把旧规则迁成总原则（类型=其他，第 1 章起）。 */
    fun readRules(context: Context, novelId: String): List<LianshiNovelV2.Rule> {
        val f = rulesFile(context, novelId)
        if (f.isFile) {
            return LianshiNovelV2.parseRules(runCatching { f.readText(Charsets.UTF_8) }.getOrNull())
        }
        val notes = readNotes(context, novelId)
        if (notes.isEmpty()) return emptyList()
        val migrated = LianshiNovelV2.rulesFromNotes(notes)
        runCatching { f.writeText(LianshiNovelV2.encodeRules(migrated), Charsets.UTF_8) }
        return migrated
    }

    /** 保存总原则（先把上一版存进 rules.prev.txt，可在填分层页恢复）。 */
    fun saveRules(context: Context, novelId: String, list: List<LianshiNovelV2.Rule>, backupPrev: Boolean = true) {
        val dir = novelDir(context, novelId)
        if (!dir.exists()) return
        runCatching {
            val f = rulesFile(context, novelId)
            if (backupPrev && f.isFile) {
                runCatching { f.copyTo(rulesPrevFile(context, novelId), overwrite = true) }
            }
            f.writeText(LianshiNovelV2.encodeRules(list), Charsets.UTF_8)
        }
        loadNovel(context, novelId)?.let { saveNovel(context, it) }
    }

    /** 恢复上一版总原则（与当前互换，再点还能换回来）；没有上一版返回 false。 */
    fun restoreRulesPrev(context: Context, novelId: String): Boolean {
        val prev = rulesPrevFile(context, novelId)
        if (!prev.isFile) return false
        val cur = rulesFile(context, novelId)
        return try {
            val prevText = prev.readText(Charsets.UTF_8)
            val curText = if (cur.isFile) cur.readText(Charsets.UTF_8) else ""
            prev.writeText(curText, Charsets.UTF_8)
            cur.writeText(prevText, Charsets.UTF_8)
            loadNovel(context, novelId)?.let { saveNovel(context, it) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun hasRulesPrev(context: Context, novelId: String): Boolean = rulesPrevFile(context, novelId).isFile

    fun readErrors(context: Context, novelId: String): List<LianshiNovelV2.ErrorItem> {
        val f = errorsFile(context, novelId)
        if (!f.isFile) return emptyList()
        return LianshiNovelV2.parseErrors(runCatching { f.readText(Charsets.UTF_8) }.getOrNull())
    }

    fun saveErrors(context: Context, novelId: String, list: List<LianshiNovelV2.ErrorItem>) {
        val dir = novelDir(context, novelId)
        if (!dir.exists()) return
        runCatching { errorsFile(context, novelId).writeText(LianshiNovelV2.encodeErrors(list), Charsets.UTF_8) }
    }

    /** 把一次检查的问题记进错题本；返回新增条数。 */
    fun recordErrors(context: Context, novelId: String, fallbackChapterNo: Int, issues: List<LianshiNovelBible.Issue>): Int {
        val cur = readErrors(context, novelId)
        val (next, added) = LianshiNovelV2.addErrors(cur, fallbackChapterNo, issues)
        if (added > 0) saveErrors(context, novelId, next)
        return added
    }

    private fun encodePrompts(map: Map<String, String>): String = buildString {
        val keys = LianshiNovelV2.PROMPT_KEYS + map.keys.filter { it !in LianshiNovelV2.PROMPT_KEYS }.sorted()
        for (k in keys) {
            val v = map[k]?.trim().orEmpty()
            if (v.isEmpty()) continue
            append(LianshiNovelLogic.esc(k)).append('\t').append(LianshiNovelLogic.esc(v)).append('\n')
        }
    }

    private fun parsePrompts(text: String?): Map<String, String> {
        if (text.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val i = line.indexOf('\t')
            if (i <= 0) continue
            val k = LianshiNovelLogic.unesc(line.substring(0, i)).trim()
            val v = LianshiNovelLogic.unesc(line.substring(i + 1)).trim()
            if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
        }
        return out
    }

    /** 自定义提示词（只存改过的；没存的用默认）。 */
    fun readPrompts(context: Context, novelId: String): Map<String, String> {
        val f = promptsFile(context, novelId)
        if (!f.isFile) return emptyMap()
        return parsePrompts(runCatching { f.readText(Charsets.UTF_8) }.getOrNull())
    }

    fun savePrompts(context: Context, novelId: String, map: Map<String, String>, backupPrev: Boolean = true) {
        val dir = novelDir(context, novelId)
        if (!dir.exists()) return
        runCatching {
            val f = promptsFile(context, novelId)
            if (backupPrev && f.isFile) {
                runCatching { f.copyTo(promptsPrevFile(context, novelId), overwrite = true) }
            }
            f.writeText(encodePrompts(map), Charsets.UTF_8)
        }
    }

    fun restorePromptsPrev(context: Context, novelId: String): Boolean {
        val prev = promptsPrevFile(context, novelId)
        if (!prev.isFile) return false
        val cur = promptsFile(context, novelId)
        return try {
            val prevText = prev.readText(Charsets.UTF_8)
            val curText = if (cur.isFile) cur.readText(Charsets.UTF_8) else ""
            prev.writeText(curText, Charsets.UTF_8)
            cur.writeText(prevText, Charsets.UTF_8)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun hasPromptsPrev(context: Context, novelId: String): Boolean = promptsPrevFile(context, novelId).isFile

    /** 当前某个提示词：用户改过就用改过的，没改就用默认。 */
    fun promptOf(context: Context, novelId: String, key: String): String {
        val custom = readPrompts(context, novelId)[key]
        return custom?.takeIf { it.isNotBlank() } ?: LianshiNovelV2.defaultPrompt(key)
    }

    // ---------- 读列表 ----------

    fun listNovels(context: Context): List<LianshiNovelLogic.Novel> {
        val dirs = root(context).listFiles { f -> f.isDirectory && f.name.startsWith("n") } ?: return emptyList()
        val out = dirs.mapNotNull { runCatching { loadNovel(context, it.name) }.getOrNull() }
        return out.sortedWith(compareByDescending<LianshiNovelLogic.Novel> { it.updatedAt }
            .thenByDescending { it.createdAt }.thenBy { it.id })
    }

    fun loadNovel(context: Context, novelId: String): LianshiNovelLogic.Novel? {
        val meta = metaFile(context, novelId)
        if (!meta.isFile) return null
        val base = LianshiNovelLogic.parseMeta(novelId, runCatching { meta.readText(Charsets.UTF_8) }.getOrNull())
            ?: return null
        val chapters = LianshiNovelLogic.parseChapters(
            runCatching { indexFile(context, novelId).readText(Charsets.UTF_8) }.getOrNull()
        )
        val outline = LianshiNovelLogic.parseOutline(
            runCatching { outlineFile(context, novelId).readText(Charsets.UTF_8) }.getOrNull()
        )
        return base.copy(chapters = chapters, outline = outline)
    }

    // ---------- 小说增删改 ----------

    fun createNovel(
        context: Context,
        title: String,
        premise: String,
        characters: String,
        now: Long = System.currentTimeMillis()
    ): LianshiNovelLogic.Novel {
        val existing = root(context).listFiles { f -> f.isDirectory && f.name.startsWith("n") }
            ?.map { it.name } ?: emptyList()
        val id = LianshiNovelLogic.nextNovelId(existing)
        File(root(context), id).mkdirs()
        chaptersDir(context, id).mkdirs()
        val novel = LianshiNovelLogic.Novel(
            id = id,
            title = title.trim().ifEmpty { "未命名小说" },
            premise = premise.trim(),
            characters = characters.trim(),
            createdAt = now,
            updatedAt = now
        )
        metaFile(context, id).writeText(LianshiNovelLogic.encodeMeta(novel), Charsets.UTF_8)
        return novel
    }

    /** 保存基本信息（书名/简介/人物/时间；旧数据的题材、文风字段原样保留）。 */
    fun saveNovel(context: Context, novel: LianshiNovelLogic.Novel, touch: Boolean = true) {
        val dir = novelDir(context, novel.id)
        if (!dir.exists()) dir.mkdirs()
        val n = if (touch) novel.copy(updatedAt = System.currentTimeMillis()) else novel
        metaFile(context, n.id).writeText(LianshiNovelLogic.encodeMeta(n), Charsets.UTF_8)
    }

    fun renameNovel(context: Context, novelId: String, newTitle: String): Boolean {
        val n = loadNovel(context, novelId) ?: return false
        val t = newTitle.trim()
        if (t.isEmpty()) return false
        saveNovel(context, n.copy(title = t))
        return true
    }

    fun deleteNovel(context: Context, novelId: String): Boolean {
        val dir = novelDir(context, novelId)
        if (!dir.exists()) return false
        return dir.deleteRecursively()
    }

    fun saveOutline(context: Context, novelId: String, outline: List<LianshiNovelLogic.OutlineItem>) {
        val dir = novelDir(context, novelId)
        if (!dir.exists()) return
        outlineFile(context, novelId).writeText(LianshiNovelLogic.encodeOutline(outline), Charsets.UTF_8)
        loadNovel(context, novelId)?.let { saveNovel(context, it) }
    }

    // ---------- 章节 ----------

    private fun writeChaptersIndex(context: Context, novelId: String, chapters: List<LianshiNovelLogic.ChapterRef>) {
        chaptersDir(context, novelId).mkdirs()
        indexFile(context, novelId).writeText(LianshiNovelLogic.encodeChapters(chapters), Charsets.UTF_8)
    }

    fun addChapter(context: Context, novelId: String, title: String, summary: String = ""): LianshiNovelLogic.Novel? {
        val novel = loadNovel(context, novelId) ?: return null
        val id = LianshiNovelLogic.nextChapterId(novel.chapters.map { it.id })
        val now = System.currentTimeMillis()
        val chapters = novel.chapters + LianshiNovelLogic.ChapterRef(
            id = id,
            title = title.trim().ifEmpty { LianshiNovelLogic.defaultChapterTitle(novel.chapters.map { it.title }) },
            updatedAt = now,
            summary = summary.trim()
        )
        writeChaptersIndex(context, novelId, chapters)
        chaptersDir(context, novelId).mkdirs()
        val cf = chapterFile(context, novelId, id)
        if (!cf.exists()) cf.writeText("", Charsets.UTF_8)
        val updated = novel.copy(chapters = chapters, updatedAt = now)
        metaFile(context, novelId).writeText(LianshiNovelLogic.encodeMeta(updated), Charsets.UTF_8)
        return updated.copy(
            outline = novel.outline
        )
    }

    /** 改章节标题与要点（summary）；旧 outline 同下标要点仍保留作旧数据，不再改写。 */
    fun updateChapterInfo(context: Context, novelId: String, chapterId: String, newTitle: String, newSummary: String): Boolean {
        val novel = loadNovel(context, novelId) ?: return false
        val t = newTitle.trim()
        if (t.isEmpty()) return false
        val chapters = novel.chapters.map {
            if (it.id == chapterId) it.copy(title = t, summary = newSummary.trim(), updatedAt = System.currentTimeMillis()) else it
        }
        writeChaptersIndex(context, novelId, chapters)
        saveNovel(context, novel.copy(chapters = chapters))
        return true
    }

    fun renameChapter(context: Context, novelId: String, chapterId: String, newTitle: String): Boolean {
        val novel = loadNovel(context, novelId) ?: return false
        return updateChapterInfo(context, novelId, chapterId, newTitle, novel.chapters.firstOrNull { it.id == chapterId }?.summary.orEmpty())
    }

    fun deleteChapter(context: Context, novelId: String, chapterId: String): Boolean {
        val novel = loadNovel(context, novelId) ?: return false
        val chapters = novel.chapters.filterNot { it.id == chapterId }
        if (chapters.size == novel.chapters.size) return false
        writeChaptersIndex(context, novelId, chapters)
        runCatching { chapterFile(context, novelId, chapterId).delete() }
        runCatching { prevFile(context, novelId, chapterId).delete() }
        saveNovel(context, novel)
        return true
    }

    fun readChapter(context: Context, novelId: String, chapterId: String): String =
        runCatching { chapterFile(context, novelId, chapterId).readText(Charsets.UTF_8) }.getOrDefault("")

    /**
     * 保存章节正文。backupPrev=true 时先把旧正文存成 .prev（重写前备份，可「恢复上一版」）。
     * 同时更新章节与整本小说的修改时间。
     */
    fun writeChapter(
        context: Context,
        novelId: String,
        chapterId: String,
        text: String,
        backupPrev: Boolean = false
    ): Boolean {
        val novel = loadNovel(context, novelId) ?: return false
        val chaptersDir = chaptersDir(context, novelId)
        chaptersDir.mkdirs()
        val cf = chapterFile(context, novelId, chapterId)
        if (backupPrev && cf.isFile) {
            val old = runCatching { cf.readText(Charsets.UTF_8) }.getOrDefault("")
            if (old.isNotBlank()) prevFile(context, novelId, chapterId).writeText(old, Charsets.UTF_8)
        }
        cf.writeText(text, Charsets.UTF_8)
        val now = System.currentTimeMillis()
        val chapters = novel.chapters.map {
            if (it.id == chapterId) it.copy(updatedAt = now) else it
        }
        writeChaptersIndex(context, novelId, chapters)
        metaFile(context, novelId).writeText(
            LianshiNovelLogic.encodeMeta(novel.copy(chapters = chapters, updatedAt = now)),
            Charsets.UTF_8
        )
        return true
    }

    /** 上一版正文；没有返回 null。 */
    fun readPrev(context: Context, novelId: String, chapterId: String): String? {
        val f = prevFile(context, novelId, chapterId)
        if (!f.isFile) return null
        val t = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return t.ifBlank { null }
    }

    /** 恢复上一版：当前与上一版互换（再点一次还能换回来）。 */
    fun restorePrev(context: Context, novelId: String, chapterId: String): Boolean {
        val prev = readPrev(context, novelId, chapterId) ?: return false
        val cur = readChapter(context, novelId, chapterId)
        return try {
            val cf = chapterFile(context, novelId, chapterId)
            val pf = prevFile(context, novelId, chapterId)
            pf.writeText(cur, Charsets.UTF_8)
            cf.writeText(prev, Charsets.UTF_8)
            val novel = loadNovel(context, novelId) ?: return false
            val now = System.currentTimeMillis()
            val chapters = novel.chapters.map {
                if (it.id == chapterId) it.copy(updatedAt = now) else it
            }
            writeChaptersIndex(context, novelId, chapters)
            metaFile(context, novelId).writeText(
                LianshiNovelLogic.encodeMeta(novel.copy(chapters = chapters, updatedAt = now)),
                Charsets.UTF_8
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun chapterIndex(novel: LianshiNovelLogic.Novel, chapterId: String): Int =
        novel.chapters.indexOfFirst { it.id == chapterId }

    /** 全书章节正文（id → 文本），导出/统计用。 */
    fun allContents(context: Context, novel: LianshiNovelLogic.Novel): Map<String, String> =
        novel.chapters.associate { it.id to readChapter(context, novel.id, it.id) }

    fun totalWords(context: Context, novel: LianshiNovelLogic.Novel): Int =
        LianshiNovelLogic.totalWords(novel.chapters.map { readChapter(context, novel.id, it.id) })
}
