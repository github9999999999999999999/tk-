package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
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
 * 一本小说的「章节」页（v2 五按钮方案）：
 * 顶部入口：填分层（总原则）、记错本、提示词；写本章 / 提要点 / 查 在写作页。
 * 下面是章节列表：每章「标题 + 要点」；点开进写作页；长按改标题/要点或删除。
 * 所有内容只存本机。
 */
class LianshiNovelChaptersActivity : LianshiToolActivity() {

    private lateinit var novelId: String
    private lateinit var summaryView: android.widget.TextView
    private lateinit var chapterBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        novelId = intent.getStringExtra(LianshiNovelActivity.EXTRA_NOVEL_ID).orEmpty()
        val novel = LianshiNovelStore.loadNovel(this, novelId)
        if (novel == null) {
            toast("这本小说不在了")
            finish()
            return
        }
        val list = page(novel.title, "章节 · 只存本机") { finish() }
        summaryView = tv("", 12.5f, muted).apply { setPadding(dp(2), 0, 0, dp(6)) }
        list.addView(summaryView)

        val row = hbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        row.addView(smallBtn("填分层") { openRules() }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = 1f
            rightMargin = dp(6)
        })
        row.addView(smallBtn("记错本") { openErrors() }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = 1f
            rightMargin = dp(6)
        })
        row.addView(smallBtn("提示词") { openPrompts() }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = 1f
        })
        list.addView(row)

        list.addView(primaryBtn("＋ 新建章节") { promptNewChapter() })
        chapterBox = vbox(this)
        list.addView(chapterBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    override fun onResume() {
        super.onResume()
        if (::chapterBox.isInitialized) refresh()
    }

    private fun refresh() {
        val novel = LianshiNovelStore.loadNovel(this, novelId)
        if (novel == null) {
            finish()
            return
        }
        val total = LianshiNovelStore.totalWords(this, novel)
        val rulesN = LianshiNovelStore.readRules(this, novelId).size
        val errorsN = LianshiNovelStore.readErrors(this, novelId).size
        summaryView.text = "共 ${novel.chapters.size} 章 · 全书 $total 字 · 总原则 $rulesN 条 · 错题 $errorsN 条"

        chapterBox.removeAllViews()
        if (novel.chapters.isEmpty()) {
            chapterBox.addView(note("还没有章节。点上面「＋ 新建章节」：起个标题，再写一句这一章要讲什么。"))
            return
        }
        novel.chapters.forEachIndexed { i, c ->
            val words = LianshiNovelLogic.wordCount(LianshiNovelStore.readChapter(this, novelId, c.id))
            val point = LianshiNovelLogic.chapterPoint(novel, i)
            val desc = buildString {
                if (point.isNotBlank()) append("要点：").append(point).append('\n')
                append("第 ${i + 1} 章 · $words 字")
                if (point.isBlank()) append(" · 还没提要点（进写作页点「提要点」）")
            }
            val card = card(c.title, desc) { openChapter(c.id) }
            card.setOnLongClickListener {
                chapterMenu(c, i)
                true
            }
            chapterBox.addView(card)
        }
    }

    private fun smallBtn(text: String, onClick: () -> Unit) =
        tv(text, 12.5f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    // ---------- 顶部入口 ----------

    private fun openRules() {
        startActivity(Intent(this, LianshiNovelBibleActivity::class.java).apply {
            putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novelId)
        })
    }

    private fun openErrors() {
        startActivity(Intent(this, LianshiNovelErrorsActivity::class.java).apply {
            putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novelId)
        })
    }

    private fun openPrompts() {
        startActivity(Intent(this, LianshiNovelPromptsActivity::class.java).apply {
            putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novelId)
        })
    }

    // ---------- 章节 ----------

    private fun promptNewChapter() {
        val novel = LianshiNovelStore.loadNovel(this, novelId) ?: return
        val def = LianshiNovelLogic.defaultChapterTitle(novel.chapters.map { it.title })
        val box = vbox(this).apply { setPadding(dp(22), dp(8), dp(22), dp(4)) }
        val titleInput = EditText(this).apply {
            hint = "章节标题"
            setText(def)
            setSelection(def.length)
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(0, dp(10), 0, dp(10))
        }
        val pointInput = EditText(this).apply {
            hint = "这一章要讲什么（写章和检查都会带上）"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            setPadding(0, dp(10), 0, dp(10))
        }
        box.addView(titleInput)
        box.addView(pointInput)
        AlertDialog.Builder(this)
            .setTitle("新建章节")
            .setView(box)
            .setPositiveButton("创建并开始写") { _, _ ->
                val title = titleInput.text.toString().trim().ifEmpty { def }
                val point = pointInput.text.toString().trim()
                val updated = LianshiNovelStore.addChapter(this, novelId, title, point)
                val added = updated?.chapters?.lastOrNull()
                if (added == null) {
                    toast("新建失败")
                    return@setPositiveButton
                }
                openChapter(added.id)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun openChapter(chapterId: String) {
        startActivity(Intent(this, LianshiNovelWriteActivity::class.java).apply {
            putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novelId)
            putExtra(LianshiNovelWriteActivity.EXTRA_CHAPTER_ID, chapterId)
        })
    }

    private fun chapterMenu(c: LianshiNovelLogic.ChapterRef, index: Int) {
        AlertDialog.Builder(this)
            .setTitle(c.title)
            .setItems(arrayOf("改标题和要点", "删除这一章")) { _, which ->
                when (which) {
                    0 -> editChapterInfo(c, index)
                    1 -> confirmDeleteChapter(c)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 改章节标题 + 这一章要点（旧小说会把旧大纲要点回填进来）。 */
    private fun editChapterInfo(c: LianshiNovelLogic.ChapterRef, index: Int) {
        val novel = LianshiNovelStore.loadNovel(this, novelId) ?: return
        val oldPoint = LianshiNovelLogic.chapterPoint(novel, index)
        val box = vbox(this).apply { setPadding(dp(22), dp(8), dp(22), dp(4)) }
        val titleInput = EditText(this).apply {
            hint = "章节标题"
            setText(c.title)
            setSelection(c.title.length)
            textSize = 16f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(0, dp(10), 0, dp(10))
        }
        val pointInput = EditText(this).apply {
            hint = "这一章要讲什么"
            setText(oldPoint)
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            setPadding(0, dp(10), 0, dp(10))
        }
        box.addView(titleInput)
        box.addView(pointInput)
        AlertDialog.Builder(this)
            .setTitle("改标题和要点")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                val t = titleInput.text.toString().trim()
                if (t.isEmpty()) {
                    toast("标题不能空着")
                    return@setPositiveButton
                }
                LianshiNovelStore.updateChapterInfo(this, novelId, c.id, t, pointInput.text.toString().trim())
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDeleteChapter(c: LianshiNovelLogic.ChapterRef) {
        val words = LianshiNovelLogic.wordCount(LianshiNovelStore.readChapter(this, novelId, c.id))
        AlertDialog.Builder(this)
            .setTitle("删除「${c.title}」？")
            .setMessage("这一章的 $words 字正文会一起删掉，删了找不回来。")
            .setPositiveButton("删除") { _, _ ->
                LianshiNovelStore.deleteChapter(this, novelId, c.id)
                toast("已删除")
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
