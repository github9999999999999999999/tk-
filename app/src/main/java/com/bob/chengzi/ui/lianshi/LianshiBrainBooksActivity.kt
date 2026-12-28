package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.util.Locale

/**
 * 自定义勾选：决定哪些书参与 AI 问答。
 * 来源：① 分类书库里导入的书（入门经典/感应录/金融/思维 + 自定义分类，如佛教）；
 * ② 以前直接导入知识大脑的旧书（保留可勾、可移除，不再新增）；
 * ③ 书房里的医书（我的医书 + 读经典 4 个独立库），只读勾选，不动原文件、不写阅读书架。
 * 没勾的书不参与问答。导入和读书都回上一页分类里做。
 */
class LianshiBrainBooksActivity : LianshiToolActivity() {

    private lateinit var contentBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val list = page("自定义勾选", "勾上要问 AI 的书 · 没勾的不参与") { finish() }
        contentBox = vbox(this)
        list.addView(contentBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::contentBox.isInitialized) refresh()
    }

    private fun refresh() {
        val selected = LianshiBrainStore.loadSelected(this)
        val cats = LianshiBrainStore.allCategories(this)
        val catBooks = cats.map { it to LianshiBrainStore.listCategoryBooks(this, it.id) }
        val brain = LianshiBrainStore.loadBrainBooks(this)
        val med = LianshiBrainStore.loadMedBooks(this)
        contentBox.removeAllViews()
        contentBox.addView(note(
            "已勾选 ${selected.size} 本。提问时只在勾上的书里找最相关的几段，连同问题发给你选的模型，" +
                "不会发整本书。没勾的书不参与问答；想加书或读书，回上一页点分类进去。"
        ))

        contentBox.addView(section("分类书库（${catBooks.sumOf { it.second.size }}）"))
        if (catBooks.none { it.second.isNotEmpty() }) {
            contentBox.addView(note("分类书库里还没有书。回上一页点一个分类（或自定义分类）进去，点「＋ 导入本地书」。"))
        }
        for ((cat, books) in catBooks) {
            if (books.isEmpty()) continue
            contentBox.addView(tv("· ${cat.name}（${books.size}）", 13f, gold, bold = true).apply {
                setPadding(dp(2), dp(4), 0, dp(8))
            })
            for (b in books) {
                val on = b.id in selected
                contentBox.addView(card(checkbox(on) + b.name, buildString {
                    append(b.format.uppercase()).append(" · ").append(formatSize(b.size))
                    append(if (on) " · 已勾上" else " · 点一下勾上")
                }) { toggle(b.id, selected) })
            }
        }

        if (brain.isNotEmpty()) {
            contentBox.addView(section("以前直接导入的书（${brain.size}）"))
            for (b in brain) {
                val on = b.id in selected
                val desc = buildString {
                    append(b.format.uppercase()).append(" · ").append(formatSize(b.size))
                    append(" · ")
                    if (b.status == "ok") append("可问") else append("提不出文字，问不了")
                    if (b.status != "ok" && b.message.isNotBlank()) append("（").append(b.message).append("）")
                }
                val c = card(checkbox(on) + b.name, desc) { toggle(b.id, selected) }
                c.addView(tv("移除这本", 13f, maroon, bold = true).apply {
                    setPadding(0, dp(8), 0, 0)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { confirmRemove(b) }
                })
                contentBox.addView(c)
            }
        }

        contentBox.addView(section("书房里的医书 · 只读勾选（${med.size}）"))
        if (med.isEmpty()) {
            contentBox.addView(note("书房里还没有书。先在健康页「我的医书」或「读经典 · 学养生」4 个卡片导入，这里会自动列出来。"))
        }
        var lastLib = ""
        for (m in med) {
            if (m.libraryTitle != lastLib) {
                lastLib = m.libraryTitle
                contentBox.addView(tv("· ${m.libraryTitle}", 13f, gold, bold = true).apply {
                    setPadding(dp(2), dp(4), 0, dp(8))
                })
            }
            val on = m.id in selected
            contentBox.addView(card(checkbox(on) + m.name, buildString {
                append(m.format.uppercase()).append(" · ").append(formatSize(m.size))
                append(if (on) " · 已选中" else " · 点一下选中来问")
            }) {
                toggle(m.id, selected)
            })
        }
    }

    private fun checkbox(on: Boolean): String = if (on) "☑ " else "☐ "

    private fun toggle(id: String, selected: Set<String>) {
        val next = selected.toMutableSet()
        if (!next.remove(id)) next.add(id)
        LianshiBrainStore.saveSelected(this, next)
        refresh()
    }

    private fun confirmRemove(b: LianshiBrainStore.BrainBook) {
        AlertDialog.Builder(this)
            .setTitle("移除《${b.name}》？")
            .setMessage("只从知识大脑书库删掉复制件和提取的文字，书房和手机里的原文件不受影响。")
            .setPositiveButton("移除") { _, _ ->
                async(work = { LianshiBrainStore.removeBrainBook(this, b.fileName) }) { _, err ->
                    toast(if (err == null) "已从知识大脑移除" else "移除失败：${err?.message ?: "未知错误"}")
                    if (!isFinishing && !isDestroyed) refresh()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun formatSize(size: Long): String = when {
        size >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", size / 1024.0 / 1024.0)
        size >= 1024 -> "${size / 1024} KB"
        else -> "$size B"
    }
}
