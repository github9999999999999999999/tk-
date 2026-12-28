package com.bob.chengzi.ui.lianshi

/**
 * 「写小说」AI 纯逻辑（不碰 Android，单测可直接跑）：
 * 写章提示词、改段提示词、结果清洗。
 * 起名候选、模糊、妄想、大纲生成、续写、润色、改句都已砍掉。
 * 模型统一用「知识大脑」里配好的那一套（LianshiBrainStore.currentModel）。
 */
object LianshiNovelAi {

    data class Draft(
        val title: String = "",
        val premise: String = "",
        val characters: String = "",
        // 旧小说数据里可能还有题材、文风：保留兼容，新建小说不再填
        val genre: String = "",
        val style: String = ""
    )

    fun draftOf(n: LianshiNovelLogic.Novel): Draft = Draft(
        title = n.title, premise = n.premise, characters = n.characters,
        genre = n.genre, style = n.style
    )

    fun draftOf(title: String, premise: String, characters: String): Draft =
        Draft(title.trim(), premise.trim(), characters.trim())

    // ---------- 上下文 ----------

    fun contextBlock(draft: Draft): String = buildString {
        append("【小说现在的资料】\n")
        append("书名：").append(draft.title.ifBlank { "（还没定）" }).append('\n')
        append("一句话简介：").append(draft.premise.ifBlank { "（还没定）" }).append('\n')
        append("人物设定：").append(draft.characters.ifBlank { "（还没定）" }).append('\n')
        if (draft.genre.isNotBlank()) append("题材：").append(draft.genre).append('\n')
        if (draft.style.isNotBlank()) append("文风要求：").append(draft.style).append('\n')
    }

    // ---------- 写这一章 ----------

    fun chapterSystem(): String =
        "你是一位写了多年中文小说的作者，文笔扎实、会讲故事，擅长写人话、写细节、写画面，不堆砌辞藻。" +
            "你只输出小说正文，不解释、不总结、不列提纲、不写章节标题。"

    private fun nearbyPoints(novel: LianshiNovelLogic.Novel, currentIndex: Int): String {
        if (novel.chapters.isEmpty()) return "（还没有章节要点，按设定和上一章往下接）"
        val from = (currentIndex - 2).coerceAtLeast(0)
        val to = (currentIndex + 2).coerceAtMost(novel.chapters.size - 1)
        return buildString {
            for (i in from..to) {
                val c = novel.chapters[i]
                append(if (i == currentIndex) "▶ " else "· ")
                append(c.title.trim())
                val point = LianshiNovelLogic.chapterPoint(novel, i)
                if (point.isNotBlank()) append("：").append(point)
                if (i == currentIndex) append("（本章）")
                append('\n')
            }
        }.trim()
    }

    /**
     * 写这一章的提示词：带设定、写作规则、账本、前后几章要点、上一章结尾、本章要点。
     * 只写整章；续写、旧稿衔接都砍掉了（重写前旧稿由界面自动备份成上一版）。
     */
    fun chapterPrompt(
        novel: LianshiNovelLogic.Novel,
        chapterIndex: Int,
        prevTail: String,
        ledger: List<LianshiNovelBible.LedgerEntry> = emptyList(),
        notes: List<String> = emptyList()
    ): String = buildString {
        append(contextBlock(draftOf(novel))).append('\n')
        val nb = LianshiNovelBible.notesBlock(notes)
        if (nb.isNotBlank()) append(nb).append('\n')
        val lb = LianshiNovelBible.ledgerBlock(ledger)
        if (lb.isNotBlank()) append(lb).append('\n')
        append("【章节位置】第 ${chapterIndex + 1} 章 / 共 ${novel.chapters.size} 章\n")
        append("【附近几章要点】\n").append(nearbyPoints(novel, chapterIndex)).append("\n\n")
        val point = LianshiNovelLogic.chapterPoint(novel, chapterIndex)
        val title = novel.chapters.getOrNull(chapterIndex)?.title?.trim().orEmpty()
        if (title.isNotEmpty() || point.isNotEmpty()) {
            append("【本章】")
            if (title.isNotEmpty()) append(title)
            if (point.isNotEmpty()) append("：").append(point)
            append('\n')
        }
        if (prevTail.isNotBlank()) {
            append("【上一章结尾（只供承接语气和情节）】\n").append(prevTail.trim()).append("\n\n")
        }
        append("请写出这一章的完整正文，约 1500～2500 字：承接上一章结尾，落实本章要点，")
        append("有对话、有动作、有画面，节奏别拖；开头抓人，结尾留钩子。\n")
        append("只输出正文：不要写章节标题，不要解释，不要 markdown 标记，按自然段分段。")
    }

    // ---------- 改这一整段 ----------

    fun rewriteSystem(): String =
        "你是一位中文文字编辑，只负责把一段小说文字改顺、改好，不改情节。你只输出改写后的文字，不解释。"

    /** 改一段：只改指定的这一段，带前后文做参考，保证改完能接上。 */
    fun rewritePrompt(text: String, before: String = "", after: String = ""): String = buildString {
        append("要改的这段：\n").append(text.trim()).append("\n\n")
        if (before.isNotBlank()) {
            append("紧挨着的前文（只作参考，不要改写、不要输出）：\n").append(before.trim().takeLast(400)).append("\n\n")
        }
        if (after.isNotBlank()) {
            append("紧挨着的后文（只作参考，不要改写、不要输出）：\n").append(after.trim().take(400)).append("\n\n")
        }
        append("请只改写上面这段：\n")
        append("1. 保持情节、信息、人物、视角和语气不变，不要加新剧情、不要改人物名字；\n")
        append("2. 让句子更顺、更有画面感，去掉重复啰嗦和别扭的用词；\n")
        append("3. 篇幅和原文差不多：只改这一段，不要拆成多段、不要多写别的段落；\n")
        append("4. 改完要能自然接上前文和后文；\n")
        append("5. 只输出改写后的这一段，不要解释，不要小标题，不要引号包起来。")
    }

    // ---------- 结果清洗 ----------

    private val preambleHints = listOf("好的", "以下是", "下面是", "没问题", "当然", "这些是", "给你", "可以试试", "希望", "注：", "注:")

    /** 去掉模型爱加的 ``` 围栏、开头寒暄（「好的，这是正文：」）和首尾空白。 */
    fun cleanBody(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = raw.replace("\r", "").trim()
        // 去掉围栏行
        text = text.lines().filterNot { it.trim().startsWith("```") }.joinToString("\n").trim()
        // 去掉最前面的寒暄行（短且以冒号结尾）
        val lines = text.lines().toMutableList()
        while (lines.isNotEmpty()) {
            val first = lines.first().trim()
            val looksLikePreamble = first.length <= 30 && (first.endsWith("：") || first.endsWith(":")) &&
                preambleHints.any { first.startsWith(it) || first.contains("正文") || first.contains("续写") || first.contains("润色") }
            if (looksLikePreamble) lines.removeAt(0) else break
        }
        return lines.joinToString("\n").trim()
    }
}
