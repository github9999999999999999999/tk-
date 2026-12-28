package com.bob.chengzi.ui.lianshi

/**
 * 橙子 AI · 知识大脑纯逻辑（不碰 Android，单测可直接跑）：
 * 模型厂商预设、模型配置编解码、书本分块与关键词相关度检索、提示词。
 */
object LianshiBrainLogic {

    const val PROTO_OPENAI = "openai"
    const val PROTO_GEMINI = "gemini"
    const val PROTO_ANTHROPIC = "anthropic"

    /** 模型厂商 / 接口预设。baseUrl 可在界面里改，模型名也能改，不锁死。 */
    data class Provider(
        val id: String,
        val name: String,
        val protocol: String,
        val baseUrl: String,
        val defaultModel: String,
        val modelHints: List<String>,
        val keyPage: String,
        val note: String
    )

    val providers: List<Provider> = listOf(
        Provider(
            "deepseek", "DeepSeek（深度求索）", PROTO_OPENAI,
            "https://api.deepseek.com/v1", "deepseek-chat",
            listOf("deepseek-chat", "deepseek-reasoner"),
            "https://platform.deepseek.com/api_keys",
            "OpenAI 兼容接口，国内直连，便宜；模型名可填 deepseek-chat 或 deepseek-reasoner。"
        ),
        Provider(
            "qwen", "通义千问（阿里百炼）", PROTO_OPENAI,
            "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus",
            listOf("qwen-plus", "qwen-turbo", "qwen-max", "qwen-long"),
            "https://bailian.console.aliyun.com/",
            "阿里云百炼的 OpenAI 兼容接口；常用 qwen-plus / qwen-turbo / qwen-max。"
        ),
        Provider(
            "kimi", "Kimi（月之暗面）", PROTO_OPENAI,
            "https://api.moonshot.cn/v1", "moonshot-v1-8k",
            listOf("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k", "kimi-k2-turbo-preview"),
            "https://platform.moonshot.cn/console/api-keys",
            "月之暗面开放平台；模型名以官网控制台最新列表为准（长文可用 32k / 128k）。"
        ),
        Provider(
            "zhipu", "智谱 GLM", PROTO_OPENAI,
            "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash",
            listOf("glm-4-flash", "glm-4-plus", "glm-4-air", "glm-4-long"),
            "https://open.bigmodel.cn/usercenter/apikeys",
            "智谱开放平台 OpenAI 兼容接口；glm-4-flash 有免费额度，模型名以官网为准。"
        ),
        Provider(
            "doubao", "豆包（火山方舟）", PROTO_OPENAI,
            "https://ark.cn-beijing.volces.com/api/v3", "",
            listOf("ep-xxxxxxxx（推理接入点 ID）", "doubao-seed-1-6-250615"),
            "https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey",
            "火山方舟的接口；模型名要填你在方舟控制台创建的推理接入点 ID（ep- 开头）或模型名，必须自己填。"
        ),
        Provider(
            "minimax", "MiniMax", PROTO_OPENAI,
            "https://api.minimaxi.com/v1", "MiniMax-Text-01",
            listOf("MiniMax-Text-01", "abab6.5s-chat"),
            "https://platform.minimaxi.com/user-center/basic-information/interface-key",
            "MiniMax 开放平台 OpenAI 兼容接口；模型名以官网为准。"
        ),
        Provider(
            "siliconflow", "硅基流动 SiliconFlow", PROTO_OPENAI,
            "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3",
            listOf("deepseek-ai/DeepSeek-V3", "Qwen/Qwen2.5-72B-Instruct", "THUDM/glm-4-9b-chat"),
            "https://cloud.siliconflow.cn/account/ak",
            "硅基流动的 OpenAI 兼容接口；一个 Key 能用很多开源模型，模型名带厂商前缀。"
        ),
        Provider(
            "openrouter", "OpenRouter（聚合多模型）", PROTO_OPENAI,
            "https://openrouter.ai/api/v1", "deepseek/deepseek-chat",
            listOf("deepseek/deepseek-chat", "google/gemini-2.0-flash-001", "openai/gpt-4o-mini", "anthropic/claude-3.5-sonnet"),
            "https://openrouter.ai/keys",
            "一个 Key 调多家模型（按量计费）；模型名按 OpenRouter 网站上的完整写法填。"
        ),
        Provider(
            "openai", "OpenAI 官方", PROTO_OPENAI,
            "https://api.openai.com/v1", "gpt-4o-mini",
            listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini"),
            "https://platform.openai.com/api-keys",
            "OpenAI 官方接口；手机网络要能访问 api.openai.com。"
        ),
        Provider(
            "gemini", "Google Gemini", PROTO_GEMINI,
            "https://generativelanguage.googleapis.com/v1beta", "gemini-2.0-flash",
            listOf("gemini-2.0-flash", "gemini-2.5-flash", "gemini-2.5-pro"),
            "https://aistudio.google.com/app/apikey",
            "用 Google AI Studio 申请的 Gemini API Key（不是谷歌账号密码）；手机网络要能访问谷歌接口。"
        ),
        Provider(
            "anthropic", "Anthropic Claude", PROTO_ANTHROPIC,
            "https://api.anthropic.com/v1", "claude-sonnet-4-5",
            listOf("claude-sonnet-4-5", "claude-haiku-4-5", "claude-3-5-sonnet-latest"),
            "https://console.anthropic.com/settings/keys",
            "Anthropic 控制台申请的 Key；模型名以官网列表为准，手机网络要能访问 api.anthropic.com。"
        ),
        Provider(
            "ollama", "Ollama（自己电脑/手机本地模型）", PROTO_OPENAI,
            "http://127.0.0.1:11434/v1", "qwen2.5:7b",
            listOf("qwen2.5:7b", "llama3.1:8b"),
            "",
            "电脑跑 Ollama 时把地址改成电脑的局域网 IP（如 http://192.168.1.5:11434/v1），手机和电脑同一 Wi-Fi；Key 可随便填或留空。"
        ),
        Provider(
            "custom", "自定义（OpenAI 兼容接口）", PROTO_OPENAI,
            "", "",
            emptyList(),
            "",
            "任何 OpenAI 兼容网关都行：自己填 Base URL（通常以 /v1 结尾）、模型名、Key；没有 Key 的本地网关 Key 可留空。"
        )
    )

    fun provider(id: String): Provider? = providers.firstOrNull { it.id == id }

    /** Key 是否必须：Ollama 与自定义本地网关可留空，其余厂商必须填。 */
    fun keyRequired(providerId: String): Boolean =
        providerId != "ollama" && providerId != "custom"

    // ---------- 模型配置编解码（每行：id\tproviderId\tlabel\tbaseUrl\tmodel\tkeyEnc） ----------

    data class StoredModel(
        val id: String,
        val providerId: String,
        val label: String,
        val baseUrl: String,
        val model: String,
        val keyEnc: String
    )

    private fun cleanField(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    fun encodeModels(list: List<StoredModel>): String = list.joinToString("\n") { m ->
        listOf(m.id, m.providerId, m.label, m.baseUrl, m.model, m.keyEnc)
            .joinToString("\t") { cleanField(it) }
    }

    fun parseModels(raw: String?): List<StoredModel> {
        if (raw.isNullOrEmpty()) return emptyList()
        val out = ArrayList<StoredModel>()
        val seen = HashSet<String>()
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 5) continue
            val id = p[0].trim()
            if (id.isEmpty() || !seen.add(id)) continue
            val providerId = p[1].trim().ifEmpty { "custom" }
            val label = p[2].trim().ifEmpty { provider(providerId)?.name ?: "我的模型" }
            val baseUrl = p.getOrNull(3)?.trim().orEmpty()
            val model = p.getOrNull(4)?.trim().orEmpty()
            val keyEnc = p.getOrNull(5)?.trim().orEmpty()
            out.add(StoredModel(id, providerId, label, baseUrl, model, keyEnc))
        }
        return out
    }

    fun nextModelId(existingIds: Collection<String>): String {
        var n = existingIds.size + 1
        while (existingIds.contains("m$n")) n++
        return "m$n"
    }

    // ---------- 书本分块与关键词检索（不用联网，不依赖分词库） ----------

    /** 把整本书文字切成约 maxLen 字的小块，尽量在段落/句号处断开，便于找相关片段。 */
    fun chunkText(text: String, maxLen: Int = 420): List<String> {
        val clean = text.replace("\r\n", "\n").replace('\r', '\n')
        val out = ArrayList<String>()
        val sb = StringBuilder()
        fun flush() {
            val s = sb.toString().trim()
            if (s.isNotEmpty()) out.add(s)
            sb.setLength(0)
        }
        for (para in clean.split(Regex("\n{2,}"))) {
            val p = para.trim()
            if (p.isEmpty()) continue
            if (p.length > maxLen) {
                flush()
                var start = 0
                while (start < p.length) {
                    var end = minOf(start + maxLen, p.length)
                    if (end < p.length) {
                        val window = p.substring(start, end)
                        val cut = window.lastIndexOfAny(charArrayOf('。', '！', '？', '；', '\n', '.', '!', '?'))
                        if (cut > maxLen / 3) end = start + cut + 1
                    }
                    val piece = p.substring(start, end).trim()
                    if (piece.isNotEmpty()) out.add(piece)
                    start = end
                }
            } else {
                if (sb.isNotEmpty() && sb.length + 1 + p.length > maxLen) flush()
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(p)
            }
        }
        flush()
        return out
    }

    private val latinWord = Regex("[a-z0-9_]{2,}")

    /** 检索用词元：拉丁词/数字整词 + 中文连续段切成两字组（单字段保留单字）。 */
    fun tokenize(text: String): List<String> {
        val out = ArrayList<String>()
        val lower = text.lowercase()
        latinWord.findAll(lower).forEach { out.add(it.value) }
        val cjk = StringBuilder()
        fun flushCjk() {
            val s = cjk.toString()
            if (s.isEmpty()) return
            if (s.length == 1) out.add(s)
            else for (i in 0 until s.length - 1) out.add(s.substring(i, i + 2))
            cjk.setLength(0)
        }
        for (ch in lower) {
            if (ch in '\u4e00'..'\u9fff') cjk.append(ch) else flushCjk()
        }
        flushCjk()
        return out.distinct()
    }

    /** 按与问题的词元重合数给书块打分，返回最相关的块下标（分数相同按原顺序）。 */
    fun rankChunks(query: String, chunks: List<String>, limit: Int = 6): List<Int> {
        if (query.isBlank() || chunks.isEmpty()) return emptyList()
        val qTokens = tokenize(query)
        if (qTokens.isEmpty()) return emptyList()
        val scored = ArrayList<Pair<Int, Int>>()
        for (i in chunks.indices) {
            val lowerChunk = chunks[i].lowercase()
            var score = 0
            for (t in qTokens) if (lowerChunk.contains(t)) score++
            if (score > 0) scored.add(score to i)
        }
        scored.sortWith(compareByDescending<Pair<Int, Int>> { it.first }.thenBy { it.second })
        return scored.take(limit).map { it.second }
    }

    // ---------- 提示词：大白话，一句一句，句意清晰 ----------

    fun systemPrompt(): String = listOf(
        "你是「橙子知识大脑」，用户叫你橙子 AI。用大白话回答，一句一句说，句子短，意思清楚，不绕弯。",
        "1. 用户给了资料片段时，先看片段再回答。用到哪句，就在句后标出处，像（《书名》）。",
        "2. 资料里没有的，就直接说「你选的书里没提到」，不要编。可以再用通识补充，但要说明这是通识，不是书里原文。",
        "3. 没有资料时，就按你自己知道的回答，别假装书里有。",
        "4. 不知道就说不知道。不编经典原文，不编数据，不编人名。",
        "5. 健康、吃药、身体不适这类问题只说常识，提醒找医生。急症（胸痛、呼吸困难、大出血、意识不清等）马上提醒打 120。",
        "6. 修行法门和佛法义理，语气平和稳重，提醒以具格上师传授为准，不评判别人的传承。",
        "7. 不输出 Markdown 表格、代码块和花哨格式。用短段落或简单分点。",
        "8. 默认用简体中文，除非用户要求别的语言。"
    ).joinToString("\n")

    fun userPrompt(question: String, refs: List<Pair<String, String>>): String {
        if (refs.isEmpty()) return "我的问题：$question"
        val sb = StringBuilder()
        sb.append("下面是我手机里选的书里找到的资料片段：\n")
        refs.forEachIndexed { i, (title, text) ->
            sb.append("【片段 ${i + 1} ·《$title》】\n").append(text).append("\n\n")
        }
        sb.append("我的问题：").append(question).append("\n")
        sb.append("请先结合上面的片段，用大白话一句一句回答。")
        sb.append("用到的内容在句后标（《书名》）；片段里没有的，直接说「你选的书里没提到」，再用通识补充并说明是通识。")
        return sb.toString()
    }

    // ---------- 书库分类（旧「橙子书房」页的分类搬来：固定 4 类 + 自定义） ----------

    data class Category(val id: String, val name: String, val custom: Boolean = false)

    /** 旧页 5 类去掉「阅读」和「橙子AI」后的固定 4 类，不能改名也不能删。 */
    val FIXED_CATEGORIES: List<Category> = listOf(
        Category("classic", "入门经典"),
        Category("inspiration", "感应录"),
        Category("finance", "金融"),
        Category("thinking", "思维")
    )

    const val CATEGORY_NAME_MAX = 10

    /** 分类卡片用 ModeIconView 的类型：沿用旧页 0/2/3/4，自定义分类统一用 1（文件夹 + 书）。 */
    fun categoryIconType(categoryId: String): Int = when (categoryId) {
        "classic" -> 0
        "inspiration" -> 2
        "finance" -> 3
        "thinking" -> 4
        else -> 1
    }

    /** 分类 id 会当目录名用，只允许小写字母开头 + 小写字母/数字/下划线。 */
    fun isValidCategoryId(id: String): Boolean = id.matches(Regex("[a-z][a-z0-9_]{0,19}"))

    fun normalizeCategoryName(raw: String): String =
        raw.replace(Regex("[\\r\\n\\t]+"), " ").replace(Regex(" {2,}"), " ").trim()

    /** 分类名校验：通过返回 null，不通过返回给用户看的原因。exceptId 用于改名时排除自己。 */
    fun validateCategoryName(
        raw: String,
        all: List<Category>,
        exceptId: String? = null
    ): String? {
        val name = normalizeCategoryName(raw)
        if (name.isEmpty()) return "分类名不能为空"
        if (name.length > CATEGORY_NAME_MAX) return "分类名最多 $CATEGORY_NAME_MAX 个字"
        if (all.any { it.id != exceptId && it.name == name }) return "已经有叫「$name」的分类了"
        return null
    }

    /** 自定义分类存成行文本：每行 id\tname；非法行、跟固定分类撞 id 的丢弃。 */
    fun parseCustomCategories(raw: String?): List<Category> {
        if (raw.isNullOrEmpty()) return emptyList()
        val out = ArrayList<Category>()
        val seen = HashSet<String>()
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 2) continue
            val id = p[0].trim()
            val name = normalizeCategoryName(p[1])
            if (!isValidCategoryId(id) || name.isEmpty()) continue
            if (FIXED_CATEGORIES.any { it.id == id } || !seen.add(id)) continue
            out.add(Category(id, name, custom = true))
        }
        return out
    }

    fun encodeCustomCategories(list: List<Category>): String =
        list.filter { it.custom && isValidCategoryId(it.id) }
            .joinToString("\n") { it.id + "\t" + normalizeCategoryName(it.name) }

    /** 自定义分类 id：c1、c2…；固定分类与已有自定义都不撞。 */
    fun nextCategoryId(existingIds: Collection<String>): String {
        var max = 0
        for (id in existingIds) {
            val m = Regex("^c(\\d+)$").find(id) ?: continue
            max = maxOf(max, m.groupValues[1].toIntOrNull() ?: 0)
        }
        var n = max + 1
        while (existingIds.contains("c$n")) n++
        return "c$n"
    }

    /** 分类书库里的书目 id：lib:<分类 id>/<文件名>，勾选和检索都用它。 */
    fun categoryBookId(categoryId: String, fileName: String): String = "lib:$categoryId/$fileName"
}
