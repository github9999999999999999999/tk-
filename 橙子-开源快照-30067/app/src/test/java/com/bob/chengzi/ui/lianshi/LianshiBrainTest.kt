package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 莲师 AI · 知识大脑：纯逻辑（配置编解码 / 分块检索 / 提示词 / 分类）+ 入口与安全接线静态检查。 */
class LianshiBrainTest {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private fun src(path: String) = File(root, path).readText()
    private fun exists(path: String) = File(root, path).exists()

    @Test
    fun providersCoverManyAndCustom() {
        val ids = LianshiBrainLogic.providers.map { it.id }.toSet()
        listOf(
            "deepseek", "qwen", "kimi", "zhipu", "doubao", "minimax", "siliconflow",
            "openrouter", "openai", "gemini", "anthropic", "ollama", "custom"
        ).forEach { assertTrue("缺模型厂商 $it", it in ids) }
        // 三种协议都有
        val protocols = LianshiBrainLogic.providers.map { it.protocol }.toSet()
        assertTrue(LianshiBrainLogic.PROTO_OPENAI in protocols)
        assertTrue(LianshiBrainLogic.PROTO_GEMINI in protocols)
        assertTrue(LianshiBrainLogic.PROTO_ANTHROPIC in protocols)
        // 预设都带 https 地址（Ollama 本地 http 除外），自定义留空
        LianshiBrainLogic.providers.forEach { p ->
            if (p.id == "custom") assertTrue(p.baseUrl.isEmpty())
            else if (p.id == "ollama") assertTrue(p.baseUrl.startsWith("http://"))
            else assertTrue("${p.id} 地址要 https", p.baseUrl.startsWith("https://"))
        }
        // Ollama/自定义 Key 可空，其它必须有 Key
        assertFalse(LianshiBrainLogic.keyRequired("ollama"))
        assertFalse(LianshiBrainLogic.keyRequired("custom"))
        assertTrue(LianshiBrainLogic.keyRequired("deepseek"))
        assertTrue(LianshiBrainLogic.keyRequired("gemini"))
    }

    @Test
    fun modelConfigCodecRoundTrip() {
        val list = listOf(
            LianshiBrainLogic.StoredModel("m1", "deepseek", "DeepSeek 主力", "https://api.deepseek.com/v1", "deepseek-chat", "abc:def=="),
            LianshiBrainLogic.StoredModel("m2", "gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.0-flash", "")
        )
        assertEquals(list, LianshiBrainLogic.parseModels(LianshiBrainLogic.encodeModels(list)))
        // 负数/脏输入不崩：重复 id 去重、缺行跳过、字段补齐
        assertEquals(emptyList<LianshiBrainLogic.StoredModel>(), LianshiBrainLogic.parseModels(null))
        assertEquals(emptyList<LianshiBrainLogic.StoredModel>(), LianshiBrainLogic.parseModels(""))
        val parsed = LianshiBrainLogic.parseModels(
            "m1\tdeepseek\t名字\t\t\nm1\tdoubao\t重复\n坏行\nm3\tdeepseek\t\t\t\nm4\tcustom\t\t\thttps://x/v1"
        )
        assertEquals(listOf("m1", "m3", "m4"), parsed.map { it.id })
        assertEquals("deepseek", parsed[0].providerId)
        assertEquals("DeepSeek（深度求索）", parsed[1].label) // 空名字回退厂商名
        assertEquals("https://x/v1", parsed[2].model) // 第5列才是模型名
        // 新 id 递进不撞
        assertEquals("m3", LianshiBrainLogic.nextModelId(listOf("m1", "m2")))
        assertEquals("m2", LianshiBrainLogic.nextModelId(listOf("m1")))
    }

    @Test
    fun categoriesAreFixedWithCustomSupport() {
        // 旧页分类去掉阅读和莲师AI，留 4 个固定分类
        assertEquals(listOf("入门经典", "感应录", "金融", "思维"), LianshiBrainLogic.FIXED_CATEGORIES.map { it.name })
        assertTrue(LianshiBrainLogic.FIXED_CATEGORIES.none { it.custom })
        assertTrue(LianshiBrainLogic.FIXED_CATEGORIES.none { it.name == "阅读" || it.name.contains("莲师") })
        // 图标沿用旧 ModeIconView 类型；自定义分类统一用文件夹图标
        assertEquals(0, LianshiBrainLogic.categoryIconType("classic"))
        assertEquals(2, LianshiBrainLogic.categoryIconType("inspiration"))
        assertEquals(3, LianshiBrainLogic.categoryIconType("finance"))
        assertEquals(4, LianshiBrainLogic.categoryIconType("thinking"))
        assertEquals(1, LianshiBrainLogic.categoryIconType("c1"))

        val base = LianshiBrainLogic.FIXED_CATEGORIES
        // 分类名校验：空、超长、重名都不行；前后空格自动去掉
        assertTrue(LianshiBrainLogic.validateCategoryName("  ", base) != null)
        assertTrue(LianshiBrainLogic.validateCategoryName("一二三四五六七八九十十一", base) != null)
        assertTrue(LianshiBrainLogic.validateCategoryName("金融", base) != null)
        assertEquals(null, LianshiBrainLogic.validateCategoryName(" 佛教 ", base))
        // 改名时排除自己
        val all = base + LianshiBrainLogic.Category("c1", "佛教", true)
        assertEquals(null, LianshiBrainLogic.validateCategoryName("佛教", all, exceptId = "c1"))
        assertTrue(LianshiBrainLogic.validateCategoryName("佛教", all, exceptId = "c2") != null)

        // 自定义分类编解码；非法 id / 跟固定分类撞 id 的行过滤掉
        val raw = LianshiBrainLogic.encodeCustomCategories(
            listOf(
                LianshiBrainLogic.Category("c2", " 佛教 ", true),
                LianshiBrainLogic.Category("classic", "冲突", true),
                LianshiBrainLogic.Category("../evil", "坏", true)
            )
        )
        val parsed = LianshiBrainLogic.parseCustomCategories(raw)
        assertEquals(listOf("c2"), parsed.map { it.id })
        assertEquals("佛教", parsed[0].name)
        assertTrue(parsed[0].custom)
        assertEquals(emptyList<LianshiBrainLogic.Category>(), LianshiBrainLogic.parseCustomCategories(null))

        // 自定义分类 id 递增不撞
        assertEquals("c1", LianshiBrainLogic.nextCategoryId(base.map { it.id }))
        assertEquals("c3", LianshiBrainLogic.nextCategoryId(listOf("classic", "c1", "c2")))
        // 书目 id 与分类 id 安全
        assertEquals("lib:c1/金刚经.pdf", LianshiBrainLogic.categoryBookId("c1", "金刚经.pdf"))
        assertTrue(LianshiBrainLogic.isValidCategoryId("classic"))
        assertFalse(LianshiBrainLogic.isValidCategoryId("../evil"))
        assertFalse(LianshiBrainLogic.isValidCategoryId("C1"))
    }

    @Test
    fun chunkAndRetrieveFindsRelevantBook() {
        val text = buildString {
            append("莲花生大士是藏传佛教祖师之一，被尊称为莲师。\n\n")
            append("《黄帝内经》讲顺时养生，春夏养阳，秋冬养阴。饮食有节，起居有常。\n\n")
            append("常用穴位：足三里位于小腿外侧，合谷在手背虎口处，内关在腕横纹上两寸。\n\n")
            append("六味地黄丸是经典名方，出于《小儿药证直诀》，组成有熟地、山茱萸、山药、泽泻、丹皮、茯苓。")
        }
        val chunks = LianshiBrainLogic.chunkText(text, maxLen = 80)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.length <= 82 })
        assertTrue(chunks.joinToString("\n").contains("六味地黄丸"))

        val ids = LianshiBrainLogic.rankChunks("足三里和合谷在哪里", chunks, limit = 2)
        assertTrue(ids.isNotEmpty())
        assertTrue(chunks[ids[0]].contains("足三里"))

        val ids2 = LianshiBrainLogic.rankChunks("六味地黄丸的组成", chunks, limit = 2)
        assertTrue(chunks[ids2[0]].contains("六味地黄丸"))

        // 完全没有相关词就返回空（不乱给片段）
        assertEquals(emptyList<Int>(), LianshiBrainLogic.rankChunks("宇宙飞船怎么点火", chunks, limit = 2))
        // 空问题 / 空书 不崩
        assertEquals(emptyList<Int>(), LianshiBrainLogic.rankChunks("", chunks))
        assertEquals(emptyList<Int>(), LianshiBrainLogic.rankChunks("问", emptyList()))

        // 超长整段无标点也能切块
        val long = "字".repeat(1000)
        val pieces = LianshiBrainLogic.chunkText(long, maxLen = 300)
        assertTrue(pieces.isNotEmpty())
        assertTrue(pieces.all { it.length <= 300 })
    }

    @Test
    fun promptsArePlainAndCiteBooks() {
        val sys = LianshiBrainLogic.systemPrompt()
        assertTrue(sys.contains("大白话"))
        assertTrue(sys.contains("一句一句"))
        assertTrue(sys.contains("120"))
        assertTrue(sys.contains("具格上师"))
        assertFalse(sys.contains("表格", ignoreCase = false).not()) // 明确不输出表格
        assertTrue(sys.contains("不编经典原文"))

        val noRefs = LianshiBrainLogic.userPrompt("什么是四圣谛", emptyList())
        assertTrue(noRefs.contains("什么是四圣谛"))
        assertFalse(noRefs.contains("片段"))

        val withRefs = LianshiBrainLogic.userPrompt(
            "足三里在哪里",
            listOf("常用穴位" to "足三里位于小腿外侧", "其他书" to "无关文字")
        )
        assertTrue(withRefs.contains("《常用穴位》"))
        assertTrue(withRefs.contains("足三里位于小腿外侧"))
        assertTrue(withRefs.contains("(《书名》)".replace("(", "（").replace(")", "）")))
        assertTrue(withRefs.contains("我的问题：足三里在哪里"))
    }

    @Test
    fun streamingSupport() {
        val api = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainApi.kt")
        assertTrue(api.contains("askStream"))
        assertTrue(api.contains("class StreamCall"))
        assertTrue(api.contains("class CancelledException"))
        assertTrue(api.contains("fun cancel()"))
        assertTrue(api.contains("text/event-stream"))
        assertTrue(api.contains("data:"))
        assertTrue(api.contains("[DONE]"))
        assertTrue(api.contains(":streamGenerateContent?alt=sse&key="))
        assertTrue(api.contains(".put(\"stream\", true)"))
        assertTrue(api.contains("content_block_delta"))
        assertTrue(api.contains("text_delta"))
        // 非流式整段 JSON 回退不报错
        assertTrue(api.contains("非流式回退"))

        val brain = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainActivity.kt")
        assertTrue(brain.contains("LianshiBrainApi.askStream"))
        assertTrue(brain.contains("sendBtn.text = \"停止\""))
        assertTrue(brain.contains("stopAnswer()"))
        assertTrue(brain.contains("call.cancel()"))
        assertTrue(brain.contains("appendStream"))
        assertTrue(brain.contains("已停止"))
        assertTrue(brain.contains("setOnScrollChangeListener"))
        assertTrue(brain.contains("stickToBottom"))
    }

    @Test
    fun wiringAndSafety() {
        // 入口：聚合搜索页搜索框下加莲师 AI 卡片，带搜索词进问答页
        val hub = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiSearchHubActivity.kt")
        assertTrue(hub.contains("橙子 AI · 知识大脑"))
        assertTrue(hub.contains("R.mipmap.ic_launcher"))
        assertTrue(hub.contains("LianshiBrainActivity"))
        assertTrue(hub.contains("buildBrainCard"))

        // 问答页：调流式 API、取片段、不保存历史（只在内存 turns）
        assertTrue(exists("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainActivity.kt"))
        val brain = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainActivity.kt")
        assertTrue(brain.contains("LianshiBrainApi.askStream"))
        assertTrue(brain.contains("LianshiBrainStore.collectExcerpts"))
        assertTrue(brain.contains("LianshiBrainLogic.userPrompt"))
        assertTrue(brain.contains("turns"))
        assertFalse("问答历史不应落盘", brain.contains("putPref"))
        assertFalse("问答历史不应写文件", brain.contains("writeText"))
        assertTrue(brain.contains("本次对话不保存"))
        assertTrue(brain.contains("LianshiBrainModelsActivity"))
        assertTrue(brain.contains("LianshiBrainLibraryActivity"))
        assertTrue(brain.contains("书：自定义勾选"))
        assertFalse("按钮不再显示没选状态", brain.contains("点此选书"))
        assertFalse("按钮不再显示已选数量", brain.contains("已选 \$usable"))

        // 存储：Key 走 AndroidKeyStore AES/GCM 加密，prefs 用 lianshi_tools（覆盖更新不丢）
        val store = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainStore.kt")
        assertTrue(store.contains("\"lianshi_tools\""))
        assertTrue(store.contains("AndroidKeyStore"))
        assertTrue(store.contains("AES/GCM/NoPadding"))
        assertTrue(store.contains("brain_books"))
        assertTrue(store.contains("brain_selected_ids"))
        assertTrue(store.contains("brain_libs"))
        assertTrue(store.contains("brain_categories"))
        assertTrue(store.contains("importFromUri"))
        assertTrue(store.contains("loadMedBooks"))
        assertTrue(store.contains("LianshiMedicalBooksActivity.libraryDirFor"))
        assertTrue(store.contains("importIntoCategory"))
        assertTrue(store.contains("listCategoryBooks"))
        assertFalse("不应写阅读书架数据库", store.contains("appDb"))
        assertFalse("不应写入旧 prefs", store.contains("\"reader\""))

        // 模型配置页：添加/编辑/删除/切换，多套 Key 并存
        assertTrue(exists("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainModelsActivity.kt"))
        val models = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainModelsActivity.kt")
        assertTrue(models.contains("添加模型配置"))
        assertTrue(models.contains("setActiveModel"))
        assertTrue(models.contains("deleteModel"))
        assertTrue(models.contains("TYPE_TEXT_VARIATION_PASSWORD"))

        // 分类主页：旧页 4 分类 + 自定义分类 + 自定义勾选入口；长按自定义分类改名/删除
        assertTrue(exists("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainLibraryActivity.kt"))
        val library = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainLibraryActivity.kt")
        assertTrue(library.contains("ModeIconView"))
        assertTrue(library.contains("自定义分类"))
        assertTrue(library.contains("自定义勾选"))
        assertTrue(library.contains("LianshiBrainCategoryActivity"))
        assertTrue(library.contains("LianshiBrainBooksActivity"))
        assertTrue(library.contains("setOnLongClickListener"))
        assertTrue(library.contains("LianshiBrainStore.addCategory"))
        assertTrue(library.contains("LianshiBrainStore.renameCategory"))
        assertTrue(library.contains("LianshiBrainStore.deleteCategory"))

        // 分类书库页：多选导入本地书（含压缩包）、点开阅读、移除
        assertTrue(exists("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainCategoryActivity.kt"))
        val category = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainCategoryActivity.kt")
        assertTrue(category.contains("ACTION_OPEN_DOCUMENT"))
        assertTrue(category.contains("EXTRA_ALLOW_MULTIPLE"))
        assertTrue(category.contains("importIntoCategory"))
        assertTrue(category.contains("listCategoryBooks"))
        assertTrue(category.contains("LianshiMedicalReaderActivity"))
        assertTrue(category.contains("EXTRA_BRAIN_CATEGORY_ID"))
        assertTrue(category.contains("移除这本书"))
        assertTrue(category.contains("＋ 导入本地书"))

        // 阅读器认识分类书库目录
        val reader = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiMedicalReaderActivity.kt")
        assertTrue(reader.contains("EXTRA_BRAIN_CATEGORY_ID"))
        assertTrue(reader.contains("LianshiBrainStore.categoryDir"))

        // 勾选页：分类书库 + 以前旧书 + 书房医书（只读）可勾；不再直接导入
        assertTrue(exists("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainBooksActivity.kt"))
        val books = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainBooksActivity.kt")
        assertTrue(books.contains("自定义勾选"))
        assertTrue(books.contains("listCategoryBooks"))
        assertTrue(books.contains("loadMedBooks"))
        assertTrue(books.contains("书房里的医书"))
        assertFalse("导入入口已搬到分类书库", books.contains("ACTION_OPEN_DOCUMENT"))

        // 模型接口：三种协议 URL 与鉴权头正确；流式不打印日志
        val api = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainApi.kt")
        assertTrue(api.contains("/chat/completions"))
        assertTrue(api.contains("Bearer "))
        assertTrue(api.contains(":generateContent?key="))
        assertTrue(api.contains("x-api-key"))
        assertTrue(api.contains("anthropic-version"))
        assertFalse(api.contains("Log."))
        assertFalse(api.contains("printStackTrace"))

        // 书本提文字：橙子自写解析（TXT/EPUB/PDF/DOCX/HTML/RTF/FB2/ODT/MD），不依赖旧阅读引擎
        val text = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBookText.kt")
        assertTrue(text.contains("PDFTextStripper"))
        assertTrue(text.contains("PDDocument"))
        assertTrue(text.contains("SUPPORTED_EXTS"))
        assertTrue(text.contains("docx"))
        assertTrue(text.contains("rtf"))
        assertTrue(text.contains("odt"))
        assertTrue(text.contains("fb2"))
        assertFalse(text.contains("UmdFile"))
        assertFalse(text.contains("MobiFile"))

        // 清单注册
        val manifest = src("app/src/main/AndroidManifest.xml")
        listOf(
            "LianshiBrainActivity", "LianshiBrainModelsActivity", "LianshiBrainBooksActivity",
            "LianshiBrainLibraryActivity", "LianshiBrainCategoryActivity"
        ).forEach { assertTrue("清单缺 $it", manifest.contains(it)) }
    }
}
