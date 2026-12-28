package com.bob.chengzi.ui.lianshi

/**
 * 「写小说」v2 方案纯逻辑（不碰 Android，单测可直接跑）：
 * - 总原则 Rule：每条带「针对哪类错 + 从第几章起生效」，上限 30，存 rules.txt；
 * - 错题本 ErrorItem：每次检查/大检查自动记（章号、类型、原文、问题、改法、时间），存 errors.txt；
 * - 效果统计：每条原则「生效前同类错 X 次 → 生效后 Y 次」；
 * - 提示词模板：写本章 / 提要点 / 查本章 / 大检查，可改、可恢复默认、留上一版，存 prompts.txt；
 * - 候选原则建议：新增 / 改 / 删 / 并，必须用户勾选采纳才动总原则（AI 不能自己改）。
 */
object LianshiNovelV2 {

    const val MAX_RULES = 30
    const val MAX_SUGGESTIONS = 3
    const val MAX_BIG_CHAPTER_CHARS = 3000

    /** 总原则针对的错题类型（与检查问题类型一致）。 */
    val RULE_TYPES = listOf("人物", "时间", "地点", "物品", "能力", "伏笔", "衔接", "其他")

    val PROMPT_WRITE = "write"
    val PROMPT_POINT = "point"
    val PROMPT_CHECK = "check"
    val PROMPT_BIGCHECK = "bigcheck"
    val PROMPT_KEYS = listOf(PROMPT_WRITE, PROMPT_POINT, PROMPT_CHECK, PROMPT_BIGCHECK)

    data class Rule(
        val id: String,
        val type: String,
        val fromChapter: Int,
        val text: String,
        val createdAt: Long = 0L
    )

    data class ErrorItem(
        val chapterNo: Int,
        val type: String,
        val quote: String,
        val issue: String,
        val fix: String,
        val at: Long = 0L
    )

    /** 一条候选原则建议：动作（新增/改/删/并）+ 类型 + 目标编号（1 起，可多个）+ 内容。 */
    data class RuleSuggestion(
        val action: String,
        val type: String,
        val targets: List<Int> = emptyList(),
        val text: String = ""
    )

    data class ApplyResult(
        val rules: List<Rule>,
        val added: Int,
        val changed: Int,
        val deleted: Int,
        val merged: Int,
        val skipped: Int,
        val message: String
    )

    // ---------- 类型归一 ----------

    fun normalizeType(raw: String): String {
        val t = raw.trim()
        if (t in RULE_TYPES) return t
        return when {
            t.contains("人物") || t.contains("角色") || t.contains("人设") -> "人物"
            t.contains("时间") || t.contains("年表") -> "时间"
            t.contains("地点") || t.contains("场景") || t.contains("地名") -> "地点"
            t.contains("物品") || t.contains("道具") || t.contains("线索") -> "物品"
            t.contains("能力") || t.contains("技能") || t.contains("功法") -> "能力"
            t.contains("伏笔") || t.contains("悬念") || t.contains("铺垫") -> "伏笔"
            t.contains("衔接") || t.contains("过渡") || t.contains("接不上") -> "衔接"
            else -> "其他"
        }
    }

    // ---------- 总原则编解码 ----------

    /** rules.txt：每行 id\ttype\tfromChapter\tcreatedAt\ttext。 */
    fun encodeRules(list: List<Rule>): String = buildString {
        for (r in list) {
            val text = r.text.trim().replace(Regex("\\s+"), " ")
            if (text.isEmpty()) continue
            append(LianshiNovelLogic.esc(r.id)).append('\t')
            append(LianshiNovelLogic.esc(normalizeType(r.type))).append('\t')
            append(r.fromChapter.coerceAtLeast(1)).append('\t')
            append(r.createdAt).append('\t')
            append(LianshiNovelLogic.esc(text)).append('\n')
        }
    }

    fun parseRules(text: String?): List<Rule> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<Rule>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size >= 5) {
                val id = LianshiNovelLogic.unesc(p[0]).trim().ifEmpty { "r${out.size + 1}" }
                val type = normalizeType(LianshiNovelLogic.unesc(p[1]))
                val from = LianshiNovelLogic.unesc(p[2]).trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                val at = p[3].trim().toLongOrNull() ?: 0L
                val body = LianshiNovelLogic.unesc(p[4]).trim()
                if (body.isEmpty()) continue
                out.add(Rule(id, type, from, body, at))
            } else {
                // 容错：只有一条文字
                val body = LianshiNovelLogic.unesc(line).trim()
                if (body.isEmpty()) continue
                out.add(Rule("r${out.size + 1}", "其他", 1, body, 0L))
            }
            if (out.size >= MAX_RULES) break
        }
        return out
    }

    /** 旧 notes.txt 的规则迁移成总原则（类型=其他，从第 1 章起生效），不丢旧数据。 */
    fun rulesFromNotes(notes: List<String>): List<Rule> =
        notes.mapIndexed { i, s ->
            Rule("r${i + 1}", "其他", 1, s.trim(), 0L)
        }.filter { it.text.isNotEmpty() }.take(MAX_RULES)

    fun nextRuleId(rules: List<Rule>): String {
        val max = rules.mapNotNull { it.id.trim().removePrefix("r").toIntOrNull() }.maxOrNull() ?: rules.size
        return "r" + (max + 1)
    }

    /** 已到生效章号的原则（写第 chapterNo 章时用；fromChapter <= chapterNo）。 */
    fun activeRules(rules: List<Rule>, chapterNo: Int): List<Rule> =
        rules.filter { it.fromChapter <= chapterNo }

    /** 给模型看的总原则块：带「在总原则里的第几条」编号，方便它提改/删/并建议。 */
    fun rulesBlock(rules: List<Rule>, chapterNo: Int): String {
        val active = rules.mapIndexedNotNull { i, r -> if (r.fromChapter <= chapterNo) (i + 1) to r else null }
        if (active.isEmpty()) return "【总原则】\n（还没有总原则）\n"
        return buildString {
            append("【总原则（必须全部遵守；前面的数字是它在总原则里的编号）】\n")
            for ((no, r) in active) {
                append(no).append(". [").append(normalizeType(r.type)).append("] ").append(r.text.trim()).append('\n')
            }
        }
    }

    // ---------- 要点块 ----------

    /** 前面各章要点（全部带上；没提的也标出来，提醒补）。 */
    fun pointsBlock(novel: LianshiNovelLogic.Novel, beforeIndex: Int): String {
        if (beforeIndex <= 0) return "（前面还没有章节）\n"
        return buildString {
            for (i in 0 until beforeIndex.coerceAtMost(novel.chapters.size)) {
                val c = novel.chapters[i]
                val point = LianshiNovelLogic.chapterPoint(novel, i)
                append("第").append(i + 1).append("章 ").append(c.title.trim())
                if (point.isNotBlank()) append("：").append(point) else append("：（还没提要点）")
                append('\n')
            }
        }
    }

    /** 大检查对照用的附近几章要点（范围前后各扩一点）。 */
    fun nearbyPoints(novel: LianshiNovelLogic.Novel, fromNo: Int, toNo: Int): String {
        if (novel.chapters.isEmpty()) return "（还没有章节）\n"
        val from = (fromNo - 3).coerceAtLeast(1)
        val to = (toNo + 1).coerceAtMost(novel.chapters.size)
        return buildString {
            for (no in from..to) {
                val c = novel.chapters[no - 1]
                append("第").append(no).append("章 ").append(c.title.trim())
                val point = LianshiNovelLogic.chapterPoint(novel, no - 1)
                if (point.isNotBlank()) append("：").append(point)
                append('\n')
            }
        }
    }

    // ---------- 提示词模板 ----------

    fun promptName(key: String): String = when (key) {
        PROMPT_WRITE -> "写本章"
        PROMPT_POINT -> "提要点"
        PROMPT_CHECK -> "查本章"
        PROMPT_BIGCHECK -> "大检查"
        else -> key
    }

    /** 提示词编辑页说明：能改什么、占位符有哪些、哪些不让改。 */
    fun promptHelp(): String =
        "能改的是每次发给模型的提示词文字，保存后下次生成立刻生效；可恢复默认，也会留上一版。\n" +
            "可以用的占位符（会替换成实际内容）：{{context}} 小说资料、{{rules}} 总原则、{{points}} 前面各章要点、" +
            "{{prevTail}} 上一章结尾、{{chapterNo}} 本章章号、{{total}} 总章数、{{chapterTitle}} 本章标题、" +
            "{{chapterPoint}} 本章要点、{{text}} 正文、{{fromNo}} 起章、{{toNo}} 止章、{{nearbyPoints}} 附近要点、" +
            "{{bigText}} 要检查的几章正文、{{issueInstruction}} 问题清单格式。\n" +
            "查本章/大检查如果不写 {{issueInstruction}}，程序会自动补上固定格式，保证能拆出问题清单。\n" +
            "不能改的：系统角色设定、输出格式（问题清单）、每 5 章大检查、30 条上限、模型与 Key。"

    fun defaultPrompt(key: String): String = when (key) {
        PROMPT_WRITE -> """{{context}}
{{rules}}
【章节位置】第 {{chapterNo}} 章 / 共 {{total}} 章
【前面各章要点】
{{points}}
【本章】{{chapterTitle}}：{{chapterPoint}}
【上一章结尾（只供承接语气和情节）】
{{prevTail}}
请写出这一章的完整正文，约 1500～2500 字：承接上一章结尾，落实本章要点，有对话、有动作、有画面，节奏别拖；开头抓人，结尾留钩子。
只输出正文：不要写章节标题，不要解释，不要 markdown 标记，按自然段分段。"""

        PROMPT_POINT -> """{{context}}
【本章】第 {{chapterNo}} 章：{{chapterTitle}}
【本章要点（如果已有，供参考）】{{chapterPoint}}
【本章正文】
{{text}}
请给这一章写要点：把这一章讲了啥写清，长短不限——可以一两句话，也可以分条写清人物、事件、地点、伏笔、留下的悬念；不要漏关键信息。
只输出要点，不要解释、不要标题、不要 markdown 标记。"""

        PROMPT_CHECK -> """{{context}}
{{rules}}
【在检查的是】第 {{chapterNo}} 章 / 共 {{total}} 章
【本章要点】{{chapterTitle}}：{{chapterPoint}}
【前面各章要点（对照用）】
{{points}}
【上一章结尾（只用来核对衔接）】
{{prevTail}}
【本章正文】
{{text}}
{{issueInstruction}}"""

        PROMPT_BIGCHECK -> """{{context}}
{{rules}}
【检查范围】第 {{fromNo}} 章 到 第 {{toNo}} 章（全书共 {{total}} 章）
【附近几章要点（对照用）】
{{nearbyPoints}}
【要检查的这几章正文】
{{bigText}}
{{issueInstruction}}"""

        else -> ""
    }

    /** 用变量表替换 {{name}}。 */
    fun render(template: String, vars: Map<String, String>): String {
        var out = template
        for ((k, v) in vars) out = out.replace("{{$k}}", v)
        return out
    }

    private fun contextOf(novel: LianshiNovelLogic.Novel): String =
        LianshiNovelAi.contextBlock(LianshiNovelAi.draftOf(novel)).trim()

    private fun prevTailText(prevTail: String): String = prevTail.trim().ifEmpty { "（没有上一章）" }

    fun buildWritePrompt(
        novel: LianshiNovelLogic.Novel,
        chapterIndex: Int,
        prevTail: String,
        rules: List<Rule>,
        customTemplate: String? = null
    ): String {
        val tpl = customTemplate?.takeIf { it.isNotBlank() } ?: defaultPrompt(PROMPT_WRITE)
        val title = novel.chapters.getOrNull(chapterIndex)?.title?.trim().orEmpty()
        val point = LianshiNovelLogic.chapterPoint(novel, chapterIndex).ifBlank { "（还没写要点）" }
        val vars = mapOf(
            "context" to contextOf(novel),
            "rules" to rulesBlock(rules, chapterIndex + 1).trim(),
            "points" to pointsBlock(novel, chapterIndex).trim(),
            "prevTail" to prevTailText(prevTail),
            "chapterNo" to (chapterIndex + 1).toString(),
            "total" to novel.chapters.size.toString(),
            "chapterTitle" to title.ifBlank { "未命名章节" },
            "chapterPoint" to point
        )
        return render(tpl, vars)
    }

    fun buildPointPrompt(
        novel: LianshiNovelLogic.Novel,
        chapterIndex: Int,
        chapterText: String,
        customTemplate: String? = null
    ): String {
        val tpl = customTemplate?.takeIf { it.isNotBlank() } ?: defaultPrompt(PROMPT_POINT)
        val title = novel.chapters.getOrNull(chapterIndex)?.title?.trim().orEmpty()
        val vars = mapOf(
            "context" to contextOf(novel),
            "rules" to rulesBlock(emptyList(), chapterIndex + 1).trim(),
            "chapterNo" to (chapterIndex + 1).toString(),
            "total" to novel.chapters.size.toString(),
            "chapterTitle" to title.ifBlank { "未命名章节" },
            "chapterPoint" to LianshiNovelLogic.chapterPoint(novel, chapterIndex).ifBlank { "（还没写要点）" },
            "text" to chapterText.trim()
        )
        return render(tpl, vars)
    }

    fun buildCheckPrompt(
        novel: LianshiNovelLogic.Novel,
        chapterIndex: Int,
        chapterText: String,
        prevTail: String,
        rules: List<Rule>,
        customTemplate: String? = null
    ): String {
        val tpl = customTemplate?.takeIf { it.isNotBlank() } ?: defaultPrompt(PROMPT_CHECK)
        val withInstr = if (tpl.contains("{{issueInstruction}}")) tpl else tpl.trimEnd() + "\n\n{{issueInstruction}}"
        val title = novel.chapters.getOrNull(chapterIndex)?.title?.trim().orEmpty()
        val vars = mapOf(
            "context" to contextOf(novel),
            "rules" to rulesBlock(rules, chapterIndex + 1).trim(),
            "points" to pointsBlock(novel, chapterIndex).trim(),
            "prevTail" to prevTailText(prevTail),
            "chapterNo" to (chapterIndex + 1).toString(),
            "total" to novel.chapters.size.toString(),
            "chapterTitle" to title.ifBlank { "未命名章节" },
            "chapterPoint" to LianshiNovelLogic.chapterPoint(novel, chapterIndex).ifBlank { "（还没写要点）" },
            "text" to chapterText.trim(),
            "issueInstruction" to issueInstruction(single = true, max = LianshiNovelBible.MAX_ISSUES)
        )
        return render(withInstr, vars)
    }

    fun buildBigCheckPrompt(
        novel: LianshiNovelLogic.Novel,
        chapters: List<LianshiNovelBible.BigChapter>,
        rules: List<Rule>,
        customTemplate: String? = null
    ): String {
        val tpl = customTemplate?.takeIf { it.isNotBlank() } ?: defaultPrompt(PROMPT_BIGCHECK)
        val withInstr = if (tpl.contains("{{issueInstruction}}")) tpl else tpl.trimEnd() + "\n\n{{issueInstruction}}"
        val fromNo = chapters.firstOrNull()?.no ?: 1
        val toNo = chapters.lastOrNull()?.no ?: novel.chapters.size
        val bigText = buildString {
            for (c in chapters) {
                append("=== 第 ").append(c.no).append(" 章：").append(c.title.trim()).append(" ===\n")
                append(c.text.trim()).append("\n\n")
            }
        }.trim()
        val vars = mapOf(
            "context" to contextOf(novel),
            "rules" to rulesBlock(rules, toNo).trim(),
            "fromNo" to fromNo.toString(),
            "toNo" to toNo.toString(),
            "total" to novel.chapters.size.toString(),
            "nearbyPoints" to nearbyPoints(novel, fromNo, toNo).trim(),
            "bigText" to bigText,
            "issueInstruction" to issueInstruction(single = false, max = LianshiNovelBible.MAX_BIG_ISSUES)
        )
        return render(withInstr, vars)
    }

    /** 检查清单的固定输出格式（单章 4 列；大检查 5 列），末尾附【建议规则】。 */
    fun issueInstruction(single: Boolean, max: Int): String = buildString {
        val cols = if (single) 4 else 5
        append("任务：逐条列出硬伤，每条一行，用竖线「｜」分隔 ").append(cols).append(" 项：")
        if (single) append("类型｜原文摘录｜问题｜怎么改\n")
        else append("第N章｜类型｜原文摘录｜问题｜怎么改\n")
        append("要求：\n")
        append("1. 类型只从 ").append(RULE_TYPES.joinToString("、")).append(" 里选一个；\n")
        append("2. 原文摘录：从正文里原样抄 10～25 个字，必须一字不差，方便一键定位；\n")
        append("3. 问题：一句话说清哪里不对、和什么冲突（20～60 字）；\n")
        append("4. 怎么改：一句话给改法（20～60 字）；\n")
        if (!single) append("5. 第N章就写上面标注的章号（如 第3章）；对不上的不要硬凑；\n")
        append("最多 ").append(max).append(" 条；一条问题都没有就只输出一行：无\n")
        append("只输出清单，不要编号、不要表头、不要解释。\n")
        append("清单之后另起一行写【建议规则】，下面最多列 ").append(MAX_SUGGESTIONS)
            .append(" 条值得长期记进「总原则」的规矩；每条一行，格式：动作｜类型｜原则编号｜内容\n")
        append("动作只从 新增、改、删、并 里选：\n")
        append("- 新增：原则编号留空，内容写一条 20 字以内、能照着做的原则（写清下次遇到什么先做什么）；\n")
        append("- 改：原则编号写要改的第几条（就是上面总原则前面的数字），内容写改后的整句；\n")
        append("- 删：原则编号写要删的第几条，内容留空；\n")
        append("- 并：原则编号写要合并的第几条+第几条（如 3+7），内容写合并后的整句。\n")
        append("没把握就不写这一段。")
    }

    // ---------- 候选原则建议：解析与采纳 ----------

    private val bulletPrefix = Regex("""^\s*(?:[（(]?\d{1,2}[）)]?\s*[.、:：\-–—]?\s*|[①②③④⑤⑥⑦⑧⑨⑩⑪⑫]\s*|[-*•·]\s*)""")
    private val noWords = setOf("无", "没有", "暂无", "（无）", "(无)", "none", "n/a")

    private fun cleanLine(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        s = s.replace("```", "").replace("**", "").replace("__", "").replace('|', '｜').trim()
        s = s.trim('｜', ' ').trim()
        s = bulletPrefix.replace(s, "").trim()
        return s.trim('｜', ' ').trim()
    }

    private fun actionOf(raw: String): String {
        val s = raw.trim()
        return when {
            s.contains("删") -> "删"
            s.contains("并") || s.contains("合") -> "并"
            s.contains("改") || s.contains("修") -> "改"
            else -> "新增"
        }
    }

    /** 解析【建议规则】段：动作｜类型｜原则编号｜内容；兼容旧格式（只写一句话=新增/其他）。 */
    fun parseRuleSuggestions(raw: String?, max: Int = MAX_SUGGESTIONS): List<RuleSuggestion> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<RuleSuggestion>()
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
            val cleaned = cleanLine(line)
            if (cleaned.isEmpty()) continue
            if (cleaned.startsWith("【")) continue
            if (cleaned.lowercase() in noWords) continue
            if (cleaned.startsWith("动作") && cleaned.contains("类型")) continue
            var cells = cleaned.split('｜').map { it.trim() }
            if (cells.size >= 5 && Regex("""^\d+$""").matches(cells[0])) cells = cells.drop(1)
            val sug: RuleSuggestion? = when {
                cells.size >= 4 -> {
                    val action = actionOf(cells[0])
                    val type = normalizeType(cells[1])
                    val targets = Regex("""\d+""").findAll(cells[2]).map { it.value.toInt() }.toList()
                    val text = cells.drop(3).joinToString("｜").trim()
                    RuleSuggestion(action, type, targets, text)
                }
                cells.size == 3 && cells[0].length <= 2 && actionOf(cells[0]) == cells[0] -> {
                    val action = actionOf(cells[0])
                    val third = cells[2].trim()
                    val nums = Regex("""\d+""").findAll(third).map { it.value.toInt() }.toList()
                    val onlyTargets = nums.isNotEmpty() &&
                        third.replace(Regex("""[\d+＋、,，\s]+"""), "").isEmpty()
                    if (action != "新增" && onlyTargets) RuleSuggestion(action, normalizeType(cells[1]), nums, "")
                    else RuleSuggestion(action, normalizeType(cells[1]), emptyList(), third)
                }
                cells.size == 3 -> RuleSuggestion("新增", normalizeType(cells[0]), emptyList(), cells.drop(1).joinToString("｜").trim())
                cells.size == 2 -> {
                    val action = actionOf(cells[0])
                    val second = cells[1].trim()
                    val nums = Regex("""\d+""").findAll(second).map { it.value.toInt() }.toList()
                    val onlyTargets = nums.isNotEmpty() &&
                        second.replace(Regex("""[\d+＋、,，\s]+"""), "").isEmpty()
                    if (action != "新增" && onlyTargets) RuleSuggestion(action, "其他", nums, "")
                    else RuleSuggestion(action, "其他", emptyList(), second)
                }
                else -> RuleSuggestion("新增", "其他", emptyList(), cleaned)
            }
            if (sug == null) continue
            if (sug.action != "删" && sug.text.length < 2) continue
            if (sug.text.length > 120) continue
            if (sug.action in listOf("改", "删", "并") && sug.targets.isEmpty()) continue
            if (out.any { it.action == sug.action && it.targets == sug.targets && it.text == sug.text }) continue
            out.add(sug)
            if (out.size >= max) break
        }
        return out
    }

    /**
     * 采纳勾选的候选建议：新增（去重、封顶 30、下一章起生效）、改、删、并。
     * 编号按当前总原则列表 1 起；只做用户勾选的那几条，其余不动。
     */
    fun applySuggestions(
        rules: List<Rule>,
        suggestions: List<RuleSuggestion>,
        chapterNo: Int,
        now: Long = System.currentTimeMillis()
    ): ApplyResult {
        val out = rules.toMutableList()
        var added = 0
        var changed = 0
        var deleted = 0
        var merged = 0
        var skipped = 0
        val from = chapterNo.coerceAtLeast(0) + 1
        for (sug in suggestions) {
            when (sug.action) {
                "改" -> {
                    val i = sug.targets.firstOrNull()?.minus(1) ?: -1
                    val body = sug.text.trim()
                    if (i !in out.indices || body.isEmpty()) { skipped++; continue }
                    out[i] = out[i].copy(
                        type = if (sug.type.isNotBlank()) normalizeType(sug.type) else out[i].type,
                        text = body
                    )
                    changed++
                }
                "删" -> {
                    val idx = sug.targets.map { it - 1 }.filter { it in out.indices }.distinct().sortedDescending()
                    if (idx.isEmpty()) { skipped++; continue }
                    for (i in idx) { out.removeAt(i); deleted++ }
                }
                "并" -> {
                    val idx = sug.targets.map { it - 1 }.filter { it in out.indices }.distinct().sorted()
                    val body = sug.text.trim()
                    if (idx.size < 2 || body.isEmpty()) { skipped++; continue }
                    val type = if (sug.type.isNotBlank()) normalizeType(sug.type) else out[idx.first()].type
                    val newId = nextRuleId(out)
                    for (i in idx.sortedDescending()) out.removeAt(i)
                    out.add(Rule(newId, type, from, body, now))
                    merged++
                }
                else -> {
                    val body = sug.text.trim()
                    if (body.isEmpty()) { skipped++; continue }
                    if (out.any { it.text.trim() == body }) { skipped++; continue }
                    if (out.size >= MAX_RULES) { skipped++; continue }
                    out.add(Rule(nextRuleId(out), normalizeType(sug.type), from, body, now))
                    added++
                }
            }
        }
        val parts = ArrayList<String>()
        if (added > 0) parts.add("新增 $added 条")
        if (changed > 0) parts.add("改 $changed 条")
        if (deleted > 0) parts.add("删 $deleted 条")
        if (merged > 0) parts.add("合并成 $merged 条")
        if (skipped > 0) parts.add("跳过 $skipped 条（重复/编号不对/内容为空/满了）")
        if (parts.isEmpty()) parts.add("没有可采纳的改动")
        return ApplyResult(out, added, changed, deleted, merged, skipped, parts.joinToString("，"))
    }

    // ---------- 错题本 ----------

    /** errors.txt：每行 chapterNo\ttype\tat\tquote\tissue\tfix。 */
    fun encodeErrors(list: List<ErrorItem>): String = buildString {
        for (e in list) {
            if (e.issue.trim().isEmpty()) continue
            append(e.chapterNo).append('\t')
            append(LianshiNovelLogic.esc(normalizeType(e.type))).append('\t')
            append(e.at).append('\t')
            append(LianshiNovelLogic.esc(e.quote.trim())).append('\t')
            append(LianshiNovelLogic.esc(e.issue.trim())).append('\t')
            append(LianshiNovelLogic.esc(e.fix.trim())).append('\n')
        }
    }

    fun parseErrors(text: String?): List<ErrorItem> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<ErrorItem>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 6) continue
            val no = p[0].trim().toIntOrNull() ?: 0
            val type = normalizeType(LianshiNovelLogic.unesc(p[1]))
            val at = p[2].trim().toLongOrNull() ?: 0L
            val quote = LianshiNovelLogic.unesc(p[3]).trim()
            val issue = LianshiNovelLogic.unesc(p[4]).trim()
            val fix = LianshiNovelLogic.unesc(p[5]).trim()
            if (issue.isEmpty()) continue
            out.add(ErrorItem(no, type, quote, issue, fix, at))
        }
        return out
    }

    /** 把一次检查的问题记进错题本：按「章号+类型+问题」去重，返回（新列表，新增条数）。 */
    fun addErrors(
        existing: List<ErrorItem>,
        fallbackChapterNo: Int,
        issues: List<LianshiNovelBible.Issue>,
        now: Long = System.currentTimeMillis()
    ): Pair<List<ErrorItem>, Int> {
        val out = existing.toMutableList()
        val seen = existing.map { "${it.chapterNo}|${normalizeType(it.type)}|${it.issue.trim()}" }.toMutableSet()
        var added = 0
        for (it in issues) {
            val no = LianshiNovelBible.parseChapterNo(it.chapter) ?: fallbackChapterNo
            val type = normalizeType(it.type)
            val issue = it.issue.trim()
            if (issue.isEmpty()) continue
            val key = "$no|$type|$issue"
            if (!seen.add(key)) continue
            out.add(ErrorItem(no, type, it.quote.trim(), issue, it.fix.trim(), now))
            added++
        }
        return out to added
    }

    fun typeCounts(errors: List<ErrorItem>): Map<String, Int> =
        errors.groupingBy { normalizeType(it.type) }.eachCount()

    /**
     * 一条原则的效果：生效前（章号 < fromChapter）同类错几次；生效后（章号 >= fromChapter）同类错几次。
     * 返回 Pair(前, 后)。
     */
    fun ruleEffect(rule: Rule, errors: List<ErrorItem>): Pair<Int, Int> {
        val type = normalizeType(rule.type)
        var before = 0
        var after = 0
        for (e in errors) {
            if (normalizeType(e.type) != type) continue
            if (e.chapterNo <= 0) continue
            if (e.chapterNo < rule.fromChapter) before++ else after++
        }
        return before to after
    }

    /** 写满 5 章（本章章号是 5 的倍数）且已有 5 章正文 → 自动大检查。 */
    fun shouldAutoBigCheck(chapterNo: Int, writtenCount: Int): Boolean =
        chapterNo > 0 && chapterNo % 5 == 0 && writtenCount >= 5
}
