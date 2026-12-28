package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv

/**
 * 新建漫画 / 新建分镜的素材页：
 * ① 选素材：可以从「写小说」里选章节，也可以直接在框里自己打字/粘贴一段文字；
 * ② 选画风；③ AI 拆成漫画分格或视频镜头表（连同角色长相卡一起生成），建好进编辑页。
 */
class LianshiVisualSourceActivity : LianshiToolActivity() {

    private val kind: String
        get() = intent.getStringExtra(LianshiVisualListActivity.EXTRA_KIND)?.takeIf { it == LianshiVisualLogic.TYPE_SHOT }
            ?: LianshiVisualLogic.TYPE_COMIC

    private lateinit var sourceEdit: EditText
    private var sourceLabel = ""
    private lateinit var styleName: TextView
    private var styleId = "riman_color"
    private lateinit var goBtn: TextView
    private lateinit var statusText: TextView
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isShot = kind == LianshiVisualLogic.TYPE_SHOT
        if (isShot) styleId = "xieshi"
        val list = page(
            if (isShot) "新建分镜" else "新建漫画",
            if (isShot) "① 选素材 ② 选画风 ③ AI 拆镜头表" else "① 选素材 ② 选画风 ③ AI 拆漫画分格"
        ) { finish() }

        list.addView(section("① 素材（选章节，或自己输入 / 粘贴一段文字）"))
        list.addView(smallBtn("从「写小说」里选一章") { pickNovel() })
        sourceEdit = editField("也可以直接在这里打字或粘贴一段文字（几百到两三千字最好）", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 6
            maxLines = 14
            gravity = Gravity.TOP or Gravity.START
        }
        list.addView(sourceEdit)
        list.addView(note("自己输入的文字、粘贴的文字都能直接用；从小说里选章节只是帮你省一次复制。"))

        list.addView(section("② 画风"))
        val styleRow = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
        styleName = tv("", 14.5f, maroon, bold = true).apply {
            background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
            setPadding(dp(14), dp(11), dp(14), dp(11))
        }
        styleRow.addView(styleName, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        styleRow.addView(tv("换画风", 13.5f, maroon, bold = true).apply {
            background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            isClickable = true
            isFocusable = true
            setOnClickListener { chooseStyle() }
        }, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
        list.addView(styleRow)
        refreshStyle()

        if (isShot) {
            list.addView(smallBtn("改提示词（拆镜 / 首帧 / 视频动作 / 角色卡）") {
                startActivity(android.content.Intent(this, LianshiVisualPromptsActivity::class.java))
            })
        }

        list.addView(section("③ 让 AI 拆"))
        statusText = tv("", 12.5f, muted).apply {
            setLineSpacing(dp(3).toFloat(), 1.15f)
            setPadding(dp(4), dp(2), dp(4), dp(8))
        }
        list.addView(statusText)
        goBtn = primaryBtn(if (isShot) "AI 拆成视频镜头表" else "AI 拆成漫画分格") { startDecompose() }
        list.addView(goBtn)
        list.addView(note(
            "拆解只花文字模型的钱（用知识大脑里配好的模型），出图才花出图模型的钱（按张计费）。" +
                "拆完还能逐格/逐镜改字、重画；视频分镜还会给每镜一段「图生视频动作提示词」，复制去图生视频工具用。"
        ))
    }

    private fun smallBtn(text: String, onClick: () -> Unit): TextView =
        tv(text, 13.5f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
            setPadding(dp(8), dp(11), dp(8), dp(11))
            isClickable = true
            isFocusable = true
            contentDescription = text
            setOnClickListener { onClick() }
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(10) }
        }

    private fun refreshStyle() {
        styleName.text = "画风：" + LianshiVisualLogic.style(styleId).name
    }

    private fun chooseStyle() {
        val styles = LianshiVisualLogic.styles
        AlertDialog.Builder(this)
            .setTitle("选画风")
            .setItems(styles.map { it.name }.toTypedArray()) { _, i ->
                styleId = styles[i].id
                refreshStyle()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickNovel() {
        val novels = LianshiNovelStore.listNovels(this)
        if (novels.isEmpty()) {
            toast("写小说里还没有书。先去「写小说」新建一本，或者直接在框里自己输入一段文字")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("选一本小说")
            .setItems(novels.map { it.title }.toTypedArray()) { _, i -> pickChapter(novels[i]) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pickChapter(novel: LianshiNovelLogic.Novel) {
        val full = LianshiNovelStore.loadNovel(this, novel.id) ?: novel
        if (full.chapters.isEmpty()) {
            toast("《${novel.title}》还没章节，先去写小说里加一章")
            return
        }
        val labels = full.chapters.map { ch ->
            val wc = LianshiNovelLogic.wordCount(LianshiNovelStore.readChapter(this, full.id, ch.id))
            "${ch.title}（$wc 字）"
        }
        AlertDialog.Builder(this)
            .setTitle("选一章")
            .setItems(labels.toTypedArray()) { _, i ->
                val ch = full.chapters[i]
                val text = LianshiNovelStore.readChapter(this, full.id, ch.id).trim()
                if (text.isEmpty()) {
                    toast("这一章还没正文，先去写小说写一点，或者直接在框里自己输入一段文字")
                    return@setItems
                }
                sourceEdit.setText(text)
                sourceLabel = "《${full.title}》${ch.title}"
                toast("已带入：${sourceLabel}（${LianshiNovelLogic.wordCount(text)} 字）")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun startDecompose() {
        if (busy) return
        val src = sourceEdit.text.toString().trim()
        if (src.length < 20) {
            toast("素材太短了，至少自己输入或选一段二三十字以上的文字")
            return
        }
        val model = LianshiNovelAiUi.needModel(this) ?: return
        val style = LianshiVisualLogic.style(styleId)
        val isShot = kind == LianshiVisualLogic.TYPE_SHOT
        busy = true
        goBtn.isEnabled = false
        goBtn.alpha = 0.6f
        goBtn.text = if (isShot) "AI 正在拆镜头…" else "AI 正在拆分格…"
        statusText.text = "AI 正在读故事、拆${if (isShot) "镜头" else "分格"}，大约十几秒…"
        val label = sourceLabel
        async(work = {
            val raw = LianshiBrainApi.ask(
                model,
                if (isShot) LianshiVisualLogic.shotSystem() else LianshiVisualLogic.comicSystem(),
                emptyList(),
                if (isShot) LianshiVisualLogic.buildShotDecomposePrompt(
                    src, style, 10, LianshiVisualStore.visualPromptOf(this, LianshiVisualLogic.P_SHOT_DECOMPOSE)
                ) else LianshiVisualLogic.decomposePanelsPrompt(src, style),
                maxTokens = 2600
            )
            val charsRaw = runCatching {
                val cp = if (isShot) LianshiVisualLogic.buildShotCharsPrompt(
                    src, LianshiVisualStore.visualPromptOf(this, LianshiVisualLogic.P_SHOT_CHARS)
                ) else LianshiVisualLogic.charsPrompt(src)
                LianshiBrainApi.ask(
                    model, LianshiVisualLogic.comicSystem(), emptyList(),
                    cp, maxTokens = 900
                )
            }.getOrDefault("")
            raw to charsRaw
        }) { res, err ->
            busy = false
            goBtn.isEnabled = true
            goBtn.alpha = 1f
            goBtn.text = if (isShot) "AI 拆成视频镜头表" else "AI 拆成漫画分格"
            if (err != null) {
                statusText.text = "拆解失败：${LianshiVisualUi.friendly(err)}\n可以再点一次。"
                return@async
            }
            val pair = res ?: return@async
            val raw = pair.first
            val chars = LianshiVisualLogic.parseCharacters(pair.second).joinToString("\n")
            val title = LianshiVisualLogic.suggestTitle(kind, label, src)
            if (isShot) {
                val shots = LianshiVisualLogic.parseShotsFromAi(raw)
                if (shots.isEmpty()) {
                    statusText.text = "AI 没按格式回镜头表，再点一次试试（或换个更听话的文字模型）。"
                    return@async
                }
                val p = LianshiVisualStore.create(this, LianshiVisualLogic.TYPE_SHOT, title, src, styleId, chars, shots = shots)
                startActivity(Intent(this, LianshiStoryboardEditActivity::class.java).apply {
                    putExtra(LianshiVisualListActivity.EXTRA_ID, p.id)
                })
                finish()
            } else {
                val panels = LianshiVisualLogic.parsePanelsFromAi(raw)
                if (panels.isEmpty()) {
                    statusText.text = "AI 没按格式回分格，再点一次试试（或换个更听话的文字模型）。"
                    return@async
                }
                val p = LianshiVisualStore.create(this, LianshiVisualLogic.TYPE_COMIC, title, src, styleId, chars, panels = panels)
                startActivity(Intent(this, LianshiComicEditActivity::class.java).apply {
                    putExtra(LianshiVisualListActivity.EXTRA_ID, p.id)
                })
                finish()
            }
        }
    }
}
