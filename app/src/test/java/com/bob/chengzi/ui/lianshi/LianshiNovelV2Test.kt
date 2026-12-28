package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 写小说 v2（五按钮 · 闭环 + 自进化）纯逻辑：
 * 总原则编解码/生效章、要点块、四个提示词模板、候选原则解析与采纳、
 * 错题本去重/统计/效果、每 5 章自动大检查；以及漫画文字带、视频提示词可改的接线检查。
 */
class LianshiNovelV2Test {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private fun src(path: String) = File(root, path).readText()
    private fun exists(path: String) = File(root, path).exists()
    private val mainSrc = "app/src/main/java/com/bob/chengzi/ui/lianshi"

    private fun rule(id: String, type: String = "人物", from: Int = 1, text: String = "原则$id") =
        LianshiNovelV2.Rule(id, type, from, text, 0L)

    private fun novel() = LianshiNovelLogic.Novel(
        id = "n1", title = "剑破苍穹", premise = "外卖员捡到一把会说话的剑",
        characters = "林清｜外卖员",
        chapters = listOf(
            LianshiNovelLogic.ChapterRef("c1", "第1章 起点", 1L, "捡到剑"),
            LianshiNovelLogic.ChapterRef("c2", "第2章 试剑", 2L, "劈石头"),
            LianshiNovelLogic.ChapterRef("c3", "第3章 仇家", 3L, "第一次用剑")
        )
    )

    // ---------- 总原则：编解码 / 迁移 / 生效章 ----------

    @Test
    fun rulesCodecRoundTripAndMigrateNotes() {
        val list = listOf(
            LianshiNovelV2.Rule("r1", "人物", 1, "主角每次出场先写衣服颜色", 11L),
            LianshiNovelV2.Rule("r2", "角色", 4, "场景切换前\n先交代地点", 22L)
        )
        val back = LianshiNovelV2.parseRules(LianshiNovelV2.encodeRules(list))
        assertEquals(2, back.size)
        assertEquals("r1", back[0].id)
        assertEquals("人物", back[0].type)
        assertEquals(1, back[0].fromChapter)
        assertEquals(11L, back[0].createdAt)
        assertEquals("主角每次出场先写衣服颜色", back[0].text)
        assertEquals("人物", back[1].type) // 「角色」归一成「人物」
        assertEquals(4, back[1].fromChapter)
        assertEquals("场景切换前 先交代地点", back[1].text) // 换行压成空格
        assertEquals(22L, back[1].createdAt)

        // 容错：只有一行纯文字的老数据
        val loose = LianshiNovelV2.parseRules("只写一句话的老规则\n\n")
        assertEquals(1, loose.size)
        assertEquals("其他", loose[0].type)
        assertEquals(1, loose[0].fromChapter)
        assertTrue(LianshiNovelV2.parseRules(null).isEmpty())

        // 旧 notes.txt 迁移成总原则（类型=其他，第 1 章起），空行丢掉
        val migrated = LianshiNovelV2.rulesFromNotes(listOf("先写地点", "  ", "别改人名"))
        assertEquals(2, migrated.size)
        assertEquals("先写地点", migrated[0].text)
        assertEquals("别改人名", migrated[1].text)
        migrated.forEach {
            assertEquals("其他", it.type)
            assertEquals(1, it.fromChapter)
        }

        assertEquals("r3", LianshiNovelV2.nextRuleId(listOf(rule("r1"), rule("r2"))))
        assertEquals("r1", LianshiNovelV2.nextRuleId(emptyList()))
        assertEquals("时间", LianshiNovelV2.normalizeType("时间线"))
        assertEquals("其他", LianshiNovelV2.normalizeType("乱写的"))
    }

    @Test
    fun activeRulesOnlyCarryEffectiveOnes() {
        val rules = listOf(
            rule("r1", "人物", 1, "A"),
            rule("r2", "地点", 5, "B"),
            rule("r3", "伏笔", 8, "C")
        )
        assertEquals(1, LianshiNovelV2.activeRules(rules, 4).size)
        assertEquals(2, LianshiNovelV2.activeRules(rules, 5).size)
        assertEquals(3, LianshiNovelV2.activeRules(rules, 8).size)

        val b4 = LianshiNovelV2.rulesBlock(rules, 4)
        assertTrue(b4.contains("1. [人物] A"))
        assertFalse(b4.contains("B"))
        val b8 = LianshiNovelV2.rulesBlock(rules, 8)
        assertTrue(b8.contains("1. [人物] A"))
        assertTrue(b8.contains("2. [地点] B"))
        assertTrue(b8.contains("3. [伏笔] C"))
        assertTrue(LianshiNovelV2.rulesBlock(emptyList(), 1).contains("还没有总原则"))
    }

    @Test
    fun pointsBlockCarriesAllPreviousChapters() {
        val n = novel()
        val p = LianshiNovelV2.pointsBlock(n, 2)
        assertTrue(p.contains("第1章 第1章 起点：捡到剑"))
        assertTrue(p.contains("第2章 第2章 试剑：劈石头"))
        assertFalse(p.contains("第3章"))

        // 没提要点的也带上并标出来
        val n2 = n.copy(chapters = listOf(LianshiNovelLogic.ChapterRef("c1", "第1章 起点", 1L, "")))
        assertTrue(LianshiNovelV2.pointsBlock(n2, 1).contains("还没提要点"))
        assertTrue(LianshiNovelV2.pointsBlock(n, 0).contains("前面还没有章节"))

        val nearby = LianshiNovelV2.nearbyPoints(n, 2, 2)
        assertTrue(nearby.contains("第1章"))
        assertTrue(nearby.contains("第2章"))
        assertTrue(nearby.contains("第3章"))
    }

    // ---------- 四个提示词：占位符替换 / 规则与要点带上 ----------

    @Test
    fun promptBuildersReplacePlaceholdersAndCarryRulesAndPoints() {
        val n = novel()
        val rules = listOf(
            rule("r1", "人物", 1, "主角每次出场先写衣服颜色"),
            rule("r2", "地点", 3, "进新场景先写地点")
        )

        val w = LianshiNovelV2.buildWritePrompt(n, 1, "上一章结尾在这里", rules)
        assertTrue(w.contains("第 2 章 / 共 3 章"))
        assertTrue(w.contains("【本章】第2章 试剑：劈石头"))
        assertTrue(w.contains("1. [人物] 主角每次出场先写衣服颜色"))
        assertFalse(w.contains("进新场景先写地点")) // 第 3 章才生效，写第 2 章不带
        assertTrue(w.contains("第1章 第1章 起点：捡到剑"))
        assertTrue(w.contains("上一章结尾在这里"))
        assertTrue(w.contains("剑破苍穹"))
        assertFalse(w.contains("{{"))

        // 自定义写章提示词生效
        val cw = LianshiNovelV2.buildWritePrompt(n, 0, "", rules, "只写{{chapterTitle}}：{{chapterPoint}}")
        assertEquals("只写第1章 起点：捡到剑", cw)

        val pt = LianshiNovelV2.buildPointPrompt(n, 0, "这是第一章正文。")
        assertTrue(pt.contains("第 1 章：第1章 起点"))
        assertTrue(pt.contains("这是第一章正文。"))
        assertFalse(pt.contains("{{"))

        val c = LianshiNovelV2.buildCheckPrompt(n, 0, "这是第一章正文。", "", rules)
        assertTrue(c.contains("第 1 章 / 共 3 章"))
        assertTrue(c.contains("这是第一章正文。"))
        assertTrue(c.contains("任务：逐条列出硬伤"))
        assertTrue(c.contains("【建议规则】"))
        assertTrue(c.contains("动作｜类型｜原则编号｜内容"))
        assertFalse(c.contains("{{"))

        // 自定义检查提示词不写 {{issueInstruction}} 也会自动补固定格式
        val custom = LianshiNovelV2.buildCheckPrompt(
            n, 2, "第三章正文", "尾巴", rules, "只看衔接：第{{chapterNo}}章 {{text}}"
        )
        assertTrue(custom.startsWith("只看衔接：第3章 第三章正文"))
        assertTrue(custom.contains("任务：逐条列出硬伤"))
        assertTrue(custom.contains("【建议规则】"))
        assertFalse(custom.contains("{{"))

        val big = LianshiNovelV2.buildBigCheckPrompt(
            n,
            listOf(
                LianshiNovelBible.BigChapter(2, "第2章 试剑", "第二章正文"),
                LianshiNovelBible.BigChapter(3, "第3章 仇家", "第三章正文")
            ),
            rules
        )
        assertTrue(big.contains("第 2 章 到 第 3 章（全书共 3 章）"))
        assertTrue(big.contains("=== 第 2 章：第2章 试剑 ==="))
        assertTrue(big.contains("第三章正文"))
        assertTrue(big.contains("2. [地点] 进新场景先写地点"))
        assertTrue(big.contains("任务：逐条列出硬伤"))
        assertFalse(big.contains("{{"))
    }

    // ---------- 候选原则：解析（新增/改/删/并 + 旧格式） ----------

    @Test
    fun parseRuleSuggestionsSupportsAllActionsAndOldFormat() {
        val raw = """
            类型｜原文摘录｜问题｜怎么改
            人物｜张三穿蓝衣｜前面写红衣｜统一成蓝衣
            【建议规则】
            新增｜人物｜｜主角每次出场先写衣服颜色
            改｜地点｜2｜进客栈前先写清在哪个城
            删｜伏笔｜3｜
            并｜衔接｜4+5｜前后两章接上同一时间线
        """.trimIndent()
        val s = LianshiNovelV2.parseRuleSuggestions(raw, max = 10)
        assertEquals(4, s.size)
        assertEquals("新增", s[0].action)
        assertEquals("人物", s[0].type)
        assertTrue(s[0].targets.isEmpty())
        assertEquals("主角每次出场先写衣服颜色", s[0].text)
        assertEquals("改", s[1].action)
        assertEquals(listOf(2), s[1].targets)
        assertEquals("进客栈前先写清在哪个城", s[1].text)
        assertEquals("删", s[2].action)
        assertEquals(listOf(3), s[2].targets)
        assertEquals("", s[2].text)
        assertEquals("并", s[3].action)
        assertEquals(listOf(4, 5), s[3].targets)
        assertEquals("前后两章接上同一时间线", s[3].text)

        // 默认最多 3 条；可指定上限
        assertEquals(3, LianshiNovelV2.parseRuleSuggestions(raw).size)
        assertEquals(2, LianshiNovelV2.parseRuleSuggestions(raw, 2).size)
        // 没有【建议规则】段就不提建议
        assertTrue(LianshiNovelV2.parseRuleSuggestions("人物｜张三｜错｜改").isEmpty())
        // 兼容旧格式：只写一句话 = 新增 / 其他
        val old = LianshiNovelV2.parseRuleSuggestions("【建议规则】\n每次写新场景先交代地点\n无")
        assertEquals(1, old.size)
        assertEquals("新增", old[0].action)
        assertEquals("其他", old[0].type)
        assertEquals("每次写新场景先交代地点", old[0].text)
        // 删却没写编号 → 丢掉
        assertTrue(LianshiNovelV2.parseRuleSuggestions("【建议规则】\n删｜伏笔｜｜").isEmpty())
        assertTrue(LianshiNovelV2.parseRuleSuggestions(null).isEmpty())
    }

    // ---------- 采纳候选：新增 / 改 / 删 / 并 / 上限 ----------

    @Test
    fun applySuggestionsAddsChangesDeletesMergesAndRespectsLimit() {
        val base = listOf(
            rule("r1", "人物", 1, "先写衣服颜色"),
            rule("r2", "地点", 1, "先写地点"),
            rule("r3", "伏笔", 1, "伏笔要回收")
        )

        // 新增：从下一章起生效；重复内容跳过
        val a = LianshiNovelV2.applySuggestions(
            base,
            listOf(
                LianshiNovelV2.RuleSuggestion("新增", "衔接", emptyList(), "每章开头先接上一章结尾"),
                LianshiNovelV2.RuleSuggestion("新增", "衔接", emptyList(), "每章开头先接上一章结尾"),
                LianshiNovelV2.RuleSuggestion("新增", "人物", emptyList(), "先写衣服颜色")
            ),
            chapterNo = 4
        )
        assertEquals(1, a.added)
        assertEquals(2, a.skipped)
        assertEquals(4, a.rules.size)
        assertEquals(5, a.rules.last().fromChapter)
        assertEquals("衔接", a.rules.last().type)
        assertEquals("r4", a.rules.last().id)

        // 改：类型 + 内容改，生效章不变
        val c = LianshiNovelV2.applySuggestions(
            base,
            listOf(LianshiNovelV2.RuleSuggestion("改", "时间", listOf(2), "先写清日期再写地点")),
            chapterNo = 4
        )
        assertEquals(1, c.changed)
        assertEquals(0, c.added)
        assertEquals("时间", c.rules[1].type)
        assertEquals("先写清日期再写地点", c.rules[1].text)
        assertEquals(1, c.rules[1].fromChapter)

        // 删
        val d = LianshiNovelV2.applySuggestions(
            base,
            listOf(LianshiNovelV2.RuleSuggestion("删", "伏笔", listOf(3), "")),
            chapterNo = 4
        )
        assertEquals(1, d.deleted)
        assertEquals(2, d.rules.size)
        assertFalse(d.rules.any { it.id == "r3" })

        // 并：两条合成一条新的，从下一章起生效
        val m = LianshiNovelV2.applySuggestions(
            base,
            listOf(LianshiNovelV2.RuleSuggestion("并", "衔接", listOf(1, 3), "人物和伏笔都别断")),
            chapterNo = 4
        )
        assertEquals(1, m.merged)
        assertEquals(0, m.deleted)
        assertEquals(2, m.rules.size)
        assertTrue(m.rules.any { it.text == "人物和伏笔都别断" && it.fromChapter == 5 && it.type == "衔接" })
        assertFalse(m.rules.any { it.id == "r1" || it.id == "r3" })

        // 编号不对 / 内容空 → 跳过
        val bad = LianshiNovelV2.applySuggestions(
            base,
            listOf(
                LianshiNovelV2.RuleSuggestion("改", "人物", listOf(9), "x"),
                LianshiNovelV2.RuleSuggestion("删", "人物", listOf(0), "")
            ),
            chapterNo = 4
        )
        assertEquals(2, bad.skipped)
        assertEquals(3, bad.rules.size)

        // 上限 30
        val full = (1..30).map { rule("r$it", "人物", 1, "原则$it") }
        val over = LianshiNovelV2.applySuggestions(
            full,
            listOf(LianshiNovelV2.RuleSuggestion("新增", "人物", emptyList(), "第31条")),
            chapterNo = 4
        )
        assertEquals(0, over.added)
        assertEquals(1, over.skipped)
        assertEquals(30, over.rules.size)
    }

    // ---------- 错题本：编解码 / 去重 / 统计 / 原则效果 ----------

    @Test
    fun errorsBookDedupesCountsAndMeasuresEffect() {
        val list = listOf(
            LianshiNovelV2.ErrorItem(1, "人物", "张三穿红衣", "和上一章蓝衣对不上", "统一成蓝衣", 100L),
            LianshiNovelV2.ErrorItem(3, "人物", "他说\t不\n知道", "台词里带了制表符和换行", "改成一个自然段", 200L)
        )
        val back = LianshiNovelV2.parseErrors(LianshiNovelV2.encodeErrors(list))
        assertEquals(list, back)
        assertTrue(LianshiNovelV2.parseErrors(null).isEmpty())

        val issues = listOf(
            LianshiNovelBible.Issue("第1章", "人物", "张三穿红衣", "和上一章蓝衣对不上", "统一成蓝衣"),
            LianshiNovelBible.Issue("第1章", "角色", "张三穿红衣", "和上一章蓝衣对不上", "统一成蓝衣"),
            LianshiNovelBible.Issue("", "地点", "城外", "地点对不上", "改成城里"),
            LianshiNovelBible.Issue("第2章", "人物", "x", "新问题", "新改法")
        )
        val (merged, added) = LianshiNovelV2.addErrors(list, fallbackChapterNo = 2, issues = issues, now = 300L)
        assertEquals(2, added) // 已记过的、同批重复的跳过；没章号的按 fallback 章号记
        assertEquals(4, merged.size)
        assertTrue(merged.any { it.type == "地点" && it.chapterNo == 2 && it.issue == "地点对不上" })
        assertTrue(merged.any { it.type == "人物" && it.chapterNo == 2 && it.issue == "新问题" && it.at == 300L })

        val counts = LianshiNovelV2.typeCounts(merged)
        assertEquals(3, counts["人物"])
        assertEquals(1, counts["地点"])

        val r = rule("r1", "人物", 3, "主角先写衣服颜色")
        val errs = listOf(
            LianshiNovelV2.ErrorItem(1, "人物", "", "错", "", 0),
            LianshiNovelV2.ErrorItem(2, "人物", "", "错", "", 0),
            LianshiNovelV2.ErrorItem(3, "人物", "", "错", "", 0),
            LianshiNovelV2.ErrorItem(5, "人物", "", "错", "", 0),
            LianshiNovelV2.ErrorItem(4, "地点", "", "错", "", 0),
            LianshiNovelV2.ErrorItem(0, "人物", "", "错", "", 0)
        )
        assertEquals(2 to 2, LianshiNovelV2.ruleEffect(r, errs))
    }

    @Test
    fun autoBigCheckEveryFiveChaptersWithEnoughWritten() {
        assertTrue(LianshiNovelV2.shouldAutoBigCheck(5, 5))
        assertTrue(LianshiNovelV2.shouldAutoBigCheck(10, 9))
        assertFalse(LianshiNovelV2.shouldAutoBigCheck(5, 4))
        assertFalse(LianshiNovelV2.shouldAutoBigCheck(4, 10))
        assertFalse(LianshiNovelV2.shouldAutoBigCheck(6, 10))
        assertFalse(LianshiNovelV2.shouldAutoBigCheck(0, 10))
    }

    // ---------- 页面接线：小说提示词页 / 记错本页 ----------

    @Test
    fun novelPromptsAndErrorsPagesWiring() {
        val prompts = src("$mainSrc/LianshiNovelPromptsActivity.kt")
        listOf("PROMPT_KEYS", "readPrompts", "savePrompts", "restorePromptsPrev", "hasPromptsPrev",
            "defaultPrompt", "promptOf", "改提示词", "恢复默认", "恢复上一版", "promptHelp").forEach {
            assertTrue("小说提示词页缺 $it", prompts.contains(it))
        }

        val errors = src("$mainSrc/LianshiNovelErrorsActivity.kt")
        listOf("readErrors", "ruleEffect", "typeCounts", "EXTRA_LOCATE_QUOTE", "LianshiNovelWriteActivity",
            "按类统计", "总原则效果", "具体错题", "记错本").forEach {
            assertTrue("记错本页缺 $it", errors.contains(it))
        }
    }

    // ---------- 漫画气泡文字带 / 视频提示词可改 ----------

    @Test
    fun comicBubbleBandAndVideoPromptWiring() {
        // 漫画渲染：气泡画在每格顶部文字带，图片只画在文字带下方，不再压人物
        val renderer = src("$mainSrc/LianshiComicRenderer.kt")
        listOf("BAND_TOP", "BAND_BOTTOM", "MAX_BAND_RATIO", "bandH", "imgCell", "drawBubbleInBand",
            "canvas.clipRect(imgCell)").forEach { assertTrue("漫画渲染缺 $it", renderer.contains(it)) }

        val style = LianshiVisualLogic.style("guofeng")
        val panel = LianshiVisualLogic.Panel("男孩抬头看天", "男孩", "快看！", "中景")
        val cp = LianshiVisualLogic.buildComicPrompt(style, "男孩：短发、戴黑框眼镜", panel)
        assertTrue(cp.contains("男孩抬头看天"))
        assertTrue(cp.contains("男孩：短发、戴黑框眼镜"))
        assertTrue(cp.contains("头顶留出画面高度至少 1/5 的空白"))
        assertTrue(cp.contains("不要裁头"))
        assertTrue(cp.contains("不要画任何文字、对白气泡"))
        assertFalse(cp.contains("{{"))

        val shot = LianshiVisualLogic.Shot("近景", "缓推", "4", "男孩抬头看天", "快看！")
        val fp = LianshiVisualLogic.buildShotPrompt(style, "男孩：短发、戴黑框眼镜", shot)
        assertTrue(fp.contains("男孩抬头看天"))
        assertTrue(fp.contains("男孩：短发、戴黑框眼镜"))
        assertTrue(fp.contains("头顶留出画面高度至少 1/5 的空白"))
        assertTrue(fp.contains("不要裁头"))
        assertFalse(fp.contains("{{"))

        // 自定义首帧提示词生效
        val customFrame = LianshiVisualLogic.buildShotPrompt(style, "角色A", shot, "自定义：{{desc}}／{{chars}}")
        assertEquals("自定义：男孩抬头看天／角色A", customFrame)

        // 图生视频动作提示词
        val vp = LianshiVisualLogic.buildShotVideoPrompt(shot, "男孩：短发、戴黑框眼镜")
        assertTrue(vp.contains("时长 4 秒"))
        assertTrue(vp.contains("镜头缓推"))
        assertTrue(vp.contains("男孩抬头看天"))
        assertTrue(vp.contains("男孩：短发、戴黑框眼镜"))
        assertTrue(vp.contains("快看！"))
        assertFalse(vp.contains("{{"))
        assertEquals("只做男孩抬头看天", LianshiVisualLogic.buildShotVideoPrompt(shot, "", "只做{{desc}}"))

        // 拆镜 / 角色卡可改
        val dp = LianshiVisualLogic.buildShotDecomposePrompt("从前有座山", style, 8)
        assertTrue(dp.contains("国风彩漫"))
        assertTrue(dp.contains("从前有座山"))
        assertTrue(dp.contains("8"))
        assertFalse(dp.contains("{{"))
        assertEquals(
            "拆成 8 镜：从前有座山",
            LianshiVisualLogic.buildShotDecomposePrompt("从前有座山", style, 8, "拆成 {{maxShots}} 镜：{{source}}")
        )
        val ch = LianshiVisualLogic.buildShotCharsPrompt("男孩戴着黑框眼镜")
        assertTrue(ch.contains("男孩戴着黑框眼镜"))
        assertTrue(ch.contains("眼镜"))
        assertFalse(ch.contains("{{"))
        assertEquals("只要 原文", LianshiVisualLogic.buildShotCharsPrompt("原文", "只要 {{source}}"))

        // 四个提示词 key 都有默认内容 / 名称 / 说明
        assertEquals(4, LianshiVisualLogic.SHOT_PROMPT_KEYS.size)
        LianshiVisualLogic.SHOT_PROMPT_KEYS.forEach {
            assertTrue(LianshiVisualLogic.defaultShotPrompt(it).isNotBlank())
            assertTrue(LianshiVisualLogic.shotPromptName(it).isNotBlank())
        }
        assertTrue(LianshiVisualLogic.shotPromptHelp().contains("{{style}}"))

        val store = src("$mainSrc/LianshiVisualStore.kt")
        listOf("visual_prompts", "visual_prompts_prev", "readVisualPrompts", "saveVisualPrompts",
            "restoreVisualPromptsPrev", "visualPromptOf").forEach { assertTrue("视觉存储缺 $it", store.contains(it)) }

        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("LianshiVisualPromptsActivity"))
        assertTrue(exists("$mainSrc/LianshiVisualPromptsActivity.kt"))
        val promptsAct = src("$mainSrc/LianshiVisualPromptsActivity.kt")
        listOf("改提示词", "恢复默认", "恢复上一版", "saveVisualPrompts", "restoreVisualPromptsPrev",
            "readVisualPrompts", "SHOT_PROMPT_KEYS", "defaultShotPrompt").forEach {
            assertTrue("视频提示词页缺 $it", promptsAct.contains(it))
        }

        val sb = src("$mainSrc/LianshiStoryboardEditActivity.kt")
        listOf("复制首帧提示词", "复制视频提示词", "copyVideoPrompt", "buildShotPrompt",
            "buildShotVideoPrompt", "LianshiVisualPromptsActivity", "P_SHOT_FRAME", "P_SHOT_VIDEO",
            "图生视频请复制去视频工具做").forEach { assertTrue("分镜页缺 $it", sb.contains(it)) }

        val source = src("$mainSrc/LianshiVisualSourceActivity.kt")
        listOf("buildShotDecomposePrompt", "buildShotCharsPrompt", "LianshiVisualPromptsActivity",
            "P_SHOT_DECOMPOSE", "P_SHOT_CHARS").forEach { assertTrue("素材页缺 $it", source.contains(it)) }
    }
}
