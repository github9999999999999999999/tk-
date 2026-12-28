package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.util.Calendar
import java.util.Locale

/**
 * 橙子书房 · 某个分类的本地书库页：从分类主页点卡片进来。
 * 顶部「＋ 导入本地书」多选手机文件（${LianshiBookText.SUPPORTED_LABEL}，也支持 ${LianshiBookText.ARCHIVE_LABEL}），
 * 下面列出这个分类的书：点击进同一套独立阅读器，能移除。
 * 文件存 filesDir/brain_libs/<分类 id>，不写阅读书架；导入后默认勾上参与 AI 问答。
 */
class LianshiBrainCategoryActivity : LianshiToolActivity() {

    private lateinit var listBox: LinearLayout
    private var importing = false
    private val categoryId: String by lazy {
        intent.getStringExtra(LianshiBrainStore.EXTRA_CATEGORY_ID).orEmpty()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cat = LianshiBrainStore.findCategory(this, categoryId)
        if (cat == null) {
            toast("分类不在了")
            finish()
            return
        }
        val list = page(cat.name, "橙子书房 · 本地书库") { finish() }
        list.addView(primaryBtn("＋ 导入本地书（${LianshiBookText.SUPPORTED_LABEL}）") { pickFiles() })
        list.addView(note(
            "把手机里的书导入「${cat.name}」这个分类，只存本机，不写阅读书架。" +
                "支持 ${LianshiBookText.SUPPORTED_LABEL}，以及 ${LianshiBookText.ARCHIVE_LABEL}（包里的书自动导入）。" +
                "导入后默认勾上可问 AI；扫描版 PDF 能看，但没有文字层，问不了 AI。"
        ))
        listBox = vbox(this)
        list.addView(listBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (::listBox.isInitialized) refresh()
    }

    private fun refresh() {
        if (!::listBox.isInitialized) return
        val catName = LianshiBrainStore.findCategory(this, categoryId)?.name ?: "书库"
        val books = LianshiBrainStore.listCategoryBooks(this, categoryId)
        val selected = LianshiBrainStore.loadSelected(this)
        listBox.removeAllViews()
        if (books.isEmpty()) {
            listBox.addView(note("「$catName」还是空的。点上面「＋ 导入本地书」从手机选文件。"))
            return
        }
        for (b in books) {
            listBox.addView(bookCard(b, b.id in selected))
        }
    }

    private fun bookCard(b: LianshiBrainStore.CategoryBook, selected: Boolean): LinearLayout {
        val desc = buildString {
            append(b.format.uppercase()).append(" · ").append(formatSize(b.size)).append(" · ")
            append(dateOf(b.importedAt)).append(" 导入 · ")
            append(if (selected) "已勾上可问" else "未勾上")
        }
        val c = card(b.name, desc) { openReader(b) }
        c.addView(tv("移除这本书", 13f, maroon, bold = true).apply {
            setPadding(0, dp(8), 0, 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { confirmRemove(b) }
        })
        return c
    }

    private fun openReader(b: LianshiBrainStore.CategoryBook) {
        val file = java.io.File(LianshiBrainStore.categoryDir(this, categoryId), b.fileName)
        if (!file.exists()) {
            toast("文件不在了，请重新导入")
            refresh()
            return
        }
        startActivity(Intent(this, LianshiMedicalReaderActivity::class.java).apply {
            putExtra("fileName", b.fileName)
            putExtra("title", b.name)
            putExtra(LianshiBrainStore.EXTRA_BRAIN_CATEGORY_ID, categoryId)
        })
    }

    private fun confirmRemove(b: LianshiBrainStore.CategoryBook) {
        AlertDialog.Builder(this)
            .setTitle("移除这本书？")
            .setMessage("「${b.name}」会从这个分类书库删除，手机里原来的文件不受影响。")
            .setPositiveButton("移除") { _, _ ->
                async(work = {
                    LianshiBrainStore.removeCategoryBook(this, categoryId, b.fileName)
                }) { _, err ->
                    toast(if (err == null) "已移除" else "移除失败：${err.message ?: "未知错误"}")
                    if (!isFinishing && !isDestroyed) refresh()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun pickFiles() {
        if (importing) {
            toast("还在导入，稍等")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(intent, REQ_PICK_BOOKS)
        } catch (_: Exception) {
            toast("这台手机没有文件选择器")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_BOOKS || resultCode != RESULT_OK) return
        val uris = LinkedHashSet<Uri>()
        data?.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i)?.uri?.let(uris::add)
        }
        data?.data?.let(uris::add)
        if (uris.isEmpty()) {
            toast("没有选到文件")
            return
        }
        importFiles(uris.toList())
    }

    private fun importFiles(uris: List<Uri>) {
        if (importing) {
            toast("上一批还在导入，稍等")
            return
        }
        importing = true
        listBox.removeAllViews()
        listBox.addView(note("正在导入 ${uris.size} 个文件，请稍候…"))
        async(work = {
            val added = ArrayList<String>()
            val failed = ArrayList<String>()
            for (uri in uris) {
                try {
                    val list = LianshiBrainStore.importIntoCategory(this, categoryId, uri)
                    added.addAll(list.map { it.name })
                } catch (e: Exception) {
                    val nm = LianshiBrainStore.displayName(this, uri) ?: "文件"
                    failed.add("$nm：${e.localizedMessage ?: "导入失败"}")
                }
            }
            buildString {
                if (added.isNotEmpty()) {
                    append("已导入 ${added.size} 本：").append(added.joinToString("、").take(80))
                }
                if (failed.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append("失败 ${failed.size} 个：").append(failed.joinToString("；").take(120))
                }
            }.ifBlank { "没有导入任何书" }
        }) { msg, err ->
            importing = false
            if (isFinishing || isDestroyed) return@async
            toast(if (err != null) "导入失败：${err.message ?: "未知错误"}" else msg ?: "没有导入任何书")
            refresh()
        }
    }

    private fun dateOf(t: Long): String {
        if (t <= 0L) return "—"
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return "%04d-%02d-%02d".format(
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun formatSize(size: Long): String = when {
        size >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", size / 1024.0 / 1024.0)
        size >= 1024 -> "${size / 1024} KB"
        else -> "$size B"
    }

    private companion object {
        const val REQ_PICK_BOOKS = 7501
    }
}
