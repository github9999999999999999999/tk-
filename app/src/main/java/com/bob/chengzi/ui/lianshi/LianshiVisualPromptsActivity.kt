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
 * 「视频分镜提示词」页（视频方案）：每个环节的提示词都能改。
 * 拆镜头表 / 出首帧图 / 图生视频动作 / 生成角色卡 四项；改完保存立刻生效，可恢复默认，留上一版。
 */
class LianshiVisualPromptsActivity : LianshiToolActivity() {

    private lateinit var rootList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rootList = page("提示词", "视频分镜 · 每个环节怎么跟 AI 说") { finish() }
    }

    override fun onResume() {
        super.onResume()
        if (::rootList.isInitialized) refresh()
    }

    private fun refresh() {
        val custom = LianshiVisualStore.readVisualPrompts(this)
        rootList.removeAllViews()
        rootList.addView(note(LianshiVisualLogic.shotPromptHelp()))
        if (LianshiVisualStore.hasVisualPromptsPrev(this)) {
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
        for (key in LianshiVisualLogic.SHOT_PROMPT_KEYS) {
            val isCustom = custom[key]?.isNotBlank() == true
            val c = vbox(this).apply {
                background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            val head = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(
                tv(LianshiVisualLogic.shotPromptName(key), 14.5f, maroon, bold = true),
                lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
            )
            head.addView(tv(if (isCustom) "已改过" else "默认", 12f, if (isCustom) maroon else muted))
            c.addView(head)
            val preview = LianshiVisualStore.visualPromptOf(this, key).replace(Regex("\\s+"), " ").take(70)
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
                if (LianshiVisualStore.restoreVisualPromptsPrev(this)) {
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
            setText(LianshiVisualStore.visualPromptOf(this@LianshiVisualPromptsActivity, key))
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
            .setTitle("改「${LianshiVisualLogic.shotPromptName(key)}」提示词")
            .setView(scroll)
            .setPositiveButton("保存") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isEmpty()) {
                    toast("提示词不能空着")
                    return@setPositiveButton
                }
                val map = LianshiVisualStore.readVisualPrompts(this).toMutableMap()
                if (text == LianshiVisualLogic.defaultShotPrompt(key)) map.remove(key) else map[key] = text
                LianshiVisualStore.saveVisualPrompts(this, map)
                toast("已保存，下次立刻生效")
                refresh()
            }
            .setNegativeButton("取消", null)
        if (LianshiVisualStore.readVisualPrompts(this)[key]?.isNotBlank() == true) {
            builder.setNeutralButton("恢复默认") { _, _ -> resetPrompt(key) }
        }
        builder.show()
    }

    private fun resetPrompt(key: String) {
        val map = LianshiVisualStore.readVisualPrompts(this).toMutableMap()
        if (map.remove(key) == null) {
            toast("本来就是默认提示词")
            return
        }
        LianshiVisualStore.saveVisualPrompts(this, map)
        toast("已恢复默认提示词")
        refresh()
    }
}
