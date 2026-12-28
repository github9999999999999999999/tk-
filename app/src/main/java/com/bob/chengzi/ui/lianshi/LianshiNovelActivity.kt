package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「写小说」主页 · 我的小说：首页比价下方「写小说」图标进入。
 * 暖色纸底，列出本机所有小说（书名 / 章数 · 字数 · 最后修改时间）。
 * 「＋ 新建小说」进新建页（只填书名、一句话简介、人物设定）；
 * 点一本进章节页；长按改名、导出 TXT、删除。只存本机私有目录，不碰阅读书架。
 */
class LianshiNovelActivity : LianshiToolActivity() {

    private lateinit var listBox: LinearLayout
    private var pendingExport: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val list = page("写小说", "我的小说 · 写本章 / 提要点 / 填分层 / 记错本 / 查 · 只存本机") { finish() }
        list.addView(primaryBtn("＋ 新建小说") {
            startActivity(Intent(this, LianshiNovelNewActivity::class.java))
        })
        list.addView(note(
            "点一本进去写；长按一本可以改名、导出 TXT、删除。" +
                "小说只存在这台手机的 App 私有目录里，不写阅读书架；更新不丢，卸载会清，重要文稿记得导出。"
        ))
        listBox = vbox(this)
        list.addView(listBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    override fun onResume() {
        super.onResume()
        if (::listBox.isInitialized) refresh()
    }

    private fun refresh() {
        listBox.removeAllViews()
        val novels = LianshiNovelStore.listNovels(this)
        if (novels.isEmpty()) {
            listBox.addView(note("还没有小说。点上面「＋ 新建小说」开写第一本，只填书名、一句话简介、人物设定。"))
            return
        }
        for (n in novels) {
            val words = LianshiNovelStore.totalWords(this, n)
            val desc = buildString {
                if (n.genre.isNotBlank()) append(n.genre.trim()).append(" · ")
                append(n.chapters.size).append(" 章 · ").append(words).append(" 字")
                append(" · 最后修改 ").append(formatTime(n.updatedAt))
            }
            val c = card(n.title, desc) {
                startActivity(Intent(this, LianshiNovelChaptersActivity::class.java).apply {
                    putExtra(EXTRA_NOVEL_ID, n.id)
                })
            }
            c.setOnLongClickListener {
                showNovelMenu(n)
                true
            }
            listBox.addView(c)
        }
    }

    private fun formatTime(ms: Long): String {
        if (ms <= 0L) return "—"
        val now = System.currentTimeMillis()
        val fmt = if (now - ms < 24 * 3600_000L) "HH:mm" else "MM-dd HH:mm"
        return SimpleDateFormat(fmt, Locale.CHINA).format(Date(ms))
    }

    private fun showNovelMenu(n: LianshiNovelLogic.Novel) {
        AlertDialog.Builder(this)
            .setTitle(n.title)
            .setItems(arrayOf("改名", "导出 TXT", "删除小说")) { _, which ->
                when (which) {
                    0 -> renameNovel(n)
                    1 -> exportNovel(n)
                    2 -> confirmDeleteNovel(n)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun renameNovel(n: LianshiNovelLogic.Novel) {
        val input = EditText(this).apply {
            setText(n.title)
            setSelection(n.title.length)
            textSize = 16f
            setTextColor(LianshiUi.ink)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 1
            maxLines = 3
        }
        val box = vbox(this).apply { setPadding(dp(22), dp(10), dp(22), dp(4)) }
        box.addView(input)
        AlertDialog.Builder(this)
            .setTitle("给小说改名")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isEmpty()) {
                    toast("书名不能空着")
                    return@setPositiveButton
                }
                LianshiNovelStore.renameNovel(this, n.id, t)
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDeleteNovel(n: LianshiNovelLogic.Novel) {
        AlertDialog.Builder(this)
            .setTitle("删除《${n.title}》？")
            .setMessage("整本小说的章节、正文、账本和规则都会从手机里删掉，删了找不回来。\n想留底的话，先选「导出 TXT」。")
            .setPositiveButton("删除") { _, _ ->
                LianshiNovelStore.deleteNovel(this, n.id)
                toast("已删除")
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 导出 TXT（系统「保存到」面板，由用户选位置） ----------

    private fun exportNovel(n: LianshiNovelLogic.Novel) {
        val full = LianshiNovelStore.loadNovel(this, n.id) ?: n
        val text = LianshiNovelLogic.exportText(full, LianshiNovelStore.allContents(this, full))
        pendingExport = text
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, LianshiNovelLogic.exportFileName(full.title))
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_EXPORT)
        } catch (e: Exception) {
            pendingExport = null
            toast("手机没有可用的保存位置：${e.message ?: "未知错误"}")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_EXPORT) return
        val text = pendingExport
        pendingExport = null
        if (resultCode != RESULT_OK || data?.data == null || text == null) return
        val uri: Uri = data.data!!
        async(work = {
            contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                ?: throw IllegalStateException("打不开这个位置")
        }) { _, err ->
            toast(if (err == null) "已导出 TXT" else "导出失败：${err.message ?: "未知错误"}")
        }
    }

    companion object {
        const val EXTRA_NOVEL_ID = "novel_id"
        private const val REQ_EXPORT = 4301
    }
}
