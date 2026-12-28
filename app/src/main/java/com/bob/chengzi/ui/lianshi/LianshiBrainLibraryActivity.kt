package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 橙子书房 · 分类书库主页（知识大脑页右上角「书：自定义勾选」进入）：
 * 旧「橙子书房」页的分类搬来：入门经典、感应录、金融、思维（去掉阅读与橙子AI），
 * 另有「＋ 自定义分类」（如佛教），长按自定义分类可改名/删除。
 * 每个分类是独立本地书库：点进去可＋书、读书、移除；书只存本机 filesDir/brain_libs/<分类 id>。
 * 顶部「自定义勾选」进选择页，勾上的书才参与 AI 问答。
 */
class LianshiBrainLibraryActivity : LianshiToolActivity() {

    private lateinit var topBox: LinearLayout
    private lateinit var gridBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val list = page("橙子书房", "本地书库 · 点分类加书、读书 · 自定义勾选要问的书") { finish() }
        topBox = vbox(this)
        list.addView(topBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        list.addView(section("分类"))
        gridBox = vbox(this)
        list.addView(gridBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        list.addView(note(
            "每个分类都是独立的本地书库，书只存这台手机，不写阅读书架。" +
                "长按自定义分类可以改名或删除。"
        ))
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::gridBox.isInitialized) refresh()
    }

    private fun refresh() {
        if (!::gridBox.isInitialized) return
        val cats = LianshiBrainStore.allCategories(this)
        val counts = HashMap<String, Int>()
        for (c in cats) counts[c.id] = LianshiBrainStore.listCategoryBooks(this, c.id).size
        val selected = LianshiBrainStore.loadSelected(this)

        topBox.removeAllViews()
        topBox.addView(card(
            "自定义勾选",
            "问 AI 时用哪些书 · 点这里勾上或取消（已勾 ${selected.size} 本）"
        ) {
            startActivity(Intent(this, LianshiBrainBooksActivity::class.java))
        })

        gridBox.removeAllViews()
        val cells = ArrayList<View>()
        for (c in cats) cells.add(categoryCard(c, counts[c.id] ?: 0))
        cells.add(addCategoryCard())
        var i = 0
        while (i < cells.size) {
            addRow(cells[i], if (i + 1 < cells.size) cells[i + 1] else null)
            i += 2
        }
    }

    private fun addRow(left: View, right: View?) {
        val row = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(left, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = 1f
            rightMargin = if (right != null) dp(5) else 0
        })
        if (right != null) {
            row.addView(right, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
                leftMargin = dp(5)
            })
        } else {
            row.addView(View(this), lp(0, dp(1)).apply {
                weight = 1f
                leftMargin = dp(5)
            })
        }
        gridBox.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })
    }

    private fun categoryCard(cat: LianshiBrainLogic.Category, count: Int): View {
        val c = vbox(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(Color.rgb(255, 253, 247), 16, goldLight, 1)
            setPadding(dp(8), dp(14), dp(8), dp(14))
            elevation = dp(2).toFloat()
            minimumHeight = dp(116)
            isClickable = true
            isFocusable = true
            contentDescription = cat.name
            setOnClickListener { openCategory(cat) }
        }
        c.addView(ModeIconView(this, LianshiBrainLogic.categoryIconType(cat.id)), lp(dp(48), dp(48)))
        c.addView(tv(cat.name, 15f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(8), 0, 0)
        })
        c.addView(tv("$count 本", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, 0)
        })
        if (cat.custom) {
            c.setOnLongClickListener {
                showCategoryMenu(cat)
                true
            }
        }
        return c
    }

    private fun addCategoryCard(): View {
        val c = vbox(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.rgb(255, 251, 242))
                setStroke(dp(1), gold, dp(6).toFloat(), dp(6).toFloat())
            }
            setPadding(dp(8), dp(14), dp(8), dp(14))
            minimumHeight = dp(116)
            isClickable = true
            isFocusable = true
            contentDescription = "自定义分类"
            setOnClickListener { showAddCategoryDialog() }
        }
        c.addView(tv("＋", 28f, gold, bold = true).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
        })
        c.addView(tv("自定义分类", 15f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        })
        c.addView(tv("比如：佛教", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, 0)
        })
        return c
    }

    private fun openCategory(cat: LianshiBrainLogic.Category) {
        startActivity(Intent(this, LianshiBrainCategoryActivity::class.java).apply {
            putExtra(LianshiBrainStore.EXTRA_CATEGORY_ID, cat.id)
        })
    }

    private fun showCategoryMenu(cat: LianshiBrainLogic.Category) {
        AlertDialog.Builder(this)
            .setTitle(cat.name)
            .setItems(arrayOf("改名", "删除分类")) { _, which ->
                if (which == 0) showRenameDialog(cat) else confirmDelete(cat)
            }
            .show()
    }

    private fun showAddCategoryDialog() {
        showCategoryNameDialog(null) { raw ->
            val err = LianshiBrainStore.addCategory(this, raw)
            if (err == null) {
                toast("已添加分类「${LianshiBrainLogic.normalizeCategoryName(raw)}」")
                refresh()
            }
            err
        }
    }

    private fun showRenameDialog(cat: LianshiBrainLogic.Category) {
        showCategoryNameDialog(cat) { raw ->
            val err = LianshiBrainStore.renameCategory(this, cat.id, raw)
            if (err == null) {
                toast("已改名为「${LianshiBrainLogic.normalizeCategoryName(raw)}」")
                refresh()
            }
            err
        }
    }

    /** 输入分类名弹窗：onSave 返回 null 表示成功（关窗），返回文字表示失败原因（留在弹窗改）。 */
    private fun showCategoryNameDialog(
        existing: LianshiBrainLogic.Category?,
        onSave: (String) -> String?
    ) {
        val input = EditText(this).apply {
            hint = "输入分类名，比如：佛教"
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(muted)
            background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            if (existing != null) {
                setText(existing.name)
                setSelection(existing.name.length)
            }
        }
        val wrap = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0) }
        wrap.addView(input, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "自定义分类" else "改分类名")
            .setView(wrap)
            .setPositiveButton(if (existing == null) "添加" else "保存", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val err = onSave(input.text.toString())
                if (err == null) dialog.dismiss() else input.error = err
            }
        }
        dialog.show()
    }

    private fun confirmDelete(cat: LianshiBrainLogic.Category) {
        val count = LianshiBrainStore.listCategoryBooks(this, cat.id).size
        AlertDialog.Builder(this)
            .setTitle("删除分类「${cat.name}」？")
            .setMessage(
                if (count > 0) "分类里的 $count 本书也会一起删掉（只删本机副本，手机原文件不受影响）。"
                else "这个分类是空的，删除后不能恢复。"
            )
            .setPositiveButton("删除") { _, _ ->
                async(work = { LianshiBrainStore.deleteCategory(this, cat.id) }) { _, err ->
                    toast(
                        if (err != null) "删除失败：${err.message ?: "未知错误"}"
                        else "已删除分类「${cat.name}」"
                    )
                    if (!isFinishing && !isDestroyed) refresh()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
