package com.bob.chengzi.ui.lianshi

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.headerBar
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.text.Collator
import java.util.Locale

/**
 * 自定义跳转选 APP 页：暖纸底 + 搜索框 + 本机已装 APP 列表（只列有桌面入口的）。
 * 点一个就把「包名 + APP 自己的名字」存进 LianshiCustomJumps，返回「选一个打开」页显示图标。
 * 只读应用名/图标/包名，不发网络、不改别的数据。
 */
class LianshiAppPickerActivity : LianshiToolActivity() {

    private data class RowItem(val pkg: String, val label: String, val view: View, val key: String)

    private val rows = ArrayList<RowItem>()
    private lateinit var listBox: LinearLayout
    private lateinit var emptyView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPaperBars()
        val root = pageRoot()
        root.addView(headerBar("选一个 APP", "点一下添加到「选一个打开」") { finish() })

        val search = EditText(this).apply {
            hint = "搜索 APP 名字或包名"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            background = rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = filter(s?.toString().orEmpty())
            })
        }
        root.addView(search, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        listBox = vbox(this)
        listBox.setPadding(0, 0, 0, dp(12))
        scroll.addView(listBox, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(scroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })

        emptyView = tv("正在读取本机应用…", 14f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(40), 0, 0)
        }
        listBox.addView(emptyView, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        applyNavInset(root)
        setContentView(root)
        loadApps()
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        async(work = {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrElse { emptyList() }
            val selfPkg = packageName
            val seen = HashSet<String>()
            val out = ArrayList<Triple<String, String, Drawable?>>()
            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (pkg == selfPkg || !seen.add(pkg)) continue
                val label = runCatching { ai.applicationInfo?.loadLabel(pm)?.toString()?.trim() }
                    .getOrNull().orEmpty().ifEmpty { pkg }
                val icon = runCatching { ai.applicationInfo?.loadIcon(pm) }.getOrNull()
                out.add(Triple(pkg, label, icon))
            }
            val collator = Collator.getInstance(Locale.CHINA)
            out.sortWith { a, b ->
                val c = collator.compare(a.second, b.second)
                if (c != 0) c else a.first.compareTo(b.first)
            }
            out
        }) { list, e ->
            if (e != null || list == null) {
                emptyView.text = "读取应用列表失败，请返回重试"
                return@async
            }
            fill(list)
        }
    }

    private fun fill(apps: List<Triple<String, String, Drawable?>>) {
        rows.clear()
        listBox.removeAllViews()
        emptyView = tv(if (apps.isEmpty()) "没有读到可跳转的 APP" else "没找到匹配的 APP", 14f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(40), 0, 0)
        }
        emptyView.visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        listBox.addView(emptyView, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        for ((pkg, label, icon) in apps) {
            val row = hbox(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                contentDescription = label
                setOnClickListener { pick(pkg, label) }
            }
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                if (icon != null) setImageDrawable(icon)
                else setImageResource(android.R.drawable.sym_def_app_icon)
            }
            row.addView(iv, lp(dp(42), dp(42)))
            val col = vbox(this).apply { setPadding(dp(12), 0, 0, 0) }
            col.addView(tv(label, 16f, maroon, bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            col.addView(tv(pkg, 11.5f, muted).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            row.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
            listBox.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
            rows.add(RowItem(pkg, label, row, "$label $pkg".lowercase()))
        }
    }

    private fun filter(query: String) {
        val key = query.trim().lowercase()
        if (rows.isEmpty()) return
        var visible = 0
        for (r in rows) {
            val show = key.isEmpty() || r.key.contains(key)
            r.view.visibility = if (show) View.VISIBLE else View.GONE
            if (show) visible++
        }
        emptyView.text = "没找到匹配的 APP"
        emptyView.visibility = if (visible == 0) View.VISIBLE else View.GONE
    }

    private fun pick(pkg: String, label: String) {
        if (LianshiCustomJumps.load(this).any { it.packageName == pkg }) {
            toast("「$label」已经添加过了")
            return
        }
        LianshiCustomJumps.add(this, pkg, label)
        setResult(RESULT_OK)
        finish()
    }
}
