package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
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
 * 「填分层」页 = 总原则本（v2 方案）：
 * - 默认是空的，你写、你改、你删；每条带「针对哪类错 + 从第几章起生效」；
 * - 写每一章都会把已生效的总原则全部带上；上限 30 条，满了只能删或并；
 * - 每条后面显示「生效前同类错 X 次 → 生效后 Y 次」（来自记错本）；
 * - AI 只在检查/大检查结果里提候选（新增/改/删/并），你勾选采纳才进来；
 * - 改过、删过、并过的留上一版，可恢复。
 */
class LianshiNovelBibleActivity : LianshiToolActivity() {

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
        rootList = page("填分层", "${novel.title} · 总原则") { finish() }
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
        val rules = LianshiNovelStore.readRules(this, novelId)
        val errors = LianshiNovelStore.readErrors(this, novelId)
        rootList.removeAllViews()

        rootList.addView(note(
            "这里是你定的总原则，默认空的。写每一章都会把「已生效」的总原则全部带上。\n" +
                "AI 只在检查结果里提候选（新增 / 改 / 删 / 并），你勾选并点「采纳所选」才会进来；" +
                "上限 ${LianshiNovelV2.MAX_RULES} 条，满了只能删或并。"
        ))

        val head = hbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        head.addView(
            tv("总原则（${rules.size}/${LianshiNovelV2.MAX_RULES}）", 15f, maroon, bold = true),
            lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
        )
        if (LianshiNovelStore.hasRulesPrev(this, novelId)) {
            head.addView(smallBtn("恢复上一版") { confirmRestore() }, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(6)
            })
        }
        head.addView(smallBtn("＋ 加一条") { editRule(-1) })
        rootList.addView(head)

        if (rules.isEmpty()) {
            rootList.addView(note(
                "总原则还是空的。\n" +
                    "可以自己点「＋ 加一条」写一句；也可以等检查/大检查后，在结果弹窗里勾选 AI 提的候选。"
            ))
            return
        }
        val nextChapter = novel.chapters.size + 1
        rules.forEachIndexed { i, r ->
            val (before, after) = LianshiNovelV2.ruleEffect(r, errors)
            val from = if (r.fromChapter <= nextChapter) "第 ${r.fromChapter} 章起" else "第 ${r.fromChapter} 章起（还没生效）"
            val desc = buildString {
                append("[").append(r.type).append("] ").append(from).append('\n')
                append("同类错：生效前 $before 次 → 生效后 $after 次")
            }
            val c = vbox(this).apply {
                background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener { editRule(i) }
            }
            c.addView(tv("${i + 1}. ${r.text}", 13.5f, ink).apply { setLineSpacing(dp(3).toFloat(), 1.15f) })
            c.addView(tv(desc, 12f, muted).apply {
                setPadding(0, dp(4), 0, 0)
                setLineSpacing(dp(2).toFloat(), 1.15f)
            })
            rootList.addView(c, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            })
        }
    }

    private fun smallBtn(text: String, onClick: () -> Unit): TextView = tv(text, 12.5f, maroon, bold = true).apply {
        background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun confirmRestore() {
        AlertDialog.Builder(this)
            .setTitle("恢复上一版总原则？")
            .setMessage("当前总原则和上一版对调；再点一次还能换回来。")
            .setPositiveButton("恢复") { _, _ ->
                if (LianshiNovelStore.restoreRulesPrev(this, novelId)) {
                    toast("已恢复上一版总原则")
                    refresh()
                } else {
                    toast("没有上一版可恢复")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- 总原则：加 / 改 / 删 ----------

    private fun editRule(index: Int) {
        val list = LianshiNovelStore.readRules(this, novelId).toMutableList()
        val novel = LianshiNovelStore.loadNovel(this, novelId)
        val defaultFrom = ((novel?.chapters?.size ?: 0) + 1).coerceAtLeast(1)
        val old = if (index in list.indices) list[index]
        else LianshiNovelV2.Rule("", "其他", defaultFrom, "", 0L)
        var type = old.type
        val box = vbox(this).apply { setPadding(dp(22), dp(8), dp(22), dp(4)) }
        val typeBtn = tv("针对哪类错：$type（点一下换）", 14f, maroon, bold = true).apply {
            background = rounded(Color.rgb(252, 237, 213), 10)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            isClickable = true
            isFocusable = true
        }
        typeBtn.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("这条原则针对哪类错")
                .setItems(LianshiNovelV2.RULE_TYPES.toTypedArray()) { _, w ->
                    type = LianshiNovelV2.RULE_TYPES[w]
                    typeBtn.text = "针对哪类错：$type（点一下换）"
                }
                .show()
        }
        val textInput = EditText(this).apply {
            hint = "写一句能照着做的原则，比如：每章开头先写清当天什么时候"
            setText(old.text)
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 5
            setPadding(0, dp(10), 0, dp(10))
        }
        val fromInput = EditText(this).apply {
            hint = "从第几章起生效（默认下一章）"
            setText(old.fromChapter.toString())
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            inputType = InputType.TYPE_CLASS_NUMBER
            setPadding(0, dp(10), 0, dp(10))
        }
        box.addView(typeBtn)
        box.addView(textInput)
        box.addView(fromInput)
        val builder = AlertDialog.Builder(this)
            .setTitle(if (index in list.indices) "改第 ${index + 1} 条原则" else "加一条总原则")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                val t = textInput.text.toString().trim()
                if (t.isEmpty()) {
                    toast("内容不能空着")
                    return@setPositiveButton
                }
                val from = fromInput.text.toString().trim().toIntOrNull()?.coerceAtLeast(1) ?: defaultFrom
                if (index in list.indices) {
                    list[index] = list[index].copy(type = type, fromChapter = from, text = t)
                } else {
                    if (list.size >= LianshiNovelV2.MAX_RULES) {
                        toast("总原则已满 ${LianshiNovelV2.MAX_RULES} 条，先删一条或合并一条再加")
                        return@setPositiveButton
                    }
                    if (list.any { it.text.trim() == t }) {
                        toast("已经有一条一样的原则了")
                        return@setPositiveButton
                    }
                    list.add(LianshiNovelV2.Rule(LianshiNovelV2.nextRuleId(list), type, from, t, System.currentTimeMillis()))
                }
                LianshiNovelStore.saveRules(this, novelId, list)
                refresh()
            }
            .setNegativeButton("取消", null)
        if (index in list.indices) {
            builder.setNeutralButton("删除") { _, _ ->
                list.removeAt(index)
                LianshiNovelStore.saveRules(this, novelId, list)
                toast("已删除（可在「恢复上一版」找回）")
                refresh()
            }
        }
        builder.show()
    }
}
