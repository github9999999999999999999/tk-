package com.bob.chengzi.ui.lianshi

/**
 * AI 漫画 / AI 出图（视频分镜）的纯逻辑（不碰 Android，单测可直接跑）：
 * 画风列表、分格/镜头数据结构与编解码、AI 拆解结果容错解析、角色长相卡、
 * 出图提示词、每页格数分页与版式行数。
 */
object LianshiVisualLogic {

    const val TYPE_COMIC = "comic"
    const val TYPE_SHOT = "shot"
    const val MAX_PANELS = 16
    const val MAX_SHOTS = 12
    const val MAX_CHARS = 6

    data class Style(val id: String, val name: String, val prompt: String)

    val styles: List<Style> = listOf(
        Style("guofeng", "国风彩漫", "中国国风彩色漫画，工笔细线勾边，清雅柔和上色，人物俊秀"),
        Style("riman_color", "日漫彩漫", "日本彩色漫画风格，清晰线稿，明快上色，二次元动漫感"),
        Style("riman", "日漫黑白", "日本黑白漫画风格，清晰墨线，网点纸阴影，强分镜感"),
        Style("hanman", "韩漫厚涂", "韩国网络漫画风格，细腻厚涂，光影通透，唯美人物"),
        Style("shuicai", "水彩绘本", "水彩手绘绘本风格，柔和晕染，温暖色调"),
        Style("dongman3d", "3D 动画", "3D 动画电影风格，圆润可爱，电影级光影，皮克斯质感"),
        Style("xieshi", "电影写实", "电影剧照风格，写实摄影，电影级布光，35mm 胶片质感"),
        Style("pixel", "像素复古", "像素艺术风格，复古游戏画面，清晰像素块")
    )

    fun style(id: String?): Style = styles.firstOrNull { it.id == id } ?: styles.first()

    // ---------- 数据结构 ----------

    /** 漫画一格：画面 / 出场角色 / 台词或旁白 / 景别。 */
    data class Panel(val desc: String, val cast: String = "", val line: String = "", val shot: String = "")

    /** 视频分镜一镜：景别 / 运镜 / 时长(秒) / 画面 / 台词或旁白。 */
    data class Shot(val shot: String, val move: String, val duration: String, val desc: String, val line: String = "")

    // ---------- 编解码（tab 分隔，一行一条） ----------

    private fun clean(s: String): String = s.replace(Regex("[\\t\\r\\n]+"), " ").trim()

    fun encodePanels(list: List<Panel>): String = list.joinToString("\n") {
        listOf(it.desc, it.cast, it.line, it.shot).joinToString("\t") { f -> clean(f) }
    }

    fun parsePanels(text: String?): List<Panel> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<Panel>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 4) continue
            val desc = p[0].trim()
            if (desc.isEmpty()) continue
            out.add(Panel(desc, p[1].trim(), p[2].trim(), p[3].trim()))
        }
        return out
    }

    fun encodeShots(list: List<Shot>): String = list.joinToString("\n") {
        listOf(it.shot, it.move, it.duration, it.desc, it.line).joinToString("\t") { f -> clean(f) }
    }

    fun parseShots(text: String?): List<Shot> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<Shot>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 5) continue
            val desc = p[3].trim()
            if (desc.isEmpty()) continue
            out.add(Shot(p[0].trim(), p[1].trim(), normalizeDuration(p[2]), desc, p[4].trim()))
        }
        return out
    }

    /** 时长统一成 1~30 的纯数字字符串（秒）；填不出数字就当 4 秒。 */
    fun normalizeDuration(raw: String): String {
        val n = Regex("\\d+").find(raw)?.value?.toIntOrNull() ?: 4
        return n.coerceIn(1, 30).toString()
    }

    // ---------- AI 拆解：提示词 ----------

    fun comicSystem(): String = "你是专业漫画编剧兼分镜师。很会把握节奏、画面感和钩子。只按要求输出，不写解释。"

    fun shotSystem(): String = "你是专业影视分镜师。很懂镜头语言、景别、运镜和节奏。只按要求输出，不写解释。"

    fun decomposePanelsPrompt(source: String, style: Style, maxPanels: Int = 14): String = buildString {
        append("把下面这段故事改编成一套多格漫画的分格脚本。\n")
        append("画风：").append(style.name).append("（").append(style.prompt).append("）。\n")
        append("要求：\n")
        append("1. 拆成 8 到 ").append(maxPanels).append(" 格。每格只画一个瞬间，有起承转合；第一格要抓人，最后一格留钩子。\n")
        append("2. 每行一格，用竖线「｜」分隔 4 项，格式：画面｜出场角色｜台词或旁白｜景别\n")
        append("3. 画面：写清地点、谁在做什么、表情动作、关键道具和氛围，40 字以内，要具体到能直接画出来。\n")
        append("4. 出场角色：只写名字，多个用顿号隔开；没人物就写 无。\n")
        append("5. 台词或旁白：口语、简短，25 字以内；对白写成「名字：台词」；旁白写成「旁白：……」。纯画面写 无。\n")
        append("6. 景别：只从 远景、全景、中景、近景、特写 里选一个。\n")
        append("7. 只输出格，一行一格，不要编号、不要表头、不要解释、不要空行。\n\n")
        append("故事原文：\n")
        append(source.trim().take(3000))
    }

    fun decomposeShotsPrompt(source: String, style: Style, maxShots: Int = 10): String = buildString {
        append("把下面这段故事拆成一段短视频的分镜镜头表（给图生视频用）。\n")
        append("画风：").append(style.name).append("（").append(style.prompt).append("）。\n")
        append("要求：\n")
        append("1. 拆成 6 到 ").append(maxShots).append(" 个镜头，每个 3 到 6 秒，总时长大约 30 到 60 秒。\n")
        append("2. 每行一镜，用竖线「｜」分隔 5 项，格式：景别｜运镜｜时长｜画面｜台词或旁白\n")
        append("3. 景别：远景、全景、中景、近景、特写 里选一个。\n")
        append("4. 运镜：固定镜头、缓推、缓拉、横移、跟拍、摇镜、俯拍、仰拍、升降 里选一个。\n")
        append("5. 时长：只写数字（秒），比如 4。\n")
        append("6. 画面：只写这一镜最关键的一个画面（首帧），写清人物、动作、环境、光线，40 字以内，适合横屏 16:9。\n")
        append("7. 台词或旁白：口语、简短，25 字以内；旁白写成「旁白：……」。没有就写 无。\n")
        append("8. 只输出镜头，一行一镜，不要编号、不要表头、不要解释、不要空行。\n\n")
        append("故事原文：\n")
        append(source.trim().take(3000))
    }

    fun charsPrompt(source: String): String = buildString {
        append("从下面故事里找出 1 到 5 个主要角色，给每人写一张固定的外貌设定卡，以后每张图都照着画，保证同一个角色每张图长得一样。\n")
        append("每行一个角色，格式：名字：性别、年龄、发型发色、脸型、眼镜（有无、框形、颜色）、常穿服装（颜色和款式）、配饰、标志性物件。\n")
        append("只写外貌特征，不写性格和剧情；故事没写的可以合理补充；名字就是以后称呼，不要换叫法；一行一个，不要编号、不要解释。\n\n")
        append("故事原文：\n")
        append(source.trim().take(2000))
    }

    // ---------- 视频分镜提示词（可改，占位符 {{...}}） ----------

    const val P_SHOT_DECOMPOSE = "shot_decompose"
    const val P_SHOT_FRAME = "shot_frame"
    const val P_SHOT_VIDEO = "shot_video"
    const val P_SHOT_CHARS = "shot_chars"
    val SHOT_PROMPT_KEYS = listOf(P_SHOT_DECOMPOSE, P_SHOT_FRAME, P_SHOT_VIDEO, P_SHOT_CHARS)

    fun shotPromptName(key: String): String = when (key) {
        P_SHOT_DECOMPOSE -> "拆镜头表"
        P_SHOT_FRAME -> "出首帧图"
        P_SHOT_VIDEO -> "图生视频动作"
        P_SHOT_CHARS -> "生成角色卡"
        else -> key
    }

    fun shotPromptHelp(): String =
        "改完保存，下次生成立刻生效；可恢复默认，也会留上一版。\n" +
            "占位符：{{style}} 画风、{{source}} 故事原文、{{maxShots}} 镜头数、{{chars}} 角色卡、" +
            "{{desc}} 这一镜画面、{{shot}} 景别、{{move}} 运镜、{{duration}} 时长、{{line}} 台词。\n" +
            "不能改的：模型、Key、输出格式（镜头表/角色卡）、每镜 3～6 秒、分镜表字段。"

    fun defaultShotPrompt(key: String): String = when (key) {
        P_SHOT_DECOMPOSE -> """把下面这段故事拆成一段短视频的分镜镜头表（给图生视频用）。
画风：{{style}}。
要求：
1. 拆成 6 到 {{maxShots}} 个镜头，每个 3 到 6 秒，总时长大约 30 到 60 秒。
2. 每行一镜，用竖线「｜」分隔 5 项，格式：景别｜运镜｜时长｜画面｜台词或旁白
3. 景别：远景、全景、中景、近景、特写 里选一个。
4. 运镜：固定镜头、缓推、缓拉、横移、跟拍、摇镜、俯拍、仰拍、升降 里选一个。
5. 时长：只写数字（秒），比如 4。
6. 画面：只写这一镜最关键的一个画面（首帧），写清人物、动作、环境、光线，40 字以内，适合横屏 16:9。
7. 台词或旁白：口语、简短，25 字以内；旁白写成「旁白：……」。没有就写 无。
8. 只输出镜头，一行一镜，不要编号、不要表头、不要解释、不要空行。

故事原文：
{{source}}"""

        P_SHOT_FRAME -> """【画风】{{style}}。
【用途】视频分镜关键帧，横屏 16:9 宽银幕构图。
【这一镜的画面】{{desc}}
【景别】{{shot}}
【运镜】{{move}}
【角色固定长相（必须保持一致，逐个照抄）】
{{chars}}
要求：只画这一镜的单幅画面，横屏宽画幅，电影感构图；人物头顶、脸、眼镜、手和道具必须完整入画，头顶留出画面高度至少 1/5 的空白；不要裁头；不要画分格边框，不要画任何文字、字幕、对白气泡、台标、logo、水印。"""

        P_SHOT_VIDEO -> """时长 {{duration}} 秒。镜头{{move}}。
{{desc}}
人物：{{chars}}
要求：只做一个主要小动作，其他人轻微动作；人物面部不变形，衣服和道具不变样；不换场景，不要文字、不要字幕、不要水印。
台词（只用于配音，不要出现在画面里）：{{line}}"""

        P_SHOT_CHARS -> """从下面故事里找出 1 到 5 个主要角色，给每人写一张固定的外貌设定卡，以后每张图都照着画，保证同一个角色每张图长得一样。
每行一个角色，格式：名字：性别、年龄、发型发色、脸型、眼镜（有无、框形、颜色）、常穿服装（颜色和款式）、配饰、标志性物件。
只写外貌特征，不写性格和剧情；故事没写的可以合理补充；名字就是以后称呼，不要换叫法；一行一个，不要编号、不要解释。

故事原文：
{{source}}"""

        else -> ""
    }

    fun renderPrompt(template: String, vars: Map<String, String>): String {
        var out = template
        for ((k, v) in vars) out = out.replace("{{$k}}", v)
        return out
    }

    fun buildShotDecomposePrompt(source: String, style: Style, maxShots: Int = 10, custom: String? = null): String {
        val tpl = custom?.takeIf { it.isNotBlank() } ?: defaultShotPrompt(P_SHOT_DECOMPOSE)
        return renderPrompt(
            tpl,
            mapOf(
                "style" to "${style.name}（${style.prompt}）",
                "source" to source.trim().take(3000),
                "maxShots" to maxShots.toString()
            )
        )
    }

    // ---------- 出图提示词 ----------

    fun buildComicPrompt(style: Style, chars: String, panel: Panel): String = buildString {
        append("【画风】").append(style.prompt).append("。\n")
        append("【这一格的画面】").append(panel.desc).append("\n")
        if (panel.shot.isNotBlank()) append("【景别】").append(panel.shot).append("\n")
        if (panel.cast.isNotBlank()) append("【出场角色】").append(panel.cast).append("\n")
        val c = chars.trim()
        if (c.isNotEmpty()) append("【角色固定长相（必须保持一致，逐个照抄）】\n").append(c).append("\n")
        append("要求：只画这一格的单幅画面，主体清楚、构图完整；人物头顶、脸、眼镜必须完整入画，头顶留出画面高度至少 1/5 的空白；不要裁头；")
        append("不要画分格边框，不要画任何文字、对白气泡、字幕、logo、水印。")
    }

    fun buildShotPrompt(style: Style, chars: String, shot: Shot, customTemplate: String? = null): String {
        val tpl = customTemplate?.takeIf { it.isNotBlank() } ?: defaultShotPrompt(P_SHOT_FRAME)
        return renderPrompt(
            tpl,
            mapOf(
                "style" to style.prompt,
                "chars" to chars.trim().ifEmpty { "（还没填角色卡）" },
                "desc" to shot.desc,
                "shot" to shot.shot.ifBlank { "中景" },
                "move" to shot.move.ifBlank { "固定镜头" },
                "duration" to shot.duration,
                "line" to shot.line.ifBlank { "无" }
            )
        )
    }

    /** 图生视频动作提示词（复制去图生视频工具用；本 App 只出首帧图）。 */
    fun buildShotVideoPrompt(shot: Shot, chars: String, customTemplate: String? = null): String {
        val tpl = customTemplate?.takeIf { it.isNotBlank() } ?: defaultShotPrompt(P_SHOT_VIDEO)
        return renderPrompt(
            tpl,
            mapOf(
                "style" to "",
                "chars" to chars.trim().ifEmpty { "（还没填角色卡）" },
                "desc" to shot.desc,
                "shot" to shot.shot.ifBlank { "中景" },
                "move" to shot.move.ifBlank { "固定镜头" },
                "duration" to shot.duration,
                "line" to shot.line.ifBlank { "无" }
            )
        )
    }

    /** 视频分镜角色卡提示词（可改）。 */
    fun buildShotCharsPrompt(source: String, custom: String? = null): String {
        val tpl = custom?.takeIf { it.isNotBlank() } ?: defaultShotPrompt(P_SHOT_CHARS)
        return renderPrompt(tpl, mapOf("source" to source.trim().take(2000)))
    }

    // ---------- AI 返回容错解析 ----------

    private val emptyWords = setOf("无", "没有", "—", "-", "/", "n/a", "none", "空", "暂无", "（无）", "(无)")

    /** 清洗一行 AI 返回：去代码块符号、粗体、列表符、编号、「第1格：」前缀、表格外框。 */
    private fun cleanAiLine(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        if (s.startsWith("```")) return ""
        s = s.replace("**", "").trim()
        s = s.replace(Regex("^[-*•·]+\\s*"), "")
        s = s.replace(Regex("^\\d+\\s*[.、)）：:]\\s*"), "")
        s = s.replace(Regex("^[（(]\\d+[)）]\\s*"), "")
        s = s.replace(Regex("^第\\s*[0-9一二三四五六七八九十百]+\\s*[格镜]\\s*[:：]?\\s*"), "")
        s = s.replace(Regex("^[【\\[]\\s*\\d+\\s*[】\\]]\\s*"), "")
        if ((s.startsWith("|") && s.endsWith("|")) || (s.startsWith("｜") && s.endsWith("｜"))) {
            s = s.substring(1, s.length - 1).trim()
        }
        if (s.matches(Regex("^[\\s|｜:：\\-]+$"))) return ""
        return s
    }

    private fun blankToEmpty(s: String): String {
        val t = s.trim().trim('"', '“', '”', '「', '」')
        return if (t.isEmpty() || t.lowercase() in emptyWords) "" else t
    }

    private fun splitFields(line: String): List<String> {
        val sb = StringBuilder(line)
        // 全角竖线统一成半角，便于 split
        val half = sb.toString().replace('｜', '|')
        return half.split('|').map { it.trim().trim('*', '`').trim() }
    }

    fun parsePanelsFromAi(raw: String?, limit: Int = MAX_PANELS): List<Panel> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<Panel>()
        for (rawLine in raw.replace("\r", "").lines()) {
            val line = cleanAiLine(rawLine)
            if (line.isEmpty()) continue
            if (line.count { it == '|' || it == '｜' } < 2) continue
            val p = splitFields(line)
            if (p.size < 3) continue
            val desc = blankToEmpty(p[0])
            if (desc.isEmpty()) continue
            if (desc.contains("画面") && p[1].contains("角色")) continue
            val castRaw = if (p.size >= 2) blankToEmpty(p[1]) else ""
            val cast = if (castRaw.isEmpty()) "" else castRaw.replace(Regex("[、,，\\s]+"), "、").trim('、')
            val lineText = if (p.size >= 3) blankToEmpty(p[2]) else ""
            val shot = if (p.size >= 4) blankToEmpty(p[3]) else ""
            out.add(Panel(desc, cast, lineText, shot))
            if (out.size >= limit) break
        }
        return out
    }

    fun parseShotsFromAi(raw: String?, limit: Int = MAX_SHOTS): List<Shot> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<Shot>()
        for (rawLine in raw.replace("\r", "").lines()) {
            val line = cleanAiLine(rawLine)
            if (line.isEmpty()) continue
            if (line.count { it == '|' || it == '｜' } < 3) continue
            var p = splitFields(line)
            // 有的模型会多带一列镜号，去掉
            if (p.size >= 6 && p[0].matches(Regex("^(镜\\s*\\d+|镜头\\s*\\d*|\\d+)$"))) p = p.drop(1)
            if (p.size < 4) continue
            if (p[0].contains("景别") && p[1].contains("运镜")) continue
            val shot = blankToEmpty(p[0]).ifEmpty { "中景" }
            val move = blankToEmpty(p[1])
            val dur = normalizeDuration(p[2])
            val desc = blankToEmpty(p[3])
            if (desc.isEmpty()) continue
            val lineText = if (p.size >= 5) blankToEmpty(p[4]) else ""
            out.add(Shot(shot, move, dur, desc, lineText))
            if (out.size >= limit) break
        }
        return out
    }

    fun parseCharacters(raw: String?, limit: Int = MAX_CHARS): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<String>()
        for (rawLine in raw.replace("\r", "").lines()) {
            var line = cleanAiLine(rawLine)
            if (line.isEmpty()) continue
            if (line.startsWith("```") || line.startsWith("【")) continue
            line = line.trim('*', '`', ' ')
            if (line.length < 4) continue
            if (line.startsWith("好的") || line.startsWith("以下") || line.startsWith("角色如下") || line.startsWith("主要角色")) continue
            if (line.endsWith("：") || line.endsWith(":")) continue
            if (!line.contains("：") && !line.contains(":")) {
                // 有的模型用「名字｜外貌」或「名字 - 外貌」：统一成冒号
                val cut = line.indexOfFirst { it == '｜' || it == '|' }
                if (cut > 0) {
                    line = line.substring(0, cut).trim() + "：" + line.substring(cut + 1).trim()
                } else continue
            }
            if (line.isEmpty()) continue
            out.add(line)
            if (out.size >= limit) break
        }
        return out
    }

    // ---------- 分页与版式 ----------

    /** 每页 3-6 格：6 格以内一页；更多时按每 4 格一页均分（每页不少于 3 格）。 */
    fun paginate(panelCount: Int): List<Int> {
        if (panelCount <= 0) return emptyList()
        if (panelCount <= 6) return listOf(panelCount)
        val pages = (panelCount + 3) / 4
        val base = panelCount / pages
        val extra = panelCount % pages
        return (0 until pages).map { base + if (it < extra) 1 else 0 }
    }

    /** 一页里每行放几格（行从上往下；1=整行一格，2=一行两格）。 */
    fun rowsForPage(count: Int): List<Int> = when (count) {
        1 -> listOf(1)
        2 -> listOf(1, 1)
        3 -> listOf(1, 2)
        4 -> listOf(2, 2)
        5 -> listOf(1, 2, 2)
        else -> listOf(2, 2, 2)
    }

    // ---------- 标题与文件名 ----------

    fun suggestTitle(kind: String, sourceLabel: String, sourceText: String): String {
        val suffix = if (kind == TYPE_SHOT) " · 分镜" else " · 漫画"
        val base = sourceLabel.trim().ifEmpty {
            val s = sourceText.trim().replace(Regex("\\s+"), " ")
            if (s.isEmpty()) "未命名" else "粘贴文字：" + s.take(12) + (if (s.length > 12) "…" else "")
        }
        return base + suffix
    }

    fun safeFileName(raw: String): String {
        val s = raw.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_')
        return s.take(40).ifEmpty { "未命名" }
    }
}
