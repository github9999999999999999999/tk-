package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiToolsLogic.FundData
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

/**
 * 金钱鼠恢复（阶段6，移植 v24 body5c 实机口径）：
 * 天天基金 pingzhongdata 直连单源零 Token；多基金同框近3/5年年化、回撤、夏普、
 * 费率、经理、规模；近一年净值叠加走势图（v24 自绘，Bob 实机确认有图；
 * 不引 MPAndroidChart 新依赖，避免离线依赖与包体风险）；A/C 费率、定投回测、
 * 持仓本地估值可增删改、分散风险本地结构检查。
 * 不预测不荐基不替下单；净值标日期，接口失败明示不编数。
 * 接口无持仓明细与经理任期字段时如实不显示，不编造。
 */
class LianshiFundActivity : LianshiToolActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showMain()
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.2f", v)
    private fun pct(v: Double) = if (v.isNaN()) "—（历史不足）" else fmt(v) + "%"

    private fun showMain() {
        val list = page("金钱鼠", "理财对比分析 · 数据天天基金 · 不构成投资建议")
        val codesEt = editField("基金代码，多个用逗号分隔，如 110011,161725",
            prefString("mm_codes"))
        list.addView(codesEt)
        list.addView(primaryBtn("对比分析") {
            val codes = codesEt.text.toString().trim()
            if (codes.isEmpty()) { toast("先填基金代码"); return@primaryBtn }
            putPref("mm_codes", codes)
            runCompare(codes)
        })
        list.addView(card("A 类 / C 类费率计算", "持有多久选哪类，算清总成本") { feeDialog() })
        list.addView(card("定投回测", "用历史净值模拟每月定投收益与最大浮亏") {
            dcaDialog(codesEt.text.toString().trim())
        })
        list.addView(card("我的持仓", "本地记录份额，自动估值算盈亏，可增删改") { showHoldings() })
        list.addView(card("检测分散风险", "按持仓市值占比做本地结构检查") {
            dispersionCheck()
        })
        list.addView(financeAppRow(codesEt))
        list.addView(note("金钱鼠只做数据对比与计算，不预测涨跌、不荐基、不替下单。" +
            "投资有风险，决策你自己定。"))
    }

    /**
     * 免责声明上方五图标：跳常用理财 APP（自绘图标+标签，等宽不挤压）。
     * 顶部输入框有基金代码时先复制代码，跳过去粘贴搜索；未装明示不崩溃。
     */
    private fun financeAppRow(codesEt: android.widget.EditText): LinearLayout {
        val wrap = vbox(this).apply {
            background = rounded(Color.rgb(255, 253, 247), 14, LianshiUi.goldLight, 1)
            setPadding(dp(8), dp(12), dp(8), dp(10))
            elevation = dp(2).toFloat()
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) }
        }
        wrap.addView(tv("跳去看 · 输入框有代码会自动复制，粘贴搜索", 12f, LianshiUi.muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        })
        val row = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
        for (target in LianshiExternal.financeTargets) {
            val item = vbox(this).apply {
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(4), dp(2), dp(2))
                isClickable = true
                isFocusable = true
                contentDescription = "打开${target.appName}"
                setOnClickListener {
                    LianshiExternal.openFinanceApp(
                        this@LianshiFundActivity, target, codesEt.text.toString()
                    )
                }
            }
            item.addView(ModeIconView(this, target.iconType), lp(dp(44), dp(44)))
            item.addView(tv(target.label, 12f, LianshiUi.maroon, bold = true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(4), 0, 0)
            })
            row.addView(item, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        }
        wrap.addView(row)
        return wrap
    }

    private fun fetchFund(code: String): FundData {
        val c = code.trim()
        if (!c.matches(Regex("[0-9]{6}"))) throw Exception("基金代码应为 6 位数字：$c")
        val js = httpGet("https://fund.eastmoney.com/pingzhongdata/$c.js?v=" +
            System.currentTimeMillis(), 30000)
        return LianshiToolsLogic.parseFundJs(c, js)
    }

    private fun runCompare(codesText: String) {
        val list = page("金钱鼠对比", "正在拉取天天基金数据…") { showMain() }
        list.addView(note("联网拉取中，净值盘后公布，以标注日期为准。"))
        async({
            val funds = ArrayList<FundData>()
            val errors = ArrayList<String>()
            for (code in codesText.split(Regex("[,，\\s]+"))) {
                if (code.isBlank()) continue
                try { funds.add(fetchFund(code)) }
                catch (e: Exception) { errors.add("$code：${e.message}") }
            }
            funds to errors
        }) { result, err ->
            if (result == null) {
                val l = page("金钱鼠对比", "拉取失败") { showMain() }
                l.addView(card("出错了", (err?.message ?: "未知错误") + "\n\n检查网络后重试，不拿旧数据冒充。"))
                return@async
            }
            showCompare(result.first, result.second)
        }
    }

    private fun showCompare(funds: List<FundData>, errors: List<String>) {
        val list = page("金钱鼠对比", "年化 · 回撤 · 夏普 · 费率同框") { showMain() }
        if (funds.isNotEmpty()) {
            val end = funds.maxOf { it.navTs }
            val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
            cal.timeInMillis = end
            cal.add(Calendar.YEAR, -1)
            list.addView(FundChartView(this, funds),
                lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(230 + funds.size * 17))
                    .apply { bottomMargin = dp(6) })
            list.addView(note("近一年区间收益率走势（${LianshiToolsLogic.fmtDate(cal.timeInMillis)}" +
                " ~ ${LianshiToolsLogic.fmtDate(end)}，起点=0%）"))
        }
        for (f in funds) {
            val risk = LianshiToolsLogic.risk(f)
            val ann3 = LianshiToolsLogic.annualized(f.riskSeries, f.navTs, 3)
            val ann5 = LianshiToolsLogic.annualized(f.riskSeries, f.navTs, 5)
            val body = StringBuilder()
            body.append("最新净值 ${fmt(f.nav)}（${f.navDate}，盘后公布）\n")
            body.append("近3年年化 ${pct(ann3)} · 近5年年化 ${pct(ann5)}\n")
            body.append("近1年 ${pct(f.syl1y)} · 近3年 ${pct(f.syl3y)} · 近5年 ${pct(f.syl5y)}\n")
            body.append("最大回撤 ${fmt(risk.drawdownPct)}% · 夏普 " +
                (if (risk.sharpe.isNaN()) "历史不足" else fmt(risk.sharpe)) +
                "（${risk.window}）\n")
            body.append("申购费率 ${fmt(f.rate)}%（原费率 ${fmt(f.sourceRate)}%）")
            if (f.manager.isNotEmpty()) body.append("\n基金经理：${f.manager}" +
                if (f.managerWork.isNotEmpty()) "（任期 ${f.managerWork}）" else "")
            if (f.fundSize.isNotEmpty()) body.append(" · 规模 ${f.fundSize}")
            if (f.assetAlloc.isNotEmpty()) body.append("\n持仓结构：${f.assetAlloc}")
            body.append("\n收益口径：${f.sylSource}")
            list.addView(card("${f.name}（${f.code}）", body.toString()))
        }
        for (e in errors) list.addView(note("出错：$e", Color.rgb(198, 34, 46)))
        list.addView(note("数据天天基金联网拉取（带防缓存参数），净值以标注日期为准；" +
            "回撤/夏普近3年口径（成立不足3年为成立以来），夏普已减无风险收益约2%/年。" +
            "持仓结构为季报资产配置口径，此接口无个股持仓明细，未显示即接口未提供，不编造。" +
            "只做对比计算，不预测不荐基。"))
    }

    /** 近一年区间收益率叠加图（v24 自绘移植，起点归一 0%）。 */
    private class FundChartView(context: Context, private val funds: List<FundData>) : View(context) {
        private val colors = intArrayOf(
            Color.rgb(198, 34, 46), Color.rgb(176, 96, 32), Color.rgb(46, 110, 80),
            Color.rgb(60, 80, 160), Color.rgb(140, 60, 140), Color.rgb(20, 130, 140))

        private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val w = width.toFloat(); val h = height.toFloat()
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = Color.rgb(255, 253, 247)
            c.drawRoundRect(RectF(0f, 0f, w, h), dp(14).toFloat(), dp(14).toFloat(), p)
            var end = 0L
            for (f in funds) end = max(end, f.navTs)
            if (end == 0L) end = System.currentTimeMillis()
            val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
            cal.timeInMillis = end
            cal.add(Calendar.YEAR, -1)
            val from = cal.timeInMillis
            var min = Double.MAX_VALUE; var maxV = -Double.MAX_VALUE
            val series = ArrayList<List<Pair<Long, Double>>>()
            for (f in funds) {
                val pts = ArrayList<Pair<Long, Double>>()
                var base = 0.0
                for ((ts, v) in f.riskSeries) if (ts <= from) base = v
                for ((ts, v) in f.riskSeries) {
                    if (ts < from) continue
                    if (base == 0.0) base = v
                    val r = (v / base - 1) * 100
                    pts.add(ts to r)
                    min = minOf(min, r); maxV = maxOf(maxV, r)
                }
                series.add(pts)
            }
            val padL = dp(40).toFloat(); val padR = dp(12).toFloat()
            val padT = dp(14 + funds.size * 17).toFloat(); val padB = dp(24).toFloat()
            p.style = Paint.Style.FILL
            p.textSize = dp(11).toFloat()
            funds.forEachIndexed { i, f ->
                p.color = colors[i % colors.size]
                val nm = if (f.name.length > 12) f.name.substring(0, 12) else f.name
                c.drawText("— $nm  净值 ${String.format(Locale.US, "%.2f", f.nav)}（${f.navDate}）",
                    dp(14).toFloat(), (dp(22) + i * dp(17)).toFloat(), p)
            }
            if (min == Double.MAX_VALUE) {
                p.color = LianshiUi.muted
                c.drawText("近一年暂无走势数据", padL, h / 2, p)
                return
            }
            if (maxV <= min) maxV = min + 0.01
            val spanPad = (maxV - min) * 0.08
            min -= spanPad; maxV += spanPad
            p.strokeWidth = 1f
            for (g in 0..2) {
                val v = min + (maxV - min) * g / 2.0
                val y = h - padB - ((v - min) / (maxV - min)).toFloat() * (h - padT - padB)
                p.color = Color.rgb(238, 226, 200)
                c.drawLine(padL, y, w - padR, y, p)
                p.color = LianshiUi.muted
                c.drawText(String.format(Locale.US, "%.0f%%", v), dp(2).toFloat(), y + dp(4), p)
            }
            if (min < 0 && maxV > 0) {
                val zy = h - padB - ((0 - min) / (maxV - min)).toFloat() * (h - padT - padB)
                p.color = Color.rgb(176, 96, 32); p.strokeWidth = dp(1).toFloat()
                c.drawLine(padL, zy, w - padR, zy, p)
            }
            p.color = LianshiUi.muted
            c.drawText(LianshiToolsLogic.fmtDate(from), padL, h - dp(8), p)
            val endLabel = LianshiToolsLogic.fmtDate(end)
            c.drawText(endLabel, w - padR - p.measureText(endLabel), h - dp(8), p)
            series.forEachIndexed { si, pts ->
                if (pts.size < 2) return@forEachIndexed
                p.style = Paint.Style.STROKE
                p.strokeWidth = dp(2).toFloat()
                p.color = colors[si % colors.size]
                val path = Path()
                pts.forEachIndexed { i, (ts, v) ->
                    val x = padL + ((ts - from).toDouble() / (end - from)).toFloat() * (w - padL - padR)
                    val y = h - padB - ((v - min) / (maxV - min)).toFloat() * (h - padT - padB)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                c.drawPath(path, p)
            }
            p.style = Paint.Style.FILL
        }
    }

    private fun feeDialog() {
        val form = vbox(this).apply { setPadding(dp(20), dp(10), dp(20), 0) }
        val amountEt = editField("投入金额（元）", "10000", numeric = true)
        val aRateEt = editField("A类申购费率%（折后，如0.15）", "0.15", numeric = true)
        val cRateEt = editField("C类销售服务费率%/年（如0.4）", "0.4", numeric = true)
        val yearsEt = editField("持有年限", "3", numeric = true)
        listOf(amountEt, aRateEt, cRateEt, yearsEt).forEach { form.addView(it) }
        AlertDialog.Builder(this).setTitle("A / C 费率计算").setView(form)
            .setPositiveButton("计算") { _, _ ->
                val amount = amountEt.text.toString().toDoubleOrNull() ?: 0.0
                val aRate = aRateEt.text.toString().toDoubleOrNull() ?: -1.0
                val cRate = cRateEt.text.toString().toDoubleOrNull() ?: -1.0
                val years = yearsEt.text.toString().toDoubleOrNull() ?: 0.0
                if (amount <= 0 || aRate < 0 || cRate < 0 || years <= 0) {
                    toast("金额和年限要大于0，费率不能为负"); return@setPositiveButton
                }
                val r = LianshiToolsLogic.feeCalc(amount, aRate, cRate, years)
                val beText = when {
                    r.breakevenYears.isNaN() -> "无（两类这项费用都为0，看赎回费规则）"
                    r.breakevenYears.isInfinite() -> "无（C类不收销售服务费）"
                    r.breakevenYears == 0.0 -> "无（A类申购免费）"
                    else -> "持有约 ${fmt(r.breakevenYears)} 年"
                }
                val verdict = when {
                    r.breakevenYears.isNaN() -> "这项费用打平，看其他费用。"
                    years >= r.breakevenYears -> "持有时间较长，A类更划算。"
                    else -> "持有时间较短，C类更划算。"
                }
                AlertDialog.Builder(this).setTitle("计算结果")
                    .setMessage("A类申购费约 ${fmt(r.aCost)} 元（一次性）\n" +
                        "C类销售服务费拖累约 ${fmt(r.cCost)} 元（按年计提粗算）\n" +
                        "盈亏平衡点：$beText\n$verdict\n\n" +
                        "注：粗算未计管理费托管费（A/C相同）与赎回费，实际以基金公告为准。")
                    .setPositiveButton("知道了", null).show()
            }
            .setNegativeButton("取消", null).show()
    }

    private fun dcaDialog(codesText: String) {
        val code = codesText.split(Regex("[,，\\s]+")).firstOrNull()?.trim().orEmpty()
        if (code.isEmpty()) { toast("先在上方填一个基金代码"); return }
        val form = vbox(this).apply { setPadding(dp(20), dp(10), dp(20), 0) }
        val monthlyEt = editField("每月定投金额（元）", "1000", numeric = true)
        val yearsEt = editField("回测年数", "3", numeric = true)
        form.addView(monthlyEt); form.addView(yearsEt)
        AlertDialog.Builder(this).setTitle("定投回测 $code").setView(form)
            .setPositiveButton("回测") { _, _ ->
                val monthly = monthlyEt.text.toString().toDoubleOrNull() ?: 0.0
                val years = (yearsEt.text.toString().toDoubleOrNull() ?: 0.0).toInt()
                val list = page("定投回测", "正在拉取历史净值…") { showMain() }
                list.addView(note("联网拉取中…"))
                async({
                    if (monthly <= 0 || years < 1 || years > 30)
                        throw Exception("每月金额要大于0，年数1-30")
                    val f = fetchFund(code)
                    f to LianshiToolsLogic.dca(f.riskSeries, monthly, years)
                }) { result, err ->
                    val l = page("定投回测", "历史回测不代表未来") { showMain() }
                    if (result == null) {
                        l.addView(card("失败", err?.message ?: "未知错误"))
                        return@async
                    }
                    val (f, r) = result
                    val msg = "${f.name}（$code）\n" +
                        "每月定投 ${fmt(monthly)} 元，共 ${r.periods} 期" +
                        (if (r.periods < years * 12) "（历史不足${years}年）" else "（${years}年）") + "\n" +
                        "期间 ${LianshiToolsLogic.fmtDate(r.startTs)} ~ ${f.navDate}\n" +
                        "累计投入 ${fmt(r.invested)} 元\n期末市值 ${fmt(r.finalValue)} 元\n" +
                        "收益 ${fmt(r.profit)} 元（累计收益率 " +
                        fmt(if (r.invested > 0) r.profit / r.invested * 100 else 0.0) + "%）\n" +
                        "期间最大浮亏率 ${fmt(r.maxFloatLossPct)}%\n\n" +
                        "未计申购赎回费" +
                        if (f.trendAc.isEmpty()) "，单位净值口径。" else "，复权净值口径（红利再投）。"
                    l.addView(card("回测结果", msg))
                }
            }
            .setNegativeButton("取消", null).show()
    }

    // ---------- 持仓（prefs mm_holdings，旧版回退） ----------
    private fun loadHoldings(): JSONArray = try {
        JSONArray(prefString("mm_holdings", "[]"))
    } catch (_: Exception) { JSONArray() }

    private fun saveHoldings(arr: JSONArray) = putPref("mm_holdings", arr.toString())

    private fun showHoldings() {
        val holdings = loadHoldings()
        val list = page("我的持仓", "本地记录 · 自动估值 · 长按可改可删") { showMain() }
        if (holdings.length() == 0) {
            list.addView(note("还没有持仓记录。点下面添加，数据只存这台手机。"))
        }
        val totalTv = tv("正在估值…", 15.5f, LianshiUi.maroon, bold = true).apply {
            setPadding(dp(4), dp(4), dp(4), dp(12))
        }
        list.addView(totalTv)
        val rows = ArrayList<android.widget.TextView>()
        for (i in 0 until holdings.length()) {
            val h = holdings.optJSONObject(i) ?: continue
            val row = tv("${h.optString("code")} · 份额 ${h.optString("shares")}" +
                " · 成本 ${h.optString("cost")} 元\n估值中…", 15f, LianshiUi.ink).apply {
                background = rounded(Color.rgb(255, 253, 247), 14, LianshiUi.goldLight, 1)
                setPadding(dp(16), dp(13), dp(16), dp(13))
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
                setOnLongClickListener {
                    AlertDialog.Builder(this@LianshiFundActivity)
                        .setTitle("这条持仓")
                        .setItems(arrayOf("修改", "删除")) { _, which ->
                            if (which == 0) holdingDialog(i) else {
                                val arr = loadHoldings()
                                val keep = JSONArray()
                                for (k in 0 until arr.length()) if (k != i) keep.put(arr.opt(k))
                                saveHoldings(keep)
                                showHoldings()
                            }
                        }.show()
                    true
                }
            }
            rows.add(row)
            list.addView(row)
        }
        list.addView(primaryBtn("＋ 添加持仓") { holdingDialog(-1) })
        list.addView(note("长按一条持仓可修改或删除。净值盘后（晚8-10点）公布，显示日期为准。"))
        if (holdings.length() == 0) { totalTv.text = ""; return }
        async({
            var totalVal = 0.0; var totalCost = 0.0; var failCost = 0.0; var fail = 0
            val texts = ArrayList<String>()
            for (i in 0 until holdings.length()) {
                val h = holdings.optJSONObject(i)
                if (h == null) { texts.add(""); continue }
                val shares = h.optString("shares").toDoubleOrNull() ?: 0.0
                val cost = h.optString("cost").toDoubleOrNull() ?: 0.0
                try {
                    val f = fetchFund(h.optString("code"))
                    val value = shares * f.nav
                    totalVal += value; totalCost += cost
                    texts.add("${f.name}（${f.code}）\n净值 ${fmt(f.nav)}（${f.navDate}）" +
                        " · 市值 ${fmt(value)} 元 · 盈亏 ${fmt(value - cost)} 元（" +
                        fmt(if (cost > 0) (value - cost) / cost * 100 else 0.0) + "%）")
                } catch (e: Exception) {
                    fail++; failCost += cost
                    texts.add("${h.optString("code")} 估值失败：${e.message}")
                }
            }
            Triple(texts, totalVal to totalCost, fail to failCost)
        }) { result, _ ->
            if (result == null) { totalTv.text = "估值失败，检查网络后重试"; return@async }
            val (texts, totals, fails) = result
            val (fv, fc) = totals
            val (fail, failCost) = fails
            totalTv.text = (if (fail > 0)
                "已估值部分小计（${fail}只没拉到，未估值成本 ${fmt(failCost)} 元不计入）："
            else "总市值 ") + "${fmt(fv)} 元 · 盈亏 ${fmt(fv - fc)} 元（" +
                fmt(if (fc > 0) (fv - fc) / fc * 100 else 0.0) + "%）"
            texts.forEachIndexed { i, t -> if (i < rows.size) rows[i].text = t }
        }
    }

    private fun holdingDialog(editIndex: Int) {
        val existing = if (editIndex >= 0) loadHoldings().optJSONObject(editIndex) else null
        val form = vbox(this).apply { setPadding(dp(20), dp(10), dp(20), 0) }
        val codeEt = editField("基金代码", existing?.optString("code") ?: "", numeric = true)
        val sharesEt = editField("持有份额", existing?.optString("shares") ?: "", numeric = true)
        val costEt = editField("投入成本（元）", existing?.optString("cost") ?: "", numeric = true)
        listOf(codeEt, sharesEt, costEt).forEach { form.addView(it) }
        AlertDialog.Builder(this)
            .setTitle(if (editIndex >= 0) "修改持仓" else "添加持仓").setView(form)
            .setPositiveButton(if (editIndex >= 0) "保存" else "添加") { _, _ ->
                val code = codeEt.text.toString().trim()
                if (!code.matches(Regex("\\d{6}"))) {
                    toast("基金代码应为 6 位数字"); return@setPositiveButton
                }
                if ((sharesEt.text.toString().toDoubleOrNull() ?: 0.0) <= 0 ||
                    (costEt.text.toString().toDoubleOrNull() ?: 0.0) <= 0) {
                    toast("份额和成本要大于0"); return@setPositiveButton
                }
                val arr = loadHoldings()
                val o = JSONObject().apply {
                    put("code", code)
                    put("shares", sharesEt.text.toString().trim())
                    put("cost", costEt.text.toString().trim())
                }
                if (editIndex >= 0 && editIndex < arr.length()) arr.put(editIndex, o)
                else arr.put(o)
                saveHoldings(arr)
                showHoldings()
            }
            .setNegativeButton("取消", null).show()
    }

    /** 分散风险本地结构检查（v24 口径）：占比算不清就不给结论，不拿部分数据编。 */
    private fun dispersionCheck() {
        val holdings = loadHoldings()
        if (holdings.length() == 0) {
            val l = page("检测分散风险", "先加持仓再检测") { showMain() }
            l.addView(card("还没有持仓", "先在「我的持仓」添加持仓，再来检测。"))
            return
        }
        val list = page("检测分散风险", "正在拉天天基金数据…") { showMain() }
        list.addView(note("联网拉取中…"))
        async({
            val byAsset = HashMap<String, Double>()
            val perFund = ArrayList<Triple<String, String, Double>>()
            var total = 0.0; var maxSingle = 0.0; var maxSingleName = ""
            val failed = ArrayList<String>()
            for (i in 0 until holdings.length()) {
                val h = holdings.optJSONObject(i) ?: continue
                val shares = h.optString("shares").toDoubleOrNull() ?: 0.0
                try {
                    val f = fetchFund(h.optString("code"))
                    val value = shares * f.nav
                    total += value
                    val cat = when {
                        f.name.contains("债") -> "债券类"
                        f.name.contains("货币") || f.name.contains("现金") -> "货币类"
                        f.name.contains("纳指") || f.name.contains("标普") ||
                            f.name.contains("QDII") || f.name.contains("海外") -> "海外市场"
                        else -> "A股权益类"
                    }
                    byAsset[cat] = (byAsset[cat] ?: 0.0) + value
                    perFund.add(Triple(h.optString("code"), f.name, value))
                    if (value > maxSingle) { maxSingle = value; maxSingleName = f.name }
                } catch (_: Exception) {
                    failed.add(h.optString("code"))
                }
            }
            Triple(byAsset, total to (maxSingle to maxSingleName), failed to perFund)
        }) { result, err ->
            val l = page("检测分散风险", "本地结构检查 · 不构成投资建议") { showMain() }
            if (result == null) {
                l.addView(card("失败", err?.message ?: "未知错误"))
                return@async
            }
            val (byAsset, totals, failedAndFunds) = result
            val (failed, perFund) = failedAndFunds
            val (total, single) = totals
            if (failed.isNotEmpty()) {
                l.addView(card("数据不全，先不检测",
                    "有 ${failed.size} 只持仓没拉到数据（${failed.joinToString("、")}），" +
                        "占比会算错，先检查「我的持仓」6位代码，修好再检测。不拿部分数据编结论。"))
                return@async
            }
            if (total <= 0 || byAsset.isEmpty()) {
                l.addView(card("没拉到数据", "检查「我的持仓」里的6位代码和网络再试。"))
                return@async
            }
            val sb = StringBuilder("雪球三分法：资产分散、市场分散、时间分散。\n\n你的持仓结构：\n")
            var maxPct = 0.0
            for ((cat, value) in byAsset) {
                val pct = value / total * 100
                maxPct = max(maxPct, pct)
                sb.append("· $cat ${fmt(pct)}%\n")
            }
            val singlePct = single.first / total * 100
            sb.append("· 单只最大：${single.second} ${fmt(singlePct)}%\n\n检查结论：\n")
            if (singlePct > 50) sb.append("⚠ 单只基金超过50%，单只集中度偏高。\n")
            if (maxPct > 70) sb.append("⚠ 单一类别超过70%，集中度偏高，资产分散不足。\n")
            else sb.append("✓ 资产类别分散尚可。\n")
            if (!byAsset.containsKey("海外市场"))
                sb.append("· 没有海外市场配置，市场分散可再考虑。\n")
            if (!byAsset.containsKey("债券类") && !byAsset.containsKey("货币类"))
                sb.append("· 没有债券/货币类缓冲，下跌时波动会较大。\n")
            sb.append("· 时间分散：定投分批买入比一次性投入更稳。\n\n" +
                "分类按基金名称粗分，只做结构检查，不构成投资建议。")
            l.addView(card("持仓结构", sb.toString()))
            l.addView(card("跳豆包分析", "只带基金代码/名称/占比（不带金额），复制提示词后打开豆包粘贴发送") {
                val items = perFund.map { Triple(it.first, it.second, it.third / total * 100) }
                    .sortedByDescending { it.third }
                val cats = byAsset.map { it.key to it.value / total * 100 }
                    .sortedByDescending { it.second }
                LianshiExternal.copyAndOpenDoubao(
                    this@LianshiFundActivity, LianshiExternal.fundPrompt(items, cats)
                )
            })
        }
    }
}
