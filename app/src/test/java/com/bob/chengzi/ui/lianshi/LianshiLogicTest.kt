package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LianshiLogicTest {

    // 每日一句：按日期轮换，同一天恒定，次日进一，越界回绕
    @Test
    fun quoteIndexRotatesByDate() {
        val size = 31552
        val d1 = LocalDate.of(2026, 12, 24)
        assertEquals(
            LianshiLogic.quoteIndex(d1, size, 0),
            LianshiLogic.quoteIndex(d1, size, 0)
        )
        assertEquals(
            (LianshiLogic.quoteIndex(d1, size, 0) + 1) % size,
            LianshiLogic.quoteIndex(d1.plusDays(1), size, 0)
        )
        // 点卡换句 offset 生效且回绕
        assertEquals(0, LianshiLogic.quoteIndex(d1, size, size - LianshiLogic.quoteIndex(d1, size, 0)))
        assertEquals(0, LianshiLogic.quoteIndex(d1, 0, 0))
    }

    @Test
    fun quoteLineParseTolerant() {
        val q = LianshiLogic.parseQuoteLine("若欲成就此功德门，应修十种广大行愿。\t普贤行愿品")
        assertEquals("若欲成就此功德门，应修十种广大行愿。", q.first)
        assertEquals("普贤行愿品", q.second)
        val noTab = LianshiLogic.parseQuoteLine("无出处的句子")
        assertEquals("无出处的句子", noTab.first)
        assertEquals("", noTab.second)
    }

    // 殊胜日已知点1：2026-12-23 藏历阿弥陀佛加持日（缺十五提前）
    @Test
    fun auspiciousTibetanKnownPoint() {
        val tibetan = LianshiLogic.parseDayMap("20261223:阿弥陀佛加持日;20261219:莲师荟供日")
        val terms = LianshiLogic.parseDayMap("20261222:冬至")
        val lines = LianshiLogic.specialDayLines(LocalDate.of(2026, 12, 23), tibetan, terms)
        assertTrue(lines.first.contains("藏历阿弥陀佛加持日"))
        assertTrue(lines.second.contains("农历十一月十五"))
    }

    // 殊胜日已知点2：2026-12-25 农历十一月十七 阿弥陀佛圣诞
    @Test
    fun auspiciousLunarKnownPoint() {
        val lines = LianshiLogic.specialDayLines(
            LocalDate.of(2026, 12, 25), emptyMap(), emptyMap()
        )
        assertTrue(lines.first.contains("阿弥陀佛圣诞"))
        assertTrue(lines.second.contains("农历十一月十七"))
        // 冬至节气
        val dongzhi = LianshiLogic.specialDayLines(
            LocalDate.of(2026, 12, 22), emptyMap(),
            LianshiLogic.parseDayMap("20261222:冬至")
        )
        assertTrue(dongzhi.first.contains("冬至"))
    }

    // 首页入口跳转契约（阶段3恢复v24）：阅读进书架，点莲师进模式页，放大镜进聚合导航，其余占位
    @Test
    fun entryTargetsContract() {
        assertEquals(LianshiLogic.Target.MODES, LianshiLogic.targetFor("橙子"))
        assertEquals(LianshiLogic.Target.SEARCH_HUB, LianshiLogic.targetFor("搜索"))
        assertEquals(LianshiLogic.Target.PRICE, LianshiLogic.targetFor("比价"))
        assertEquals(LianshiLogic.Target.FUND, LianshiLogic.targetFor("金钱鼠"))
        assertEquals(LianshiLogic.Target.HEALTH, LianshiLogic.targetFor("健康"))
    }

    // 联网核对：接口农历/节气与离线一致才算核对通过；冬月=十一月归一
    @Test
    fun onlineCheckMatchesOffline() {
        val ok = LianshiLogic.onlineCheckMatches(
            cnLunar = "冬月十七", extraInfo = "圣诞节",
            offlineLunarText = "农历十一月十七", offlineTerm = null
        )
        assertTrue(ok)
        val termOk = LianshiLogic.onlineCheckMatches(
            cnLunar = "冬月十四", extraInfo = "冬至",
            offlineLunarText = "农历十一月十四", offlineTerm = "冬至"
        )
        assertTrue(termOk)
        // 接口与离线不一致：不通过，界面保持离线显示不被带偏
        val mismatch = LianshiLogic.onlineCheckMatches(
            cnLunar = "冬月十六", extraInfo = "",
            offlineLunarText = "农历十一月十七", offlineTerm = null
        )
        assertFalse(mismatch)
    }

    // 断网/接口失败：解析返回 null，首页殊胜日仍按离线正常显示
    @Test
    fun onlineFailureFallsBackToOffline() {
        assertNull(LianshiLogic.parseOnlineCheck(null))
        assertNull(LianshiLogic.parseOnlineCheck(""))
        assertNull(LianshiLogic.parseOnlineCheck("<html>Just a moment...</html>"))
        assertNull(LianshiLogic.parseOnlineCheck("""{"code":1}"""))
        val parsed = LianshiLogic.parseOnlineCheck(
            """{"code":0,"type":{"cnLunar":"冬月十七","extra_info":"圣诞节"}}"""
        )
        assertEquals("冬月十七", parsed?.first)
        assertEquals("圣诞节", parsed?.second)
        // 离线显示不受联网失败影响
        val lines = LianshiLogic.specialDayLines(
            LocalDate.of(2026, 12, 25), emptyMap(), emptyMap()
        )
        assertTrue(lines.first.contains("阿弥陀佛圣诞"))
    }
}
