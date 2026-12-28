package com.bob.chengzi.ui.lianshi

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bob.chengzi.R
import com.bob.chengzi.ui.lianshi.LianshiUi.accent
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gradient
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.concurrent.thread
/**
 * 橙子首页（阶段3按 v24 原数值恢复）：渐变暖底、殊胜日左对齐、每日一句浅桃卡、
 * 入口居中成组（v24 矢量图标）、底部橙子 88dp + 点橙子进「选一个打开」整页（只显示用户自选 APP，不预置图标）+
 * 红放大镜 54dp 跟文字后（进聚合搜索导航）。离线历法为底，联网只核对农历/节气，
 * 失败静默回退；返回键回桌面不退出，阅读栈在其上自然返回首页不丢进度。
 */
class LianshiHomeActivity : Activity() {

    private lateinit var specialTitle: TextView
    private lateinit var checkMark: TextView
    private lateinit var quoteText: TextView
    private lateinit var quoteSource: TextView

    private var quotes: List<String> = emptyList()
    private var quoteOffset = 0
    private var shownDate: LocalDate = LocalDate.now()
    private var tibetanMap: Map<String, String> = emptyMap()
    private var solarTermMap: Map<String, String> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPaperBars()
        setContentView(buildLayout())
        loadAssetsAsync()
    }

    override fun onResume() {
        super.onResume()
        // 跨午夜回到首页时刷新殊胜日与每日一句
        val today = LocalDate.now()
        if (today != shownDate) {
            shownDate = today
            quoteOffset = 0
            refreshSpecialDay()
            refreshQuote()
            onlineCheckAsync()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 首页返回键回桌面，不退出进程、不清阅读栈，避免误操作
        moveTaskToBack(true)
    }

    // ---------- 数据 ----------
    private fun loadAssetsAsync() {
        thread(name = "lianshi-home-load") {
            val q = runCatching {
                assets.open("quotes.txt").bufferedReader(Charsets.UTF_8).readLines()
                    .filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
            val tib = runCatching {
                LianshiLogic.parseDayMap(
                    assets.open("calendar/tibetan.txt").bufferedReader(Charsets.UTF_8).readText()
                )
            }.getOrDefault(emptyMap())
            val terms = runCatching {
                LianshiLogic.parseDayMap(
                    assets.open("calendar/solar_terms.txt").bufferedReader(Charsets.UTF_8).readText()
                )
            }.getOrDefault(emptyMap())
            runOnUiThread {
                quotes = q
                tibetanMap = tib
                solarTermMap = terms
                refreshSpecialDay()
                refreshQuote()
                onlineCheckAsync()
            }
        }
    }

    private fun refreshSpecialDay() {
        val (title, sub) = LianshiLogic.specialDayLines(shownDate, tibetanMap, solarTermMap)
        specialTitle.text = if (sub.isBlank()) title else "$title · $sub"
    }

    private fun refreshQuote() {
        if (quotes.isEmpty()) {
            quoteText.text = "每日一句"
            quoteSource.text = ""
            return
        }
        val idx = LianshiLogic.quoteIndex(shownDate, quotes.size, quoteOffset)
        val (text, source) = LianshiLogic.parseQuoteLine(quotes[idx])
        quoteText.text = text
        quoteSource.text = if (source.isBlank()) "" else "—— $source"
    }

    /**
     * 联网核对增强：holiday.ailcc.com 公开接口（2026-12-24 实测：2026-12-25 返回冬月十七，
     * 2026-12-22 extra_info=冬至，与离线一致）。只核对农历/节气，藏历普派无可靠公开源仍离线，
     * 界面小字标明范围。结果按日缓存；断网/超时/不一致一律静默保持离线显示，不弹错不阻塞。
     */
    private fun onlineCheckAsync() {
        val prefs = getSharedPreferences("lianshi_home", Context.MODE_PRIVATE)
        val dayKey = "check_%04d%02d%02d".format(shownDate.year, shownDate.monthValue, shownDate.dayOfMonth)
        if (prefs.getString(dayKey, null) == "ok") {
            showCheckMark()
            return
        }
        val lastFail = prefs.getLong(dayKey + "_fail_at", 0L)
        if (System.currentTimeMillis() - lastFail < 3600_000L) return
        val date = shownDate
        val (offlineLunar, offlineTerm) = LianshiLogic.offlineLunarAndTerm(date, solarTermMap)
        thread(name = "lianshi-online-check") {
            val ok = runCatching {
                val url = URL(
                    "https://holiday.ailcc.com/api/holiday/info/%04d-%02d-%02d"
                        .format(date.year, date.monthValue, date.dayOfMonth)
                )
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                conn.setRequestProperty("User-Agent", "LianshiReader/Stage2")
                try {
                    if (conn.responseCode != 200) return@runCatching false
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                    val parsed = LianshiLogic.parseOnlineCheck(body) ?: return@runCatching false
                    LianshiLogic.onlineCheckMatches(parsed.first, parsed.second, offlineLunar, offlineTerm)
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
            if (ok) {
                prefs.edit().putString(dayKey, "ok").apply()
                runOnUiThread { if (!isFinishing && date == shownDate) showCheckMark() }
            } else {
                prefs.edit().putLong(dayKey + "_fail_at", System.currentTimeMillis()).apply()
                Log.i("LianshiHome", "online calendar check not passed, offline display kept")
            }
        }
    }

    private fun showCheckMark() {
        checkMark.text = "已联网核对农历·节气（藏历离线）"
        checkMark.visibility = View.VISIBLE
    }

    // ---------- 跳转契约（阶段3恢复 v24 语义） ----------
    private fun onEntry(entry: String) {
        when (LianshiLogic.targetFor(entry)) {
            LianshiLogic.Target.MODES -> LianshiExternal.showJumpPanel(this)
            LianshiLogic.Target.SEARCH_HUB ->
                startActivity(Intent(this, LianshiSearchHubActivity::class.java))
            LianshiLogic.Target.PRICE ->
                startActivity(Intent(this, LianshiPriceActivity::class.java))
            LianshiLogic.Target.FUND ->
                startActivity(Intent(this, LianshiFundActivity::class.java))
            LianshiLogic.Target.HEALTH ->
                startActivity(Intent(this, LianshiHealthActivity::class.java))
            LianshiLogic.Target.NOVEL ->
                startActivity(Intent(this, LianshiNovelActivity::class.java))
            LianshiLogic.Target.COMIC ->
                startActivity(Intent(this, LianshiVisualListActivity::class.java).apply {
                    putExtra(LianshiVisualListActivity.EXTRA_KIND, LianshiVisualLogic.TYPE_COMIC)
                })
            LianshiLogic.Target.STORYBOARD ->
                startActivity(Intent(this, LianshiVisualListActivity::class.java).apply {
                    putExtra(LianshiVisualListActivity.EXTRA_KIND, LianshiVisualLogic.TYPE_SHOT)
                })
        }
    }

    // ---------- 界面（v24 原数值，拆解报告第五节） ----------
    private fun buildLayout(): View {
        val root = pageRoot()

        // 顶部殊胜日：左对齐一行 17.5sp 粗体赭色，行距 5dp/1.15
        specialTitle = tv("", LianshiHomeSpec.SPECIAL_DAY_SP, accent, bold = true).apply {
            setLineSpacing(dp(5).toFloat(), 1.15f)
        }
        root.addView(specialTitle)
        checkMark = tv("", 10f, muted).apply {
            setPadding(0, dp(4), 0, 0)
            visibility = View.GONE
        }
        root.addView(checkMark)

        // 每日一句浅桃卡：圆角18，内边距22/18/22/16，上距18，点卡换句
        val card = vbox(this).apply {
            background = rounded(LianshiUi.color(LianshiHomeSpec.QUOTE_CARD), LianshiHomeSpec.QUOTE_CARD_RADIUS_DP)
            setPadding(dp(22), dp(18), dp(22), dp(16))
            isClickable = true
            isFocusable = true
            contentDescription = "每日一句，点按换一句"
            setOnClickListener {
                if (quotes.isNotEmpty()) {
                    quoteOffset++
                    refreshQuote()
                }
            }
        }
        card.addView(tv("每日一句", LianshiHomeSpec.QUOTE_LABEL_SP, accent, bold = true))
        quoteText = tv("每日一句", LianshiHomeSpec.QUOTE_TEXT_SP, ink).apply {
            setLineSpacing(dp(8).toFloat(), 1.2f)
            setPadding(0, dp(14), 0, 0)
        }
        card.addView(quoteText)
        quoteSource = tv("", LianshiHomeSpec.QUOTE_SOURCE_SP, muted).apply {
            gravity = Gravity.END
            setPadding(0, dp(14), 0, 0)
        }
        card.addView(quoteSource)
        card.addView(tv("点卡片换一句", LianshiHomeSpec.QUOTE_HINT_SP, android.graphics.Color.rgb(160, 140, 115)).apply {
            setPadding(0, dp(4), 0, 0)
        })
        root.addView(card, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(18)
        })

        // 入口一行横排：比价/金钱鼠/健康聚合，58dp v24 矢量图标（阅读点橙子外跳）
        root.addView(entryRow(LianshiHomeSpec.homeEntries(), LianshiHomeSpec.ENTRY_ROW1_TOP_DP))

        // 第二行：AI漫画 / 写小说 / AI出图 三入口横排，与第一行同尺寸居中均分
        root.addView(entryRow(LianshiHomeSpec.homeEntriesRow2(), LianshiHomeSpec.ENTRY_ROW2_TOP_DP))

        // 中间大面积留白
        root.addView(View(this), lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })

        // 底部：橙子图标 88dp + 点橙子 · 常用 App 15sp + 红放大镜 54dp 跟文字后
        val bottom = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val entry = hbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = "点橙子 · 常用 App"
            setOnClickListener { onEntry("橙子") }
            // 7.1 Bob 定版：内置阅读入口去掉（长按进模式页已删），引擎代码保留休眠
        }
        entry.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }, lp(dp(LianshiHomeSpec.LIANSHI_ICON_DP), dp(LianshiHomeSpec.LIANSHI_ICON_DP)))
        entry.addView(tv("点橙子 · 常用 App", LianshiHomeSpec.STUDY_HINT_SP, muted).apply {
            setPadding(dp(14), 0, dp(16), 0)
        })
        bottom.addView(entry)
        bottom.addView(MagnifierView(this).apply {
            contentDescription = "聚合搜索"
            isClickable = true
            isFocusable = true
            setOnClickListener { onEntry("搜索") }
        }, lp(dp(LianshiHomeSpec.MAGNIFIER_DP), dp(LianshiHomeSpec.MAGNIFIER_DP)))
        bottom.addView(View(this), lp(0, 1).apply { weight = 1f })
        root.addView(bottom)
        applyNavInset(root)
        return root
    }

    private fun entryRow(labels: List<String>, topMarginDp: Int): LinearLayout {
        val row = hbox(this).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(topMarginDp)
            }
        }
        for (label in labels) {
            row.addView(entryItem(label))
        }
        return row
    }

    private fun entryItem(label: String): LinearLayout {
        val item = vbox(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(6), dp(18), dp(6))
            isClickable = true
            isFocusable = true
            contentDescription = label
            setOnClickListener { onEntry(label) }
        }
        item.addView(
            ModeIconView(this, LianshiHomeSpec.iconTypeFor(label)),
            lp(dp(LianshiHomeSpec.ENTRY_ICON_DP), dp(LianshiHomeSpec.ENTRY_ICON_DP))
        )
        item.addView(tv(label, LianshiHomeSpec.ENTRY_LABEL_SP, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        })
        return item
    }

    /** 红放大镜（v24 原参数）：纯红 RGB(198,34,46)，圆心42%、半径25%、线宽4dp、手柄至80%。 */
    private class MagnifierView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = LianshiUi.color(LianshiHomeSpec.MAGNIFIER_RED)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w * 0.42f
            val cy = h * 0.42f
            val r = w * 0.25f
            paint.strokeWidth = 4f * resources.displayMetrics.density
            canvas.drawCircle(cx, cy, r, paint)
            val d = r * 0.7071f
            canvas.drawLine(cx + d, cy + d, w * 0.80f, h * 0.80f, paint)
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }
}
