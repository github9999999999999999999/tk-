package com.bob.chengzi.ui.lianshi

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.bob.chengzi.R
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.gradient
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.headerBar
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon2
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.sectionLabel
import com.bob.chengzi.ui.lianshi.LianshiUi.sourceCard
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 聚合搜索导航页：红放大镜进入，7 组 45 入口（含微信搜一搜），
 * 输入关键词点来源带词直达（系统浏览器打开），copy 入口先复制关键词再打开首页粘贴。
 * 长按入口改名/改说明/改网址/删除（原位置），底部导航管理新增入口/分组/恢复默认，
 * 存 SharedPreferences 键 nav_json（结构与 v24 一致）。
 * 阶段7：占位卡与本地搜索全删，只留外部来源入口。
 */
class LianshiSearchHubActivity : Activity() {

    private lateinit var input: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPaperBars()
        setContentView(buildLayout())
    }

    private fun prefs() = getSharedPreferences("lianshi", Context.MODE_PRIVATE)

    private fun loadNav(): MutableList<LianshiNav.Group> {
        val json = prefs().getString("nav_json", null)
        val parsed = if (json.isNullOrBlank()) emptyList() else LianshiNav.decode(json)
        val groups = if (parsed.isEmpty()) LianshiNav.defaultGroups() else parsed
        // 阶段4 老导航合并微信入口：只注入一次，标记位存 prefs，用户删过尊重删除不重加
        val alreadyInjected = prefs().getBoolean("nav_wechat_injected", false)
        val merged = LianshiNav.mergeWechatEntry(groups, alreadyInjected)
        if (merged.injected || (merged.markInjected && !alreadyInjected)) {
            prefs().edit()
                .putString("nav_json", LianshiNav.encode(merged.groups))
                .putBoolean("nav_wechat_injected", true)
                .apply()
        }
        return merged.groups.map { it.copy(items = it.items.toMutableList()) }.toMutableList()
    }

    private fun saveNav(groups: List<LianshiNav.Group>) {
        prefs().edit().putString("nav_json", LianshiNav.encode(groups)).apply()
    }

    private fun buildLayout(): View {
        val root = pageRoot()
        root.addView(headerBar("🔍 聚合搜索", "输入关键词，点来源即搜典籍与全网") { finish() })

        input = EditText(this).apply {
            hint = "输入关键词，如：莲花生大士 / 五加行 / 巴嘎拉穆姬"
            isSingleLine = true
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(Color.rgb(178, 158, 130))
            background = rounded(Color.rgb(255, 253, 247), 14, gold, 1)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        root.addView(input, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // 搜索框下面：橙子 AI · 知识大脑入口（搜索框里已写的词会带进去当问题）
        root.addView(
            buildBrainCard(),
            lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        )
        root.addView(tv(
            "点任意来源用浏览器打开搜索结果；没输入关键词则打开来源首页；" +
                "百度/谷歌高级打开高级搜索页（词已预填，点搜索出结果）；" +
                "标「复制关键词」的 AI 来源会先复制，打开后粘贴提问",
            12f, muted
        ).apply { setPadding(dp(2), dp(8), dp(2), 0) })

        val scroll = ScrollView(this)
        val content = vbox(this).apply { setPadding(0, dp(6), 0, dp(10)) }
        val nav = loadNav()
        nav.forEachIndexed { gi, group ->
            content.addView(sectionLabel(group.group))
            var i = 0
            while (i < group.items.size) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (j in i until minOf(i + 2, group.items.size)) {
                    val item = group.items[j]
                    val card = sourceCard(item.name, item.desc, false)
                    card.setOnClickListener { openSource(item, input.text.toString().trim()) }
                    card.setOnLongClickListener { editNavItem(gi, j); true }
                    row.addView(card, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        weight = 1f
                        if (j % 2 == 1) leftMargin = dp(10)
                    })
                }
                if (i + 1 >= group.items.size) {
                    row.addView(View(this), lp(0, 1).apply {
                        weight = 1f; leftMargin = dp(10)
                    })
                }
                content.addView(row, lp(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) })
                i += 2
            }
        }

        val manage = tv("＋ 导航管理（新增入口/分组 · 恢复默认）", 14f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(255, 253, 247), 12, gold, 1)
            setPadding(0, dp(13), 0, dp(13))
            isClickable = true
            setOnClickListener { navManageDialog() }
        }
        content.addView(manage, lp(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })
        content.addView(tv("长按任意入口可改名、改网址（网站失效自己换，还在原位置）或删除", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(6))
        })

        scroll.addView(content)
        root.addView(scroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })
        applyNavInset(root)
        return root
    }

    /** 搜索框下面的橙子 AI · 知识大脑卡片：橙子图标 + 说明，点了进问答页并带上搜索词。 */
    private fun buildBrainCard(): View {
        val card = hbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = gradient(maroon2, maroon, 16)
            setPadding(dp(12), dp(10), dp(14), dp(10))
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "橙子 AI · 知识大脑"
            setOnClickListener {
                val q = input.text.toString().trim()
                startActivity(Intent(this@LianshiSearchHubActivity, LianshiBrainActivity::class.java).apply {
                    if (q.isNotEmpty()) putExtra("q", q)
                })
            }
        }
        val icon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(Color.rgb(255, 253, 247), 12)
            clipToOutline = true
        }
        card.addView(icon, lp(dp(46), dp(46)))
        val col = vbox(this).apply { setPadding(dp(12), 0, 0, 0) }
        col.addView(tv("橙子 AI · 知识大脑", 16.5f, Color.rgb(255, 240, 205), bold = true))
        col.addView(tv("配自己的模型 Key · 加本地书来问，大白话一句一句说", 12f, Color.rgb(245, 220, 180)).apply {
            setPadding(0, dp(3), 0, 0)
        })
        card.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        card.addView(tv("›", 26f, Color.rgb(255, 240, 205), bold = true).apply {
            setPadding(dp(6), 0, 0, dp(2))
        })
        return card
    }

    private fun rebuild() {
        setContentView(buildLayout())
    }

    private fun openSource(item: LianshiNav.Item, kw: String) {
        if (item.id == LianshiNav.WECHAT_ID) {
            openWechatSearch(kw)
            return
        }
        try {
            if (item.copy && kw.isNotEmpty()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("search", kw))
                Toast.makeText(this, "关键词已复制，打开后粘贴提问", Toast.LENGTH_LONG).show()
            }
            val url = LianshiNav.buildUrl(item, kw)
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "打不开浏览器", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * 微信搜一搜单入口（阶段4，Bob 定版只此一个）：微信没开放搜索接口，
     * 复制关键词并打开微信，提示去搜一搜粘贴；没装微信明示，不跳网页凑数。
     */
    private fun openWechatSearch(kw: String) {
        if (kw.isNotEmpty()) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("search", kw))
        }
        val launch = packageManager.getLaunchIntentForPackage(LianshiNav.WECHAT_PACKAGE)
        if (launch == null) {
            Toast.makeText(
                this,
                if (kw.isEmpty()) "没装微信，装好微信后点这里去搜一搜"
                else "没装微信，关键词已复制，装好微信后到搜一搜粘贴",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        try {
            startActivity(launch)
            Toast.makeText(
                this,
                if (kw.isEmpty()) "已打开微信，点顶部搜一搜输入关键词"
                else "关键词已复制，点微信顶部搜一搜粘贴搜索",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Toast.makeText(this, "打不开微信，关键词已复制", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- 导航编辑（长按改/删，底部管理新增/恢复默认） ----------
    private fun editField(hint: String, value: String): EditText = EditText(this).apply {
        this.hint = hint
        setText(value)
        textSize = 15f
        setSingleLine(false)
    }

    private fun editNavItem(gi: Int, ii: Int) {
        val nav = loadNav()
        val item = nav.getOrNull(gi)?.items?.getOrNull(ii) ?: return
        val box = vbox(this).apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val nameF = editField("名称", item.name)
        val descF = editField("说明", item.desc)
        val urlF = editField("搜索网址（%s=关键词，复制模式可空）", item.url)
        val homeF = editField("首页网址", item.home)
        val copyBox = CheckBox(this).apply {
            text = "复制关键词模式（打开首页粘贴提问）"
            isChecked = item.copy
        }
        box.addView(nameF); box.addView(descF); box.addView(urlF); box.addView(homeF); box.addView(copyBox)
        AlertDialog.Builder(this)
            .setTitle("编辑入口（原位置）")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                val items = nav[gi].items.toMutableList()
                items[ii] = LianshiNav.Item(
                    nameF.text.toString().trim().ifBlank { item.name },
                    descF.text.toString().trim(),
                    urlF.text.toString().trim(),
                    homeF.text.toString().trim(),
                    copyBox.isChecked,
                    item.id
                )
                nav[gi] = nav[gi].copy(items = items)
                saveNav(nav)
                rebuild()
            }
            .setNeutralButton("删除") { _, _ ->
                val items = nav[gi].items.toMutableList()
                items.removeAt(ii)
                nav[gi] = nav[gi].copy(items = items)
                saveNav(nav)
                rebuild()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun navManageDialog() {
        AlertDialog.Builder(this)
            .setTitle("导航管理")
            .setItems(arrayOf("新增入口", "新增分组", "恢复默认导航")) { _, which ->
                when (which) {
                    0 -> addNavItemDialog()
                    1 -> addNavGroupDialog()
                    2 -> AlertDialog.Builder(this)
                        .setTitle("恢复默认导航？")
                        .setMessage("你改过的入口和分组会被 7 组 45 入口默认名单覆盖。")
                        .setPositiveButton("恢复默认") { _, _ ->
                            prefs().edit()
                                .remove("nav_json")
                                .putBoolean("nav_wechat_injected", true)
                                .apply()
                            rebuild()
                        }
                        .setNegativeButton("取消", null)
                        .show()
                }
            }
            .show()
    }

    private fun addNavGroupDialog() {
        val field = editField("分组名", "")
        AlertDialog.Builder(this)
            .setTitle("新增分组")
            .setView(field)
            .setPositiveButton("添加") { _, _ ->
                val name = field.text.toString().trim()
                if (name.isNotEmpty()) {
                    val nav = loadNav()
                    nav.add(LianshiNav.Group(name, mutableListOf()))
                    saveNav(nav)
                    rebuild()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun addNavItemDialog() {
        val nav = loadNav()
        val groupNames = nav.map { it.group }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("新增入口到哪一组")
            .setItems(groupNames) { _, gi ->
                val box = vbox(this).apply { setPadding(dp(20), dp(8), dp(20), 0) }
                val nameF = editField("名称", "")
                val descF = editField("说明", "")
                val urlF = editField("搜索网址（%s=关键词）", "")
                val homeF = editField("首页网址", "")
                val copyBox = CheckBox(this).apply { text = "复制关键词模式" }
                box.addView(nameF); box.addView(descF); box.addView(urlF); box.addView(homeF); box.addView(copyBox)
                AlertDialog.Builder(this)
                    .setTitle("新增入口")
                    .setView(box)
                    .setPositiveButton("添加") { _, _ ->
                        val name = nameF.text.toString().trim()
                        if (name.isNotEmpty()) {
                            val items = nav[gi].items.toMutableList()
                            items.add(
                                LianshiNav.Item(
                                    name,
                                    descF.text.toString().trim(),
                                    urlF.text.toString().trim(),
                                    homeF.text.toString().trim(),
                                    copyBox.isChecked
                                )
                            )
                            nav[gi] = nav[gi].copy(items = items)
                            saveNav(nav)
                            rebuild()
                        }
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
            .show()
    }
}
