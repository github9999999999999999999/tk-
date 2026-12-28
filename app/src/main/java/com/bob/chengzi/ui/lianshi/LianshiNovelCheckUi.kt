package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 「查本章 / 大检查」的结果弹窗：
 * - 逐条问题（点一条回调去定位原文）；
 * - 候选总原则（新增 / 改 / 删 / 并）：勾选 + 一次「采纳所选」；AI 只提，用户点了才改总原则；
 * - 没查出东西时分清楚：模型说「无」、没按格式回、还是没返回。
 */
internal object LianshiNovelCheckUi {

    private fun suggestionLabel(s: LianshiNovelV2.RuleSuggestion): String = when (s.action) {
        "改" -> "[改第 ${s.targets.joinToString("、")} 条][${s.type}] ${s.text}"
        "删" -> "[删第 ${s.targets.joinToString("、")} 条][${s.type}]"
        "并" -> "[并第 ${s.targets.joinToString("、")} 条][${s.type}] ${s.text}"
        else -> "[新增][${s.type}] ${s.text}"
    }

    fun show(
        activity: LianshiToolActivity,
        novelId: String,
        chapterNo: Int,
        title: String,
        issues: List<LianshiNovelBible.Issue>,
        suggestions: List<LianshiNovelV2.RuleSuggestion>,
        rawNote: String? = null,
        onIssueClick: ((LianshiNovelBible.Issue) -> Unit)? = null
    ) {
        with(activity) {
            val box = vbox(activity).apply { setPadding(dp(16), dp(6), dp(16), dp(2)) }
            val sv = ScrollView(activity).apply { isVerticalScrollBarEnabled = false }
            val content = vbox(activity)

            if (issues.isEmpty()) {
                val msg = rawNote ?: "没查出明显硬伤（模型也可能看漏，仅供参考）。"
                content.addView(
                    tv(msg, 14f, muted).apply {
                        setLineSpacing(dp(3).toFloat(), 1.15f)
                        setTextIsSelectable(true)
                        setPadding(dp(2), dp(12), dp(2), dp(12))
                    }
                )
            }

            var dialog: AlertDialog? = null
            issues.forEachIndexed { i, found ->
                val card = vbox(activity).apply {
                    background = rounded(Color.rgb(255, 253, 247), 10, goldLight, 1)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    if (onIssueClick != null) {
                        isClickable = true
                        isFocusable = true
                    }
                }
                val head = buildString {
                    append(i + 1).append(". ")
                    if (found.chapter.isNotBlank()) append("[").append(found.chapter).append("] ")
                    append("[").append(found.type).append("] ").append(found.issue)
                }
                card.addView(tv(head, 13.5f, ink, bold = true))
                if (found.quote.isNotBlank()) {
                    card.addView(tv("原文：「${found.quote}」", 12f, muted).apply { setPadding(0, dp(4), 0, 0) })
                }
                if (found.fix.isNotBlank()) {
                    card.addView(tv("怎么改：${found.fix}", 12.5f, maroon).apply { setPadding(0, dp(3), 0, 0) })
                }
                if (onIssueClick != null) {
                    card.addView(tv("点一下定位到原文 →", 11.5f, LianshiUi.accent).apply { setPadding(0, dp(4), 0, 0) })
                    card.setOnClickListener {
                        dialog?.dismiss()
                        onIssueClick.invoke(found)
                    }
                }
                content.addView(
                    card,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { bottomMargin = dp(8) }
                )
            }

            if (suggestions.isNotEmpty()) {
                content.addView(
                    tv("候选总原则（AI 只提建议，勾选后点「采纳所选」才进总原则；新增的从下一章起生效；上限 ${LianshiNovelV2.MAX_RULES} 条）：", 12.5f, muted)
                        .apply { setPadding(dp(2), dp(6), dp(2), dp(4)) }
                )
                val boxes = ArrayList<CheckBox>()
                for (s in suggestions) {
                    val cb = CheckBox(activity).apply {
                        text = suggestionLabel(s)
                        textSize = 13f
                        setTextColor(ink)
                        setPadding(dp(2), dp(2), dp(2), dp(2))
                    }
                    boxes.add(cb)
                    content.addView(cb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
                val adoptBtn = tv("采纳所选（0）", 13f, maroon, bold = true).apply {
                    gravity = Gravity.CENTER
                    background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    isClickable = true
                    isFocusable = true
                }
                fun refreshLabel() {
                    adoptBtn.text = "采纳所选（${boxes.count { it.isChecked }}）"
                }
                for (cb in boxes) {
                    cb.setOnCheckedChangeListener { _, _ -> refreshLabel() }
                }
                adoptBtn.setOnClickListener {
                    val chosen = suggestions.filterIndexed { idx, _ -> boxes[idx].isChecked && boxes[idx].isEnabled }
                    if (chosen.isEmpty()) {
                        Toast.makeText(activity, "先勾选要采纳的建议", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    val cur = LianshiNovelStore.readRules(activity, novelId)
                    val res = LianshiNovelV2.applySuggestions(cur, chosen, chapterNo)
                    if (res.rules != cur) LianshiNovelStore.saveRules(activity, novelId, res.rules)
                    for (idx in boxes.indices) {
                        val cb = boxes[idx]
                        if (cb.isChecked && cb.isEnabled) {
                            cb.isChecked = false
                            cb.isEnabled = false
                            cb.alpha = 0.55f
                        }
                    }
                    Toast.makeText(
                        activity,
                        "已采纳：${res.message}（现在 ${res.rules.size}/${LianshiNovelV2.MAX_RULES} 条）",
                        Toast.LENGTH_LONG
                    ).show()
                }
                content.addView(
                    adoptBtn,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = dp(8); bottomMargin = dp(6) }
                )
            }

            sv.addView(content)
            box.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(380)))
            dialog = AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(box)
                .setNegativeButton("关闭", null)
                .show()
        }
    }
}
