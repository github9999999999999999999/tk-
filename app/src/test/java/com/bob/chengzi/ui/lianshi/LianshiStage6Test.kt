package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * 阶段6：首页三入口恢复（比价/金钱鼠/健康）纯逻辑契约。
 * 公式例子手算可核：回撤 [1,1.2,0.9,1.1]=25%；定投 1 年=12 期；
 * 容量 500ml×6=3L、5L×2=10L、2瓶装500ml=1L；海纳额度 27000 提醒/30000 停。
 */
class LianshiStage6Test {

    @Test
    fun homeEntriesRouteToRealTools() {
        assertEquals(LianshiLogic.Target.PRICE, LianshiLogic.targetFor("比价"))
        assertEquals(LianshiLogic.Target.FUND, LianshiLogic.targetFor("金钱鼠"))
        assertEquals(LianshiLogic.Target.HEALTH, LianshiLogic.targetFor("健康"))
        // 阶段7占位全删：未知入口回「选一个打开」；金钱鼠/健康聚合保留
        assertEquals(LianshiLogic.Target.MODES, LianshiLogic.targetFor("入门经典"))
    }

    @Test
    fun hainaQuotaStates() {
        assertEquals(LianshiToolsLogic.Quota.OK, LianshiToolsLogic.quotaState(0))
        assertEquals(LianshiToolsLogic.Quota.OK, LianshiToolsLogic.quotaState(26999))
        assertEquals(LianshiToolsLogic.Quota.WARN, LianshiToolsLogic.quotaState(27000))
        assertEquals(LianshiToolsLogic.Quota.WARN, LianshiToolsLogic.quotaState(29999))
        assertEquals(LianshiToolsLogic.Quota.STOP, LianshiToolsLogic.quotaState(30000))
    }

    @Test
    fun titleLitersParsesCapacityTimesCount() {
        assertEquals(3.0, LianshiToolsLogic.titleLiters("鲁花花生油 500ml×6瓶"), 0.001)
        assertEquals(10.0, LianshiToolsLogic.titleLiters("金龙鱼大豆油 5L×2桶"), 0.001)
        assertEquals(1.0, LianshiToolsLogic.titleLiters("2瓶装500ml 橄榄油"), 0.001)
        assertEquals(5.0, LianshiToolsLogic.titleLiters("花生油 5升"), 0.001)
        assertEquals(0.0, LianshiToolsLogic.titleLiters("花生油 礼盒装"), 0.001)
    }

    @Test
    fun maxDrawdownHandChecked() {
        assertEquals(25.0, LianshiToolsLogic.maxDrawdown(listOf(1.0, 1.2, 0.9, 1.1)), 0.001)
        assertEquals(0.0, LianshiToolsLogic.maxDrawdown(listOf(1.0, 1.1, 1.2)), 0.001)
        assertEquals(0.0, LianshiToolsLogic.maxDrawdown(emptyList()), 0.001)
    }

    @Test
    fun feeCalcBoundaries() {
        // A 0.15% 一次性 vs C 0.4%/年，10000 元持有 3 年：A 约 14.98 元，C 约 119.52 元，A 划算
        val r = LianshiToolsLogic.feeCalc(10000.0, 0.15, 0.4, 3.0)
        assertEquals(14.98, r.aCost, 0.05)
        assertEquals(119.52, r.cCost, 0.05)
        assertTrue(r.breakevenYears in 0.3..0.45)
        // 零费率边界不崩、不除零
        assertTrue(LianshiToolsLogic.feeCalc(10000.0, 0.0, 0.4, 3.0).breakevenYears == 0.0)
        assertTrue(LianshiToolsLogic.feeCalc(10000.0, 0.15, 0.0, 3.0).breakevenYears.isInfinite())
        assertTrue(LianshiToolsLogic.feeCalc(10000.0, 0.0, 0.0, 3.0).breakevenYears.isNaN())
    }

    private fun ts(y: Int, m: Int, d: Int): Long {
        val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        c.set(y, m - 1, d, 12, 0, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    @Test
    fun fundReturnByCalendarMonths() {
        // 2025-12-25 净值 1.0，2026-12-25 净值 1.2，近1年 = +20%
        val series = listOf(ts(2025, 12, 25) to 1.0, ts(2026, 6, 25) to 1.1, ts(2026, 12, 25) to 1.2)
        assertEquals(20.0, LianshiToolsLogic.fundReturn(series, ts(2026, 12, 25), 12), 0.001)
        // 历史不足（基准点离目标日太远）返回 NaN，不拿成立初净值硬凑
        assertTrue(LianshiToolsLogic.fundReturn(series, ts(2026, 12, 25), 36).isNaN())
    }

    @Test
    fun dcaOneYearIsTwelvePeriods() {
        // 25 个月每月一点净值恒为 1.0，每月投 1000，取最后 12 期
        val series = (0 until 25).map { i ->
            val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
            c.set(2024, 11, 15, 12, 0, 0); c.add(Calendar.MONTH, i)
            c.timeInMillis to 1.0
        }
        val r = LianshiToolsLogic.dca(series, 1000.0, 1)
        assertEquals(12, r.periods)
        assertEquals(12000.0, r.invested, 0.001)
        assertEquals(12000.0, r.finalValue, 0.001)
        assertEquals(0.0, r.maxFloatLossPct, 0.001)
    }

    @Test
    fun parseFundJsExtractsTrendAndMeta() {
        val js = """
            var fS_name = "测试基金A"; var fS_code = "110011";
            var fund_Rate="0.15"; var fund_sourceRate="1.50";
            var syl_1n="10.5"; var syl_6y="5.5";
            var Data_netWorthTrend = [{"x":1735084800000,"y":1.0,"equityReturn":0},{"x":1766620800000,"y":1.2,"equityReturn":0}];
            var Data_ACWorthTrend = [[1735084800000,1.0],[1766620800000,1.25]];
            var Data_grandTotal = [];
            var Data_currentFundManager = [{"name":"张三","star":5,"workTime":"5年又10天"}];
            var Data_fundSize = {"fundSize":"12.34亿"};
            var Data_assetAllocation = {"series":[{"name":"股票占净比","data":[80.0,87.63]},{"name":"现金占净比","data":[15.0,12.53]}],"categories":["2026-06-30","2026-09-30"]};
        """.trimIndent()
        val f = LianshiToolsLogic.parseFundJs("110011", js)
        assertEquals("测试基金A", f.name)
        assertEquals(0.15, f.rate, 0.001)
        assertEquals(2, f.trend.size)
        assertEquals(1.2, f.nav, 0.001)
        assertEquals("张三", f.manager)
        assertEquals("12.34亿", f.fundSize)
        assertEquals("5年又10天", f.managerWork)
        assertTrue(f.assetAlloc.contains("股票占净比 87.63%"))
        assertTrue(f.assetAlloc.contains("2026-09-30"))
        assertTrue(f.navDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))
    }

    @Test
    fun healthContentHasDisclaimerAndNoDosage() {
        assertTrue(LianshiToolsLogic.HEALTH_DISCLAIMER.contains("不能替代医生"))
        assertTrue(LianshiToolsLogic.HEALTH_DISCLAIMER.contains("120"))
    }
}
