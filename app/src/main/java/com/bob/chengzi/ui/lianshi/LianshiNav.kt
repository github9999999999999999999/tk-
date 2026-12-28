package com.bob.chengzi.ui.lianshi

/**
 * 聚合搜索导航纯逻辑（阶段3恢复 v24）：7 组 44 入口默认名单、nav_json 编解码、带词直达 URL 构建、
 * 本地检索（每日一句 + 书名/书源名）纯函数。JSON 编解码初稿由 SCNet-Max 生成，经审改：
 * 解析失败返回空列表由调用方回退默认名单；buildUrl 只替换 %s、不动已编码的 %3A。
 * 链接 2026-12-24 逐个抽查：多数 200；Ahmia 隐藏字段已轮换更新为 29f19b=41f7e9 并验证带词直达；
 * 搜狗跳验证码、微博访客墙、豆瓣/Perplexity 反爬 403、Brave 429、UP云搜本机连不上，
 * 卡片说明已如实标注，浏览器实机以 Bob 手机为准。已删站点不加回。
 */
import java.net.URLEncoder

object LianshiNav {
    data class Item(
        val name: String,
        val desc: String,
        val url: String,
        val home: String,
        val copy: Boolean,
        /** 稳定 id（如微信入口 wechat_search）；老 nav_json 无此字段解码为 ""。 */
        val id: String = ""
    )

    /** 微信搜一搜单入口 id（Bob 定版：只此一个，不加搜狗/site 凑四路）。 */
    const val WECHAT_ID = "wechat_search"
    const val WECHAT_PACKAGE = "com.tencent.mm"

    fun wechatItem(): Item = Item(
        "微信搜一搜",
        "复制关键词 · 打开微信粘贴到搜一搜",
        "",
        "",
        true,
        WECHAT_ID
    )

    data class MergeResult(
        val groups: List<Group>,
        val injected: Boolean,
        /** 调用方应把标记位存下：注入过一次后用户删掉也尊重删除、不重加。 */
        val markInjected: Boolean
    )

    /**
     * 老用户 nav_json 合并微信入口：已有微信入口不重复加；
     * alreadyInjected 标记位已置（注入过、可能已被用户删掉）不重加；
     * 否则注入「社区与生活」组首位（组被删则在原社区位置附近新建组）。
     */
    fun mergeWechatEntry(groups: List<Group>, alreadyInjected: Boolean): MergeResult {
        val hasWechat = groups.any { g ->
            g.items.any { it.id == WECHAT_ID || it.name.contains("微信搜一搜") }
        }
        if (hasWechat) return MergeResult(groups, injected = false, markInjected = true)
        if (alreadyInjected) return MergeResult(groups, injected = false, markInjected = true)
        val result = groups.map { it.copy(items = it.items.toMutableList()) }.toMutableList()
        val communityIndex = result.indexOfFirst { it.group == "社区与生活" }
        if (communityIndex >= 0) {
            val items = result[communityIndex].items.toMutableList()
            items.add(0, wechatItem())
            result[communityIndex] = result[communityIndex].copy(items = items)
        } else {
            result.add(minOf(2, result.size), Group("社区与生活", listOf(wechatItem())))
        }
        return MergeResult(result, injected = true, markInjected = true)
    }

    data class Group(val group: String, val items: List<Item>)

    fun encode(groups: List<Group>): String = buildString {
        append('[')
        groups.forEachIndexed { gi, g ->
            if (gi > 0) append(',')
            append("{\"group\":")
            appendJsonString(g.group)
            append(",\"items\":[")
            g.items.forEachIndexed { ii, item ->
                if (ii > 0) append(',')
                append("{\"name\":")
                appendJsonString(item.name)
                append(",\"desc\":")
                appendJsonString(item.desc)
                append(",\"url\":")
                appendJsonString(item.url)
                append(",\"home\":")
                appendJsonString(item.home)
                append(",\"copy\":")
                append(if (item.copy) "true" else "false")
                append(",\"id\":")
                appendJsonString(item.id)
                append('}')
            }
            append("]}")
        }
        append(']')
    }

    private fun StringBuilder.appendJsonString(s: String) {
        append('"')
        for (c in s) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') {
                    append("\\u")
                    append(c.code.toString(16).padStart(4, '0'))
                } else append(c)
            }
        }
        append('"')
    }

    fun decode(json: String): List<Group> {
        return try {
            val p = Parser(json)
            val result = p.parseRoot()
            p.skipWs()
            if (p.pos != json.length) throw IllegalArgumentException("trailing")
            result
        } catch (e: Exception) {
            emptyList<Group>()
        }
    }

    fun buildUrl(item: Item, keyword: String): String {
        if (item.copy || keyword.isBlank()) return item.home
        val encoded = URLEncoder.encode(keyword, "UTF-8").replace("+", "%20")
        return item.url.replace("%s", encoded)
    }

    private class Parser(private val s: String) {
        var pos = 0

        fun skipWs() {
            while (pos < s.length) {
                val c = s[pos]
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++ else break
            }
        }

        fun expect(ch: Char) {
            skipWs()
            if (pos >= s.length || s[pos] != ch) throw IllegalArgumentException("expected $ch at $pos")
            pos++
        }

        fun parseString(): String {
            skipWs()
            if (pos >= s.length || s[pos] != '"') throw IllegalArgumentException("expected string")
            pos++
            val sb = StringBuilder()
            while (true) {
                if (pos >= s.length) throw IllegalArgumentException("unterminated string")
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) throw IllegalArgumentException("bad escape")
                        val e = s[pos++]
                        when (e) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) throw IllegalArgumentException("bad unicode escape")
                                val hex = s.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("bad escape")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun parseBoolean(): Boolean {
            skipWs()
            return when {
                s.startsWith("true", pos) -> { pos += 4; true }
                s.startsWith("false", pos) -> { pos += 5; false }
                else -> throw IllegalArgumentException("expected boolean")
            }
        }

        fun parseItem(): Item {
            expect('{')
            var name = ""
            var desc = ""
            var url = ""
            var home = ""
            var copy = false
            var id = ""
            var first = true
            while (true) {
                skipWs()
                if (pos < s.length && s[pos] == '}') { pos++; break }
                if (!first) expect(',')
                first = false
                val key = parseString()
                expect(':')
                when (key) {
                    "name" -> name = parseString()
                    "desc" -> desc = parseString()
                    "url" -> url = parseString()
                    "home" -> home = parseString()
                    "copy" -> copy = parseBoolean()
                    "id" -> id = parseString()
                    else -> skipValue()
                }
            }
            return Item(name, desc, url, home, copy, id)
        }

        fun parseItems(): List<Item> {
            expect('[')
            val list = ArrayList<Item>()
            skipWs()
            if (pos < s.length && s[pos] == ']') { pos++; return list }
            while (true) {
                list.add(parseItem())
                skipWs()
                if (pos >= s.length) throw IllegalArgumentException("eof")
                if (s[pos] == ',') { pos++; continue }
                if (s[pos] == ']') { pos++; return list }
                throw IllegalArgumentException("bad items array")
            }
        }

        fun parseGroup(): Group {
            expect('{')
            var group = ""
            var items = emptyList<Item>()
            var first = true
            while (true) {
                skipWs()
                if (pos < s.length && s[pos] == '}') { pos++; break }
                if (!first) expect(',')
                first = false
                val key = parseString()
                expect(':')
                when (key) {
                    "group" -> group = parseString()
                    "items" -> items = parseItems()
                    else -> skipValue()
                }
            }
            return Group(group, items)
        }

        fun parseRoot(): List<Group> {
            expect('[')
            val list = ArrayList<Group>()
            skipWs()
            if (pos < s.length && s[pos] == ']') { pos++; return list }
            while (true) {
                list.add(parseGroup())
                skipWs()
                if (pos >= s.length) throw IllegalArgumentException("eof")
                if (s[pos] == ',') { pos++; continue }
                if (s[pos] == ']') { pos++; return list }
                throw IllegalArgumentException("bad group array")
            }
        }

        fun skipValue() {
            skipWs()
            if (pos >= s.length) throw IllegalArgumentException("eof")
            when (s[pos]) {
                '"' -> parseString()
                '{' -> skipObject()
                '[' -> skipArray()
                't', 'f' -> parseBoolean()
                'n' -> { if (s.startsWith("null", pos)) pos += 4 else throw IllegalArgumentException("bad literal") }
                else -> skipNumber()
            }
        }

        fun skipNumber() {
            skipWs()
            val start = pos
            while (pos < s.length) {
                val c = s[pos]
                if (c.isDigit() || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') pos++ else break
            }
            if (pos == start) throw IllegalArgumentException("bad number")
        }

        fun skipObject() {
            expect('{')
            skipWs()
            if (pos < s.length && s[pos] == '}') { pos++; return }
            while (true) {
                parseString()
                expect(':')
                skipValue()
                skipWs()
                if (pos >= s.length) throw IllegalArgumentException("eof")
                if (s[pos] == ',') { pos++; continue }
                if (s[pos] == '}') { pos++; return }
                throw IllegalArgumentException("bad object")
            }
        }

        fun skipArray() {
            expect('[')
            skipWs()
            if (pos < s.length && s[pos] == ']') { pos++; return }
            while (true) {
                skipValue()
                skipWs()
                if (pos >= s.length) throw IllegalArgumentException("eof")
                if (s[pos] == ',') { pos++; continue }
                if (s[pos] == ']') { pos++; return }
                throw IllegalArgumentException("bad array")
            }
        }
    }

    /** 默认导航：7 组 39 入口（原 45 入口，橙子版去掉 DuckDuckGo / 神马 / Ahmia / Venice / NoTrack / Duck.ai）。 */
    fun defaultGroups(): List<Group> = listOf(
            Group("宗教典籍", listOf(
                Item("CBETA 大藏经", "汉文大藏经全文检索", "https://cbetaonline.dila.edu.tw/zh/search?q=%s", "https://cbetaonline.dila.edu.tw/", false),
                Item("显密文库", "大德开示 · 显密论典 · 必应站内搜", "https://www.bing.com/search?q=site%3Axianmi.co+%s", "https://xianmi.co/", false),
                Item("智悲佛网", "佛学课程 · 网页版带词直达", "https://web.zhibeifw.com/#search/%s", "https://web.zhibeifw.com/", false),
            )),
            Group("全网搜索", listOf(
                Item("必应 Bing", "全网搜索 · 结果干净", "https://www.bing.com/search?q=%s", "https://www.bing.com/", false),
                Item("百度高级", "真高级搜索页 · 关键词已预填", "https://www.baidu.com/gaoji/advanced.html?q=%s", "https://www.baidu.com/gaoji/advanced.html", false),
                Item("谷歌高级", "真高级搜索页 · 关键词已预填", "https://www.google.com/advanced_search?as_q=%s&hl=zh-CN", "https://www.google.com/advanced_search?hl=zh-CN", false),
                Item("搜狗", "中文全网搜索 · 可能跳验证码", "https://www.sogou.com/web?query=%s", "https://www.sogou.com/", false),
                Item("360搜索", "自有索引 · 中文全网搜索", "https://m.so.com/s?q=%s", "https://www.so.com/", false),
                Item("Brave", "独立索引 · 无广告", "https://search.brave.com/search?q=%s", "https://search.brave.com/", false),
            )),
            Group("社区与生活", listOf(
                wechatItem(),
                Item("微博搜索", "微博官网直达 · 帖子热议 · 可能需登录", "https://s.weibo.com/weibo?q=%s", "https://weibo.com/", false),
                Item("豆瓣搜索", "书影音 · 小组日记 · 直达", "https://www.douban.com/search?q=%s", "https://www.douban.com/", false),
                Item("YouTube", "视频搜索 · 带词直达", "https://www.youtube.com/results?search_query=%s", "https://www.youtube.com/", false),
                Item("抖音搜索", "网页版视频搜索 · 可能需登录", "https://www.douyin.com/search/%s", "https://www.douyin.com/", false),
            )),
            Group("AI 搜索", listOf(
                Item("ChatGPT", "带词直达提问", "https://chatgpt.com/?q=%s", "https://chatgpt.com/", false),
                Item("Claude", "带词直达提问", "https://claude.ai/new?q=%s", "https://claude.ai/", false),
                Item("Gemini", "复制关键词 · 粘贴提问", "", "https://gemini.google.com/app", true),
                Item("Grok", "带词直达提问", "https://grok.com/?q=%s", "https://grok.com/", false),
                Item("Perplexity", "带词直达 AI 搜索", "https://www.perplexity.ai/search?q=%s", "https://www.perplexity.ai/", false),
                Item("DeepSeek", "复制关键词 · 粘贴提问", "", "https://chat.deepseek.com/", true),
                Item("Kimi", "复制关键词 · 粘贴提问", "", "https://www.kimi.com/", true),
                Item("豆包", "复制关键词 · 粘贴提问", "", "https://www.doubao.com/chat/", true),
                Item("元宝", "复制关键词 · 粘贴提问", "", "https://yuanbao.tencent.com/chat/", true),
                Item("通义千问", "复制关键词 · 粘贴提问", "", "https://www.qianwen.com/", true),
                Item("文心一言", "复制关键词 · 粘贴提问", "", "https://yiyan.baidu.com/", true),
                Item("讯飞星火", "复制关键词 · 粘贴提问", "", "https://xinghuo.xfyun.cn/desk", true),
                Item("博查 AI 搜索", "带词直达 AI 搜索", "https://bocha.cn/search?q=%s", "https://bocha.cn/", false),
                Item("秘塔 AI 搜索", "带词直达 AI 搜索", "https://metaso.cn/?q=%s", "https://metaso.cn/", false),
            )),
            Group("金融", listOf(
                Item("同花顺问财", "自然语言问句选股 · 带词直达", "https://www.iwencai.com/unifiedwap/result?w=%s", "https://www.iwencai.com/", false),
                Item("东方财富妙想", "金融AI · 复制关键词粘贴提问", "", "https://ai.eastmoney.com/home", true),
                Item("东方财富搜索", "股票基金资讯全站搜索", "https://so.eastmoney.com/news/s?keyword=%s", "https://fund.eastmoney.com/", false),
                Item("企查查", "企业查询 · 详情需登录", "https://www.qcc.com/web/search?key=%s", "https://www.qcc.com/", false),
            )),
            Group("网盘资源", listOf(
                Item("夸克搜索", "全网搜索直达 · 网盘资源多", "https://quark.sm.cn/s?q=%s", "https://quark.sm.cn/", false),
                Item("易搜网盘", "百度/阿里/夸克/迅雷多盘搜索 · 链接可能失效需转存", "https://yiso.fun/search?keyword=%s", "https://yiso.fun/", false),
                Item("UP云搜", "阿里云盘资源搜索 · 链接可能失效需转存", "https://www.upyunso.com/search?keyword=%s", "https://www.upyunso.com/", false),
            )),
            Group("实用网站", listOf(
                Item("中国哲学书电子化计划", "古籍原文全文 · ctext", "https://ctext.org/searchbooks.pl?if=gb&searchu=%s", "https://ctext.org/zhs", false),
                Item("SAT 大正藏", "大正藏全文检索 · 建议用繁体词", "https://21dzk.l.u-tokyo.ac.jp/SAT/ddb-sat2.php?mode=search&ai=1&key=%s", "https://21dzk.l.u-tokyo.ac.jp/SAT/", false),
                Item("国家统计局", "官方经济数据搜索", "https://www.stats.gov.cn/search/s?qt=%s", "https://www.stats.gov.cn/", false),
                Item("中国大学MOOC", "免费大学课程 · 学习需登录", "https://www.icourse163.org/search.htm?search=%s", "https://www.icourse163.org/", false),
            )),

    )

}

/**
 * 首页版式常量（v24 原数值，拆解报告第五节）与入口图标类型、模式页契约。
 * 颜色为 RGB 整数（无 alpha），界面层用 Color.rgb 取分量或 or 0xFF000000。
 */
object LianshiHomeSpec {
    const val PAPER_TOP = 0xFDF6E7       // RGB(253,246,231)
    const val PAPER_BOTTOM = 0xF7E7C7    // RGB(247,231,199)
    const val QUOTE_CARD = 0xFCECD5      // RGB(252,237,213) 浅桃卡
    const val INK = 0x2B2118             // RGB(43,33,24)
    const val MUTED = 0x7A6652           // RGB(122,102,82)
    const val ACCENT = 0xB06020          // RGB(176,96,32) 赭色
    const val MAROON = 0x6E1423          // RGB(110,20,35)
    const val MAROON2 = 0x8C2030         // RGB(140,32,48)
    const val GOLD = 0xC9962E            // RGB(201,150,46)
    const val GOLD_LIGHT = 0xE8C578      // RGB(232,197,120)
    const val MAGNIFIER_RED = 0xC6222E   // RGB(198,34,46)

    const val PAGE_PADDING_H_DP = 22
    const val PAGE_PADDING_TOP_DP = 26
    const val PAGE_PADDING_BOTTOM_DP = 22
    const val QUOTE_CARD_RADIUS_DP = 18
    const val ENTRY_ICON_DP = 58
    const val ENTRY_ROW1_TOP_DP = 28
    const val ENTRY_ROW2_TOP_DP = 12
    const val LIANSHI_ICON_DP = 88
    const val MAGNIFIER_DP = 54

    const val SPECIAL_DAY_SP = 17.5f
    const val QUOTE_LABEL_SP = 15f
    const val QUOTE_TEXT_SP = 23f
    const val QUOTE_SOURCE_SP = 14f
    const val QUOTE_HINT_SP = 12.5f
    const val ENTRY_LABEL_SP = 14.5f
    const val STUDY_HINT_SP = 15f

    /** v24 ModeIconView 类型映射；未知返回 -1。 */
    fun iconTypeFor(label: String): Int = when (label) {
        "入门经典" -> 0
        "本地导入" -> 1
        "感应录" -> 2
        "金融" -> 3
        "思维" -> 4
        "阅读" -> 5
        "比价" -> 7
        "金钱鼠" -> 8
        "健康" -> 9
        "写小说" -> 20
        "AI漫画" -> 21
        "AI出图" -> 22
        else -> -1
    }

    /** 首页入口：比价/金钱鼠/健康三入口横排（聚合保留）。 */
    fun homeEntries(): List<String> = listOf("比价", "金钱鼠", "健康")

    /** 首页第二行：AI漫画 / 写小说 / AI出图 三入口横排（与第一行同尺寸居中均分）。 */
    fun homeEntriesRow2(): List<String> = listOf("AI漫画", "写小说", "AI出图")
}
