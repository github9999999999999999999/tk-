package com.bob.chengzi.ui.lianshi

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 点橙子整页「选一个打开」：跟主页一样大的纸色整页。
 * 预置 1 个 AI读书（跳 Gemini Notebook），其余是用户自己从本机添加的 APP
 * （长按可移除，存 lianshi_tools prefs），末尾固定「＋ 添加」格。
 */
class LianshiJumpActivity : LianshiToolActivity() {

    private lateinit var customBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPaperBars()
        val root = pageRoot()

        // 顶栏：左上返回箭头 + 标题居中 + 等宽占位保持居中
        val top = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv("‹", 34f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "返回"
            isClickable = true
            isFocusable = true
            setPadding(dp(2), 0, dp(2), dp(6))
            setOnClickListener { finish() }
        }, lp(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT))
        top.addView(tv("选一个打开", 26f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
        }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        top.addView(View(this), lp(dp(48), dp(1)))
        root.addView(top)
        val line = View(this).apply { setBackgroundColor(LianshiUi.goldLight) }
        root.addView(line, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(12)
        })

        // 滚动区：自定义少时内容垂直居中（延续上下留白观感），加多了可滚动
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = vbox(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(24))
        }

        // 预置 AI读书 + 用户自定义 APP 网格（每行 4 格，末尾固定「添加」格）
        customBox = vbox(this)
        content.addView(
            customBox,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        content.addView(tv("点「＋」从本机添加常用 APP\n长按自定义图标可移除", 13f, muted).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1.15f)
            setPadding(0, dp(24), 0, 0)
        })

        scroll.addView(
            content,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(scroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })

        rebuildCustom()
        applyNavInset(root)
        setContentView(root)
    }

    @Suppress("DEPRECATION")
    private fun openPicker() {
        startActivityForResult(Intent(this, LianshiAppPickerActivity::class.java), REQ_PICK_APP)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_APP && resultCode == RESULT_OK) rebuildCustom()
    }

    /** 重建图标行：AI读书 + 已存 APP 按每行 4 格排，末尾永远有一个「添加」格。 */
    private fun rebuildCustom() {
        customBox.removeAllViews()
        val cells = ArrayList<View>()
        cells.add(aiReadingCell())
        for (item in LianshiCustomJumps.load(this)) {
            val d = runCatching { packageManager.getApplicationIcon(item.packageName) }.getOrNull()
            val icon = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                if (d != null) {
                    setImageDrawable(d)
                } else {
                    setImageResource(android.R.drawable.sym_def_app_icon)
                    alpha = 0.35f
                }
            }
            cells.add(cell(
                icon = icon,
                title = item.label,
                subtitle = "本机应用",
                desc = "${item.label}（自定义跳转）",
                onClick = { LianshiCustomJumps.open(this, item) },
                onLongClick = {
                    LianshiCustomJumps.confirmRemove(this, item) { rebuildCustom() }
                }
            ))
        }
        cells.add(addCell())
        var start = 0
        while (start < cells.size) {
            val gridRow = hbox(this).apply { gravity = Gravity.TOP }
            for (c in 0 until 4) {
                val idx = start + c
                if (idx < cells.size) {
                    gridRow.addView(cells[idx], LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                } else {
                    gridRow.addView(View(this), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
            }
            customBox.addView(
                gridRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            start += 4
        }
    }

    /** 唯一预置：AI读书 → Gemini Notebook（自绘笔记本+星光图标，没装时引导下载）。 */
    private fun aiReadingCell(): View {
        val target = LianshiExternal.aiReadingTarget
        return cell(
            icon = ModeIconView(this, target.iconType),
            title = target.label,
            subtitle = target.appName,
            desc = "${target.label}（${target.appName}）",
            onClick = { LianshiExternal.openTarget(this, target) }
        )
    }

    private fun cell(
        icon: View,
        title: String,
        subtitle: String,
        desc: String,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)? = null
    ): LinearLayout {
        val item = vbox(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(16), dp(4), dp(16))
            isClickable = true
            isFocusable = true
            contentDescription = desc
            setOnClickListener { onClick() }
            if (onLongClick != null) {
                isLongClickable = true
                setOnLongClickListener { onLongClick(); true }
            }
        }
        item.addView(icon, lp(dp(64), dp(64)))
        item.addView(tv(title, 17f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(12), 0, 0)
        }, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)))
        item.addView(tv(subtitle, 12.5f, muted).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        }, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        return item
    }

    /** 「添加」格：虚线金框 64dp 方块 + 加号，点了进本机 APP 选择页。 */
    private fun addCell(): View {
        val plus = tv("＋", 28f, gold, bold = true).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.rgb(255, 253, 247))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), gold, dp(4).toFloat(), dp(5).toFloat())
            }
        }
        return cell(
            icon = plus,
            title = "添加",
            subtitle = "选本机应用",
            desc = "添加 APP",
            onClick = { openPicker() }
        )
    }

    private companion object {
        const val REQ_PICK_APP = 7201
    }
}
