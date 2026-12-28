package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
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
 * 「提示词」页（v2 方案）：每个按钮的提示词都能改。
 * - 写本章 / 提要点 / 查本章 / 大检查 四项；
 * - 点开看到当前提示词，改完保存立刻生效；可「恢复默认」；留上一版可恢复；
 * - 只改“怎么说话、要什么”；输出格式、上限、模型、Key 不让改。
 */
class LianshiNovelPromptsActivity : LianshiToolActivity() {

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
        rootList = page("提示词", "${novel.title} · 每个按钮怎么跟 AI 说") { finish() }
    }

    override fun onResume() {
        super.onResume()
        if (::rootList.isInitialized) refresh()
    }

    private fun refresh() {
        val custom = LianshiNovelStore.readPrompts(this, novelId)
        rootList.removeAllViews()
        rootList.addView(note(LianshiNovelV2.promptHelp()))
        if (LianshiNovelStore.hasPromptsPrev(this, novelId)) {
            val row = hbox(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(6))
            }
            row.addView(
                tv("改坏了可以退回上一次保存前的提示词。", 12.5f, muted),
                lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
            )
            row.addView(smallBtn("恢复上一版") { confirmRestore() })
            rootList.addView(row)
        }
        for (key in LianshiNovelV2.PROMPT_KEYS) {
            val isCustom = custom[key]?.isNotBlank() == true
            val c = vbox(this).apply {
                background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            val head = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(
                tv(LianshiNovelV2.promptName(key), 14.5f, maroon, bold = true),
                lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
            )
            head.addView(tv(if (isCustom) "已改过" else "默认", 12f, if (isCustom) maroon else muted))
            c.addView(head)
            val preview = LianshiNovelStore.promptOf(this, novelId, key).replace(Regex("\\s+"), " ").take(70)
            c.addView(tv(preview + if (preview.length >= 70) "…" else "", 12f, muted).apply {
                setPadding(0, dp(4), 0, dp(6))
                setLineSpacing(dp(2).toFloat(), 1.15f)
            })
            val btns = hbox(this)
            btns.addView(smallBtn("改提示词") { editPrompt(key) }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
                rightMargin = dp(6)
            })
            if (isCustom) {
                btns.addView(smallBtn("恢复默认") { resetPrompt(key) }, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    weight = 1f
                })
            }
            c.addView(btns)
            rootList.addView(c, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            })
        }
    }

    private fun smallBtn(text: String, onClick: () -> Unit): TextView = tv(text, 13f, maroon, bold = true).apply {
        gravity = Gravity.CENTER
        background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
        setPadding(dp(8), dp(10), dp(8), dp(10))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun confirmRestore() {
        AlertDialog.Builder(this)
            .setTitle("恢复上一版提示词？")
            .setMessage("当前提示词和上一版对调；再点一次还能换回来。")
            .setPositiveButton("恢复") { _, _ ->
                if (LianshiNovelStore.restorePromptsPrev(this, novelId)) {
                    toast("已恢复上一版提示词")
                    refresh()
                } else {
                    toast("没有上一版可恢复")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun editPrompt(key: String) {
        val box = vbox(this).apply { setPadding(dp(18), dp(6), dp(18), dp(4)) }
        val input = EditText(this).apply {
            setText(LianshiNovelStore.promptOf(this@LianshiNovelPromptsActivity, novelId, key))
            textSize = 14f
            setTextColor(ink)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 10
            maxLines = 18
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        box.addView(input)
        val scroll = ScrollView(this).apply { addView(box) }
        val builder = AlertDialog.Builder(this)
            .setTitle("改「${LianshiNovelV2.promptName(key)}」提示词")
            .setView(scroll)
            .setPositiveButton("保存") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isEmpty()) {
                    toast("提示词不能空着")
                    return@setPositiveButton
                }
                val map = LianshiNovelStore.readPrompts(this, novelId).toMutableMap()
                if (text == LianshiNovelV2.defaultPrompt(key)) map.remove(key) else map[key] = text
                LianshiNovelStore.savePrompts(this, novelId, map)
                toast("已保存，下次点「${LianshiNovelV2.promptName(key)}」立刻生效")
                refresh()
            }
            .setNegativeButton("取消", null)
        if (LianshiNovelStore.readPrompts(this, novelId)[key]?.isNotBlank() == true) {
            builder.setNeutralButton("恢复默认") { _, _ -> resetPrompt(key) }
        }
        builder.show()
    }

    private fun resetPrompt(key: String) {
        val map = LianshiNovelStore.readPrompts(this, novelId).toMutableMap()
        if (map.remove(key) == null) {
            toast("本来就是默认提示词")
            return
        }
        LianshiNovelStore.savePrompts(this, novelId, map)
        toast("已恢复默认提示词")
        refresh()
    }
}
