package com.bob.chengzi.ui.lianshi

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.headerBar
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.net.HttpURLConnection
import java.net.URL

/**
 * 工具页共享基类（比价/金钱鼠/健康）：v24 版式件 + prefs 旧版回退。
 * 旧自写版 prefs 名 "reader"，同包名覆盖后还在：海纳 Key、持仓、健康记录、
 * 上次关键词/基金代码新版为空时读旧值，Bob 不用重填。写入只写新版 "lianshi_tools"。
 */
abstract class LianshiToolActivity : Activity() {

    protected val prefs: SharedPreferences
        get() = getSharedPreferences("lianshi_tools", Context.MODE_PRIVATE)
    private val oldPrefs: SharedPreferences
        get() = getSharedPreferences("reader", Context.MODE_PRIVATE)

    protected fun prefString(key: String, def: String = ""): String =
        prefs.getString(key, null) ?: oldPrefs.getString(key, null) ?: def

    protected fun putPref(key: String, value: String) =
        prefs.edit().putString(key, value).apply()

    protected fun toast(msg: String) =
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    /** 标准工具页：暖纸底 + 标题栏（返回默认 finish）+ 滚动列表，返回列表容器。 */
    protected fun page(title: String, subtitle: String?, back: (() -> Unit)? = null): LinearLayout {
        applyPaperBars()
        val root = pageRoot()
        root.addView(headerBar(title, subtitle) { if (back != null) back() else finish() })
        val scroll = ScrollView(this)
        val list = vbox(this)
        scroll.addView(list)
        root.addView(scroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })
        applyNavInset(root)
        setContentView(root)
        return list
    }

    protected fun card(title: String, desc: String, onClick: (() -> Unit)? = null): LinearLayout {
        val c = vbox(this).apply {
            background = rounded(Color.rgb(255, 253, 247), 14, LianshiUi.goldLight, 1)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            elevation = dp(2).toFloat()
            if (onClick != null) {
                isClickable = true; isFocusable = true
                contentDescription = title
                setOnClickListener { onClick() }
            }
        }
        c.addView(tv(title, 16.5f, LianshiUi.maroon, bold = true))
        if (desc.isNotEmpty()) c.addView(tv(desc, 13f, LianshiUi.muted).apply {
            setLineSpacing(dp(4).toFloat(), 1.15f)
            setPadding(0, dp(5), 0, 0)
        })
        c.layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(12) }
        return c
    }

    protected fun primaryBtn(text: String, onClick: () -> Unit): TextView =
        tv(text, 16f, Color.rgb(255, 240, 205), bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(LianshiUi.maroon, 14)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true; isFocusable = true
            contentDescription = text
            setOnClickListener { onClick() }
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(12) }
        }

    protected fun editField(hint: String, value: String, numeric: Boolean = false): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(value)
            textSize = 16f
            setTextColor(LianshiUi.ink)
            setHintTextColor(LianshiUi.muted)
            background = rounded(Color.rgb(255, 253, 247), 14, LianshiUi.goldLight, 1)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(12) }
        }

    protected fun note(text: String, color: Int = LianshiUi.muted): TextView =
        tv(text, 12.5f, color).apply {
            setLineSpacing(dp(4).toFloat(), 1.15f)
            setPadding(dp(4), dp(6), dp(4), dp(12))
        }

    protected fun section(text: String): TextView =
        tv(text, 15f, LianshiUi.maroon, bold = true).apply {
            setPadding(dp(4), dp(14), 0, dp(10))
        }

    protected fun httpGet(url: String, timeoutMs: Int = 30000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.readBytes()?.toString(Charsets.UTF_8) ?: ""
            if (code !in 200..299) throw Exception("HTTP $code")
            return body
        } finally {
            conn.disconnect()
        }
    }

    /** 后台跑活、回主线程交结果；页面已关则不回调，防崩。 */
    protected fun <T> async(work: () -> T, done: (T?, Exception?) -> Unit) {
        Thread {
            try {
                val r = work()
                runOnUiThread { if (!isFinishing && !isDestroyed) done(r, null) }
            } catch (e: Exception) {
                runOnUiThread { if (!isFinishing && !isDestroyed) done(null, e) }
            }
        }.start()
    }
}
