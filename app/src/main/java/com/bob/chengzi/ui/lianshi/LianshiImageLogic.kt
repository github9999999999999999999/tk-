package com.bob.chengzi.ui.lianshi

/**
 * 出图纯逻辑（不碰 Android，单测可直接跑）：
 * 出图厂商预设、配置校验、按画幅给尺寸、从接口返回 JSON 里取图片（base64 / 图片地址）。
 * 一次一张图：OpenAI 兼容 /images/generations、Gemini 图像 generateContent、硅基流动。
 */
object LianshiImageLogic {

    enum class Ratio(val label: String) {
        LANDSCAPE("16:9 横图"),
        SQUARE("1:1 方图"),
        PORTRAIT("3:4 竖图")
    }

    const val PROTO_OPENAI = "openai"
    const val PROTO_GEMINI = "gemini"
    const val PROTO_SILICON = "silicon"

    data class ImageProvider(
        val id: String,
        val name: String,
        val protocol: String,
        val baseUrl: String,
        val defaultModel: String,
        val modelHints: List<String>,
        val note: String
    )

    /** 出图厂商预设。Base URL 与模型名都能在界面里改，不锁死；模型名以各家官网最新为准。 */
    val providers: List<ImageProvider> = listOf(
        ImageProvider(
            "openai", "OpenAI 官方（gpt-image）", PROTO_OPENAI,
            "https://api.openai.com/v1", "gpt-image-1",
            listOf("gpt-image-1", "gpt-image-1-mini", "dall-e-3"),
            "OpenAI 官方出图接口，手机网络要能访问 api.openai.com；模型名以官网为准（dall-e-3 也行）。"
        ),
        ImageProvider(
            "gemini", "Google Gemini 图像（Nano Banana）", PROTO_GEMINI,
            "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash-image",
            listOf("gemini-2.5-flash-image", "gemini-2.5-flash-image-preview", "gemini-2.0-flash-preview-image-generation"),
            "用 Google AI Studio 的 Gemini Key；模型名以官网为准，手机网络要能访问谷歌接口。"
        ),
        ImageProvider(
            "doubao", "豆包 Seedream（火山方舟）", PROTO_OPENAI,
            "https://ark.cn-beijing.volces.com/api/v3", "doubao-seedream-3-0-t2i-250415",
            listOf("doubao-seedream-3-0-t2i-250415", "doubao-seedream-4-0-250828"),
            "火山方舟的 Key；模型名可填官网的模型 ID，或你在方舟建的接入点 ID（ep- 开头），以控制台为准。"
        ),
        ImageProvider(
            "silicon", "硅基流动 SiliconFlow", PROTO_SILICON,
            "https://api.siliconflow.cn/v1", "Kwai-Kolors/Kolors",
            listOf("Kwai-Kolors/Kolors", "black-forest-labs/FLUX.1-schnell"),
            "硅基流动的 Key；出图模型名带厂商前缀，以官网模型广场为准。"
        ),
        ImageProvider(
            "zhipu", "智谱 CogView", PROTO_OPENAI,
            "https://open.bigmodel.cn/api/paas/v4", "cogview-4",
            listOf("cogview-4", "cogview-4-250304", "cogview-3-flash"),
            "智谱开放平台 Key；模型名以官网为准。"
        ),
        ImageProvider(
            "qwen", "通义万相（阿里百炼）", PROTO_OPENAI,
            "https://dashscope.aliyuncs.com/compatible-mode/v1", "wan2.2-t2i-flash",
            listOf("wan2.2-t2i-flash", "wan2.2-t2i-plus", "qwen-image"),
            "阿里云百炼 Key；用兼容模式出图，模型名以百炼控制台为准。"
        ),
        ImageProvider(
            "custom", "自定义（OpenAI 兼容出图接口）", PROTO_OPENAI,
            "", "",
            emptyList(),
            "任何有 /images/generations 的 OpenAI 兼容网关都行：自己填 Base URL（通常以 /v1 结尾）、模型名、Key；本地网关 Key 可留空。"
        )
    )

    fun provider(id: String): ImageProvider? = providers.firstOrNull { it.id == id }

    data class ImageConfig(
        val providerId: String,
        val baseUrl: String,
        val model: String,
        val key: String
    ) {
        val provider: ImageProvider? get() = provider(providerId)
        val protocol: String get() = provider?.protocol ?: PROTO_OPENAI
    }

    /** 配置哪里不对：通过返回 null，不通过返回给用户看的一句话。 */
    fun validate(cfg: ImageConfig?): String? {
        if (cfg == null) return "还没配出图模型"
        if (cfg.provider == null) return "出图厂商不认识，重新选一家"
        if (!cfg.baseUrl.startsWith("http://") && !cfg.baseUrl.startsWith("https://")) {
            return "接口地址（Base URL）要以 http:// 或 https:// 开头"
        }
        if (cfg.model.isBlank()) return "还没填出图模型名"
        if (cfg.key.isBlank() && cfg.providerId != "custom") return "还没填出图模型的 API Key"
        return null
    }

    /** 各家接受的尺寸写法不一样：Gemini 不传 size（靠提示词说明比例），其余按厂商给常见尺寸。 */
    fun sizeParam(providerId: String, ratio: Ratio): String? = when (providerId) {
        "gemini" -> null
        "openai" -> when (ratio) {
            Ratio.LANDSCAPE -> "1536x1024"
            Ratio.SQUARE -> "1024x1024"
            Ratio.PORTRAIT -> "1024x1536"
        }
        "zhipu" -> when (ratio) {
            Ratio.LANDSCAPE -> "1344x768"
            Ratio.SQUARE -> "1024x1024"
            Ratio.PORTRAIT -> "768x1344"
        }
        "doubao" -> when (ratio) {
            Ratio.LANDSCAPE -> "1280x720"
            Ratio.SQUARE -> "1024x1024"
            Ratio.PORTRAIT -> "720x1280"
        }
        else -> when (ratio) {
            Ratio.LANDSCAPE -> "1280x720"
            Ratio.SQUARE -> "1024x1024"
            Ratio.PORTRAIT -> "768x1024"
        }
    }

    /** 出图提示词统一补一句画幅比例（Gemini 没 size 参数时靠这个；其它家也更有用）。 */
    fun promptWithRatio(prompt: String, ratio: Ratio): String =
        prompt.trimEnd() + "\n画面比例：${ratio.label}。"

    private val b64Regex = Regex("\"b64_json\"\\s*:\\s*\"([^\"]{40,})\"")
    private val urlRegex = Regex("\"url\"\\s*:\\s*\"([^\"{]+)\"")
    private val geminiDataRegex = Regex("\"data\"\\s*:\\s*\"([^\"]{80,})\"")
    private val messageRegex = Regex("\"message\"\\s*:\\s*\"([^\"]{1,300})\"")
    private val base64Chars = Regex("^[A-Za-z0-9+/=_-]+$")

    private fun unescape(s: String): String = s
        .replace("\\/", "/")
        .replace("\\n", "")
        .replace("\\r", "")
        .replace("\\t", "")
        .replace("\\u003d", "=")
        .replace("\\u002b", "+")
        .replace("\\u002f", "/")

    private fun cleanB64(raw: String): String? {
        val t = unescape(raw).trim()
        return t.takeIf { it.length >= 40 && base64Chars.matches(it) }
    }

    /** OpenAI 兼容返回里取图片 base64（data[0].b64_json / images[0].b64_json）。 */
    fun extractB64(json: String?): String? {
        if (json.isNullOrBlank()) return null
        val m = b64Regex.find(json) ?: return null
        return cleanB64(m.groupValues[1])
    }

    /** OpenAI 兼容返回里取图片地址（data[0].url / images[0].url）。 */
    fun extractUrl(json: String?): String? {
        if (json.isNullOrBlank()) return null
        val m = urlRegex.find(json) ?: return null
        return m.groupValues[1].replace("\\/", "/").replace("\\u0026", "&").trim()
            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    /** Gemini 返回里取第一张图片的 base64（parts[].inlineData.data）。 */
    fun extractGeminiB64(json: String?): String? {
        if (json.isNullOrBlank()) return null
        val m = geminiDataRegex.find(json) ?: return null
        return cleanB64(m.groupValues[1])
    }

    /** 从接口报错 JSON 里抠一句能看懂的说明。 */
    fun extractErrorMessage(json: String?): String? {
        if (json.isNullOrBlank()) return null
        val m = messageRegex.find(json) ?: return null
        return m.groupValues[1].replace("\\n", " ").replace("\\\"", "\"").trim().take(180)
    }
}
