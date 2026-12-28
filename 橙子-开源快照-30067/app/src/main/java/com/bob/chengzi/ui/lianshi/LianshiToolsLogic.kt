package com.bob.chengzi.ui.lianshi

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * 阶段6 首页三入口纯逻辑：比价（海纳额度/容量解析）、金钱鼠（天天基金解析与指标）、
 * 健康内容（v24 body7 原样移植）。公式口径复用 v24 实机验过的版本：
 * 收益按自然月回溯、回撤/夏普近3年、无风险 2%/年、定投每月首个净值日。
 * 不联网、不依赖 Android，可单测。
 */
object LianshiToolsLogic {

    // ---------- 比价：海纳额度 ----------
    enum class Quota { OK, WARN, STOP }

    /** 每月免费 30000 次：27000 起提醒，30000 停下不扣费。 */
    fun quotaState(used: Int): Quota = when {
        used >= 30000 -> Quota.STOP
        used >= 27000 -> Quota.WARN
        else -> Quota.OK
    }

    /** 标题容量×件数转总升数：500ml×6瓶=3、5L×2桶=10、2瓶装500ml=1；解析不了返回 0。 */
    fun titleLiters(title: String?): Double {
        if (title.isNullOrEmpty()) return 0.0
        val vm = Regex(
            """(\d+(?:\.\d+)?)\s*(L|升|ml|毫升)(?:\s*[×xX*]\s*(\d+)\s*(?:瓶|桶|盒|罐|袋|支|个|装)?)?""",
            RegexOption.IGNORE_CASE
        ).find(title) ?: return 0.0
        val vol = vm.groupValues[1].toDoubleOrNull() ?: return 0.0
        val unit = vm.groupValues[2].lowercase(Locale.US)
        val liters = if (unit == "ml" || unit == "毫升") vol / 1000.0 else vol
        var count = vm.groupValues[3].toIntOrNull() ?: 1
        if (count == 1) {
            val cm = Regex("""(\d+)\s*(?:瓶|桶|盒|罐|袋|支)装""").find(title)
            if (cm != null) count = cm.groupValues[1].toIntOrNull() ?: 1
        }
        return liters * max(1, count)
    }

    // ---------- 金钱鼠：数据与指标 ----------
    class FundData(val code: String) {
        var name: String = ""
        var rate: Double = 0.0          // 申购费率%（折后接口值）
        var sourceRate: Double = 0.0
        var manager: String = ""
        var managerWork: String = ""   // 经理任期（接口 workTime，如 14年又91天）
        var fundSize: String = ""
        var assetAlloc: String = ""    // 资产配置：股票/债券/现金占净比（季报口径，带报告期）
        var syl6m: Double = Double.NaN
        var syl1y: Double = Double.NaN
        var syl3y: Double = Double.NaN
        var syl5y: Double = Double.NaN
        var sylSource: String = ""
        var trend: List<Pair<Long, Double>> = emptyList()    // 单位净值全量
        var trendAc: List<Pair<Long, Double>> = emptyList()  // 复权/累计净值
        val nav: Double get() = trend.lastOrNull()?.second ?: 0.0
        val navTs: Long get() = trend.lastOrNull()?.first ?: 0L
        val navDate: String get() = if (navTs > 0) fmtDate(navTs) else ""
        /** 收益/回撤/夏普优先复权净值（分红不算亏），无复权退单位净值。 */
        val riskSeries: List<Pair<Long, Double>> get() = trendAc.ifEmpty { trend }
    }

    fun fmtDate(ts: Long): String {
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        df.timeZone = TimeZone.getTimeZone("Asia/Shanghai")
        return df.format(Date(ts))
    }

    private fun jsVar(js: String, name: String): String {
        Regex("""var $name\s*=\s*"([^"]*)"""").find(js)?.let { return it.groupValues[1] }
        Regex("""var $name\s*=\s*([0-9.]+)""").find(js)?.let { return it.groupValues[1] }
        return ""
    }

    /** 解析天天基金 pingzhongdata JS。无走势或无名称抛异常，调用方如实报错不编数。 */
    fun parseFundJs(code: String, js: String): FundData {
        val f = FundData(code.trim())
        f.name = jsVar(js, "fS_name")
        f.rate = jsVar(js, "fund_Rate").toDoubleOrNull() ?: 0.0
        f.sourceRate = jsVar(js, "fund_sourceRate").toDoubleOrNull() ?: 0.0
        val trendStart = js.indexOf("Data_netWorthTrend")
        if (trendStart < 0) throw Exception("基金 $code 接口无净值走势数据")
        val trendEnd = js.indexOf("Data_ACWorthTrend")
        val seg = if (trendEnd > trendStart) js.substring(trendStart, trendEnd)
        else js.substring(trendStart)
        f.trend = Regex("""\{"x":(\d+),"y":([0-9.]+)""").findAll(seg)
            .map { it.groupValues[1].toLong() to it.groupValues[2].toDouble() }
            .sortedBy { it.first }.toList()
        val acStart = js.indexOf("Data_ACWorthTrend")
        if (acStart >= 0) {
            val acEnd = js.indexOf("Data_grandTotal", acStart)
            val acSeg = if (acEnd > acStart) js.substring(acStart, acEnd)
            else js.substring(acStart, minOf(js.length, acStart + 2_000_000))
            f.trendAc = Regex("""\[(\d{10,}),([0-9.]+)\]""").findAll(acSeg)
                .map { it.groupValues[1].toLong() to it.groupValues[2].toDouble() }
                .sortedBy { it.first }.toList()
        }
        Regex("""Data_currentFundManager\s*=\s*\[\{[^}]*?"name":"([^"]*)"""")
            .find(js)?.let { f.manager = it.groupValues[1] }
        Regex(""""fundSize":"([^"]*)"""").find(js)?.let { f.fundSize = it.groupValues[1] }
        val mgrStart = js.indexOf("Data_currentFundManager")
        if (mgrStart >= 0) {
            Regex(""""workTime":"([^"]*)"""").find(js, mgrStart)
                ?.let { f.managerWork = it.groupValues[1] }
        }
        // 资产配置 Data_assetAllocation：series 各占净比取最后一期，categories 末项为报告期
        val aaStart = js.indexOf("Data_assetAllocation")
        if (aaStart >= 0) {
            val aaEnd = js.indexOf(";", aaStart)
            val aa = if (aaEnd > aaStart) js.substring(aaStart, aaEnd) else ""
            val parts = ArrayList<String>()
            for (label in listOf("股票占净比", "债券占净比", "现金占净比")) {
                val m = Regex(""""name":"$label"[^}]*?"data":\[([0-9.,\-]*)\]""").find(aa)
                val last = m?.groupValues?.get(1)?.split(",")?.lastOrNull()?.trim()
                if (!last.isNullOrEmpty()) parts.add(label + " " + last + "%")
            }
            val cats = Regex(""""categories":\[([^\]]*)\]""").find(aa)
                ?.groupValues?.get(1)
            val reportDate = cats?.split(",")?.lastOrNull()?.trim()?.trim('"') ?: ""
            if (parts.isNotEmpty()) f.assetAlloc = parts.joinToString(" · ") +
                if (reportDate.isNotEmpty()) "（$reportDate 季报）" else ""
        }
        if (f.trend.isEmpty()) throw Exception("基金 $code 查不到净值（代码可能不对）")
        if (f.name.isEmpty()) throw Exception("基金代码 $code 查不到")
        // 近6月/1年/3年/5年：走势按自然月算优先，历史不足回退接口 syl 并标注
        var usedSyl = false
        fun pick(months: Int, sylName: String): Double {
            val r = fundReturn(f.riskSeries, f.navTs, months)
            if (!r.isNaN()) return r
            val s = jsVar(js, sylName).toDoubleOrNull()
            if (s != null) { usedSyl = true; return s }
            return Double.NaN
        }
        f.syl6m = pick(6, "syl_6y")
        f.syl1y = pick(12, "syl_1n")
        f.syl3y = fundReturn(f.riskSeries, f.navTs, 36)
        f.syl5y = fundReturn(f.riskSeries, f.navTs, 60)
        f.sylSource = when {
            usedSyl -> "部分为接口字段（走势历史不足）"
            f.trendAc.isEmpty() -> "走势按单位净值计算"
            else -> "走势按复权净值计算（分红不算亏）"
        }
        return f
    }

    /**
     * 区间收益%：以最新净值日为终点按自然月回溯，基准点取目标日之前最近净值日；
     * 基准点离目标日超 10 天视为历史不足返回 NaN，不拿成立初净值硬凑。
     */
    fun fundReturn(series: List<Pair<Long, Double>>, endTs: Long, months: Int): Double {
        if (series.isEmpty() || endTs <= 0) return Double.NaN
        val endVal = series.last().second
        if (endVal <= 0) return Double.NaN
        val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        c.timeInMillis = endTs
        c.add(Calendar.MONTH, -months)
        val target = c.timeInMillis
        var base = 0.0
        var baseTs = 0L
        for ((ts, v) in series) {
            if (ts <= target) { base = v; baseTs = ts } else break
        }
        if (base <= 0 || target - baseTs > 10L * 86400000L) return Double.NaN
        return (endVal / base - 1) * 100
    }

    /** 年化收益%：区间收益复利折年，历史不足 NaN。 */
    fun annualized(series: List<Pair<Long, Double>>, endTs: Long, years: Int): Double {
        val r = fundReturn(series, endTs, years * 12)
        if (r.isNaN() || r <= -100) return Double.NaN
        return ((1 + r / 100).pow(1.0 / years) - 1) * 100
    }

    /** 最大回撤%：峰值后谷值口径。 */
    fun maxDrawdown(values: List<Double>): Double {
        var peak = 0.0
        var maxDd = 0.0
        for (v in values) {
            if (v > peak) peak = v
            if (peak > 0) maxDd = max(maxDd, (peak - v) / peak)
        }
        return maxDd * 100
    }

    /** 近3年窗口（成立不足3年用全量）回撤/夏普/年化与口径说明。 */
    class Risk(val drawdownPct: Double, val sharpe: Double, val annReturnPct: Double, val window: String)

    fun risk(f: FundData): Risk {
        val series = f.riskSeries
        if (series.isEmpty()) return Risk(0.0, Double.NaN, Double.NaN, "")
        val c3 = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        c3.timeInMillis = f.navTs
        c3.add(Calendar.YEAR, -3)
        val from3y = c3.timeInMillis
        val full3y = series.first().first <= from3y + 20L * 86400000L
        val winFrom = if (full3y) from3y else series.first().first
        val window = (if (full3y) "近3年" else "成立以来（不足3年）") +
            "（" + fmtDate(max(winFrom, series.first().first)) + "~" + f.navDate + "）"
        val win = series.filter { it.first >= winFrom }
        val dd = maxDrawdown(win.map { it.second })
        val daily = ArrayList<Double>()
        var prev = 0.0
        for ((_, v) in win) {
            if (prev > 0) daily.add(v / prev - 1)
            prev = v
        }
        var sharpe = Double.NaN
        var ann = Double.NaN
        if (daily.size > 30) {
            val rfDaily = 0.02 / 250 // 无风险约2%/年，夏普须减；样本标准差口径固定
            val mean = daily.sumOf { it - rfDaily } / daily.size
            val variance = daily.sumOf { (it - rfDaily - mean) * (it - rfDaily - mean) } /
                max(1, daily.size - 1)
            val sd = sqrt(variance)
            sharpe = if (sd > 0) mean / sd * sqrt(250.0) else Double.NaN
            val firstV = win.first().second
            val lastV = win.last().second
            ann = if (firstV > 0 && lastV > 0)
                ((lastV / firstV).pow(250.0 / daily.size) - 1) * 100 else Double.NaN
        }
        return Risk(dd, sharpe, ann, window)
    }

    class FeeResult(val aCost: Double, val cCost: Double, val breakevenYears: Double)

    /** A/C 费率粗算：A 一次性申购费（外扣），C 按年销售服务费拖累。费率入参为百分数。 */
    fun feeCalc(amount: Double, aRatePct: Double, cRatePct: Double, years: Double): FeeResult {
        val a = aRatePct / 100
        val c = cRatePct / 100
        val aCost = if (a > 0) amount * a / (1 + a) else 0.0
        val cCost = if (c > 0) amount * (1 - (1 - c).pow(years)) else 0.0
        val breakeven = when {
            a == 0.0 && c == 0.0 -> Double.NaN
            a == 0.0 -> 0.0
            c == 0.0 -> Double.POSITIVE_INFINITY
            c >= 1.0 -> Double.NaN
            else -> ln(1 + a) / -ln(1 - c)
        }
        return FeeResult(aCost, cCost, breakeven)
    }

    class DcaResult(
        val periods: Int, val invested: Double, val finalValue: Double,
        val profit: Double, val maxFloatLossPct: Double, val startTs: Long
    )

    /** 定投回测：每月第一个净值日买一次，取最后 years*12 期（1年=12期）。 */
    fun dca(series: List<Pair<Long, Double>>, monthly: Double, years: Int): DcaResult {
        val want = years * 12
        val buys = ArrayList<Pair<Long, Double>>()
        var lastMonth = Long.MIN_VALUE
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        for (p in series) {
            cal.timeInMillis = p.first
            val mk = cal.get(Calendar.YEAR) * 12L + cal.get(Calendar.MONTH)
            if (mk != lastMonth && p.second > 0) { buys.add(p); lastMonth = mk }
        }
        val picked = if (buys.size > want) buys.subList(buys.size - want, buys.size) else buys
        if (picked.isEmpty() || series.isEmpty())
            return DcaResult(0, 0.0, 0.0, 0.0, 0.0, 0)
        val buyTs = picked.map { it.first }.toHashSet()
        val startTs = picked.first().first
        var shares = 0.0
        var invested = 0.0
        var maxFloatLoss = 0.0
        for ((ts, v) in series) {
            if (ts < startTs) continue
            if (buyTs.contains(ts)) { shares += monthly / v; invested += monthly }
            val value = shares * v
            if (invested > 0) maxFloatLoss = max(maxFloatLoss, (invested - value) / invested)
        }
        val finalValue = shares * series.last().second
        return DcaResult(picked.size, invested, finalValue, finalValue - invested,
            maxFloatLoss * 100, startTs)
    }

    // ---------- 健康免责声明（「读经典 · 学养生」已改为本地书库，不再内置文字页） ----------
    val HEALTH_DISCLAIMER: String = """本板块是中医通识科普，不能替代医生诊断与治疗。身体不适请及时就医；胸痛、呼吸困难、意识不清、大出血等急症请立即拨打 120。穴位与方剂内容仅供了解，针刺、抓药、停药换药都须经执业医师辨证指导。"""
}
