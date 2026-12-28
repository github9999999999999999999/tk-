package com.bob.chengzi.ui.lianshi

import com.bob.chengzi.ui.lianshi.LianshiImageLogic.ImageConfig
import com.bob.chengzi.ui.lianshi.LianshiImageLogic.Ratio
import com.bob.chengzi.ui.lianshi.LianshiVisualLogic.Panel
import com.bob.chengzi.ui.lianshi.LianshiVisualLogic.Shot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LianshiVisualTest {

    @Test
    fun styles_uniqueIdsAndFallback() {
        val ids = LianshiVisualLogic.styles.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(LianshiVisualLogic.styles.size >= 6)
        assertTrue(LianshiVisualLogic.styles.all { it.name.isNotBlank() && it.prompt.isNotBlank() })
        assertEquals(LianshiVisualLogic.styles.first(), LianshiVisualLogic.style("不存在"))
        assertEquals("xieshi", LianshiVisualLogic.style("xieshi").id)
    }

    @Test
    fun panels_encodeParse_roundTrip() {
        val src = listOf(
            Panel("雨夜小巷，女孩撑伞回头", "小满", "小满：谁？", "中景"),
            Panel("特写铜铃", "", "旁白：铃声又响了。", "特写")
        )
        val encoded = LianshiVisualLogic.encodePanels(src)
        assertEquals(src, LianshiVisualLogic.parsePanels(encoded))
    }

    @Test
    fun panels_tabsAndNewlinesCleaned() {
        val encoded = LianshiVisualLogic.encodePanels(listOf(Panel("a\tb", "c\nd", "e", "f")))
        assertEquals(1, encoded.lines().size)
        assertEquals("a b", LianshiVisualLogic.parsePanels(encoded)[0].desc)
    }

    @Test
    fun panels_parse_badLinesSkipped() {
        val text = "只有一列\n\ndesc\tcast\n\tdesc\t\t\n正常画面\t甲\t台词\t近景"
        val out = LianshiVisualLogic.parsePanels(text)
        assertEquals(1, out.size)
        assertEquals("正常画面", out[0].desc)
        assertTrue(LianshiVisualLogic.parsePanels(null).isEmpty())
        assertTrue(LianshiVisualLogic.parsePanels("  ").isEmpty())
    }

    @Test
    fun shots_encodeParse_roundTripAndDurationMask() {
        val src = listOf(
            Shot("远景", "缓推", "4", "山门在晨雾里", "旁白：很多年后。"),
            Shot("特写", "固定镜头", "3", "少年睁眼", "")
        )
        val encoded = LianshiVisualLogic.encodeShots(src)
        assertEquals(src, LianshiVisualLogic.parseShots(encoded))
        val bad = "远景\t固定镜头\t九秒\t画面\t\n特写\t跟拍\t99秒\t画面二\t无"
        val parsed = LianshiVisualLogic.parseShots(bad)
        assertEquals(2, parsed.size)
        assertEquals("4", parsed[0].duration)
        assertEquals("30", parsed[1].duration)
    }

    @Test
    fun normalizeDuration_rules() {
        assertEquals("1", LianshiVisualLogic.normalizeDuration("0"))
        assertEquals("30", LianshiVisualLogic.normalizeDuration("120 秒"))
        assertEquals("6", LianshiVisualLogic.normalizeDuration("大约 6 秒"))
        assertEquals("4", LianshiVisualLogic.normalizeDuration("没有数字"))
        assertEquals("4", LianshiVisualLogic.normalizeDuration(""))
    }

    @Test
    fun decomposePrompts_includeStyleAndRules() {
        val style = LianshiVisualLogic.style("riman_color")
        val p1 = LianshiVisualLogic.decomposePanelsPrompt("从前有座山", style)
        assertTrue(p1.contains(style.name))
        assertTrue(p1.contains("从前有座山"))
        assertTrue(p1.contains("画面｜出场角色｜台词或旁白｜景别"))
        assertTrue(p1.contains("8 到 14 格"))
        val p2 = LianshiVisualLogic.decomposeShotsPrompt("从前有座山", style)
        assertTrue(p2.contains("景别｜运镜｜时长｜画面｜台词或旁白"))
        assertTrue(p2.contains("6 到 10 个镜头"))
        val chars = LianshiVisualLogic.charsPrompt("小明是个男孩")
        assertTrue(chars.contains("小明是个男孩"))
        assertTrue(chars.contains("名字："))
    }

    @Test
    fun decomposePrompts_sourceTruncated() {
        val long = "字".repeat(5000)
        val p = LianshiVisualLogic.decomposePanelsPrompt(long, LianshiVisualLogic.style("guofeng"))
        assertTrue(p.length < 3600)
        assertTrue(p.contains("字".repeat(3000)))
        assertTrue(!p.contains("字".repeat(3001)))
    }

    // ---------- AI 返回容错解析 ----------

    @Test
    fun parsePanelsFromAi_messyMarkdown() {
        val raw = """
            好的，下面是分格脚本：
            ```
            **1. 雨夜小巷，女孩撑伞｜小满, 阿青｜小满：谁？｜中景**
            第2格：| 铜铃特写 | 无 | 旁白：铃响了 | 特写 |
            |---|---|---|---|
            （3）山门推开｜老僧｜无｜远景
            这一行没有竖线要跳过
            ```
        """.trimIndent()
        val out = LianshiVisualLogic.parsePanelsFromAi(raw)
        assertEquals(3, out.size)
        assertEquals("雨夜小巷，女孩撑伞", out[0].desc)
        assertEquals("小满、阿青", out[0].cast)
        assertEquals("小满：谁？", out[0].line)
        assertEquals("中景", out[0].shot)
        assertEquals("铜铃特写", out[1].desc)
        assertEquals("", out[1].cast)
        assertEquals("旁白：铃响了", out[1].line)
        assertEquals("山门推开", out[2].desc)
        assertEquals("远景", out[2].shot)
    }

    @Test
    fun parsePanelsFromAi_limitAndBlank() {
        val raw = (1..30).joinToString("\n") { "画面$it｜甲｜无｜中景" }
        assertEquals(LianshiVisualLogic.MAX_PANELS, LianshiVisualLogic.parsePanelsFromAi(raw).size)
        assertEquals(2, LianshiVisualLogic.parsePanelsFromAi(raw, limit = 2).size)
        assertTrue(LianshiVisualLogic.parsePanelsFromAi(null).isEmpty())
        assertTrue(LianshiVisualLogic.parsePanelsFromAi("没有格式的内容").isEmpty())
    }

    @Test
    fun parseShotsFromAi_withExtraShotNoColumn() {
        val raw = """
            1. 镜1｜远景｜缓推｜4｜山门晨雾｜旁白：很多年后
            镜2 | 特写 | 固定镜头 | 3秒 | 少年睁眼 | 无
            2. 近景｜跟拍｜两秒｜女孩跑过｜小满：快走！
            表头 景别｜运镜｜时长｜画面｜台词
        """.trimIndent()
        val out = LianshiVisualLogic.parseShotsFromAi(raw)
        assertEquals(3, out.size)
        assertEquals(Shot("远景", "缓推", "4", "山门晨雾", "旁白：很多年后"), out[0])
        assertEquals("特写", out[1].shot)
        assertEquals("3", out[1].duration)
        assertEquals("", out[1].line)
        assertEquals("近景", out[2].shot)
        assertEquals("4", out[2].duration)
        assertEquals("小满：快走！", out[2].line)
    }

    @Test
    fun parseCharacters_formatsAndNoise() {
        val raw = """
            好的，以下是角色设定：
            【角色】
            **小满：女，十六岁，黑长直，杏眼，青布衣，腰间铜铃**
            阿青｜男，十八岁，短寸头，高个，灰布短打
            主要角色如下
            角色如下：
            老僧：男，七十岁，白眉长须，袈裟，手持木杖
        """.trimIndent()
        val out = LianshiVisualLogic.parseCharacters(raw)
        assertEquals(3, out.size)
        assertEquals("小满：女，十六岁，黑长直，杏眼，青布衣，腰间铜铃", out[0])
        assertEquals("阿青：男，十八岁，短寸头，高个，灰布短打", out[1])
        assertTrue(out[2].startsWith("老僧："))
        assertTrue(LianshiVisualLogic.parseCharacters("").isEmpty())
    }

    // ---------- 出图提示词 ----------

    @Test
    fun buildComicPrompt_containsAllParts() {
        val style = LianshiVisualLogic.style("hanman")
        val p = LianshiVisualLogic.buildComicPrompt(
            style, "小满：黑长直",
            Panel("雨夜撑伞回头", "小满", "小满：谁？", "中景")
        )
        assertTrue(p.contains(style.prompt))
        assertTrue(p.contains("雨夜撑伞回头"))
        assertTrue(p.contains("【景别】中景"))
        assertTrue(p.contains("【出场角色】小满"))
        assertTrue(p.contains("小满：黑长直"))
        assertTrue(p.contains("不要画分格边框"))
        assertTrue(p.contains("不要画任何文字"))
        // 没角色卡时不留空标题
        val noChars = LianshiVisualLogic.buildComicPrompt(style, "  ", Panel("空镜头"))
        assertTrue(!noChars.contains("角色固定长相"))
        assertTrue(!noChars.contains("【景别】"))
    }

    @Test
    fun buildShotPrompt_containsRatioAndParts() {
        val style = LianshiVisualLogic.style("xieshi")
        val p = LianshiVisualLogic.buildShotPrompt(
            style, "阿青：短寸头",
            Shot("远景", "缓推", "4", "山门晨雾", "旁白：很多年后")
        )
        assertTrue(p.contains(style.prompt))
        assertTrue(p.contains("横屏 16:9"))
        assertTrue(p.contains("山门晨雾"))
        assertTrue(p.contains("【景别】远景"))
        assertTrue(p.contains("【运镜】缓推"))
        assertTrue(p.contains("阿青：短寸头"))
        assertTrue(p.contains("不要画任何文字"))
    }

    // ---------- 分页与版式 ----------

    @Test
    fun paginate_threeToSixPerPage() {
        assertTrue(LianshiVisualLogic.paginate(0).isEmpty())
        assertEquals(listOf(1), LianshiVisualLogic.paginate(1))
        assertEquals(listOf(6), LianshiVisualLogic.paginate(6))
        assertEquals(listOf(4, 3), LianshiVisualLogic.paginate(7))
        assertEquals(listOf(4, 4), LianshiVisualLogic.paginate(8))
        assertEquals(listOf(3, 3, 3), LianshiVisualLogic.paginate(9))
        assertEquals(listOf(4, 4, 4), LianshiVisualLogic.paginate(12))
        assertEquals(listOf(4, 4, 4, 4), LianshiVisualLogic.paginate(16))
        for (n in 1..16) {
            val pages = LianshiVisualLogic.paginate(n)
            assertEquals(n, pages.sum())
            assertTrue(pages.all { it in 3..6 || n <= 6 })
        }
    }

    @Test
    fun rowsForPage_sumsMatch() {
        for (n in 1..6) {
            val rows = LianshiVisualLogic.rowsForPage(n)
            assertEquals(n, rows.sum())
            assertTrue(rows.all { it == 1 || it == 2 })
        }
        assertEquals(listOf(1), LianshiVisualLogic.rowsForPage(1))
        assertEquals(listOf(1, 2), LianshiVisualLogic.rowsForPage(3))
        assertEquals(listOf(2, 2, 2), LianshiVisualLogic.rowsForPage(6))
        assertEquals(3, LianshiVisualLogic.rowsForPage(6).size)
    }

    // ---------- 标题与文件名 ----------

    @Test
    fun suggestTitle_and_safeFileName() {
        assertEquals("《山》第一章 · 漫画", LianshiVisualLogic.suggestTitle("comic", "《山》第一章", "正文"))
        assertEquals("《山》第一章 · 分镜", LianshiVisualLogic.suggestTitle("shot", "《山》第一章", "正文"))
        val pasted = LianshiVisualLogic.suggestTitle("comic", "", "  当年  大圣归来又是怎样    ")
        assertTrue(pasted.startsWith("粘贴文字：当年 大圣归来又是"))
        assertTrue(pasted.endsWith(" · 漫画"))
        val empty = LianshiVisualLogic.suggestTitle("shot", "", "   ")
        assertEquals("未命名 · 分镜", empty)
        assertEquals("未命名", LianshiVisualLogic.safeFileName(" :*?/\\ "))
        assertTrue(LianshiVisualLogic.safeFileName("a/b:c*d?e\"f<g>h|i j").none { it in "\\/:*?\"<>| " })
        assertTrue(LianshiVisualLogic.safeFileName("名".repeat(80)).length == 40)
    }

    // ---------- 出图配置与返回解析 ----------

    @Test
    fun providers_haveUniqueIdsAndProtocols() {
        val ids = LianshiImageLogic.providers.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val protos = setOf(
            LianshiImageLogic.PROTO_OPENAI,
            LianshiImageLogic.PROTO_GEMINI,
            LianshiImageLogic.PROTO_SILICON
        )
        assertTrue(LianshiImageLogic.providers.all { it.protocol in protos })
        LianshiImageLogic.providers.filter { it.id != "custom" }.forEach {
            assertTrue(it.baseUrl.startsWith("https://"))
            assertTrue(it.defaultModel.isNotBlank())
            assertTrue(it.note.isNotBlank())
        }
        assertNotNull(LianshiImageLogic.provider("silicon"))
        assertNull(LianshiImageLogic.provider("不存在"))
        assertEquals(LianshiImageLogic.PROTO_GEMINI, ImageConfig("gemini", "x", "m", "k").protocol)
        // 不认识的厂商按 OpenAI 兼容处理
        assertEquals(LianshiImageLogic.PROTO_OPENAI, ImageConfig("怪名", "https://a", "m", "").protocol)
    }

    @Test
    fun validate_rules() {
        assertEquals("还没配出图模型", LianshiImageLogic.validate(null))
        assertNotNull(LianshiImageLogic.validate(ImageConfig("nope", "https://a", "m", "k")))
        assertNotNull(LianshiImageLogic.validate(ImageConfig("openai", "ftp://a", "m", "k")))
        assertNotNull(LianshiImageLogic.validate(ImageConfig("openai", "", "m", "k")))
        assertNotNull(LianshiImageLogic.validate(ImageConfig("openai", "https://a", "  ", "k")))
        assertNotNull(LianshiImageLogic.validate(ImageConfig("openai", "https://a", "m", "")))
        assertNull(LianshiImageLogic.validate(ImageConfig("openai", "https://a", "m", "k")))
        // 自定义网关允许 Key 留空
        assertNull(LianshiImageLogic.validate(ImageConfig("custom", "http://127.0.0.1:8080/v1", "m", "")))
    }

    @Test
    fun sizeParam_byProviderAndRatio() {
        assertNull(LianshiImageLogic.sizeParam("gemini", Ratio.SQUARE))
        assertEquals("1536x1024", LianshiImageLogic.sizeParam("openai", Ratio.LANDSCAPE))
        assertEquals("1024x1024", LianshiImageLogic.sizeParam("openai", Ratio.SQUARE))
        assertEquals("1024x1536", LianshiImageLogic.sizeParam("openai", Ratio.PORTRAIT))
        assertEquals("1344x768", LianshiImageLogic.sizeParam("zhipu", Ratio.LANDSCAPE))
        assertEquals("768x1344", LianshiImageLogic.sizeParam("zhipu", Ratio.PORTRAIT))
        assertEquals("1280x720", LianshiImageLogic.sizeParam("doubao", Ratio.LANDSCAPE))
        assertEquals("1280x720", LianshiImageLogic.sizeParam("silicon", Ratio.LANDSCAPE))
        assertEquals("1280x720", LianshiImageLogic.sizeParam("custom", Ratio.LANDSCAPE))
        LianshiImageLogic.providers.forEach { p ->
            for (r in Ratio.values()) {
                val s = LianshiImageLogic.sizeParam(p.id, r)
                if (p.id != "gemini") assertTrue("${p.id} $r 缺尺寸", s != null && s.contains("x"))
            }
        }
    }

    @Test
    fun promptWithRatio_appendsLabel() {
        val out = LianshiImageLogic.promptWithRatio("一只橘猫\n", Ratio.LANDSCAPE)
        assertEquals("一只橘猫\n画面比例：16:9 横图。", out)
        assertTrue(LianshiImageLogic.promptWithRatio("a", Ratio.SQUARE).endsWith("1:1 方图。"))
    }

    @Test
    fun extractB64_openAiCompatible() {
        val b64 = "A".repeat(60) + "+/"
        val json = """{"created":1,"data":[{"b64_json":"$b64"}]}"""
        assertEquals(b64, LianshiImageLogic.extractB64(json))
        // 转义写法：\/、\u003d、\u002b
        val esc = """{"data":[{"b64_json":"${"A".repeat(50)}\u003d\u002bB"}]}"""
        assertEquals("A".repeat(50) + "=+B", LianshiImageLogic.extractB64(esc))
        assertNull(LianshiImageLogic.extractB64("""{"data":[{"revised_prompt":"no image"}]}"""))
        assertNull(LianshiImageLogic.extractB64(""))
        assertNull(LianshiImageLogic.extractB64(null))
    }

    @Test
    fun extractUrl_unescapes() {
        val json = """{"data":[{"url":"https:\/\/cdn.example.com\/a.png?x=1\u0026y=2"}]}"""
        assertEquals("https://cdn.example.com/a.png?x=1&y=2", LianshiImageLogic.extractUrl(json))
        assertNull(LianshiImageLogic.extractUrl("""{"data":[{"b64_json":"x"}]}"""))
        assertNull(LianshiImageLogic.extractUrl(null))
    }

    @Test
    fun extractGeminiB64_and_errors() {
        val data = "B".repeat(100) + "=="
        val json = """{"candidates":[{"content":{"parts":[{"text":"好的"},{"inlineData":{"mimeType":"image/png","data":"${"B".repeat(100)}\u003d\u003d"}}]}}]}"""
        assertEquals(data, LianshiImageLogic.extractGeminiB64(json))
        assertNull(LianshiImageLogic.extractGeminiB64("""{"candidates":[]}"""))
        assertNull(LianshiImageLogic.extractGeminiB64(null))
        val err = """{"error":{"message":"Invalid API key provided","type":"invalid_request"}}"""
        assertEquals("Invalid API key provided", LianshiImageLogic.extractErrorMessage(err))
        assertNull(LianshiImageLogic.extractErrorMessage("{}"))
        assertNull(LianshiImageLogic.extractErrorMessage(null))
    }
}
