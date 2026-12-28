package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 写小说闭环：设定库（账本 + 写作规则）/ 检查本章 / 大检查 / 自动记账 / 批量采纳 / 段定位 + 界面接线静态检查。 */
class LianshiNovelBibleTest {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private fun src(path: String) = File(root, path).readText()
    private fun exists(path: String) = File(root, path).exists()
    private val mainSrc = "app/src/main/java/com/bob/chengzi/ui/lianshi"

    private fun novel() = LianshiNovelLogic.Novel(
        id = "n1", title = "剑破苍穹", genre = "都市修仙", premise = "外卖员捡到一把会说话的剑",
        characters = "林清｜外卖员", style = "轻松幽默",
        outline = listOf(
            LianshiNovelLogic.OutlineItem("第1章 起点", "捡到剑"),
            LianshiNovelLogic.OutlineItem("第2章 试剑", "劈石头"),
            LianshiNovelLogic.OutlineItem("第3章 仇家", "第一次用剑")
        ),
        chapters = listOf(
            LianshiNovelLogic.ChapterRef("c1", "第1章 起点", 1L, "捡到剑"),
            LianshiNovelLogic.ChapterRef("c2", "第2章 试剑", 2L, "劈石头"),
            LianshiNovelLogic.ChapterRef("c3", "第3章 仇家", 3L, "第一次用剑")
        )
    )

    // ---------- 设定账本 ----------

    @Test
    fun ledgerCodecRoundTripAndDirty() {
        val list = listOf(
            LianshiNovelBible.LedgerEntry("人物", "林清", "外卖员，二十三岁，总穿蓝外套\n左眉有疤", "第1章"),
            LianshiNovelBible.LedgerEntry("伏笔", "会说话的剑", "剑里的老剑灵只记得前半段功法", "第1章\t含制表符"),
            LianshiNovelBible.LedgerEntry("地点", "城南老街", "雨夜唯一还亮灯的地方", "")
        )
        val back = LianshiNovelBible.parseLedger(LianshiNovelBible.encodeLedger(list))
        assertEquals(list, back)

        // 脏数据：未知类型归其他、空名跳过、缺列不崩
        val dirty = LianshiNovelBible.parseLedger("\t\t内容\n杂项\t铜钥匙\t旧\n地点\t\t\n坏行没制表符")
        assertEquals(1, dirty.size)
        assertEquals("其他", dirty[0].type)
        assertEquals("铜钥匙", dirty[0].name)
        // 同义词类型归一：道具 → 物品
        assertEquals("物品", LianshiNovelBible.normalizeType("道具"))
        assertEquals("人物", LianshiNovelBible.normalizeType("角色"))
        assertTrue(LianshiNovelBible.parseLedger(null).isEmpty())
        assertTrue(LianshiNovelBible.parseLedger("").isEmpty())
    }

    @Test
    fun ledgerMergeAndBlocks() {
        val cur = listOf(LianshiNovelBible.LedgerEntry("人物", "林清", "外卖员", "第1章"))
        val inList = listOf(
            LianshiNovelBible.LedgerEntry("人物", "林清", "外卖员，蓝外套，左眉有疤", "第2章"),
            LianshiNovelBible.LedgerEntry("角色", "老剑灵", "住在剑里，爱吐槽", "第1章")
        )
        val merged = LianshiNovelBible.mergeLedger(cur, inList)
        assertEquals(2, merged.size)
        // 同名同类型：内容更新，首现章节保留最早的
        assertEquals("外卖员，蓝外套，左眉有疤", merged[0].detail)
        assertEquals("第1章", merged[0].chapter)
        // 同义词类型归一
        assertEquals("人物", merged[1].type)

        // 空账本不产生块
        assertEquals("", LianshiNovelBible.ledgerBlock(emptyList()))
        val block = LianshiNovelBible.ledgerBlock(merged)
        assertTrue(block.contains("设定账本"))
        assertTrue(block.contains("人物｜林清｜外卖员，蓝外套，左眉有疤｜首现：第1章"))
        assertTrue(block.contains("人物｜老剑灵｜住在剑里，爱吐槽｜首现：第1章"))
    }

    // ---------- 写作规则 ----------

    @Test
    fun notesCodecCapAndAdopt() {
        val notes = listOf("每章主要对话不超过 3 人", "  名字别乱用  ", "", "每章主要对话不超过 3 人")
        val encoded = LianshiNovelBible.encodeNotes(notes)
        val back = LianshiNovelBible.parseNotes(encoded)
        assertEquals(listOf("每章主要对话不超过 3 人", "名字别乱用"), back)
        assertTrue(LianshiNovelBible.parseNotes(null).isEmpty())

        // addNote：新增 / 重复 / 空 / 满
        val (l1, r1) = LianshiNovelBible.addNote(emptyList(), "每章对话别超 3 人")
        assertEquals(LianshiNovelBible.AddResult.ADDED, r1)
        assertEquals(1, l1.size)
        val (_, r2) = LianshiNovelBible.addNote(l1, "每章对话别超 3 人")
        assertEquals(LianshiNovelBible.AddResult.DUPLICATE, r2)
        val (_, r3) = LianshiNovelBible.addNote(l1, "   ")
        assertEquals(LianshiNovelBible.AddResult.EMPTY, r3)
        val full = (1..LianshiNovelBible.MAX_NOTES).map { "规则$it" }
        val (after, r4) = LianshiNovelBible.addNote(full, "新规则")
        assertEquals(LianshiNovelBible.AddResult.FULL, r4)
        assertEquals(LianshiNovelBible.MAX_NOTES, after.size)
        // 解析时最多保留 30 条
        val tooMany = (1..40).joinToString("\n") { "规则$it" }
        assertEquals(LianshiNovelBible.MAX_NOTES, LianshiNovelBible.parseNotes(tooMany).size)

        assertEquals("", LianshiNovelBible.notesBlock(emptyList()))
        val nb = LianshiNovelBible.notesBlock(l1)
        assertTrue(nb.contains("【写作规则（"))
        assertTrue(nb.contains("必须照做"))
        assertTrue(nb.contains("· 每章对话别超 3 人"))
        assertFalse(nb.contains("作者手记"))
    }

    @Test
    fun adoptNotesBatchAndCap() {
        // 一次采纳多条：去重、空白忽略，重复的不计新增
        val base = listOf("旧规则")
        val r = LianshiNovelBible.adoptNotes(base, listOf("规则甲", "旧规则", "规则乙", "规则甲", "  "))
        assertEquals(listOf("旧规则", "规则甲", "规则乙"), r.notes)
        assertEquals(2, r.added)
        assertEquals(2, r.duplicate)
        assertEquals(0, r.full)

        // 还剩 2 个空位却勾了 3 条：只进 2 条，第 3 条记 FULL，绝不超 30
        val near = (1..28).map { "旧$it" }
        val r2 = LianshiNovelBible.adoptNotes(near, listOf("新A", "新B", "新C"))
        assertEquals(2, r2.added)
        assertEquals(0, r2.duplicate)
        assertEquals(1, r2.full)
        assertEquals(LianshiNovelBible.MAX_NOTES, r2.notes.size)
        assertEquals(listOf("新A", "新B"), r2.notes.takeLast(2))

        // 已满：已有的仍算重复，新的算满了
        val full = (1..LianshiNovelBible.MAX_NOTES).map { "规则$it" }
        val r3 = LianshiNovelBible.adoptNotes(full, listOf("规则1", "新规则"))
        assertEquals(0, r3.added)
        assertEquals(1, r3.duplicate)
        assertEquals(1, r3.full)
        assertEquals(full, r3.notes)

        // 空候选：什么都不变
        val r4 = LianshiNovelBible.adoptNotes(base, emptyList())
        assertEquals(base, r4.notes)
        assertEquals(0, r4.added + r4.duplicate + r4.full)
    }

    // ---------- 提示词：检查本章 / 大检查 / AI 记账 / 改写 ----------

    @Test
    fun checkPromptCarriesBibleAndContext() {
        val n = novel()
        val ledger = listOf(LianshiNovelBible.LedgerEntry("人物", "林清", "总穿蓝外套", "第1章"))
        val notes = listOf("每章主要对话不超过 3 人")
        val p = LianshiNovelBible.checkPrompt(n, 1, "林清今天穿了白外套。", "上一章结尾一句话。", ledger, notes)
        assertTrue(p.contains("剑破苍穹"))
        assertTrue(p.contains("【写作规则（"))
        assertTrue(p.contains("每章主要对话不超过 3 人"))
        assertTrue(p.contains("设定账本"))
        assertTrue(p.contains("林清｜总穿蓝外套｜首现：第1章"))
        assertTrue(p.contains("第 2 章 / 共 3 章"))
        assertTrue(p.contains("【本章要点】第2章 试剑：劈石头"))
        assertTrue(p.contains("上一章结尾一句话。"))
        assertTrue(p.contains("林清今天穿了白外套。"))
        assertTrue(p.contains("类型｜原文摘录｜问题｜怎么改"))
        assertTrue(p.contains("只输出一行：无"))
        assertTrue(p.contains("【建议规则】"))
        assertTrue(p.contains("写作规则"))
        assertFalse(p.contains("作者手记"))
        // 没账本没规则也能用
        val bare = LianshiNovelBible.checkPrompt(n, 0, "正文", "", emptyList(), emptyList())
        assertFalse(bare.contains("【设定账本"))
        assertFalse(bare.contains("【写作规则（"))
        assertTrue(bare.contains("第 1 章 / 共 3 章"))
        assertTrue(bare.contains("【本章要点】第1章 起点：捡到剑"))
        // 旧小说（章节没有要点，只有旧大纲）也能回退到旧大纲
        val legacy = n.copy(
            chapters = listOf(
                LianshiNovelLogic.ChapterRef("c1", "第1章 起点"),
                LianshiNovelLogic.ChapterRef("c2", "第2章 试剑"),
                LianshiNovelLogic.ChapterRef("c3", "第3章 仇家")
            )
        )
        val lp = LianshiNovelBible.checkPrompt(legacy, 1, "正文", "", emptyList(), emptyList())
        assertTrue(lp.contains("【本章要点】第2章 试剑：劈石头"))
    }

    @Test
    fun bigCheckAndLedgerExtractPrompts() {
        val n = novel()
        val items = listOf(
            LianshiNovelBible.BigChapter(1, "第1章 起点", "第一章正文内容"),
            LianshiNovelBible.BigChapter(2, "第2章 试剑", "第二章正文内容")
        )
        val p = LianshiNovelBible.bigCheckPrompt(n, items, emptyList(), listOf("伏笔要收"))
        assertTrue(p.contains("第 1 章 到 第 2 章"))
        assertTrue(p.contains("=== 第 1 章：第1章 起点 ==="))
        assertTrue(p.contains("第二章正文内容"))
        assertTrue(p.contains("第N章｜类型｜原文摘录｜问题｜怎么改"))
        assertTrue(p.contains("伏笔要收"))
        assertTrue(p.contains("【建议规则】"))
        // 对照的是章节要点（含前后附近几章），不再是全书大纲
        assertTrue(p.contains("【附近几章要点（对照用）】"))
        assertTrue(p.contains("· 第1章 起点：捡到剑"))
        assertTrue(p.contains("· 第3章 仇家：第一次用剑"))
        assertFalse(p.contains("【全书大纲"))

        val e = LianshiNovelBible.ledgerExtractPrompt(n, 1, "林清得到一把会说话的剑。", emptyList(), emptyList())
        assertTrue(e.contains("还没记过任何设定"))
        assertTrue(e.contains("第 2 章：第2章 试剑"))
        assertTrue(e.contains("林清得到一把会说话的剑。"))
        assertTrue(e.contains("类型｜名称｜内容｜首次出现章节"))
        assertTrue(e.contains("人物、地点、物品、能力、伏笔、时间线、其他"))
    }

    @Test
    fun rewritePromptOnlyParagraph() {
        val para = LianshiNovelAi.rewritePrompt("整段话在这里。", before = "前一段。", after = "后一段。")
        assertTrue(para.contains("要改的这段："))
        assertTrue(para.contains("整段话在这里。"))
        assertTrue(para.contains("前一段。") && para.contains("后一段。"))
        assertTrue(para.contains("只改这一段"))
        assertTrue(para.contains("只输出改写后的这一段"))
        assertFalse(para.contains("这一句"))
        // 不带前后文也能用
        val bare = LianshiNovelAi.rewritePrompt("只有这一段。")
        assertTrue(bare.contains("要改的这段：") && bare.contains("只有这一段。"))
        assertFalse(bare.contains("紧挨着的前文"))
        assertFalse(bare.contains("紧挨着的后文"))
    }

    @Test
    fun chapterPromptCarriesLedgerAndNotes() {
        val n = novel()
        val ledger = listOf(LianshiNovelBible.LedgerEntry("人物", "林清", "总穿蓝外套", "第1章"))
        val notes = listOf("每章主要对话不超过 3 人")
        val with = LianshiNovelAi.chapterPrompt(n, 1, "", ledger, notes)
        assertTrue(with.contains("写作规则"))
        assertTrue(with.contains("每章主要对话不超过 3 人"))
        assertTrue(with.contains("设定账本"))
        assertTrue(with.contains("林清｜总穿蓝外套｜首现：第1章"))
        assertTrue(with.contains("第 2 章 / 共 3 章"))
        // 旧调用（不传账本规则）不带这两块，保持原样
        val without = LianshiNovelAi.chapterPrompt(n, 1, "")
        assertFalse(without.contains("【设定账本"))
        assertFalse(without.contains("【写作规则（"))
    }

    // ---------- 解析：检查结果 / 建议规则 / 记账候选 ----------

    @Test
    fun parseIssuesSingleChapter() {
        val raw = """
            好的，以下是检查结果：
            **1. 人物｜林清今天穿着白外套｜前文写他总穿蓝外套，这里对不上｜改成蓝外套或补一句换了衣服**
            | 时间 | 天还没亮就吃午饭 | 上一章刚吃过早饭，时间不连贯 | 把午饭改到傍晚 |
            - 衔接｜上一章结尾他人在城南｜这一章开头却在城北家里｜开头加一句他连夜赶回来了
            无
            人物｜只有三个字｜短｜改法
            【建议规则】
            - 每章主要对话不超过 3 人
            - 主角不换衣服
        """.trimIndent()
        val issues = LianshiNovelBible.parseIssues(raw)
        assertEquals(3, issues.size)
        assertEquals("人物", issues[0].type)
        assertEquals("林清今天穿着白外套", issues[0].quote)
        assertTrue(issues[0].issue.contains("对不上"))
        assertTrue(issues[0].fix.contains("蓝外套"))
        assertEquals("时间", issues[1].type)
        assertEquals("衔接", issues[2].type)
        assertEquals("", issues[2].chapter)
        // 无效行（"无"、太短）被丢弃
        assertTrue(issues.none { it.issue == "无" })

        assertEquals(0, LianshiNovelBible.parseIssues("无").size)
        assertEquals(0, LianshiNovelBible.parseIssues(null).size)
        assertEquals(0, LianshiNovelBible.parseIssues("").size)
        // max 上限
        val many = (1..20).joinToString("\n") { "人物｜第${it}句原文摘录｜这里第${it}处对不上｜改法$it" }
        assertEquals(LianshiNovelBible.MAX_ISSUES, LianshiNovelBible.parseIssues(many).size)
        // 去重
        val dup = "人物｜同一句摘录｜同样的问题｜改法\n人物｜同一句摘录｜同样的问题｜改法"
        assertEquals(1, LianshiNovelBible.parseIssues(dup).size)
    }

    @Test
    fun parseIssuesBigCheckWithChapterColumn() {
        val raw = """
            | 第N章 | 类型 | 摘录 | 问题 | 改法 |
            第3章｜伏笔｜他把铜钥匙塞进墙缝｜这条伏笔后面一直没提｜安排第6章去找钥匙
            第5章｜能力｜剑灵说只能用一次｜前面已经用过两次｜补一条充能设定或改成第三次
            第9章｜时间｜中午的太阳还没升起来｜这段发生在起床后｜改成天刚亮
        """.trimIndent()
        val issues = LianshiNovelBible.parseIssues(raw, LianshiNovelBible.MAX_BIG_ISSUES)
        assertEquals(3, issues.size)
        assertEquals("第3章", issues[0].chapter)
        assertEquals("伏笔", issues[0].type)
        assertEquals("他把铜钥匙塞进墙缝", issues[0].quote)
        assertTrue(issues[0].issue.contains("没提"))
        assertTrue(issues[0].fix.contains("第6章"))
        assertEquals("第5章", issues[1].chapter)
        assertEquals("能力", issues[1].type)
        assertEquals("第9章", issues[2].chapter)
        // 表头行被跳过
        assertTrue(issues.none { it.type == "类型" })

        // 大检查用中文序号也能解析
        val cn = LianshiNovelBible.parseIssues("第三章｜伏笔｜他把铜钥匙藏好｜后面没再提｜后面补上回收")
        assertEquals("第三章", cn[0].chapter)
        assertEquals(3, LianshiNovelBible.parseChapterNo(cn[0].chapter))
    }

    @Test
    fun parseRuleSuggestionsForms() {
        val raw = """
            人物｜摘要｜问题｜改法
            【建议规则】
            - 每章主要对话不超过 3 人
            - 主角服装要保持一致
            1. 不要用现代网络梗
            - 无
        """.trimIndent()
        val rules = LianshiNovelBible.parseRuleSuggestions(raw)
        assertEquals(3, rules.size)
        assertTrue(rules.contains("每章主要对话不超过 3 人"))
        assertTrue(rules.contains("主角服装要保持一致"))
        assertTrue(rules.contains("不要用现代网络梗"))
        assertFalse(rules.any { it == "无" })

        // 没有这一段就空
        assertTrue(LianshiNovelBible.parseRuleSuggestions("人物｜摘录｜问题｜改法").isEmpty())
        assertTrue(LianshiNovelBible.parseRuleSuggestions(null).isEmpty())
        // 超过 3 条只留前 3 条
        val many = "【建议规则】\n- 规则甲一二\n- 规则乙一二\n- 规则丙一二\n- 规则丁一二"
        assertEquals(LianshiNovelBible.MAX_RULES, LianshiNovelBible.parseRuleSuggestions(many).size)
    }

    @Test
    fun parseLedgerCandidatesAndDirty() {
        val raw = """
            好的，提取如下：
            人物｜林清｜二十三岁外卖员，总穿蓝外套，左眉有疤｜第2章
            | 物品 | 会说话的剑 | 剑里住着老剑灵，只记得前半段功法 | 第2章 |
            地点｜城南老街｜雨夜唯一还亮灯的地方｜
            第2章｜伏笔｜门后的敲击声｜每夜三点准时响起，还没解释｜第2章
            无
            人物｜只有名字
        """.trimIndent()
        val list = LianshiNovelBible.parseLedgerCandidates(raw, "第2章")
        assertEquals(4, list.size)
        assertEquals("人物", list[0].type)
        assertEquals("林清", list[0].name)
        assertEquals("第2章", list[0].chapter)
        assertEquals("物品", list[1].type)
        assertEquals("会说话的剑", list[1].name)
        assertEquals("地点", list[2].type)
        // 首列带章号时去掉章号列
        assertEquals("伏笔", list[3].type)
        assertEquals("门后的敲击声", list[3].name)
        // 没写首现章节时用兜底章号
        assertEquals("第2章", list[2].chapter)
        // 只有两列 / "无" 都丢掉
        assertTrue(list.none { it.name == "只有名字" })
        assertTrue(LianshiNovelBible.parseLedgerCandidates("无").isEmpty())
        assertTrue(LianshiNovelBible.parseLedgerCandidates(null).isEmpty())
        // 超过上限只留 8 条
        val many = (1..15).joinToString("\n") { "人物｜角色$it｜这是第${it}个角色的设定内容｜第1章" }
        assertEquals(LianshiNovelBible.MAX_LEDGER_CANDIDATES, LianshiNovelBible.parseLedgerCandidates(many).size)
    }

    // ---------- 定位：摘录 / 段落 / 章号 ----------

    @Test
    fun locateQuoteVariants() {
        val text = "她穿着红裙子，站在雨里。外面下着很大的雨。"
        val r1 = LianshiNovelBible.locateQuote(text, "站在雨里")
        assertNotNull(r1)
        assertEquals("站在雨里", text.substring(r1!!.first, r1.last + 1))
        // 带中文引号的摘录也能找
        val r2 = LianshiNovelBible.locateQuote(text, "「她穿着红裙子」")
        assertNotNull(r2)
        assertEquals("她穿着红裙子", text.substring(r2!!.first, r2.last + 1))
        // 摘录带省略号，退一步去掉省略号找
        val r3 = LianshiNovelBible.locateQuote(text, "她穿着红裙子……")
        assertNotNull(r3)
        assertEquals("她穿着红裙子", text.substring(r3!!.first, r3.last + 1))
        // 找不到
        assertNull(LianshiNovelBible.locateQuote(text, "根本没有这句话"))
        assertNull(LianshiNovelBible.locateQuote("", "随便"))
        assertNull(LianshiNovelBible.locateQuote(text, ""))
    }

    @Test
    fun paragraphRangeOnly() {
        val text = "第一句话。第二句话！他说：“别动。”第三句？\n第二段第一句。第二段第二句。"
        // 段落：以换行为界
        val p1 = LianshiNovelLogic.paragraphRangeAt(text, 3)
        assertNotNull(p1)
        val first = text.substring(p1!!.first, p1.last + 1)
        assertTrue(first.startsWith("第一句话。"))
        assertTrue(first.endsWith("第三句？"))
        assertFalse(first.contains("第二段"))
        val p2 = LianshiNovelLogic.paragraphRangeAt(text, 25)
        assertEquals("第二段第一句。第二段第二句。", text.substring(p2!!.first, p2.last + 1))
        // 光标正好在换行上：取上一段
        val p3 = LianshiNovelLogic.paragraphRangeAt(text, text.indexOf('\n'))
        assertNotNull(p3)
        assertTrue(text.substring(p3!!.first, p3.last + 1).startsWith("第一句话。"))
        // 光标在文本末尾
        val p4 = LianshiNovelLogic.paragraphRangeAt(text, text.length)
        assertEquals("第二段第一句。第二段第二句。", text.substring(p4!!.first, p4.last + 1))
        // 空文本 / 纯空白
        assertNull(LianshiNovelLogic.paragraphRangeAt("   ", 0))
        assertNull(LianshiNovelLogic.paragraphRangeAt("", 0))
    }

    // ---------- 大检查取章 / 空结果提示 ----------

    private fun chRefs(n: Int) = (1..n).map {
        LianshiNovelLogic.ChapterRef("c$it", "第${it}章 标题$it", it.toLong(), "要点$it")
    }

    @Test
    fun recentWrittenChaptersPicksWrittenAndTruncates() {
        val c12 = chRefs(12)
        // 大纲 12 章但只写好了 1~5：取 1~5
        val first5 = (1..5).associate { "c$it" to "正文$it" }
        val r1 = LianshiNovelBible.recentWrittenChapters(c12, first5)
        assertEquals(listOf(1, 2, 3, 4, 5), r1.map { it.no })
        assertEquals("第3章 标题3", r1[2].title)
        assertEquals("正文3", r1[2].text)
        // 写好了 1~7：取最近 5 章 = 3~7，不是章节列表末尾 8~12
        val first7 = (1..7).associate { "c$it" to "正文$it" }
        assertEquals(listOf(3, 4, 5, 6, 7), LianshiNovelBible.recentWrittenChapters(c12, first7).map { it.no })
        // 中间跳章：只取有正文的，章号仍是原章号
        val gaps = mapOf("c1" to "一", "c3" to " 三 ", "c5" to "五", "c8" to "八")
        val r3 = LianshiNovelBible.recentWrittenChapters(c12, gaps)
        assertEquals(listOf(1, 3, 5, 8), r3.map { it.no })
        assertEquals("三", r3[1].text) // 去首尾空白
        // max 可调
        assertEquals(listOf(6, 7), LianshiNovelBible.recentWrittenChapters(c12, first7, 2).map { it.no })
        // 只有空白不算写了
        val blank = mapOf("c1" to "  \n ", "c2" to "正文")
        assertEquals(listOf(2), LianshiNovelBible.recentWrittenChapters(c12, blank).map { it.no })
        // 超长正文截到上限
        val huge = "字".repeat(LianshiNovelBible.MAX_BIG_CHAPTER_CHARS + 500)
        val cut = LianshiNovelBible.recentWrittenChapters(c12, mapOf("c2" to huge))
        assertEquals(1, cut.size)
        assertEquals(LianshiNovelBible.MAX_BIG_CHAPTER_CHARS, cut[0].text.length)
        // 一章正文都没有
        assertTrue(LianshiNovelBible.recentWrittenChapters(c12, emptyMap()).isEmpty())
        assertTrue(LianshiNovelBible.recentWrittenChapters(emptyList(), first5).isEmpty())
    }

    @Test
    fun emptyCheckNoteThreeStates() {
        // 1) 模型啥都没返回
        listOf(null, "", "   ").forEach {
            val note = LianshiNovelBible.checkEmptyNote(it)
            assertTrue(note, note.contains("模型没返回正文"))
            assertTrue(note, note.contains("思考型"))
        }
        // 2) 模型明确说“无”
        val none = LianshiNovelBible.checkEmptyNote("无")
        assertTrue(none.contains("没查出明显硬伤"))
        // 3) 模型回了内容但没按格式
        val bad = LianshiNovelBible.checkEmptyNote("这段写得挺好，挺顺的。")
        assertTrue(bad.contains("没按「类型｜原文摘录｜问题｜怎么改」的格式"))
        assertTrue(bad.contains("原始返回（前 300 字）"))
        assertTrue(bad.contains("这段写得挺好"))
        val longRaw = "开头" + "啊".repeat(500)
        val cut = LianshiNovelBible.checkEmptyNote(longRaw)
        assertTrue(cut.contains("开头"))
        assertFalse(cut.contains("啊".repeat(301)))

        // 是否明确说“无”
        assertTrue(LianshiNovelBible.isNoIssueReply("无"))
        assertTrue(LianshiNovelBible.isNoIssueReply("没问题。"))
        assertTrue(LianshiNovelBible.isNoIssueReply("好的\n无\n"))
        assertFalse(LianshiNovelBible.isNoIssueReply(null))
        assertFalse(LianshiNovelBible.isNoIssueReply(""))
        assertFalse(LianshiNovelBible.isNoIssueReply("人物｜摘录｜这里对不上｜改法"))
    }

    @Test
    fun parseChapterNumbers() {
        assertEquals(3, LianshiNovelBible.parseChapterNo("第3章"))
        assertEquals(12, LianshiNovelBible.parseChapterNo("第 12 章"))
        assertEquals(3, LianshiNovelBible.parseChapterNo("第三章"))
        assertEquals(12, LianshiNovelBible.parseChapterNo("第十二章"))
        assertEquals(20, LianshiNovelBible.parseChapterNo("第二十章"))
        assertEquals(5, LianshiNovelBible.parseChapterNo("5"))
        assertNull(LianshiNovelBible.parseChapterNo("随便"))
        assertNull(LianshiNovelBible.parseChapterNo(""))
    }

    // ---------- 界面接线（静态检查） ----------

    @Test
    fun bibleFilesManifestAndWiring() {
        listOf(
            "LianshiNovelBible.kt", "LianshiNovelBibleActivity.kt", "LianshiNovelCheckUi.kt",
            "LianshiNovelV2.kt", "LianshiNovelErrorsActivity.kt", "LianshiNovelPromptsActivity.kt"
        ).forEach { assertTrue("缺文件 $it", exists("$mainSrc/$it")) }

        val manifest = src("app/src/main/AndroidManifest.xml")
        listOf(
            "LianshiNovelBibleActivity", "LianshiNovelErrorsActivity", "LianshiNovelPromptsActivity",
            "LianshiVisualPromptsActivity"
        ).forEach { assertTrue("清单缺 $it", manifest.contains("android:name=\".ui.lianshi.$it\"")) }
        // 新页面都是非导出、只在莲师模块下
        assertTrue(manifest.contains("android:name=\".ui.lianshi.LianshiNovelBibleActivity\""))

        // 写作页（v2）：写本章 / 提要点 / 查；提示词可改；写后自动查本章 + 每 5 章自动大检查
        val write = src("$mainSrc/LianshiNovelWriteActivity.kt")
        listOf("写本章", "提要点", "查", "查这一章", "大检查（已写的最近 5 章）",
            "上一章还没提要点", "仍要写", "提示词", "恢复上一版",
            "LianshiNovelV2.buildWritePrompt", "LianshiNovelV2.buildPointPrompt",
            "LianshiNovelV2.buildCheckPrompt", "LianshiNovelV2.buildBigCheckPrompt",
            "LianshiNovelBible.parseIssues", "LianshiNovelV2.parseRuleSuggestions",
            "LianshiNovelStore.recordErrors", "runBigCheck", "shouldAutoBigCheck",
            "runCheckChapter", "startAiWriteWhole", "startPoint", "startCheckMenu",
            "LianshiNovelPromptsActivity", "LianshiNovelCheckUi.show",
            "selectQuote", "EXTRA_LOCATE_QUOTE", "lockAiButtons", "askStream", "askLong",
            "maxTokens = 4096").forEach {
            assertTrue("写作页缺 $it", write.contains(it))
        }
        listOf("AI 写这一章", "AI 改这段", "再检查", "AI 改这句", "AI 续写", "AI 润色", "AI 记账",
            "startAiRewriteParagraph", "rewritePrompt", "paragraphRangeAt", "checkPrompt",
            "ledgerExtractPrompt", "parseLedgerCandidates", "readLedger", "readNotes",
            "mergeLedger", "saveLedger", "runCheckAndMaybeLedger", "autoLedger", "onUndoLedger",
            "startAiRewriteAt", "sentenceRangeAt", "polishPrompt", "EXTRA_AUTO_WRITE",
            "startAiContinue", "startAiPolish").forEach {
            assertFalse("写作页不该再有 $it", write.contains(it))
        }

        // 章节页：填分层 / 记错本 / 提示词 三个入口 + 章节列表；不再有设定库/大检查/检查逻辑
        val chapters = src("$mainSrc/LianshiNovelChaptersActivity.kt")
        listOf("填分层", "记错本", "提示词", "LianshiNovelBibleActivity", "LianshiNovelErrorsActivity",
            "LianshiNovelPromptsActivity", "readRules", "readErrors", "updateChapterInfo",
            "addChapter", "新建章节", "这一章要讲什么", "chapterPoint").forEach {
            assertTrue("章节页缺 $it", chapters.contains(it))
        }
        listOf("设定库", "大检查", "runBigCheck", "bigCheckPrompt", "parseRuleSuggestions",
            "checkEmptyNote", "askLong", "LianshiNovelCheckUi", "recentWrittenChapters",
            "allContents", "parseIssues", "parseChapterNo").forEach {
            assertFalse("章节页不该再有 $it", chapters.contains(it))
        }

        // 填分层页（总原则本）：类型 + 从第几章起生效 + 效果统计 + 恢复上一版
        val bible = src("$mainSrc/LianshiNovelBibleActivity.kt")
        listOf("填分层", "总原则", "针对哪类错", "从第几章起生效", "ruleEffect", "恢复上一版",
            "saveRules", "restoreRulesPrev", "readRules", "RULE_TYPES", "MAX_RULES").forEach {
            assertTrue("填分层页缺 $it", bible.contains(it))
        }
        listOf("已确认设定", "写作规则", "LEDGER_TYPES", "MAX_NOTES", "saveLedger", "saveNotes",
            "editLedger", "editNote", "作者手记").forEach {
            assertFalse("填分层页不该再有 $it", bible.contains(it))
        }

        // 结果弹窗：勾选候选总原则（新增/改/删/并）后一次「采纳所选」
        val ui = src("$mainSrc/LianshiNovelCheckUi.kt")
        listOf("采纳所选", "applySuggestions", "RuleSuggestion", "CheckBox", "readRules", "saveRules",
            "MAX_RULES", "rawNote").forEach { assertTrue("结果弹窗缺 $it", ui.contains(it)) }
        listOf("addNote", "手记满了", "onUndoLedger", "autoLedgerNote", "adoptNotes", "撤销自动记账").forEach {
            assertFalse("结果弹窗不该再有 $it", ui.contains(it))
        }

        // 存储：总原则/错题/提示词 + 各自的上一版都备份；旧 ledger/notes 保留不删
        val store = src("$mainSrc/LianshiNovelStore.kt")
        listOf("ledger.txt", "notes.txt", "rules.txt", "rules.prev.txt", "errors.txt",
            "prompts.txt", "prompts.prev.txt", "readRules", "saveRules", "restoreRulesPrev",
            "readErrors", "saveErrors", "recordErrors", "readPrompts", "savePrompts",
            "restorePromptsPrev", "promptOf").forEach {
            assertTrue("Store 缺 $it", store.contains(it))
        }

        // 长请求统一走流式收集 + 4096 输出额度（思考型模型不再把 1600 额度耗光）
        val api = src("$mainSrc/LianshiBrainApi.kt")
        listOf("fun askLong(", "maxTokens: Int = 4096", "askStream").forEach {
            assertTrue("BrainApi 缺 $it", api.contains(it))
        }
    }
}
