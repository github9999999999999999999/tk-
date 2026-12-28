package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 写小说：最小版纯逻辑（存储编解码 / 章节要点 / 写章与改段提示词 / 结果清洗）+ 界面接线静态检查。 */
class LianshiNovelTest {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private fun src(path: String) = File(root, path).readText()
    private fun exists(path: String) = File(root, path).exists()
    private val mainSrc = "app/src/main/java/com/bob/chengzi/ui/lianshi"

    // ---------- 编解码 ----------

    @Test
    fun metaCodecRoundTrip() {
        val n = LianshiNovelLogic.Novel(
            id = "n3", title = "剑破苍穹", genre = "都市修仙",
            premise = "外卖员捡到一把会说话的剑。\n第二行\t带制表符\\反斜杠",
            characters = "主角名：林清｜身份：外卖员\n配角：老剑灵",
            style = "轻松幽默、对话多", createdAt = 100L, updatedAt = 200L
        )
        val text = LianshiNovelLogic.encodeMeta(n)
        val back = LianshiNovelLogic.parseMeta("n3", text)
        assertNotNull(back)
        assertEquals(n.title, back!!.title)
        assertEquals(n.genre, back.genre)
        assertEquals(n.premise, back.premise)
        assertEquals(n.characters, back.characters)
        assertEquals(n.style, back.style)
        assertEquals(100L, back.createdAt)
        assertEquals(200L, back.updatedAt)
        assertNull(LianshiNovelLogic.parseMeta("n1", ""))
        assertNull(LianshiNovelLogic.parseMeta("n1", "v\t1\ngenre\t修仙\n")) // 没书名不算
        // 脏数据不崩
        val dirty = LianshiNovelLogic.parseMeta("n2", "title\t测试\ncreatedAt\tabc\nunknown\t1\n空行后面没tab")
        assertNotNull(dirty)
        assertEquals(0L, dirty!!.createdAt)
        // 旧小说的 genre/style 不存在时默认为空
        val plain = LianshiNovelLogic.parseMeta("n4", "v\t1\ntitle\t只有书名\npremise\t一句话\ncharacters\t林清")
        assertNotNull(plain)
        assertEquals("", plain!!.genre)
        assertEquals("", plain.style)
        assertEquals("一句话", plain.premise)
    }

    @Test
    fun chaptersAndOutlineCodec() {
        val chapters = listOf(
            LianshiNovelLogic.ChapterRef("c1", "第1章 雨夜来客", 11L, "捡到一把会说话的剑"),
            LianshiNovelLogic.ChapterRef("c2", "第2章\t带制表符", 22L, "要点带\n换行和\t制表符")
        )
        val back = LianshiNovelLogic.parseChapters(LianshiNovelLogic.encodeChapters(chapters))
        assertEquals(chapters, back)
        // 兼容旧版三列（没有要点）
        val legacy = LianshiNovelLogic.parseChapters("c1\t旧章\t123")
        assertEquals(1, legacy.size)
        assertEquals("旧章", legacy[0].title)
        assertEquals("", legacy[0].summary)
        // 重复 id 去重、坏行跳过、空标题兜底
        val parsed = LianshiNovelLogic.parseChapters("c1\t一\nc1\t重复\n坏行只有一列没\t\n\t空id\t5\nc3\t\t7")
        assertEquals(listOf("c1", "c3"), parsed.map { it.id })
        assertEquals("未命名章节", parsed[1].title)
        assertEquals("", parsed[1].summary)

        val outline = listOf(
            LianshiNovelLogic.OutlineItem("第1章 雨夜来客", "主角捡到剑\n还认识了一个人"),
            LianshiNovelLogic.OutlineItem("第2章 试剑", "")
        )
        assertEquals(outline, LianshiNovelLogic.parseOutline(LianshiNovelLogic.encodeOutline(outline)))
        assertTrue(LianshiNovelLogic.parseOutline("").isEmpty())
        assertTrue(LianshiNovelLogic.parseOutline(null).isEmpty())
    }

    @Test
    fun chapterPointPrefersOwnSummaryThenLegacyOutline() {
        val n = LianshiNovelLogic.Novel(
            id = "n1", title = "书",
            outline = listOf(
                LianshiNovelLogic.OutlineItem("第1章", "旧大纲要点一"),
                LianshiNovelLogic.OutlineItem("第2章", "旧大纲要点二"),
                LianshiNovelLogic.OutlineItem("第3章", "旧大纲要点三")
            ),
            chapters = listOf(
                LianshiNovelLogic.ChapterRef("c1", "第1章", 1L, "章节自己写的要点"),
                LianshiNovelLogic.ChapterRef("c2", "第2章", 2L, ""),
                LianshiNovelLogic.ChapterRef("c3", "第3章", 3L, "")
            )
        )
        assertEquals("章节自己写的要点", LianshiNovelLogic.chapterPoint(n, 0))
        assertEquals("旧大纲要点二", LianshiNovelLogic.chapterPoint(n, 1))
        assertEquals("", LianshiNovelLogic.chapterPoint(n, 5))
    }

    @Test
    fun idsAndCountsAndExport() {
        assertEquals("n1", LianshiNovelLogic.nextNovelId(emptyList()))
        assertEquals("n4", LianshiNovelLogic.nextNovelId(listOf("n1", "n3", "坏")))
        assertEquals("c6", LianshiNovelLogic.nextChapterId(listOf("c2", "c5")))
        assertEquals("第3章", LianshiNovelLogic.defaultChapterTitle(listOf("第1章", "第2章")))
        assertEquals("第4章", LianshiNovelLogic.defaultChapterTitle(listOf("第3章", "第2章"))) // 撞名顺延
        assertEquals(6, LianshiNovelLogic.wordCount("你好 世界\n一 二"))
        assertEquals(0, LianshiNovelLogic.wordCount(null))

        // 旧小说（有题材/大纲）导出保持原样
        val novel = LianshiNovelLogic.Novel(
            id = "n1", title = "剑破苍穹", genre = "都市修仙", premise = "一句话",
            characters = "林清｜外卖员", style = "轻松", createdAt = 1, updatedAt = 2,
            outline = listOf(LianshiNovelLogic.OutlineItem("第1章 起点", "捡到剑")),
            chapters = listOf(
                LianshiNovelLogic.ChapterRef("c1", "第1章 起点", 1),
                LianshiNovelLogic.ChapterRef("c2", "第2章 风波", 2)
            )
        )
        val txt = LianshiNovelLogic.exportText(novel, mapOf("c1" to "正文一", "c2" to "正文二"))
        assertTrue(txt.startsWith("剑破苍穹"))
        assertTrue(txt.contains("题材：都市修仙"))
        assertTrue(txt.contains("【大纲】"))
        assertTrue(txt.contains("第1章 起点"))
        assertTrue(txt.contains("正文一") && txt.contains("正文二"))
        assertTrue(txt.indexOf("第1章 起点\n\n正文一") > 0)
        assertEquals("剑破苍穹.txt", LianshiNovelLogic.exportFileName("剑破苍穹"))
        assertEquals("a_b_c.txt", LianshiNovelLogic.exportFileName("a/b:c"))
        assertEquals("未命名小说.txt", LianshiNovelLogic.exportFileName("  ..  "))

        // 新小说（只有三样）导出不出现题材/文风/大纲
        val fresh = LianshiNovelLogic.Novel(
            id = "n2", title = "新书", premise = "一句话简介", characters = "林清",
            chapters = listOf(LianshiNovelLogic.ChapterRef("c1", "第1章", 1L, "要点"))
        )
        val freshTxt = LianshiNovelLogic.exportText(fresh, mapOf("c1" to "新正文"))
        assertTrue(freshTxt.contains("新书") && freshTxt.contains("一句话简介") && freshTxt.contains("新正文"))
        assertFalse(freshTxt.contains("题材："))
        assertFalse(freshTxt.contains("文风："))
        assertFalse(freshTxt.contains("【大纲】"))
    }

    // ---------- 提示词 ----------

    @Test
    fun contextBlockMinimalAndLegacyCompatible() {
        val fresh = LianshiNovelAi.contextBlock(LianshiNovelAi.draftOf("剑破苍穹", "外卖员捡到剑", "林清｜外卖员"))
        assertTrue(fresh.contains("书名：剑破苍穹"))
        assertTrue(fresh.contains("一句话简介：外卖员捡到剑"))
        assertTrue(fresh.contains("人物设定：林清｜外卖员"))
        assertFalse(fresh.contains("题材："))
        assertFalse(fresh.contains("文风要求："))

        val legacy = LianshiNovelAi.contextBlock(
            LianshiNovelAi.Draft(title = "旧书", premise = "旧简介", characters = "旧人物", genre = "都市修仙", style = "轻松幽默")
        )
        assertTrue(legacy.contains("题材：都市修仙"))
        assertTrue(legacy.contains("文风要求：轻松幽默"))

        val empty = LianshiNovelAi.contextBlock(LianshiNovelAi.Draft())
        assertTrue(empty.contains("还没定"))
    }

    private fun sampleNovel() = LianshiNovelLogic.Novel(
        id = "n1", title = "剑破苍穹", premise = "外卖员捡到剑", characters = "林清｜外卖员",
        chapters = listOf(
            LianshiNovelLogic.ChapterRef("c1", "第1章 起点", 1L, "捡到剑"),
            LianshiNovelLogic.ChapterRef("c2", "第2章 试剑", 2L, "劈石头"),
            LianshiNovelLogic.ChapterRef("c3", "第3章 仇家", 3L, "第一次用剑")
        )
    )

    @Test
    fun chapterPromptCarriesContextAndPoints() {
        val novel = sampleNovel()
        val ledger = listOf(LianshiNovelBible.LedgerEntry("人物", "林清", "总穿蓝外套", "第1章"))
        val notes = listOf("每章主要对话不超过 3 人")
        val p = LianshiNovelAi.chapterPrompt(novel, 1, prevTail = "上一章最后一句", ledger = ledger, notes = notes)
        assertTrue(p.contains("剑破苍穹"))
        assertTrue(p.contains("写作规则"))
        assertTrue(p.contains("每章主要对话不超过 3 人"))
        assertTrue(p.contains("设定账本"))
        assertTrue(p.contains("林清｜总穿蓝外套｜首现：第1章"))
        assertTrue(p.contains("第 2 章 / 共 3 章"))
        assertTrue(p.contains("▶ 第2章 试剑：劈石头"))
        assertTrue(p.contains("【本章】第2章 试剑：劈石头"))
        assertTrue(p.contains("上一章最后一句"))
        assertTrue(p.contains("1500～2500"))
        assertTrue(p.contains("不要写章节标题"))
        // 不传账本/规则时不带这两块
        val bare = LianshiNovelAi.chapterPrompt(novel, 1, prevTail = "")
        assertFalse(bare.contains("【设定账本"))
        assertFalse(bare.contains("【写作规则（"))
        // 没有任何章节时也不崩
        val noChapters = novel.copy(chapters = emptyList())
        val np = LianshiNovelAi.chapterPrompt(noChapters, 0, prevTail = "")
        assertTrue(np.contains("还没有章节要点"))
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
    }

    @Test
    fun cleanBodyStripsFencesAndPreamble() {
        val raw = "```\n好的，以下是正文：\n\n雨下得很大。\n林清站在楼下。\n```"
        val cleaned = LianshiNovelAi.cleanBody(raw)
        assertEquals("雨下得很大。\n林清站在楼下。", cleaned)
        assertEquals("", LianshiNovelAi.cleanBody(null))
        // 正文里本来就有冒号的句子不能被当寒暄删掉
        val keep = LianshiNovelAi.cleanBody("他说：别动。\n然后跑了。")
        assertTrue(keep.startsWith("他说：别动。"))
    }

    // ---------- 入口与接线（静态检查） ----------

    @Test
    fun homeEntryWiredBelowPrice() {
        assertEquals(listOf("AI漫画", "写小说", "AI出图"), LianshiHomeSpec.homeEntriesRow2())
        assertEquals(20, LianshiHomeSpec.iconTypeFor("写小说"))
        assertEquals(21, LianshiHomeSpec.iconTypeFor("AI漫画"))
        assertEquals(22, LianshiHomeSpec.iconTypeFor("AI出图"))
        assertEquals(LianshiLogic.Target.NOVEL, LianshiLogic.targetFor("写小说"))
        assertEquals(LianshiLogic.Target.COMIC, LianshiLogic.targetFor("AI漫画"))
        assertEquals(LianshiLogic.Target.STORYBOARD, LianshiLogic.targetFor("AI出图"))
        // 第一行三入口不动
        assertEquals(listOf("比价", "金钱鼠", "健康"), LianshiHomeSpec.homeEntries())

        val home = src("$mainSrc/LianshiHomeActivity.kt")
        assertTrue(home.contains("homeEntriesRow2()"))
        assertTrue(home.contains("LianshiNovelActivity::class.java"))
        assertTrue(home.contains("LianshiVisualListActivity::class.java"))
        // 比价正下方：第二行在 entryRow 之后、留白之前，三个入口均分
        val row1 = home.indexOf("entryRow(LianshiHomeSpec.homeEntries()")
        val row2 = home.indexOf("entryRow(LianshiHomeSpec.homeEntriesRow2(), LianshiHomeSpec.ENTRY_ROW2_TOP_DP)")
        val spacer = home.indexOf("View(this), lp(0, 1)")
        assertTrue("第二行要在第一行之后", row1 in 0 until row2 && row2 < spacer)

        val icon = src("$mainSrc/ModeIconView.java")
        assertTrue(icon.contains("type == 20"))
        assertTrue(icon.contains("type == 21"))
        assertTrue(icon.contains("type == 22"))
        assertTrue(icon.contains("写小说"))
    }

    @Test
    fun minimalNewPageHasOnlyThreeFieldsAndNoAiCandidates() {
        val newPage = src("$mainSrc/LianshiNovelNewActivity.kt")
        listOf("书名（必填）", "一句话简介", "人物设定", "创建小说", "createNovel").forEach {
            assertTrue("新建页缺 $it", newPage.contains(it))
        }
        // 砍掉的候选、模糊、妄想、题材、文风、已填入 bug 都不在
        listOf("AI 帮我想", "换一批", "模糊", "妄想", "candBox", "brainstorm", "Mode.", "poolDesc",
            "已填入", "genreBlock", "styleBlock", "题材", "文风").forEach {
            assertFalse("新建页不该再有 $it", newPage.contains(it))
        }
        // 新建页只建三栏（类声明不算）
        assertEquals(3, Regex("""FieldBlock\("[^"]+"""").findAll(newPage).count())
        assertFalse(newPage.contains("LianshiNovelPinyin"))
        // 拼音表源码与资源已删除
        assertFalse(exists("$mainSrc/LianshiNovelPinyin.kt"))
        assertFalse(exists("app/src/main/assets/novel_pinyin.txt"))
        val store = src("$mainSrc/LianshiNovelStore.kt")
        assertFalse(store.contains("pinyin"))
        val ai = src("$mainSrc/LianshiNovelAi.kt")
        listOf("brainstorm", "parseCandidates", "polishPrompt", "outlinePrompt", "continueMode", "CANDIDATES").forEach {
            assertFalse("Ai 里不该再有 $it", ai.contains(it))
        }
    }

    @Test
    fun novelScreensAndAiWiring() {
        val files = listOf(
            "LianshiNovelLogic.kt", "LianshiNovelStore.kt", "LianshiNovelAi.kt",
            "LianshiNovelActivity.kt", "LianshiNovelNewActivity.kt",
            "LianshiNovelChaptersActivity.kt", "LianshiNovelWriteActivity.kt"
        )
        files.forEach { assertTrue("缺文件 $it", exists("$mainSrc/$it")) }

        val manifest = src("app/src/main/AndroidManifest.xml")
        listOf(
            "LianshiNovelActivity", "LianshiNovelNewActivity",
            "LianshiNovelChaptersActivity", "LianshiNovelWriteActivity"
        ).forEach { assertTrue("清单缺 $it", manifest.contains("$it")) }

        // 私有目录存储，不碰阅读书架数据库
        val store = src("$mainSrc/LianshiNovelStore.kt")
        assertTrue(store.contains("novels"))
        assertFalse(store.contains("ReadBookActivity"))
        assertFalse(store.contains("appDb"))
        assertFalse(store.contains("bookDao"))

        // 我的小说：列出 + 新建 + 长按改名/导出/删除
        val shelf = src("$mainSrc/LianshiNovelActivity.kt")
        assertTrue(shelf.contains("＋ 新建小说"))
        assertTrue(shelf.contains("setOnLongClickListener"))
        assertTrue(shelf.contains("改名") && shelf.contains("导出 TXT") && shelf.contains("删除小说"))
        assertTrue(shelf.contains("ACTION_CREATE_DOCUMENT"))

        // 章节页（v2）：只有 填分层 / 记错本 / 提示词 + 章节列表（标题 + 要点）；没有设定库/大检查/独立大纲
        val chapters = src("$mainSrc/LianshiNovelChaptersActivity.kt")
        listOf("填分层", "记错本", "提示词", "LianshiNovelBibleActivity", "LianshiNovelErrorsActivity",
            "LianshiNovelPromptsActivity", "readRules", "readErrors",
            "updateChapterInfo", "addChapter", "chapterPoint",
            "新建章节", "这一章要讲什么").forEach {
            assertTrue("章节页缺 $it", chapters.contains(it))
        }
        listOf("设定库", "大检查", "runBigCheck", "bigCheckPrompt", "parseRuleSuggestions",
            "checkEmptyNote", "askLong", "LianshiNovelCheckUi", "recentWrittenChapters", "allContents",
            "aiGenerateOutline", "runGenerateOutline", "buildChaptersFromOutline", "outlinePrompt",
            "outlineBox", "outlineHead", "saveOutline", "parseOutline").forEach {
            assertFalse("章节页不该再有 $it", chapters.contains(it))
        }

        // 写作页（v2）：一行 3 个按钮（写本章/提要点/查）+ 写后自动查本章 + 每 5 章自动大检查
        val write = src("$mainSrc/LianshiNovelWriteActivity.kt")
        listOf("写本章", "提要点", "查", "恢复上一版", "提示词", "askStream", "\"停止\"",
            "backupPrev = true", "buildWritePrompt", "buildPointPrompt", "buildCheckPrompt",
            "buildBigCheckPrompt", "runCheckChapter", "runBigCheck", "shouldAutoBigCheck",
            "parseRuleSuggestions", "recordErrors", "LianshiNovelCheckUi.show",
            "selectQuote", "EXTRA_LOCATE_QUOTE", "lockAiButtons", "askLong",
            "setOnScrollChangeListener", "isVerticalScrollBarEnabled = true",
            "outlineExpanded", "本章要点").forEach {
            assertTrue("写作页缺 $it", write.contains(it))
        }
        listOf("AI 写这一章", "AI 改这段", "再检查", "AI 改这句", "AI 续写", "AI 润色", "AI 记账",
            "nextBtn", "continueBtn", "polishBtn", "secondBar", "sentenceRangeAt",
            "polishPrompt", "goNextChapter", "EXTRA_AUTO_WRITE", "startAiContinue", "startAiPolish",
            "rewritePrompt", "paragraphRangeAt", "runCheckAndMaybeLedger", "autoLedger",
            "ledgerExtractPrompt", "parseLedgerCandidates", "mergeLedger", "saveLedger",
            "readLedger", "readNotes", "onUndoLedger").forEach {
            assertFalse("写作页不该再有 $it", write.contains(it))
        }

        // 模型复用知识大脑那一套；没配要给引导（章节页不再直接调模型，写作页仍用）
        assertFalse(chapters.contains("needModel("))
        assertTrue(write.contains("needModel("))
        assertTrue(src("$mainSrc/LianshiNovelNewActivity.kt").contains("LianshiBrainModelsActivity"))
    }
}
