package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.accent
import com.bob.chengzi.ui.lianshi.LianshiUi.applyNavInset
import com.bob.chengzi.ui.lianshi.LianshiUi.applyPaperBars
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.headerBar
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.pageRoot
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 写作页（v2 五按钮方案）：
 * 底部一行 3 个按钮：
 * -「写本章」：自动带上已生效的总原则、前面各章要点、上一章结尾；流式写完整章（旧稿留底可恢复）；
 *   写完自动查本章，错进记错本；每写满 5 章自动再大检查最近 5 章；
 * -「提要点」：读本章写要点，长短不限，存到章节上可改；上一章没提要点时写下一章前会提醒；
 * -「查」：可选查本章 / 大检查最近 5 章；只查、只提建议，不自动改正文、不自动改总原则。
 * 不再自动记账、不再自动记新设定；改段、续写、润色这些按钮都砍掉了。
 */
class LianshiNovelWriteActivity : LianshiToolActivity() {

    private lateinit var novelId: String
    private lateinit var chapterId: String
    private lateinit var novel: LianshiNovelLogic.Novel
    private lateinit var chapter: LianshiNovelLogic.ChapterRef
    private lateinit var editor: EditText
    private lateinit var statusView: TextView
    private lateinit var restoreBtn: TextView
    private lateinit var outlineCard: LinearLayout
    private lateinit var outlineToggle: TextView
    private lateinit var outlineText: TextView
    private var outlineExpanded = false
    private lateinit var toolbar: LinearLayout
    private lateinit var mainBtn: TextView
    private lateinit var pointBtn: TextView
    private lateinit var checkBtn: TextView
    private var otherBtns: List<TextView> = emptyList()
    private var checking = false
    private var pointing = false

    private val handler = Handler(Looper.getMainLooper())
    private var savedText = ""
    private var totalOtherWords = 0
    private var chapterWords = 0
    private var dirty = false
    private var saveScheduled = false
    private var streaming = false
    private var streamCall: LianshiBrainApi.StreamCall? = null
    private var streamedText = ""
    private var statusPrefix = "已自动保存"

    private val saveRunnable = Runnable { saveNow() }

    private data class ChapterAiResult(val answer: String, val cancelled: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        novelId = intent.getStringExtra(LianshiNovelActivity.EXTRA_NOVEL_ID).orEmpty()
        chapterId = intent.getStringExtra(EXTRA_CHAPTER_ID).orEmpty()
        val n = LianshiNovelStore.loadNovel(this, novelId)
        val c = n?.chapters?.firstOrNull { it.id == chapterId }
        if (n == null || c == null) {
            toast("这一章不在了")
            finish()
            return
        }
        novel = n
        chapter = c
        applyPaperBars()

        val root = pageRoot()
        root.setPadding(dp(14), dp(18), dp(14), dp(12))
        val idx = LianshiNovelStore.chapterIndex(n, chapterId)
        root.addView(headerBar(c.title, "${n.title} · 第 ${idx + 1}/${n.chapters.size} 章", compact = true) {
            saveNow()
            finish()
        })

        // 本章要点：默认收起成一行，点开才显示（把高度让给正文）
        outlineCard = vbox(this).apply {
            background = rounded(Color.rgb(252, 237, 213), 14)
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        outlineToggle = tv("▸ 本章要点", 12.5f, accent, bold = true).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val i = LianshiNovelStore.chapterIndex(novel, chapterId)
                if (LianshiNovelLogic.chapterPoint(novel, i).isBlank()) {
                    toast("本章还没提要点，点下面「提要点」生成")
                } else {
                    outlineExpanded = !outlineExpanded
                    applyOutlineExpanded()
                }
            }
        }
        outlineCard.addView(outlineToggle)
        outlineText = tv("", 13f, ink).apply {
            setLineSpacing(dp(3).toFloat(), 1.2f)
            setPadding(0, dp(4), 0, dp(2))
            visibility = View.GONE
        }
        outlineCard.addView(outlineText)
        root.addView(outlineCard, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })

        editor = EditText(this).apply {
            hint = "在这里写正文…也可以点下面的「写本章」"
            textSize = 17f
            setTextColor(ink)
            setHintTextColor(muted)
            setLineSpacing(dp(5).toFloat(), 1.25f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            gravity = Gravity.TOP or Gravity.START
            background = rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isVerticalScrollBarEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            setOnScrollChangeListener { _, _, _, _, _ ->
                if (::statusView.isInitialized) refreshStatus(statusPrefix)
            }
        }
        root.addView(editor, lp(ViewGroup.LayoutParams.MATCH_PARENT, 0).apply { weight = 1f })

        // 状态行：字数 + 位置百分比 + 保存状态；右边「提示词」「恢复上一版」
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(3))
        }
        statusView = tv("", 12f, muted)
        statusRow.addView(statusView, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        val promptLink = tv("提示词", 12.5f, accent, bold = true).apply {
            setPadding(dp(10), dp(4), dp(8), dp(4))
            isClickable = true
            isFocusable = true
            setOnClickListener { openPrompts() }
        }
        statusRow.addView(promptLink)
        restoreBtn = tv("恢复上一版", 12.5f, maroon, bold = true).apply {
            setPadding(dp(10), dp(4), 0, dp(4))
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { askRestorePrev() }
        }
        statusRow.addView(restoreBtn)
        root.addView(statusRow)

        toolbar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(toolbar, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        applyNavInset(root)
        setContentView(root)

        val text = LianshiNovelStore.readChapter(this, novelId, chapterId)
        savedText = text
        editor.setText(text)
        editor.setSelection(editor.text.length)
        chapterWords = LianshiNovelLogic.wordCount(text)
        totalOtherWords = (LianshiNovelStore.totalWords(this, n) - chapterWords).coerceAtLeast(0)
        refreshOutlineCard()
        refreshStatus("已自动保存")
        refreshRestoreBtn()
        buildToolbar()
        val locateQuote = intent.getStringExtra(EXTRA_LOCATE_QUOTE).orEmpty()
        if (locateQuote.isNotBlank()) {
            editor.postDelayed({ if (!isFinishing && !isDestroyed) selectQuote(locateQuote) }, 300)
        }

        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val cur = s?.toString().orEmpty()
                chapterWords = LianshiNovelLogic.wordCount(cur)
                if (streaming) {
                    refreshStatus("AI 正在写这一章…")
                    return
                }
                if (cur == savedText) return
                dirty = true
                refreshStatus("正在输入…")
                if (!saveScheduled) {
                    saveScheduled = true
                    handler.postDelayed(saveRunnable, 800)
                }
            }
        })
    }

    // ---------- 状态 ----------

    private fun refreshOutlineCard() {
        val idx = LianshiNovelStore.chapterIndex(novel, chapterId)
        val text = LianshiNovelLogic.chapterPoint(novel, idx)
        if (text.isBlank()) {
            outlineText.text = ""
            outlineText.visibility = View.GONE
            outlineToggle.text = "▸ 本章要点：还没提（点下面「提要点」生成）"
            return
        }
        outlineText.text = text
        outlineToggle.text = if (outlineExpanded) "▾ 本章要点（点一下收起）" else "▸ 本章要点（点一下展开）"
        outlineText.visibility = if (outlineExpanded) View.VISIBLE else View.GONE
    }

    private fun applyOutlineExpanded() {
        val idx = LianshiNovelStore.chapterIndex(novel, chapterId)
        val point = LianshiNovelLogic.chapterPoint(novel, idx)
        if (point.isBlank()) {
            outlineToggle.text = "▸ 本章要点：还没提（点下面「提要点」生成）"
            outlineText.visibility = View.GONE
            return
        }
        outlineText.text = point
        outlineText.visibility = if (outlineExpanded) View.VISIBLE else View.GONE
        outlineToggle.text = if (outlineExpanded) "▾ 本章要点（点一下收起）" else "▸ 本章要点（点一下展开）"
    }

    private fun scrollPercent(): Int {
        val layout = editor.layout ?: return 0
        val content = layout.height + editor.paddingTop + editor.paddingBottom
        val range = content - editor.height
        if (range <= 0) return 100
        return ((editor.scrollY.toDouble() / range) * 100).roundToInt().coerceIn(0, 100)
    }

    private fun refreshStatus(prefix: String) {
        statusPrefix = prefix
        statusView.text = "$prefix · 本章 $chapterWords 字 · 全书 ${totalOtherWords + chapterWords} 字 · 位置 ${scrollPercent()}%"
    }

    private fun refreshRestoreBtn() {
        val hasPrev = LianshiNovelStore.readPrev(this, novelId, chapterId) != null
        restoreBtn.visibility = if (hasPrev && !isBusy()) View.VISIBLE else View.GONE
    }

    private fun buildToolbar() {
        toolbar.removeAllViews()
        mainBtn = toolBtn("写本章") { onMainAiClicked() }
        toolbar.addView(mainBtn, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = 1.35f
            rightMargin = dp(6)
        })
        pointBtn = toolBtn("提要点") { startPoint() }
        checkBtn = toolBtn("查") { startCheckMenu() }
        otherBtns = listOf(pointBtn, checkBtn)
        for (b in otherBtns) {
            toolbar.addView(b, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
                rightMargin = if (b === checkBtn) 0 else dp(6)
            })
        }
    }

    private fun toolBtn(text: String, onClick: () -> Unit): TextView = tv(text, 13.5f, maroon, bold = true).apply {
        gravity = Gravity.CENTER
        background = rounded(Color.rgb(255, 253, 247), 12, gold, 1)
        setPadding(dp(6), dp(12), dp(6), dp(12))
        maxLines = 1
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun styleMainNormal() {
        mainBtn.text = "写本章"
        mainBtn.setTextColor(maroon)
        mainBtn.background = rounded(Color.rgb(255, 253, 247), 12, gold, 1)
        mainBtn.isEnabled = true
        mainBtn.alpha = 1f
    }

    private fun styleMainStop() {
        mainBtn.text = "停止"
        mainBtn.setTextColor(Color.rgb(255, 240, 205))
        mainBtn.background = rounded(maroon, 12)
        mainBtn.isEnabled = true
        mainBtn.alpha = 1f
    }

    private fun lockAiButtons(locked: Boolean) {
        val a = if (locked) 0.45f else 1f
        for (b in listOf(mainBtn, pointBtn, checkBtn)) {
            b.isEnabled = !locked
            b.alpha = a
        }
    }

    private fun isBusy(): Boolean = streaming || checking || pointing

    private fun openPrompts() {
        startActivity(android.content.Intent(this, LianshiNovelPromptsActivity::class.java).apply {
            putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novelId)
        })
    }

    // ---------- 保存 ----------

    private fun saveNow() {
        handler.removeCallbacks(saveRunnable)
        saveScheduled = false
        if (streaming) return
        val cur = editor.text?.toString().orEmpty()
        if (cur == savedText) return
        val ok = runCatching {
            LianshiNovelStore.writeChapter(this, novelId, chapterId, cur)
        }.isSuccess
        if (ok) {
            savedText = cur
            dirty = false
            val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date())
            refreshStatus("已保存 $hm")
        } else {
            refreshStatus("保存失败，稍后再试")
        }
    }

    private fun loadIntoEditor(text: String) {
        savedText = text
        editor.setText(text)
        editor.setSelection(editor.text.length)
        chapterWords = LianshiNovelLogic.wordCount(text)
        saveNow()
        refreshStatus("已保存")
        refreshRestoreBtn()
    }

    private fun askRestorePrev() {
        if (isBusy()) return
        val prev = LianshiNovelStore.readPrev(this, novelId, chapterId) ?: return
        AlertDialog.Builder(this)
            .setTitle("恢复上一版？")
            .setMessage(
                "当前正文（${LianshiNovelLogic.wordCount(editor.text?.toString())} 字）会和上一版" +
                    "（${LianshiNovelLogic.wordCount(prev)} 字）对调；再点一次还能换回来。"
            )
            .setPositiveButton("恢复上一版") { _, _ ->
                saveNow()
                if (LianshiNovelStore.restorePrev(this, novelId, chapterId)) {
                    loadIntoEditor(LianshiNovelStore.readChapter(this, novelId, chapterId))
                    toast("已恢复上一版")
                } else {
                    toast("恢复失败")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- AI：写本章 ----------

    private fun onMainAiClicked() {
        if (streaming) stopAi() else startAiWriteWhole()
    }

    private fun stopAi() {
        val call = streamCall ?: return
        call.cancel()
        mainBtn.isEnabled = false
        mainBtn.alpha = 0.6f
    }

    private fun startAiWriteWhole() {
        if (isBusy()) return
        val model = LianshiNovelAiUi.needModel(this) ?: return
        val idx = LianshiNovelStore.chapterIndex(novel, chapterId)
        val prev = novel.chapters.getOrNull(idx - 1)
        if (prev != null && LianshiNovelLogic.chapterPoint(novel, idx - 1).isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("上一章还没提要点")
                .setMessage("「${prev.title}」还没提要点；不带要点写下一章容易写偏。\n建议先回章节页进上一章点「提要点」补上，再来写这一章。")
                .setPositiveButton("仍要写") { _, _ -> runChapterAi(model) }
                .setNegativeButton("取消", null)
                .show()
        } else {
            runChapterAi(model)
        }
    }

    private fun runChapterAi(model: LianshiBrainStore.ModelWithKey) {
        saveNow()
        val idx = LianshiNovelStore.chapterIndex(novel, chapterId)
        val prevChapter = novel.chapters.getOrNull(idx - 1)
        val prevTail = if (prevChapter != null) {
            val t = LianshiNovelStore.readChapter(this, novelId, prevChapter.id)
            if (t.length > 800) t.takeLast(800) else t
        } else ""
        val latest = LianshiNovelStore.loadNovel(this, novelId) ?: novel
        val rules = LianshiNovelStore.readRules(this, novelId)
        val template = LianshiNovelStore.readPrompts(this, novelId)[LianshiNovelV2.PROMPT_WRITE]
        val prompt = LianshiNovelV2.buildWritePrompt(latest, idx, prevTail, rules, template)

        streaming = true
        streamedText = ""
        editor.setText("")
        editor.isEnabled = false
        editor.setTextColor(ink)
        styleMainStop()
        lockAiButtons(true)
        restoreBtn.visibility = View.GONE
        refreshStatus("AI 正在写这一章…")

        val call = LianshiBrainApi.StreamCall()
        streamCall = call
        async(work = {
            try {
                val full = LianshiBrainApi.askStream(
                    model, LianshiNovelAi.chapterSystem(), emptyList(), prompt, call, maxTokens = 4096
                ) { piece ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && streamCall === call) appendStream(piece)
                    }
                }
                ChapterAiResult(full, cancelled = false)
            } catch (ce: LianshiBrainApi.CancelledException) {
                ChapterAiResult(ce.partial, cancelled = true)
            }
        }) { result, err ->
            finishChapterAi(result, err, model)
        }
    }

    private fun appendStream(piece: String) {
        if (piece.isEmpty()) return
        streamedText += piece
        editor.append(piece)
        val len = editor.text.length
        if (editor.selectionEnd != len || editor.selectionStart != len) {
            editor.setSelection(len)
        }
        editScrollToBottom()
    }

    private fun editScrollToBottom() {
        runCatching {
            val layout = editor.layout ?: return
            val lastLine = editor.lineCount - 1
            val y = layout.getLineBottom(lastLine)
            val target = y - editor.height + editor.paddingBottom + editor.paddingTop
            editor.scrollTo(0, target.coerceAtLeast(0))
        }
    }

    private fun finishChapterAi(result: ChapterAiResult?, err: Exception?, model: LianshiBrainStore.ModelWithKey) {
        if (isFinishing || isDestroyed) return
        streaming = false
        streamCall = null
        editor.isEnabled = true
        styleMainNormal()
        lockAiButtons(false)
        refreshRestoreBtn()

        val displayed = editor.text?.toString().orEmpty()
        val gotSomething = streamedText.isNotBlank()

        if (err != null) {
            if (gotSomething) {
                val kept = displayed.trimEnd()
                editor.setText(kept)
                editor.setSelection(kept.length)
                val ok = runCatching {
                    LianshiNovelStore.writeChapter(this, novelId, chapterId, kept, backupPrev = true)
                }.isSuccess
                if (ok) savedText = kept
                chapterWords = LianshiNovelLogic.wordCount(kept)
                refreshStatus("写了一半断了：${friendlyError(err)}")
                refreshRestoreBtn()
                toast("AI 写到一半断了，已经写出的先留着：${friendlyError(err)}")
            } else {
                editor.setText(savedText)
                editor.setSelection(editor.text.length)
                chapterWords = LianshiNovelLogic.wordCount(savedText)
                refreshStatus("AI 没写成，本章没动")
                toast("AI 没写成：${friendlyError(err)}")
            }
            return
        }

        if (result == null) {
            editor.setText(savedText)
            editor.setSelection(editor.text.length)
            chapterWords = LianshiNovelLogic.wordCount(savedText)
            refreshStatus("AI 没写成，本章没动")
            toast("AI 没写成：未知错误")
            return
        }

        val cancelled = result.cancelled
        val body = LianshiNovelAi.cleanBody(displayed)
        if (body.isBlank()) {
            editor.setText(savedText)
            editor.setSelection(editor.text.length)
            chapterWords = LianshiNovelLogic.wordCount(savedText)
            refreshStatus(if (cancelled) "已停止，本章没改动" else "模型没返回内容，本章没改动")
            toast(if (cancelled) "已停止，本章没改动" else "模型没返回内容，检查模型名或再试一次")
            return
        }

        editor.setText(body)
        editor.setSelection(body.length)
        editScrollToBottom()
        val ok = runCatching {
            LianshiNovelStore.writeChapter(this, novelId, chapterId, body, backupPrev = true)
        }.isSuccess
        if (ok) savedText = body else savedText = displayed
        chapterWords = LianshiNovelLogic.wordCount(body)
        refreshStatus(if (cancelled) "已停止，写到哪算哪（没写完）" else "AI 写好了，接着自动查本章…")
        refreshRestoreBtn()

        if (cancelled) {
            toast("已停止，写出的内容已保留")
            return
        }
        if (!ok) {
            toast("AI 写好了，但保存失败，快退出去重进试试")
            return
        }
        // 写完整章 → 自动查本章（不记账）；每写满 5 章再自动大检查
        runCheckChapter(model, auto = true)
    }

    // ---------- AI：提要点 ----------

    private fun startPoint() {
        if (isBusy()) return
        val model = LianshiNovelAiUi.needModel(this) ?: return
        val text = editor.text?.toString().orEmpty().trim()
        if (text.isBlank()) {
            toast("本章还是空的，先写点正文再提要点")
            return
        }
        saveNow()
        val idx = LianshiNovelStore.chapterIndex(novel, chapterId)
        val latest = LianshiNovelStore.loadNovel(this, novelId) ?: novel
        val template = LianshiNovelStore.readPrompts(this, novelId)[LianshiNovelV2.PROMPT_POINT]
        val prompt = LianshiNovelV2.buildPointPrompt(latest, idx, text, template)
        pointing = true
        lockAiButtons(true)
        restoreBtn.visibility = View.GONE
        refreshStatus("AI 正在提要点…")
        async(work = {
            LianshiBrainApi.askLong(
                model,
                "你是中文小说编辑，只负责把一章正文概括成要点。只输出要点，不解释。",
                prompt, maxTokens = 4096
            )
        }) { raw, err ->
            if (isFinishing || isDestroyed) return@async
            pointing = false
            lockAiButtons(false)
            refreshRestoreBtn()
            refreshStatus("已保存")
            if (err != null) {
                toast("提要点没成：${friendlyError(err)}")
                return@async
            }
            val point = LianshiNovelAi.cleanBody(raw)
            if (point.isBlank()) {
                toast("模型没返回要点，再试一次或换一个文字模型")
                return@async
            }
            showPointDialog(point)
        }
    }

    /** 提完要点先给用户看，能改再保存。 */
    private fun showPointDialog(point: String) {
        val box = vbox(this).apply { setPadding(dp(20), dp(8), dp(20), dp(4)) }
        val input = EditText(this).apply {
            setText(point)
            textSize = 15f
            setTextColor(ink)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            maxLines = 10
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        box.addView(input)
        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this)
            .setTitle("本章要点（可改，长短不限）")
            .setView(scroll)
            .setPositiveButton("保存") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isEmpty()) {
                    toast("要点不能空着")
                    return@setPositiveButton
                }
                LianshiNovelStore.updateChapterInfo(this, novelId, chapterId, chapter.title, t)
                novel = LianshiNovelStore.loadNovel(this, novelId) ?: novel
                outlineExpanded = true
                refreshOutlineCard()
                applyOutlineExpanded()
                toast("要点已保存")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------- AI：查（本章 / 大检查） ----------

    private fun startCheckMenu() {
        if (isBusy()) return
        val model = LianshiNovelAiUi.needModel(this) ?: return
        AlertDialog.Builder(this)
            .setTitle("查什么")
            .setItems(arrayOf("查这一章", "大检查（已写的最近 5 章）")) { _, which ->
                if (which == 0) runCheckChapter(model, auto = false)
                else runBigCheck(model, auto = false)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun runCheckChapter(model: LianshiBrainStore.ModelWithKey, auto: Boolean) {
        if (checking) {
            toast("正在检查，稍等")
            return
        }
        val text = editor.text?.toString().orEmpty().trim()
        if (text.isBlank()) {
            toast("本章还是空的，先写点正文再查")
            return
        }
        saveNow()
        val idx = LianshiNovelStore.chapterIndex(novel, chapterId)
        val prevChapter = novel.chapters.getOrNull(idx - 1)
        val prevTail = if (prevChapter != null) {
            val t = LianshiNovelStore.readChapter(this, novelId, prevChapter.id)
            if (t.length > 800) t.takeLast(800) else t
        } else ""
        val latest = LianshiNovelStore.loadNovel(this, novelId) ?: novel
        val rules = LianshiNovelStore.readRules(this, novelId)
        val template = LianshiNovelStore.readPrompts(this, novelId)[LianshiNovelV2.PROMPT_CHECK]
        val prompt = LianshiNovelV2.buildCheckPrompt(latest, idx, text, prevTail, rules, template)

        checking = true
        lockAiButtons(true)
        restoreBtn.visibility = View.GONE
        refreshStatus(if (auto) "AI 写好了，正在自动查本章…" else "正在查本章…")
        async(work = {
            runCatching {
                LianshiBrainApi.askLong(model, LianshiNovelBible.checkSystem(), prompt, maxTokens = 4096)
            }
        }) { res, err ->
            if (isFinishing || isDestroyed) return@async
            checking = false
            lockAiButtons(false)
            refreshRestoreBtn()
            refreshStatus("已保存")

            if (err != null) {
                toast("检查没成：${friendlyError(err)}")
                return@async
            }
            val raw = res?.getOrNull()
            val fail = res?.exceptionOrNull()
            val issues: List<LianshiNovelBible.Issue>
            val suggestions: List<LianshiNovelV2.RuleSuggestion>
            val rawNote: String?
            if (fail != null) {
                issues = emptyList(); suggestions = emptyList()
                rawNote = "检查没成：${friendlyError(fail)}"
            } else {
                issues = LianshiNovelBible.parseIssues(raw)
                suggestions = LianshiNovelV2.parseRuleSuggestions(raw)
                rawNote = if (issues.isEmpty() && suggestions.isEmpty()) LianshiNovelBible.checkEmptyNote(raw) else null
            }
            if (issues.isNotEmpty()) {
                val added = LianshiNovelStore.recordErrors(this, novelId, idx + 1, issues)
                if (added > 0) toast("错题本新增 $added 条")
            }
            LianshiNovelCheckUi.show(
                this, novelId, idx + 1, "本章检查结果（第 ${idx + 1} 章）",
                issues, suggestions, rawNote = rawNote,
                onIssueClick = { issue -> selectQuote(issue.quote) }
            )
            if (auto) {
                val contents = LianshiNovelStore.allContents(this, latest)
                val written = contents.values.count { it.isNotBlank() }
                if (LianshiNovelV2.shouldAutoBigCheck(idx + 1, written)) {
                    runBigCheck(model, auto = true)
                }
            }
        }
    }

    /** 大检查：取「已经写了正文的最近 5 章」；问题进错题本，候选总原则弹窗勾选采纳。 */
    private fun runBigCheck(model: LianshiBrainStore.ModelWithKey, auto: Boolean) {
        if (checking) {
            toast("正在检查，稍等")
            return
        }
        val latest = LianshiNovelStore.loadNovel(this, novelId) ?: return
        if (latest.chapters.isEmpty()) {
            if (!auto) toast("还没有章节，写几章再来")
            return
        }
        val contents = LianshiNovelStore.allContents(this, latest)
        val items = LianshiNovelBible.recentWrittenChapters(latest.chapters, contents, 5)
        if (items.isEmpty()) {
            if (!auto) toast("还没有写好的正文，写完一章再来大检查")
            return
        }
        val rules = LianshiNovelStore.readRules(this, novelId)
        val template = LianshiNovelStore.readPrompts(this, novelId)[LianshiNovelV2.PROMPT_BIGCHECK]
        val prompt = LianshiNovelV2.buildBigCheckPrompt(latest, items, rules, template)
        val lastNo = items.last().no
        checking = true
        lockAiButtons(true)
        restoreBtn.visibility = View.GONE
        refreshStatus("正在大检查（已写的最近 ${items.size} 章）…")
        async(work = {
            runCatching {
                LianshiBrainApi.askLong(model, LianshiNovelBible.bigCheckSystem(), prompt, maxTokens = 4096)
            }
        }) { res, err ->
            if (isFinishing || isDestroyed) return@async
            checking = false
            lockAiButtons(false)
            refreshRestoreBtn()
            refreshStatus("已保存")

            val raw = res?.getOrNull()
            val fail = res?.exceptionOrNull()
            val issues: List<LianshiNovelBible.Issue>
            val suggestions: List<LianshiNovelV2.RuleSuggestion>
            val rawNote: String?
            when {
                err != null -> {
                    issues = emptyList(); suggestions = emptyList()
                    rawNote = "大检查没成：${friendlyError(err)}"
                }
                fail != null -> {
                    issues = emptyList(); suggestions = emptyList()
                    rawNote = "大检查没成：${friendlyError(fail)}"
                }
                else -> {
                    issues = LianshiNovelBible.parseIssues(raw, LianshiNovelBible.MAX_BIG_ISSUES)
                    suggestions = LianshiNovelV2.parseRuleSuggestions(raw)
                    rawNote = if (issues.isEmpty() && suggestions.isEmpty()) LianshiNovelBible.checkEmptyNote(raw) else null
                }
            }
            if (issues.isNotEmpty()) {
                val added = LianshiNovelStore.recordErrors(this, novelId, 0, issues)
                if (added > 0) toast("错题本新增 $added 条")
            }
            LianshiNovelCheckUi.show(
                this, novelId, lastNo, "大检查（已写的最近 ${items.size} 章）",
                issues, suggestions, rawNote = rawNote,
                onIssueClick = { issue ->
                    val no = LianshiNovelBible.parseChapterNo(issue.chapter)
                    if (no != null && no in 1..latest.chapters.size) {
                        openChapterAt(no, issue.quote)
                    } else {
                        toast("这一条没写清第几章，按摘录自己找一下：${issue.quote}")
                    }
                }
            )
        }
    }

    private fun openChapterAt(no: Int, quote: String) {
        val latest = LianshiNovelStore.loadNovel(this, novelId) ?: return
        val c = latest.chapters.getOrNull(no - 1)
        if (c == null) {
            toast("第 $no 章找不到")
            return
        }
        startActivity(android.content.Intent(this, LianshiNovelWriteActivity::class.java).apply {
            putExtra(LianshiNovelActivity.EXTRA_NOVEL_ID, novelId)
            putExtra(EXTRA_CHAPTER_ID, c.id)
            if (quote.isNotBlank()) putExtra(EXTRA_LOCATE_QUOTE, quote)
        })
    }

    /** 在正文里找到摘录并选中、滚到那一行。 */
    private fun selectQuote(quote: String) {
        val text = editor.text?.toString().orEmpty()
        val range = LianshiNovelBible.locateQuote(text, quote)
        if (range == null) {
            toast("正文里没找到这句原文（标点可能对不上），按问题清单自己对照一下")
            return
        }
        editor.requestFocus()
        editor.setSelection(range.first, range.last + 1)
        editor.post {
            val layout = editor.layout ?: return@post
            val line = layout.getLineForOffset(range.first.coerceIn(0, text.length))
            val y = layout.getLineTop(line) - editor.height / 3
            editor.scrollTo(0, y.coerceAtLeast(0))
        }
        toast("已选中原文，可以直接改")
    }

    private fun friendlyError(err: Throwable): String {
        val m = err.message ?: "未知错误"
        return when {
            m.contains("timeout", true) || m.contains("timed out", true) -> "等太久超时了，网络或模型有点慢"
            m.contains("401") || m.contains("403") -> "Key 不对或没权限（$m）"
            m.contains("429") -> "模型额度用完或太快了（$m）"
            m.contains("ENOTFOUND", true) || m.contains("Unable to resolve host", true) -> "网络连不上"
            else -> m
        }
    }

    // ---------- 生命周期 ----------

    override fun onPause() {
        super.onPause()
        if (!streaming) saveNow()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        streamCall?.cancel()
        if (!isFinishing && !streaming) saveNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (streaming) {
            stopAi()
            toast("正在停止，稍等…")
            return
        }
        saveNow()
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    companion object {
        const val EXTRA_CHAPTER_ID = "chapter_id"
        const val EXTRA_LOCATE_QUOTE = "locate_quote"
    }
}
