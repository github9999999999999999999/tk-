package com.bob.chengzi.ui.lianshi

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「记错本」页（v2 方案）：
 * - 每次检查/大检查查出的错自动记：哪一章、哪类错、哪句原文、问题、怎么改、时间；按「章号+类型+问题」去重；
 * - 按类数次数；每条总原则显示「生效前同类错 X 次 → 生效后 Y 次」；
 * - 点一条错题跳到那一章并选中原文；不自动清空。
 */
class LianshiNovelErrorsActivity : LianshiToolActivity() {

    private lateinit var novelId: String
    private lateinit var rootList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        novelId = intent.getStringExtra(LianshiNovelActivity.EXTRA_NOVEL_ID).orEmpty()
        val novel = LianshiNovelStore.loadNovel(this, novelId)
        if (novel == null) {
            toast("这本小说不在了")
            finish()
            return
        }
        rootList = page("记错本", "${novel.title} · 查出的错都在这") { finish() }
    }

    override fun onResume() {
        super.onResume()
        if (::rootList.isInitialized) refresh()
    }

    private fun refresh() {
        val novel = LianshiNovelStore.loadNovel(this, novelId)
        if (novel == null) {
            finish()
            return
        }
        val errors = LianshiNovelStore.readErrors(this, novelId)
        val rules = LianshiNovelStore.readRules(this, novelId)
        rootList.removeAllViews()

        rootList.addView(note(
            "每次查本章、大检查查出的错都会自动记到这里（同一条不重复记）。\n" +
                "点一条错题会跳到那一章并选中原文，方便直接改。"
        ))

        // ----- 按类统计 -----
        val counts = LianshiNovelV2.typeCounts(errors)
        rootList.addView(sectionTitle("按类统计（共 ${errors.size} 条）"))
        if (errors.isEmpty()) {
            rootList.addView(note("还没有错题。写完一章会自动查，查出的错会记在这里。"))
        } else {
            val line = counts.entries.sortedByDescending { it.value }
                .joinToString(" · ") { "${it.key} ${it.value} 次" }
            rootList.addView(tv(line, 13.5f, ink).apply {
                background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setLineSpacing(dp(3).toFloat(), 1.2f)
            })
        }

        // ----- 总原则效果 -----
        rootList.addView(sectionTitle("总原则效果（生效前 → 生效后）"))
        if (rules.isEmpty()) {
            rootList.addView(note("还没有总原则。去「填分层」自己写，或在检查结果里勾选候选原则。"))
        } else {
            rules.forEachIndexed { i, r ->
                val (before, after) = LianshiNovelV2.ruleEffect(r, errors)
                val effect = if (after < before) "变少了 ✓" else if (after > before) "还多了" else "没变化"
                val c = vbox(this).apply {
                    background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                }
                c.addView(tv("${i + 1}. [${r.type}] ${r.text}", 13.5f, ink).apply {
                    setLineSpacing(dp(2).toFloat(), 1.15f)
                })
                c.addView(tv(
                    "第 ${r.fromChapter} 章起 · 生效前同类错 $before 次 → 生效后 $after 次（$effect）",
                    12f, muted
                ).apply { setPadding(0, dp(4), 0, 0) })
                rootList.addView(c, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                })
            }
        }

        // ----- 具体错题 -----
        rootList.addView(sectionTitle("具体错题（最新在前）"))
        if (errors.isEmpty()) {
            rootList.addView(note("暂无具体错题。"))
            return
        }
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
        errors.asReversed().forEach { e ->
            val card = vbox(this).apply {
                background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener { openAt(e) }
            }
            val head = buildString {
                if (e.chapterNo > 0) append("第 ${e.chapterNo} 章 · ")
                append("[").append(e.type).append("] ").append(e.issue)
            }
            card.addView(tv(head, 13.5f, ink, bold = true).apply { setLineSpacing(dp(2).toFloat(), 1.15f) })
            if (e.quote.isNotBlank()) {
                card.addView(tv("原文：「${e.quote}」", 12f, muted).apply { setPadding(0, dp(4), 0, 0) })
            }
            if (e.fix.isNotBlank()) {
                card.addView(tv("怎么改：${e.fix}", 12.5f, maroon).apply { setPadding(0, dp(3), 0, 0) })
            }
            val meta = buildString {
                if (e.at > 0) append(fmt.format(Date(e.at))).append(" · ")
                append("点一下去原文 →")
            }
            card.addView(tv(meta, 11.5f, muted).apply { setPadding(0, dp(4), 0, 0) })
            rootList.addView(card, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }
    }

    private fun sectionTitle(text: String) = tv(text, 15f, maroon, bold = true).apply {
        setPadding(0, dp(12), 0, dp(6))
    }

    private fun openAt(e: LianshiNovelV2.ErrorItem) {
        val novel = LianshiNovelStore.loadNovel(this, novelId) ?: return
        val c = novel.chapters.getOrNull(e.chapterNo - 1)
        if (e.chapterNo <= 0 || c == null) {
            toast("这条没记下章号，按原文自己找一下：${e.quote}")
            return
        }
        startActivity(Intent(this, LianshiNovelWriteActivity::class.java).apply {
            putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novelId)
            putExtra(LianshiNovelWriteActivity.EXTRA_CHAPTER_ID, c.id)
            if (e.quote.isNotBlank()) putExtra(LianshiNovelWriteActivity.EXTRA_LOCATE_QUOTE, e.quote)
        })
    }
}
