package com.bob.chengzi.ui.lianshi

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 橙子首页纯逻辑：每日一句轮换、殊胜日（离线历法）、入口契约、联网核对判定。
 * 历法口径复用旧自写版 v24：藏历普派与节气预生成表（assets/calendar/，2026-2100），
 * 农历换算表 1900-2100（源自 calendar.js lunarInfo，含 2057 年修正 0x06aa0），
 * 神佛圣诞按农历月日推算，名称统一「加持日」。不联网也能算，联网只做核对增强。
 */
object LianshiLogic {

    enum class Target { MODES, SEARCH_HUB, PRICE, FUND, HEALTH, NOVEL, COMIC, STORYBOARD }

    /** 入口契约：点橙子进「选一个打开」整页，红放大镜进聚合搜索导航；
     *  首页比价/金钱鼠/健康聚合保留；未知入口回「选一个打开」。 */
    fun targetFor(entry: String): Target = when (entry) {
        "橙子" -> Target.MODES
        "搜索" -> Target.SEARCH_HUB
        "比价" -> Target.PRICE
        "金钱鼠" -> Target.FUND
        "健康" -> Target.HEALTH
        "写小说" -> Target.NOVEL
        "AI漫画" -> Target.COMIC
        "AI出图" -> Target.STORYBOARD
        else -> Target.MODES
    }

    // ---------- 每日一句 ----------
    /** 按日期轮换：epochDay 取模，点卡 offset 换句；size<=0 返回 0 防崩。 */
    fun quoteIndex(date: LocalDate, size: Int, offset: Int): Int {
        if (size <= 0) return 0
        return Math.floorMod(date.toEpochDay() + offset, size.toLong()).toInt()
    }

    /** quotes.txt 每行「正文\t出处」；无 tab 时出处为空，不丢正文。 */
    fun parseQuoteLine(line: String): Pair<String, String> {
        val i = line.lastIndexOf('\t')
        return if (i > 0) line.substring(0, i).trim() to line.substring(i + 1).trim()
        else line.trim() to ""
    }

    // ---------- 殊胜日离线历法 ----------
    /** assets 预生成表格式：yyyyMMdd:名称;yyyyMMdd:名称;... */
    fun parseDayMap(data: String): Map<String, String> {
        val map = HashMap<String, String>()
        for (item in data.split(';')) {
            val i = item.indexOf(':')
            if (i > 0) map[item.substring(0, i).trim()] = item.substring(i + 1).trim()
        }
        return map
    }

    // 农历神佛圣诞/纪念日：月*100+日 -> 名称（旧版表原样复用）
    private val LUNAR_BIRTHDAYS = mapOf(
        101 to "弥勒菩萨圣诞", 109 to "玉皇大帝圣诞", 115 to "上元节 · 天官赐福",
        202 to "土地公圣诞", 203 to "文昌帝君圣诞",
        215 to "太上老君圣诞 · 释迦牟尼佛涅槃日",
        219 to "观世音菩萨圣诞", 221 to "普贤菩萨圣诞",
        303 to "玄天上帝圣诞 · 王母娘娘圣诞",
        315 to "保生大帝圣诞 · 赵公明财神圣诞",
        316 to "准提菩萨圣诞", 323 to "妈祖圣诞", 328 to "东岳大帝圣诞",
        404 to "文殊菩萨圣诞",
        408 to "释迦牟尼佛圣诞 · 浴佛节", 414 to "吕祖圣诞", 505 to "端午节",
        513 to "关圣帝君圣诞", 518 to "张天师圣诞",
        603 to "韦驮菩萨圣诞", 619 to "观世音菩萨成道日",
        623 to "火神祝融圣诞", 624 to "关圣帝君圣诞 · 雷祖圣诞",
        707 to "七夕", 713 to "大势至菩萨圣诞",
        715 to "中元节 · 佛欢喜日", 730 to "地藏王菩萨圣诞",
        815 to "中秋节 · 月光菩萨圣诞", 909 to "重阳节 · 斗姆元君圣诞",
        919 to "观世音菩萨出家日",
        930 to "药师佛圣诞", 1015 to "下元节", 1117 to "阿弥陀佛圣诞",
        1208 to "释迦牟尼佛成道日", 1223 to "祭灶日"
    )

    private fun dayKey(d: LocalDate): String =
        "%04d%02d%02d".format(d.year, d.monthValue, d.dayOfMonth)

    /** 返回 (主行, 副行)：今日殊胜日优先，副行农历日期 + 未来7天内预告（最多3条）。 */
    fun specialDayLines(
        today: LocalDate,
        tibetanMap: Map<String, String>,
        solarTermMap: Map<String, String>
    ): Pair<String, String> {
        val lunar = solarToLunar(today)
        val lunarText = "农历" + lunarMonthName(lunar[1], lunar[3] == 1) + lunarDayName(lunar[2])
        val todayNames = mutableListOf<String>()
        val upcoming = mutableListOf<String>()
        for (d in 0..7) {
            val date = today.plusDays(d.toLong())
            val key = dayKey(date)
            val names = mutableListOf<String>()
            tibetanMap[key]?.let { names.add("藏历$it") }
            solarTermMap[key]?.let { names.add(it) }
            val l = solarToLunar(date)
            if (l[3] == 0) LUNAR_BIRTHDAYS[l[1] * 100 + l[2]]?.let { names.add(it) }
            for (name in names) {
                if (d == 0) todayNames.add(name)
                else if (upcoming.size < 3) upcoming.add("${d}天后$name")
            }
        }
        return if (todayNames.isNotEmpty()) {
            "✦ 今日殊胜日 · " + todayNames.joinToString(" · ") to
                lunarText + if (upcoming.isEmpty()) "" else "　" + upcoming.joinToString(" · ")
        } else {
            lunarText to upcoming.joinToString(" · ")
        }
    }

    /** 今日离线农历文本与节气（供联网核对比对；节气无则 null）。 */
    fun offlineLunarAndTerm(
        today: LocalDate,
        solarTermMap: Map<String, String>
    ): Pair<String, String?> {
        val lunar = solarToLunar(today)
        val text = "农历" + lunarMonthName(lunar[1], lunar[3] == 1) + lunarDayName(lunar[2])
        return text to solarTermMap[dayKey(today)]
    }

    private fun lunarMonthName(m: Int, leap: Boolean): String {
        val names = arrayOf(
            "正月", "二月", "三月", "四月", "五月", "六月",
            "七月", "八月", "九月", "十月", "十一月", "十二月"
        )
        return (if (leap) "闰" else "") + names[m - 1]
    }

    private fun lunarDayName(d: Int): String {
        val names = arrayOf(
            "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
            "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
            "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
        )
        return names[d - 1]
    }

    // 农历换算（数据表 1900-2100，源自 calendar.js lunarInfo；2057 年已修正为 0x06aa0）
    private val LUNAR_INFO = intArrayOf(
        0x4bd8, 0x4ae0, 0xa570, 0x54d5, 0xd260, 0xd950, 0x16554, 0x56a0, 0x9ad0, 0x55d2,
        0x4ae0, 0xa5b6, 0xa4d0, 0xd250, 0x1d255, 0xb540, 0xd6a0, 0xada2, 0x95b0, 0x14977,
        0x4970, 0xa4b0, 0xb4b5, 0x6a50, 0x6d40, 0x1ab54, 0x2b60, 0x9570, 0x52f2, 0x4970,
        0x6566, 0xd4a0, 0xea50, 0x16a95, 0x5ad0, 0x2b60, 0x186e3, 0x92e0, 0x1c8d7, 0xc950,
        0xd4a0, 0x1d8a6, 0xb550, 0x56a0, 0x1a5b4, 0x25d0, 0x92d0, 0xd2b2, 0xa950, 0xb557,
        0x6ca0, 0xb550, 0x15355, 0x4da0, 0xa5b0, 0x14573, 0x52b0, 0xa9a8, 0xe950, 0x6aa0,
        0xaea6, 0xab50, 0x4b60, 0xaae4, 0xa570, 0x5260, 0xf263, 0xd950, 0x5b57, 0x56a0,
        0x96d0, 0x4dd5, 0x4ad0, 0xa4d0, 0xd4d4, 0xd250, 0xd558, 0xb540, 0xb6a0, 0x195a6,
        0x95b0, 0x49b0, 0xa974, 0xa4b0, 0xb27a, 0x6a50, 0x6d40, 0xaf46, 0xab60, 0x9570,
        0x4af5, 0x4970, 0x64b0, 0x74a3, 0xea50, 0x6b58, 0x5ac0, 0xab60, 0x96d5, 0x92e0,
        0xc960, 0xd954, 0xd4a0, 0xda50, 0x7552, 0x56a0, 0xabb7, 0x25d0, 0x92d0, 0xcab5,
        0xa950, 0xb4a0, 0xbaa4, 0xad50, 0x55d9, 0x4ba0, 0xa5b0, 0x15176, 0x52b0, 0xa930,
        0x7954, 0x6aa0, 0xad50, 0x5b52, 0x4b60, 0xa6e6, 0xa4e0, 0xd260, 0xea65, 0xd530,
        0x5aa0, 0x76a3, 0x96d0, 0x4afb, 0x4ad0, 0xa4d0, 0x1d0b6, 0xd250, 0xd520, 0xdd45,
        0xb5a0, 0x56d0, 0x55b2, 0x49b0, 0xa577, 0xa4b0, 0xaa50, 0x1b255, 0x6d20, 0xada0,
        0x14b63, 0x9370, 0x49f8, 0x4970, 0x64b0, 0x168a6, 0xea50, 0x6aa0, 0x1a6c4, 0xaae0,
        0x92e0, 0xd2e3, 0xc960, 0xd557, 0xd4a0, 0xda50, 0x5d55, 0x56a0, 0xa6d0, 0x55d4,
        0x52d0, 0xa9b8, 0xa950, 0xb4a0, 0xb6a6, 0xad50, 0x55a0, 0xaba4, 0xa5b0, 0x52b0,
        0xb273, 0x6930, 0x7337, 0x6aa0, 0xad50, 0x14b55, 0x4b60, 0xa570, 0x54e4, 0xd160,
        0xe968, 0xd520, 0xdaa0, 0x16aa6, 0x56d0, 0x4ae0, 0xa9d4, 0xa2d0, 0xd150, 0xf252,
        0xd520
    )

    private fun leapMonth(y: Int) = LUNAR_INFO[y - 1900] and 0xf
    private fun leapDays(y: Int): Int =
        if (leapMonth(y) == 0) 0 else if (LUNAR_INFO[y - 1900] and 0x10000 != 0) 30 else 29

    private fun lunarYearDays(y: Int): Int {
        var sum = 348
        val info = LUNAR_INFO[y - 1900]
        var i = 0x8000
        while (i > 0x8) {
            if (info and i != 0) sum += 1
            i = i shr 1
        }
        return sum + leapDays(y)
    }

    private fun lunarMonthDays(y: Int, m: Int): Int =
        if (LUNAR_INFO[y - 1900] and (0x10000 shr m) != 0) 30 else 29

    /** 返回 {农历年, 月, 日, 是否闰月(1/0)}；基准 1900-01-31 = 农历正月初一。 */
    fun solarToLunar(date: LocalDate): IntArray {
        var offset = ChronoUnit.DAYS.between(LocalDate.of(1900, 1, 31), date)
        var year = 1900
        while (year < 2100 && offset >= lunarYearDays(year)) {
            offset -= lunarYearDays(year)
            year++
        }
        val leap = leapMonth(year)
        var isLeap = false
        var month = 1
        while (month <= 12) {
            val md: Int
            if (leap > 0 && month == leap + 1 && !isLeap) {
                md = leapDays(year)
                isLeap = true
                month--
            } else {
                md = lunarMonthDays(year, month)
            }
            if (offset < md) break
            offset -= md
            if (isLeap && month == leap) isLeap = false
            month++
        }
        return intArrayOf(year, month, (offset + 1).toInt(), if (isLeap) 1 else 0)
    }

    // ---------- 联网核对（增强，不覆盖离线） ----------
    private val SOLAR_TERMS = setOf(
        "小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨",
        "立夏", "小满", "芒种", "夏至", "小暑", "大暑", "立秋", "处暑",
        "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"
    )

    /** 接口农历写法归一：冬月=十一月、腊月=十二月，去「农历」前缀与闰字差异保留。 */
    fun normalizeLunarText(text: String): String = text.trim()
        .removePrefix("农历")
        .replace("冬月", "十一月")
        .replace("腊月", "十二月")
        .replace("正月", "正月")

    /**
     * 联网核对判定：接口 cnLunar 与离线农历一致，且（离线今日有节气时接口 extra_info 含该节气，
     * 接口 extra_info 是节气名时离线也须是同一节气）才算通过。
     * 藏历不在核对范围（无可靠公开普派源），永不因联网结果改动藏历显示。
     */
    fun onlineCheckMatches(
        cnLunar: String,
        extraInfo: String,
        offlineLunarText: String,
        offlineTerm: String?
    ): Boolean {
        if (cnLunar.isBlank()) return false
        if (normalizeLunarText(cnLunar) != normalizeLunarText(offlineLunarText)) return false
        val extra = extraInfo.trim()
        if (offlineTerm != null && !extra.contains(offlineTerm)) return false
        if (extra in SOLAR_TERMS && extra != offlineTerm) return false
        return true
    }

    /**
     * 解析 holiday.ailcc.com 接口响应（timor 同构）：{"code":0,"type":{"cnLunar":"冬月十七","extra_info":"圣诞节"}}
     * 断网/被墙/格式异常一律返回 null，调用方静默回退离线显示。
     * 用正则抽字段避免为核对引入 JSON 依赖与异常面。
     */
    fun parseOnlineCheck(json: String?): Pair<String, String>? {
        if (json.isNullOrBlank()) return null
        if (!json.contains("\"code\":0") && !json.contains("\"code\": 0")) return null
        val lunar = Regex("\"cnLunar\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1)
            ?: return null
        if (lunar.isBlank()) return null
        val extra = Regex("\"extra_info\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1) ?: ""
        return lunar to extra
    }
}
