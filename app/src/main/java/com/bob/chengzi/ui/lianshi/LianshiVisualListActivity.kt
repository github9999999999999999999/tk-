package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * AI漫画 / AI出图 作品列表（按首页入口带的 kind 区分 comic / shot）。
 * 点「＋ 新建」进素材页（选写小说的章节，或直接粘贴/自己打一段文字）；
 * 点卡片进编辑/出图页；长按改名或删除。只存本机私有目录，不碰阅读书架。
 */
class LianshiVisualListActivity : LianshiToolActivity() {

    private lateinit var listBox: LinearLayout
    private val kind: String
        get() = intent.getStringExtra(EXTRA_KIND)?.takeIf { it == LianshiVisualLogic.TYPE_SHOT }
            ?: LianshiVisualLogic.TYPE_COMIC

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isShot = kind == LianshiVisualLogic.TYPE_SHOT
        val list = page(
            if (isShot) "AI出图" else "AI漫画",
            if (isShot) "视频分镜：拆镜头表，一镜一张 16:9 图 · 出图按张计费"
            else "把小说拆成多格漫画页 · 角色长相卡保持一致 · 出图按张计费"
        ) { finish() }
        list.addView(primaryBtn(if (isShot) "＋ 新建分镜" else "＋ 新建漫画") {
            startActivity(Intent(this, LianshiVisualSourceActivity::class.java).putExtra(EXTRA_KIND, kind))
        })
        list.addView(note(
            if (isShot) "点一个分镜进去看镜头表、出图、复制提示词、保存图片到相册；长按可以改名或删除。分镜图是横屏 16:9，用来做图生视频。"
            else "点一部漫画进去出图、排版；长按可以改名或删除。每页 3–6 格，台词自动填进气泡。素材可以从写小说的章节选，也可以直接自己打字或粘贴一段文字。"
        ))
        list.addView(card("出图设置", "选一家出图模型、填 Key；配好后这里和编辑页都会直接用。文字拆解仍用知识大脑。") {
            startActivity(Intent(this, LianshiImageSettingsActivity::class.java))
        })
        listBox = vbox(this)
        list.addView(listBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    override fun onResume() {
        super.onResume()
        if (::listBox.isInitialized) refresh()
    }

    private fun refresh() {
        listBox.removeAllViews()
        val isShot = kind == LianshiVisualLogic.TYPE_SHOT
        val items = LianshiVisualStore.list(this, kind)
        if (items.isEmpty()) {
            listBox.addView(note(
                if (isShot) "还没有分镜。点上面「＋ 新建分镜」，选一章或直接输入一段文字开始。"
                else "还没有漫画。点上面「＋ 新建漫画」，选一章或直接输入一段文字开始。"
            ))
            return
        }
        for (p in items) {
            val desc = if (isShot) {
                val secs = p.shots.sumOf { it.duration.toIntOrNull() ?: 0 }
                "${p.shots.size} 镜 · 约 $secs 秒 · 最后修改 " + LianshiVisualUi.formatTime(p.updatedAt)
            } else {
                val pages = LianshiVisualLogic.paginate(p.panels.size).size
                "${p.panels.size} 格 · " + (if (pages > 0) "$pages 页" else "还没排页") + " · 最后修改 " + LianshiVisualUi.formatTime(p.updatedAt)
            }
            val c = card(p.title, desc) {
                val target = if (isShot) LianshiStoryboardEditActivity::class.java else LianshiComicEditActivity::class.java
                startActivity(Intent(this, target).putExtra(EXTRA_ID, p.id))
            }
            c.setOnLongClickListener {
                showMenu(p)
                true
            }
            listBox.addView(c)
        }
    }

    private fun showMenu(p: LianshiVisualStore.VisualProject) {
        AlertDialog.Builder(this)
            .setTitle(p.title)
            .setItems(arrayOf("改名", "删除")) { _, which ->
                if (which == 0) rename(p) else confirmDelete(p)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun rename(p: LianshiVisualStore.VisualProject) {
        val input = EditText(this).apply {
            setText(p.title)
            setSelection(p.title.length)
            textSize = 16f
            setTextColor(LianshiUi.ink)
            inputType = InputType.TYPE_CLASS_TEXT
            maxLines = 3
        }
        val box = vbox(this).apply { setPadding(dp(22), dp(10), dp(22), dp(4)) }
        box.addView(input)
        AlertDialog.Builder(this)
            .setTitle("改名")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isEmpty()) {
                    toast("名字不能空着")
                    return@setPositiveButton
                }
                LianshiVisualStore.rename(this, kind, p.id, t)
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDelete(p: LianshiVisualStore.VisualProject) {
        val isShot = kind == LianshiVisualLogic.TYPE_SHOT
        AlertDialog.Builder(this)
            .setTitle("删除「${p.title}」？")
            .setMessage("这个${if (isShot) "分镜" else "漫画"}的文字、已经出的图和拼好的页都会从手机里删掉，删了找不回来。")
            .setPositiveButton("删除") { _, _ ->
                LianshiVisualStore.delete(this, kind, p.id)
                toast("已删除")
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    companion object {
        const val EXTRA_KIND = "visual_kind"
        const val EXTRA_ID = "visual_id"
    }
}
