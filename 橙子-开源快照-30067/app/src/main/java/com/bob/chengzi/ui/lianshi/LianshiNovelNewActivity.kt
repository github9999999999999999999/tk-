package com.bob.chengzi.ui.lianshi

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 新建小说页（最小版）：只留三样——书名（必填）、一句话简介、人物设定。
 * 多余字段和 AI 起名候选都砍掉了，点「创建小说」建好后进入章节页。
 */
class LianshiNovelNewActivity : LianshiToolActivity() {

    private lateinit var titleBlock: FieldBlock
    private lateinit var premiseBlock: FieldBlock
    private lateinit var charactersBlock: FieldBlock
    private var creating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val list = page("新建小说", "只填三样：书名、一句话简介、人物设定；以后随时能改") { finish() }

        titleBlock = FieldBlock("书名（必填）", "给小说起个书名", multiline = false)
        premiseBlock = FieldBlock("一句话简介", "一句话说清主角是谁、遇到什么事、要干什么", multiline = true)
        charactersBlock = FieldBlock("人物设定", "主角名字、身份、性格、想要什么；关键配角也行", multiline = true)
        list.addView(titleBlock.container)
        list.addView(premiseBlock.container)
        list.addView(charactersBlock.container)

        list.addView(primaryBtn("创建小说") { create() })
        list.addView(note("这些资料写章、检查时会自动带上，以后也能改。小说只存这台手机。"))
    }

    private inner class FieldBlock(
        label: String,
        hint: String,
        multiline: Boolean
    ) {
        val container: LinearLayout = vbox(this@LianshiNovelNewActivity)
        val edit: EditText = editField(hint, "")

        init {
            container.addView(tv(label, 15f, maroon, bold = true).apply {
                setPadding(dp(2), dp(10), 0, dp(8))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            if (multiline) {
                edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                edit.minLines = 2
                edit.maxLines = 6
                edit.gravity = Gravity.TOP or Gravity.START
            } else {
                edit.inputType = InputType.TYPE_CLASS_TEXT
                edit.maxLines = 2
            }
            container.addView(edit)
        }

        fun text(): String = edit.text.toString().trim()
    }

    private fun create() {
        if (creating) return
        val title = titleBlock.text()
        if (title.isEmpty()) {
            toast("先给小说起个书名")
            titleBlock.edit.requestFocus()
            return
        }
        creating = true
        async(work = {
            LianshiNovelStore.createNovel(
                this, title, premiseBlock.text(), charactersBlock.text()
            )
        }) { novel, err ->
            creating = false
            if (err != null || novel == null) {
                toast("创建失败：${err?.message ?: "未知错误"}")
                return@async
            }
            startActivity(Intent(this, LianshiNovelChaptersActivity::class.java).apply {
                putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novel.id)
            })
            finish()
        }
    }
}

/**
 * 写小说用到的模型检查：没配模型 / 缺 Key / 缺模型名时弹窗引导去「知识大脑」的模型配置页。
 * 保留在新建页文件里，方便各小说页面共用。
 */
internal object LianshiNovelAiUi {
    fun needModel(activity: LianshiToolActivity): LianshiBrainStore.ModelWithKey? {
        val model = LianshiBrainStore.currentModel(activity)
        if (model == null) {
            goConfig(activity, "还没配模型", "写小说用到的 AI，用的是「知识大脑」里配好的文字模型。先添加一个模型配置（厂商 + API Key），再回来。")
            return null
        }
        if (model.model.isBlank()) {
            goConfig(activity, "「${model.label}」还没填模型名", "去模型配置把模型名填上（比如 deepseek-chat、qwen-plus），再回来。")
            return null
        }
        if (model.key.isBlank() && LianshiBrainLogic.keyRequired(model.providerId)) {
            goConfig(activity, "「${model.label}」还没填 Key", "这个厂商需要 API Key。去模型配置把 Key 补上，或者用 Ollama / 自定义本地接口。")
            return null
        }
        return model
    }

    private fun goConfig(activity: LianshiToolActivity, title: String, message: String) {
        android.app.AlertDialog.Builder(activity)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("去配模型") { _, _ ->
                activity.startActivity(Intent(activity, LianshiBrainModelsActivity::class.java))
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
