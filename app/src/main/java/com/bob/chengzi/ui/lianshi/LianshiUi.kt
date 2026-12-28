package com.bob.chengzi.ui.lianshi

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 橙子书房共享界面件（阶段3）：v24 原数值暖纸渐变底、页边距、标题栏、卡片。
 * 颜色取 LianshiHomeSpec 常量，界面层统一补 alpha。
 */
object LianshiUi {

    fun color(rgb: Int): Int = rgb or (0xFF shl 24)

    val paperTop: Int get() = color(LianshiHomeSpec.PAPER_TOP)
    val paperBottom: Int get() = color(LianshiHomeSpec.PAPER_BOTTOM)
    val ink: Int get() = color(LianshiHomeSpec.INK)
    val muted: Int get() = color(LianshiHomeSpec.MUTED)
    val accent: Int get() = color(LianshiHomeSpec.ACCENT)
    val maroon: Int get() = color(LianshiHomeSpec.MAROON)
    val maroon2: Int get() = color(LianshiHomeSpec.MAROON2)
    val gold: Int get() = color(LianshiHomeSpec.GOLD)
    val goldLight: Int get() = color(LianshiHomeSpec.GOLD_LIGHT)

    fun Activity.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
    fun Activity.dpF(v: Float): Float = v * resources.displayMetrics.density

    fun Activity.tv(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            typeface = Typeface.create(
                Typeface.SERIF,
                if (bold) Typeface.BOLD else Typeface.NORMAL
            )
        }

    fun Activity.rounded(fill: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
        }

    fun Activity.gradient(top: Int, bottom: Int, radiusDp: Int = 0): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radiusDp).toFloat()
        }

    fun vbox(activity: Activity): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun hbox(activity: Activity): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
    }

    fun lp(w: Int, h: Int): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h)

    /** v24 pageRoot：渐变暖底 + 页边距 22/26/22/22dp。 */
    fun Activity.pageRoot(): LinearLayout = vbox(this).apply {
        background = gradient(paperTop, paperBottom)
        setPadding(
            dp(LianshiHomeSpec.PAGE_PADDING_H_DP),
            dp(LianshiHomeSpec.PAGE_PADDING_TOP_DP),
            dp(LianshiHomeSpec.PAGE_PADDING_H_DP),
            dp(LianshiHomeSpec.PAGE_PADDING_BOTTOM_DP)
        )
    }

    /** v24 headerBar：‹ 返回 + 24sp 绛红粗标题 + 13sp 副标题 + 金线；compact 用于长书名阅读页（18sp 单行省略）。 */
    fun Activity.headerBar(
        title: String,
        subtitle: String?,
        compact: Boolean = false,
        back: (() -> Unit)?
    ): View {
        val bar = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
        if (back != null) {
            bar.addView(tv("‹", if (compact) 26f else 30f, maroon, bold = true).apply {
                setPadding(dp(2), 0, dp(if (compact) 10 else 14), dp(4))
                contentDescription = "返回"
                isClickable = true
                setOnClickListener { back() }
            })
        }
        val col = vbox(this)
        col.addView(tv(title, if (compact) 18f else 24f, maroon, bold = true).apply {
            maxLines = if (compact) 1 else 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (!subtitle.isNullOrBlank()) {
            col.addView(tv(subtitle, if (compact) 12f else 13f, muted).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, if (compact) dp(1) else dp(2), 0, 0)
            })
        }
        bar.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        val wrap = vbox(this)
        wrap.addView(bar)
        val line = View(this).apply { setBackgroundColor(goldLight) }
        wrap.addView(line, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(if (compact) 8 else 12)
            bottomMargin = dp(if (compact) 10 else 16)
        })
        return wrap
    }

    fun Activity.sectionLabel(text: String): TextView = tv(text, 14f, gold, bold = true).apply {
        setPadding(dp(2), dp(16), 0, dp(10))
    }

    /** v24 sourceCard：高亮绛红渐变 / 普通奶白描金边，16.5sp 名 + 12sp 说明。 */
    fun Activity.sourceCard(name: String, desc: String, highlight: Boolean): LinearLayout {
        val card = vbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = if (highlight) gradient(maroon2, maroon, 14)
            else rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
            setPadding(dp(16), dp(13), dp(14), dp(13))
            elevation = dpF(2f)
            isClickable = true
            isFocusable = true
            contentDescription = name
        }
        card.addView(tv(name, 16.5f, if (highlight) Color.rgb(255, 240, 205) else maroon, bold = true))
        card.addView(tv(desc, 12f, if (highlight) Color.rgb(245, 220, 180) else muted).apply {
            setPadding(0, dp(4), 0, 0)
        })
        return card
    }

    /** 状态栏/导航栏与暖纸底同色，浅色图标。 */
    fun Activity.applyPaperBars() {
        window.statusBarColor = paperTop
        window.navigationBarColor = paperBottom
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    /**
     * 底部 navigationBars inset 安全距：targetSdk 36 边到边下内容不被系统导航栏压住。
     * 在根布局上叠加 inset 到 bottom padding（保留原 padding）。
     */
    fun Activity.applyNavInset(root: View) {
        val baseBottom = root.paddingBottom
        root.setOnApplyWindowInsetsListener { v, insets ->
            val navBottom = if (android.os.Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION") insets.systemWindowInsetBottom
            }
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottom + navBottom)
            insets
        }
        root.requestApplyInsets()
    }
}
