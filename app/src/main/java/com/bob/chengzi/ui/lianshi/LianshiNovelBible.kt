package com.bob.chengzi.ui.lianshi

/**
 * 「写小说」的设定账本 / 作者手记 / 检查（闭环）纯逻辑，不碰 Android，单测可直接跑：
 * - 设定账本 LedgerEntry：人物/地点/物品/能力/伏笔/时间线/其他，存 novels/<id>/ledger.txt，一行一条；
 * - 作者手记 notes：长期遵守的写作规则，存 novels/<id>/notes.txt，一条一行，上限 30 条（采纳制）；
 * - 检查本章 / 最近 5 章大检查 / AI 记账 的提示词构造与容错解析；
 * - 定位：把模型挑出的「原文摘录」对回正文，方便一键选中。
 * 检查与记账都只是文字模型的活，模型仍用「知识大脑」里配好的那一套（LianshiBrainStore.currentModel）。
 */
object LianshiNovelBible {

    /** 账本条目的类型（存中文标签，方便人看、也好手改）。 */
    val LEDGER_TYPES = listOf("人物", "地点", "物品", "能力", "伏笔", "时间线", "其他")

    /** 单章检查的问题类型。 */
    val ISSUE_TYPES = listOf("人物", "时间", "地点", "物品", "能力", "伏笔", "衔接", "其他")

    /** 大检查（跨章）的问题类型。 */
    val BIG_ISSUE_TYPES = listOf("伏笔", "时间", "人物", "能力", "物品", "地点", "其他")

    const val MAX_NOTES = 30
    const val MAX_ISSUES = 8
    const val MAX_BIG_ISSUES = 12
    const val MAX_LEDGER_CANDIDATES = 8
    const val MAX_RULES = 3
    const val MAX_BIG_CHAPTER_CHARS = 3000

    data class LedgerEntry(
        val type: String,
        val name: String,
        val detail: String,
        val chapter: String = ""
    )

    data class Issue(
        val chapter: String = "",
        val type: String = "",
        val quote: String = "",
        val issue: String = "",
        val fix: String = ""
    )

    /** 大检查喂进去的一章（no 为 1 起的章号，按章节顺序）。 */
    data class BigChapter(
        val no: Int,
        val title: String,
        val text: String
    )

    enum class AddResult { ADDED, DUPLICATE, FULL, EMPTY }

    // ---------- 类型归一 ----------

    /** 把模型可能写歪的类型名拉回标准类型；认不出归「其他」。 */
    fun normalizeType(raw: String): String {
        val t = raw.trim()
        if (t in LEDGER_TYPES) return t
        return when {
            t.contains("人物") || t.contains("角色") || t.contains("人设") -> "人物"
            t.contains("地点") || t.contains("场景") || t.contains("地名") -> "地点"
            t.contains("物品") || t.contains("道具") || t.contains("线索") -> "物品"
            t.contains("能力") || t.contains("技能") || t.contains("功法") || t.contains("武力") -> "能力"
            t.contains("伏笔") || t.contains("悬念") || t.contains("铺垫") -> "伏笔"
            t.contains("时间") || t.contains("时间线") || t.contains("年表") -> "时间线"
            else -> "其他"
        }
    }

    // ---------- 设定账本：编解码 ----------

    /** ledger.txt：每行 type\tname\tdetail\tchapter（字段转义，换行也不怕）。 */
    fun encodeLedger(list: List<LedgerEntry>): String = buildString {
        for (e in list) {
            val name = e.name.trim()
            if (name.isEmpty()) continue
            append(LianshiNovelLogic.esc(normalizeType(e.type))).append('\t')
            append(LianshiNovelLogic.esc(name)).append('\t')
            append(LianshiNovelLogic.esc(e.detail.trim())).append('\t')
            append(LianshiNovelLogic.esc(e.chapter.trim())).append('\n')
        }
    }

    fun parseLedger(text: String?): List<LedgerEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<LedgerEntry>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val parts = line.split('\t')
            val type = normalizeType(LianshiNovelLogic.unesc(parts.getOrNull(0).orEmpty()))
            val name = LianshiNovelLogic.unesc(parts.getOrNull(1).orEmpty()).trim()
            if (name.isEmpty()) continue
            val detail = LianshiNovelLogic.unesc(parts.getOrNull(2).orEmpty()).trim()
            val chapter = LianshiNovelLogic.unesc(parts.getOrNull(3).orEmpty()).trim()
            out.add(LedgerEntry(type, name, detail, chapter))
        }
        return out
    }

    /** 合并新账本条目：同类型 + 同名 视为同一条（补空字段、更新内容），否则追加。 */
    fun mergeLedger(existing: List<LedgerEntry>, incoming: List<LedgerEntry>): List<LedgerEntry> {
        val out = existing.toMutableList()
        for (raw in incoming) {
            val e = raw.copy(type = normalizeType(raw.type), name = raw.name.trim(), detail = raw.detail.trim(), chapter = raw.chapter.trim())
            if (e.name.isEmpty()) continue
            val i = out.indexOfFirst { it.type == e.type && it.name == e.name }
            if (i >= 0) {
                val old = out[i]
                out[i] = old.copy(
                    detail = if (e.detail.isNotBlank()) e.detail else old.detail,
                    chapter = if (old.chapter.isNotBlank()) old.chapter else e.chapter
                )
            } else {
                out.add(e)
            }
        }
        return out
    }

    // ---------- 作者手记：编解码 ----------

    /** notes.txt：每行一条规则（转义后不会含真实换行）。 */
    fun encodeNotes(list: List<String>): String =
        list.mapNotNull { it.trim().replace(Regex("\\s+"), " ").takeIf { s -> s.isNotEmpty() } }
            .distinct()
            .take(MAX_NOTES)
            .joinToString("\n") { LianshiNovelLogic.esc(it) }

    fun parseNotes(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return text.lineSequence()
            .map { LianshiNovelLogic.unesc(it).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_NOTES)
            .toList()
    }

    /** 加一条手记：去重；满 30 条不再追加（返回原列表 + FULL，由界面提示去手记页删）。 */
    fun addNote(existing: List<String>, note: String): Pair<List<String>, AddResult> {
        val t = note.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return existing to AddResult.EMPTY
        if (existing.any { it.trim() == t }) return existing to AddResult.DUPLICATE
        if (existing.size >= MAX_NOTES) return existing to AddResult.FULL
        return (existing + t) to AddResult.ADDED
    }

    /** 批量采纳结果：最终规则列表 + 各情况计数（新增 / 重复 / 满了 / 忽略空）。 */
    data class AdoptResult(
        val notes: List<String>,
        val added: Int,
        val duplicate: Int,
        val full: Int
    )

    /** 批量采纳候选规则（一次勾选多条一起提交）：逐条走 addNote，上限 30 仍然生效。 */
    fun adoptNotes(existing: List<String>, wanted: List<String>): AdoptResult {
        var cur = existing
        var added = 0
        var duplicate = 0
        var full = 0
        for (w in wanted) {
            val (next, r) = addNote(cur, w)
            when (r) {
                AddResult.ADDED -> { cur = next; added++ }
                AddResult.DUPLICATE -> duplicate++
                AddResult.FULL -> full++
                AddResult.EMPTY -> Unit
            }
        }
        return AdoptResult(cur, added, duplicate, full)
    }

    /**
     * 大检查取章：在章节里挑「已经写了正文」的最近 max 章（按顺序），每章正文最多截 MAX_BIG_CHAPTER_CHARS 字。
     * 旧逻辑错在取「章节列表末尾 5 章」——大纲有 12 章但正文只写到第 5 章时，会去查空的第 8～12 章。
     */
    fun recentWrittenChapters(
        chapters: List<LianshiNovelLogic.ChapterRef>,
        contents: Map<String, String>,
        max: Int = 5
    ): List<BigChapter> {
        val written = chapters.mapIndexedNotNull { i, c ->
            val t = contents[c.id].orEmpty().trim()
            if (t.isEmpty()) null else i to t
        }
        return written.takeLast(max).map { (i, t) ->
            val cut = if (t.length > MAX_BIG_CHAPTER_CHARS) t.take(MAX_BIG_CHAPTER_CHARS) else t
            BigChapter(i + 1, chapters[i].title, cut)
        }
    }

    /** 模型明确回「无 / 没发现问题」这类话？ */
    fun isNoIssueReply(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        for (rawLine in raw.replace("\r", "").lines()) {
            val line = cleanLine(rawLine)
            if (line.isEmpty()) continue
            if (isNoIssue(line)) return true
        }
        return false
    }

    /** 检查结果为空时给用户看的人话：区分「没返回」「明确说无」「没按格式回」。 */
    fun checkEmptyNote(raw: String?): String {
        val r = raw?.trim().orEmpty()
        if (r.isEmpty()) {
            return "模型没返回正文（可能是思考型模型把输出额度用完了，或模型名不对）。再点一次「再检查」，或换一个普通对话模型。"
        }
        if (isNoIssueReply(r)) return "没查出明显硬伤（模型也可能看漏，仅供参考）。"
        return "模型回了内容，但没按「类型｜原文摘录｜问题｜怎么改」的格式列问题。可以再点一次「再检查」，或换一个文字模型。\n原始返回（前 300 字）：\n" + r.take(300)
    }

    // ---------- 提示词块 ----------

    fun notesBlock(notes: List<String>): String {
        val list = notes.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_NOTES)
        if (list.isEmpty()) return ""
        return buildString {
            append("【写作规则（这本书长期要遵守的规矩，必须照做）】\n")
            for (n in list) append("· ").append(n).append('\n')
        }
    }

    fun ledgerBlock(ledger: List<LedgerEntry>): String {
        val list = ledger.filter { it.name.isNotBlank() }
        if (list.isEmpty()) return ""
        return buildString {
            append("【设定账本（已经发生过的设定，不能矛盾）】\n")
            for (e in list) {
                append(normalizeType(e.type)).append("｜").append(e.name.trim())
                if (e.detail.isNotBlank()) append("｜").append(e.detail.trim())
                if (e.chapter.isNotBlank()) append("｜首现：").append(e.chapter.trim())
                append('\n')
            }
        }
    }

    private fun issueInstruction(cols: Int, max: Int, single: Boolean): String = buildString {
        append("任务：逐条列出硬伤，每条一行，用竖线「｜」分隔 ").append(cols).append(" 项：")
        if (single) append("类型｜原文摘录｜问题｜怎么改\n")
        else append("第N章｜类型｜原文摘录｜问题｜怎么改\n")
        append("要求：\n")
        append("1. 类型只从 ").append((if (single) ISSUE_TYPES else BIG_ISSUE_TYPES).joinToString("、")).append(" 里选一个；\n")
        append("2. 原文摘录：从正文里原样抄 10～25 个字，必须一字不差，方便一键定位；\n")
        append("3. 问题：一句话说清哪里不对、和什么冲突（20～60 字）；\n")
        append("4. 怎么改：一句话给改法（20～60 字）；\n")
        if (!single) append("5. 第N章就写上面标注的章号（如 第3章）；对不上的不要硬凑；\n")
        append("最多 ").append(max).append(" 条；一条问题都没有就只输出一行：无\n")
        append("只输出清单，不要编号、不要表头、不要解释。\n")
        append("清单之后另起一行写【建议规则】，下面最多列 ").append(MAX_RULES)
            .append(" 条值得长期记进「写作规则」的写作规则（每条一行、以「- 」开头、20 字以内；没把握就不写这一段）。")
    }

    fun checkSystem(): String =
        "你是这部小说的责任编辑，只查硬伤（前后矛盾、和设定对不上），不评价文笔、不按个人喜好改剧情。" +
            "你只按要求输出清单，不寒暄、不解释。"

    /** 检查某一章：带着设定、写作规则、账本、本章要点、上一章结尾，找本章的硬伤。 */
    fun checkPrompt(
        novel: LianshiNovelLogic.Novel,
        chapterIndex: Int,
        chapterText: String,
        prevTail: String,
        ledger: List<LedgerEntry>,
        notes: List<String>
    ): String = buildString {
        append(LianshiNovelAi.contextBlock(LianshiNovelAi.draftOf(novel))).append('\n')
        val nb = notesBlock(notes)
        if (nb.isNotBlank()) append(nb).append('\n')
        val lb = ledgerBlock(ledger)
        if (lb.isNotBlank()) append(lb).append('\n')
        append("【在检查的是】第 ").append(chapterIndex + 1).append(" 章 / 共 ").append(novel.chapters.size).append(" 章\n")
        val title = novel.chapters.getOrNull(chapterIndex)?.title?.trim().orEmpty()
        val point = LianshiNovelLogic.chapterPoint(novel, chapterIndex)
        if (title.isNotEmpty() || point.isNotEmpty()) {
            append("【本章要点】")
            if (title.isNotEmpty()) append(title)
            if (point.isNotEmpty()) append("：").append(point)
            append('\n')
        }
        if (prevTail.isNotBlank()) append("【上一章结尾（只用来核对衔接）】\n").append(prevTail.trim()).append("\n\n")
        append("【本章正文】\n").append(chapterText.trim()).append("\n\n")
        append(issueInstruction(4, MAX_ISSUES, single = true))
    }

    fun bigCheckSystem(): String =
        "你是这部小说的统稿编辑，专查跨章的长线硬伤：伏笔、时间线、人物去向、能力前后。" +
            "你只按要求输出清单，不寒暄、不解释。"

    /** 最近几章大检查：把这几章正文 + 账本 + 手记 + 大纲一起给模型，查长线硬伤。 */
    fun bigCheckPrompt(
        novel: LianshiNovelLogic.Novel,
        chapters: List<BigChapter>,
        ledger: List<LedgerEntry>,
        notes: List<String>
    ): String = buildString {
        append(LianshiNovelAi.contextBlock(LianshiNovelAi.draftOf(novel))).append('\n')
        val nb = notesBlock(notes)
        if (nb.isNotBlank()) append(nb).append('\n')
        val lb = ledgerBlock(ledger)
        if (lb.isNotBlank()) append(lb).append('\n')
        if (chapters.isNotEmpty()) {
            append("【检查范围】第 ").append(chapters.first().no).append(" 章 到 第 ")
                .append(chapters.last().no).append(" 章（全书共 ").append(novel.chapters.size).append(" 章）\n")
        }
        if (novel.chapters.isNotEmpty()) {
            append("【附近几章要点（对照用）】\n")
            val from = ((chapters.firstOrNull()?.no ?: 1) - 3).coerceAtLeast(1)
            val to = ((chapters.lastOrNull()?.no ?: novel.chapters.size) + 1).coerceAtMost(novel.chapters.size)
            for (i in from..to) {
                val c = novel.chapters[i - 1]
                append("· ").append(c.title.trim())
                val point = LianshiNovelLogic.chapterPoint(novel, i - 1)
                if (point.isNotBlank()) append("：").append(point)
                append('\n')
            }
            append('\n')
        } else if (novel.outline.isNotEmpty()) {
            append("【附近几章要点（对照用）】\n")
            val from = ((chapters.firstOrNull()?.no ?: 1) - 3).coerceAtLeast(1)
            val to = ((chapters.lastOrNull()?.no ?: novel.outline.size) + 1).coerceAtMost(novel.outline.size)
            for (i in from..to) {
                val o = novel.outline[i - 1]
                append("· ").append(o.title.trim())
                if (o.summary.isNotBlank()) append("：").append(o.summary.trim())
                append('\n')
            }
            append('\n')
        }
        append("【要检查的这几章正文】\n")
        for (c in chapters) {
            append("=== 第 ").append(c.no).append(" 章：").append(c.title.trim()).append(" ===\n")
            append(c.text.trim()).append("\n\n")
        }
        append(issueInstruction(5, MAX_BIG_ISSUES, single = false))
    }

    // ---------- AI 记账：从这一章提取新设定 ----------

    fun ledgerExtractSystem(): String =
        "你是这部小说的设定管理员，只从正文里提取以后要长期记住的新事实。你只按要求输出清单，不解释。"

    fun ledgerExtractPrompt(
        novel: LianshiNovelLogic.Novel,
        chapterIndex: Int,
        chapterText: String,
        ledger: List<LedgerEntry>,
        notes: List<String>
    ): String = buildString {
        append(LianshiNovelAi.contextBlock(LianshiNovelAi.draftOf(novel))).append('\n')
        val nb = notesBlock(notes)
        if (nb.isNotBlank()) append(nb).append('\n')
        val lb = ledgerBlock(ledger)
        append(if (lb.isNotBlank()) lb else "【设定账本】\n（还没记过任何设定）\n").append('\n')
        append("【本章】第 ").append(chapterIndex + 1).append(" 章")
        val title = novel.chapters.getOrNull(chapterIndex)?.title?.trim().orEmpty()
        if (title.isNotEmpty()) append("：").append(title)
        append('\n')
        append("【本章正文】\n").append(chapterText.trim()).append("\n\n")
        append("从这一章里挑出「以后写下去要记住、账本里还没有或变了」的新事实：")
        append("新出场的人物（名字/身份/外貌/性格）、新地点、重要物品、新能力、新埋的伏笔、时间推进。\n")
        append("每条一行，用竖线「｜」分隔 4 项：类型｜名称｜内容｜首次出现章节\n")
        append("要求：\n")
        append("1. 类型只从 ").append(LEDGER_TYPES.joinToString("、")).append(" 里选一个；\n")
        append("2. 名称：人物名、地名、物品名，或一句话概括（12 字以内）；\n")
        append("3. 内容：一句 15～50 字，写清长期有用的事实（外貌、常穿衣服、身份、能力限制、伏笔内容）；\n")
        append("4. 首次出现章节就写 第N章（N 是本章章号）；已经在账本里、没变化的不重复列；\n")
        append("5. 最多 ").append(MAX_LEDGER_CANDIDATES).append(" 条；没有新事实就只输出一行：无。\n")
        append("只输出清单，不要编号、不要表头、不要解释、不要空行。")
    }

    // ---------- 解析（容错：模型爱加编号、表头、寒暄） ----------

    private val bulletPrefix = Regex("""^\s*(?:[（(]?\d{1,2}[）)]?\s*[.、:：\-–—]?\s*|[①②③④⑤⑥⑦⑧⑨⑩⑪⑫]\s*|[-*•·]\s*)""")
    private val chapterHead = Regex("""^第\s*[0-9零一二两三四五六七八九十百]+\s*[章回节]""")
    private val noIssueWords = setOf("无", "没有", "没问题", "没有发现问题", "没发现问题", "暂无", "（无）", "(无)", "none", "n/a")

    private fun stripEnds(s: String): String = s.trim().trim('：', ':', '。', '.', ' ').trim()

    private fun isNoIssue(s: String): Boolean = stripEnds(s) in noIssueWords || stripEnds(s).lowercase() in noIssueWords

    private fun cleanLine(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        s = s.replace("```", "").replace("**", "").replace("__", "").replace('|', '｜').trim()
        s = s.trim('｜', ' ').trim()
        s = bulletPrefix.replace(s, "").trim()
        s = s.trim('｜', ' ').trim()
        return s
    }

    /**
     * 解析检查结果。单章为 4 列（类型｜摘录｜问题｜改法）；大检查为 5 列（第N章｜类型｜摘录｜问题｜改法）。
     * 两套都兼容：有 5 列且首列像章号才当章节；遇到【建议规则】就停。
     */
    fun parseIssues(raw: String?, max: Int = MAX_ISSUES): List<Issue> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<Issue>()
        val seen = HashSet<String>()
        var stop = false
        for (rawLine in raw.replace("\r", "").lines()) {
            if (!stop && (rawLine.contains("【建议规则】") || rawLine.trim().startsWith("建议规则"))) stop = true
            if (stop) continue
            val line = cleanLine(rawLine)
            if (line.isEmpty()) continue
            if (line.startsWith("【")) continue
            if (isNoIssue(line)) continue
            if (line.startsWith("类型") && (line.contains("摘录") || line.contains("问题"))) continue
            if (line.startsWith("第N章") && line.contains("类型")) continue
            var cells = line.split('｜').map { it.trim() }
            var chapter = ""
            if (cells.size >= 4 && chapterHead.containsMatchIn(cells[0])) {
                chapter = cells[0]
                cells = cells.drop(1)
            }
            val type: String
            val quote: String
            val issue: String
            val fix: String
            when {
                cells.size >= 4 -> {
                    type = cells[0]; quote = cells[1]; issue = cells[2]
                    fix = cells.drop(3).joinToString("｜").trim()
                }
                cells.size == 3 -> {
                    type = cells[0]; quote = cells[1]; issue = cells[2]; fix = ""
                }
                else -> continue
            }
            val issueText = stripEnds(issue)
            if (issueText.length < 2 || issueText in noIssueWords) continue
            val key = chapter + "|" + type + "|" + issueText
            if (!seen.add(key)) continue
            out.add(
                Issue(
                    chapter = chapter.trim(),
                    type = type.trim().ifEmpty { "其他" },
                    quote = quote.trim().trim('「', '」', '“', '”', '"', '\'').trim(),
                    issue = issueText,
                    fix = stripEnds(fix)
                )
            )
            if (out.size >= max) break
        }
        return out
    }

    /** 解析【建议规则】段：最多 3 条，去掉 - 前缀与引号；没把握时模型会写「无」，忽略。 */
    fun parseRuleSuggestions(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<String>()
        var inSection = false
        for (rawLine in raw.replace("\r", "").lines()) {
            var line = rawLine.trim()
            if (!inSection) {
                val at = when {
                    line.contains("【建议规则】") -> line.indexOf("【建议规则】") + "【建议规则】".length
                    line.startsWith("建议规则") -> "建议规则".length
                    else -> -1
                }
                if (at < 0) continue
                line = line.substring(at).trim()
                inSection = true
                if (line.isEmpty()) continue
            }
            if (line.isEmpty() || line.startsWith("```")) continue
            if (line.startsWith("【")) continue
            if (isNoIssue(line)) continue
            line = line.replace("**", "").trim()
            line = line.trimStart('-', '•', '·', '*', ' ', '\t').trim()
            line = bulletPrefix.replace(line, "").trim()
            line = line.trim('《', '》', '「', '」', '"', '“', '”', '`', ' ', '\t').trim()
            if (line.isEmpty() || isNoIssue(line)) continue
            if (line.length < 4 || line.length > 80) continue
            if (line.contains("建议规则")) continue
            if (out.any { it == line }) continue
            out.add(line)
            if (out.size >= MAX_RULES) break
        }
        return out
    }

    /** 解析 AI 记账候选：类型｜名称｜内容｜首次出现章节（4 列；首列带章号也能容错）。 */
    fun parseLedgerCandidates(raw: String?, fallbackChapter: String = ""): List<LedgerEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<LedgerEntry>()
        val seen = HashSet<String>()
        for (rawLine in raw.replace("\r", "").lines()) {
            var line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("```")) continue
            if (line.startsWith("【")) continue
            if (isNoIssue(line)) continue
            line = line.replace("**", "").trim()
            line = line.replace('|', '｜')
            line = bulletPrefix.replace(line, "").trim()
            line = line.trim('｜', ' ').trim()
            if (line.isEmpty() || isNoIssue(line)) continue
            if (line.startsWith("类型") && line.contains("名称")) continue
            var cells = line.split('｜').map { it.trim() }
            if (cells.size >= 4 && chapterHead.containsMatchIn(cells[0])) cells = cells.drop(1)
            if (cells.size < 3) continue
            val type = normalizeType(cells[0])
            val name = cells[1].trim()
            val detail = cells[2].trim()
            val chapter = cells.getOrNull(3)?.trim().orEmpty().ifEmpty { fallbackChapter }
            if (name.isEmpty() || name.length > 30) continue
            if (detail.length < 2 || detail.length > 200) continue
            val key = type + "|" + name
            if (!seen.add(key)) continue
            out.add(LedgerEntry(type, name, detail, chapter))
            if (out.size >= MAX_LEDGER_CANDIDATES) break
        }
        return out
    }

    // ---------- 定位：摘录对回正文 ----------

    /** 去掉成对/单边引号，方便匹配。 */
    private fun cleanQuote(quote: String): String =
        quote.trim().trim('「', '」', '『', '』', '“', '”', '"', '\'', '‘', '’', ' ').trim()

    /**
     * 在正文里找模型给的摘录：先整段找，找不到退一步去掉省略号/空白再试，再退一步取前 10 字找。
     * 找到返回正文字符下标区间（含首尾）；找不到返回 null。
     */
    fun locateQuote(text: String, quote: String): IntRange? {
        if (text.isEmpty()) return null
        val q = cleanQuote(quote)
        if (q.isEmpty()) return null
        var start = text.indexOf(q)
        if (start >= 0) return start until (start + q.length)
        val compact = q.filter { it != '…' && it != '.' && !it.isWhitespace() && it != '\n' }
        if (compact.length >= 4) {
            start = text.indexOf(compact)
            if (start >= 0) return start until (start + compact.length)
            val head = compact.take(10)
            start = text.indexOf(head)
            if (start >= 0) return start until (start + head.length)
        }
        return null
    }

    // ---------- 章号解析（大检查跳章用） ----------

    private val cnDigits = mapOf(
        '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )

    /** 从「第3章」「第 十二 章」「3」这类文字里取章号（1 起）；取不到返回 null。 */
    fun parseChapterNo(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty()) return null
        Regex("""\d+""").find(t)?.value?.toIntOrNull()?.let { return it }
        // 中文数字：一 ~ 九十九（够用）
        val m = Regex("""[零一二两三四五六七八九十]+""").find(t)?.value ?: return null
        var total = 0
        var current = 0
        for (ch in m) {
            if (ch == '十') {
                if (current == 0) current = 1
                total += current * 10
                current = 0
            } else {
                current = cnDigits[ch] ?: 0
            }
        }
        total += current
        return total.takeIf { it > 0 }
    }
}
