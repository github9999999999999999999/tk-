package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.headerBar
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 橙子 AI · 知识大脑（聚合搜索页搜索框下的橙子图标进入）：
 * 用自己的模型 Key（多套可切换）+ 勾选的本地书提问。
 * 回答走流式：一字一字往外蹦，发送键在出字期间变「停止」，点了保留半截并可继续追问。
 * 提问时本机在勾上的书里找最相关的几段，连同问题发给所配模型；
 * 会话只在内存，退出就清，不落盘。右上角「书：自定义勾选」进分类书库主页 + 勾选页。
 */
class LianshiBrainActivity : LianshiToolActivity() {

    private lateinit var chatBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var sendBtn: TextView
    private lateinit var modelBtn: TextView
    private lateinit var booksBtn: TextView
    private var sending = false
    private var streamCall: LianshiBrainApi.StreamCall? = null
    private var pendingCard: LinearLayout? = null
    private var answerView: TextView? = null
    private val streamText = StringBuilder()
    private var stickToBottom = true

    /** 当前会话的问答（只在内存，退出即清，不保存）。 */
    private val turns = ArrayList<Pair<String, String>>()

    private data class SendResult(
        val answer: String,
        val excerpts: List<LianshiBrainStore.Excerpt>,
        val cancelled: Boolean
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPaperBars()
        val root = pageRoot()
        root.addView(headerBar("橙子 AI · 知识大脑", "自己的模型 Key + 本地书问答 · 大白话一句一句说") { finish() })

        // 顶栏两个开关：左边选模型、右边进书库
        val bar = hbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        modelBtn = barBtn().apply {
            contentDescription = "选择或配置模型"
            setOnClickListener {
                startActivity(Intent(this@LianshiBrainActivity, LianshiBrainModelsActivity::class.java))
            }
        }
        booksBtn = barBtn().apply {
            contentDescription = "自定义勾选要问的书"
            setOnClickListener {
                startActivity(Intent(this@LianshiBrainActivity, LianshiBrainLibraryActivity::class.java))
            }
        }
        bar.addView(modelBtn, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1.45f })
        bar.addView(booksBtn, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = 1f
            leftMargin = dp(8)
        })
        root.addView(bar)

        // 对话区：自己往上滑看前面内容时，新字进来不强行拉回底部
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setOnScrollChangeListener { _, _, _, _, _ -> stickToBottom = isNearBottom() }
        }
        chatBox = vbox(this).apply { setPadding(0, dp(4), 0, dp(10)) }
        scroll.addView(
            chatBox,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(scroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })

        // 底部输入
        val row = hbox(this).apply {
            gravity = Gravity.BOTTOM
            setPadding(0, dp(6), 0, 0)
        }
        input = EditText(this).apply {
            hint = "问书里的事，或随便问…"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            background = rounded(Color.rgb(255, 253, 247), 14, gold, 1)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            maxLines = 4
            minHeight = dp(46)
            val pre = intent.getStringExtra("q").orEmpty()
            if (pre.isNotBlank()) {
                setText(pre)
                setSelection(pre.length)
            }
        }
        sendBtn = tv("问", 17f, Color.rgb(255, 240, 205), bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(maroon, 14)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            minWidth = dp(64)
            isClickable = true
            isFocusable = true
            contentDescription = "发送提问"
            setOnClickListener { onSendClicked() }
        }
        row.addView(input, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        row.addView(
            sendBtn,
            lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(8)
            }
        )
        root.addView(row)
        root.addView(tv("回答由你选的模型生成，仅供学习参考；健康问题请找医生，法义以具格上师为准。\n本次对话不保存，退出就清空。", 11.5f, muted).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1.2f)
            setPadding(0, dp(6), 0, 0)
        })

        applyNavInset(root)
        setContentView(root)
        addWelcome()
    }

    override fun onResume() {
        super.onResume()
        refreshBar()
    }

    override fun onDestroy() {
        streamCall?.cancel()
        super.onDestroy()
    }

    private fun barBtn(): TextView = tv("", 12.5f, maroon, bold = true).apply {
        background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        isClickable = true
        isFocusable = true
    }

    private fun refreshBar() {
        val model = LianshiBrainStore.currentModel(this)
        modelBtn.text = if (model == null) {
            "模型：还没配 · 点此添加"
        } else {
            "模型：${model.label} · ${model.model.ifBlank { "未填模型名" }}"
        }
        // 固定文案：不再显示「没选 / 已选 N 本」，点进去是分类书库主页 + 自定义勾选
        booksBtn.text = "书：自定义勾选"
    }

    private fun addWelcome() {
        val text = listOf(
            "我是橙子知识大脑。先配好模型 Key，再勾上手机里的书，就能问我了。",
            "· 上面左边点「模型」：配 DeepSeek、通义千问、Kimi、智谱、豆包、Gemini、Claude 等任意一家的 Key，或者自定义接口。",
            "· 上面右边点「书」：分类书库里加书、读书；再点「自定义勾选」勾上要问的书。",
            "· 我回答用大白话，一句一句说；用到书里的内容会在句后标出自哪本书。"
        ).joinToString("\n")
        assistantCard(text, "Key 只存这台手机里加密保存；提问只发给你自己选的模型接口。")
    }

    private fun isNearBottom(): Boolean {
        val child = scroll.getChildAt(0) ?: return true
        return scroll.scrollY + scroll.height >= child.height - dp(48)
    }

    private fun assistantCard(text: String, note: String? = null): LinearLayout {
        val (card, _) = addAssistantCard(text)
        if (!note.isNullOrBlank()) addNoteTo(card, note)
        return card
    }

    /** 新增一张助手卡片，返回（卡片, 正文 TextView），流式回答时直接往正文追加。 */
    private fun addAssistantCard(initial: String): Pair<LinearLayout, TextView> {
        val card = vbox(this).apply {
            background = rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val body = tv(initial, 15f, ink).apply {
            setLineSpacing(dp(4).toFloat(), 1.35f)
            setTextIsSelectable(true)
        }
        card.addView(body)
        chatBox.addView(
            card,
            lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        )
        if (stickToBottom) scrollDown()
        return card to body
    }

    private fun addNoteTo(card: LinearLayout, note: String) {
        card.addView(tv(note, 11.5f, muted).apply {
            setPadding(0, dp(6), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1.2f)
        })
        if (stickToBottom) scrollDown()
    }

    private fun addUserBubble(text: String) {
        val bubble = tv(text, 15f, ink).apply {
            background = rounded(Color.rgb(250, 232, 200), 14)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setLineSpacing(dp(3).toFloat(), 1.25f)
            setTextIsSelectable(true)
        }
        chatBox.addView(
            bubble,
            lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(40)
                bottomMargin = dp(8)
            }
        )
        if (stickToBottom) scrollDown()
    }

    private fun scrollDown() {
        scroll.post {
            if (stickToBottom) scroll.fullScroll(View.FOCUS_DOWN)
        }
    }

    // ---------- 发送 / 停止 ----------

    private fun onSendClicked() {
        if (sending) stopAnswer() else sendQuestion()
    }

    private fun stopAnswer() {
        val call = streamCall ?: return
        call.cancel()
        sendBtn.isEnabled = false
        sendBtn.alpha = 0.6f
    }

    private fun sendQuestion() {
        if (sending) return
        val q = input.text.toString().trim()
        if (q.isEmpty()) {
            toast("先写问题")
            return
        }
        val model = LianshiBrainStore.currentModel(this)
        if (model == null) {
            AlertDialog.Builder(this)
                .setTitle("还没配模型")
                .setMessage("先添加一个模型配置（厂商 + API Key），再回来问。Key 只存本机加密。")
                .setPositiveButton("去配模型") { _, _ ->
                    startActivity(Intent(this, LianshiBrainModelsActivity::class.java))
                }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        if (model.key.isBlank() && LianshiBrainLogic.keyRequired(model.providerId)) {
            AlertDialog.Builder(this)
                .setTitle("「${model.label}」还没填 Key")
                .setMessage("这个厂商需要 API Key。去模型配置把 Key 补上，或者用 Ollama / 自定义本地接口。")
                .setPositiveButton("去模型配置") { _, _ ->
                    startActivity(Intent(this, LianshiBrainModelsActivity::class.java))
                }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        sending = true
        streamText.setLength(0)
        stickToBottom = true
        sendBtn.text = "停止"
        sendBtn.isEnabled = true
        sendBtn.alpha = 1f
        input.isEnabled = false
        input.setText("")
        addUserBubble(q)

        val (card, body) = addAssistantCard("正在翻书想办法，稍等…")
        pendingCard = card
        answerView = body
        val call = LianshiBrainApi.StreamCall()
        streamCall = call

        val history = ArrayList<LianshiBrainApi.ChatMsg>()
        for ((uq, aq) in turns.takeLast(3)) {
            history.add(LianshiBrainApi.ChatMsg("user", uq))
            history.add(LianshiBrainApi.ChatMsg("assistant", aq))
        }
        val selected = LianshiBrainStore.loadSelected(this)
        async(work = {
            val excerpts = if (selected.isNotEmpty()) {
                LianshiBrainStore.collectExcerpts(this, q, selected)
            } else emptyList()
            val userContent = LianshiBrainLogic.userPrompt(q, excerpts.map { it.bookTitle to it.text })
            try {
                val answer = LianshiBrainApi.askStream(
                    model, LianshiBrainLogic.systemPrompt(), history, userContent, call
                ) { piece ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && streamCall === call) appendStream(piece)
                    }
                }
                SendResult(answer, excerpts, cancelled = false)
            } catch (ce: LianshiBrainApi.CancelledException) {
                SendResult(ce.partial, excerpts, cancelled = true)
            }
        }) { result, err ->
            finishStream(q, result, err)
        }
    }

    /** 后台线程每来一小段，主线程把字接到正在生成的回答后面。 */
    private fun appendStream(piece: String) {
        val view = answerView ?: return
        if (streamText.isEmpty()) view.text = piece else view.append(piece)
        streamText.append(piece)
        if (stickToBottom) scrollDown()
    }

    private fun finishStream(q: String, result: SendResult?, err: Exception?) {
        sending = false
        streamCall = null
        sendBtn.text = "问"
        sendBtn.isEnabled = true
        sendBtn.alpha = 1f
        input.isEnabled = true
        if (isFinishing || isDestroyed) return

        val card = pendingCard
        val body = answerView
        pendingCard = null
        answerView = null
        val partial = streamText.toString()

        if (err != null) {
            card?.let { chatBox.removeView(it) }
            if (partial.isNotBlank()) {
                // 已经出过字才断的：半截留着，后面补一句原因
                val keep = assistantCard(partial.trim())
                addNoteTo(keep, "出错了，后面没生成完：${err.message ?: "未知错误"}")
                turns.add(q to partial.trim())
            } else {
                assistantCard("没问成：${err.message ?: "未知错误"}\n\n可以检查：Key 对不对、额度够不够、模型名对不对、网络通不通。")
            }
            return
        }
        if (result == null) {
            card?.let { chatBox.removeView(it) }
            assistantCard("没问成：未知错误")
            return
        }
        val answer = result.answer.trim()
        if (result.cancelled) {
            if (answer.isEmpty()) {
                card?.let { chatBox.removeView(it) }
                toast("已停止")
            } else {
                body?.text = answer
                card?.let { addNoteTo(it, "已停止，回答没写完。可以接着追问。") }
                turns.add(q to answer)
            }
            return
        }
        if (answer.isEmpty()) {
            card?.let { chatBox.removeView(it) }
            assistantCard("模型没返回内容，可能被截断或模型名不对。")
            return
        }
        body?.text = answer
        val excerpts = result.excerpts
        val books = excerpts.map { it.bookTitle }.distinct()
        val selected = LianshiBrainStore.loadSelected(this)
        val note = when {
            books.isNotEmpty() ->
                "参考：《${books.joinToString("》《")}》里找到的 ${excerpts.size} 段（只把这些片段和问题发给了你选的模型）"
            selected.isNotEmpty() -> "你选的书里没找到相关片段，这条按通识回答。"
            else -> "没选书，这条按通识回答。"
        }
        card?.let { addNoteTo(it, note) }
        turns.add(q to answer)
    }
}
