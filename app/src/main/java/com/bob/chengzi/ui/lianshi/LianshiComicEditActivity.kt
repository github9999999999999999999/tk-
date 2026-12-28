package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.ink
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import java.io.ByteArrayOutputStream

/**
 * AI漫画编辑页：角色长相卡 + 分格列表（改/重画/删/加）+ 逐格出图（可停、单格重画）
 * + 本地拼成多格漫画页（3–6 格一页，台词填进气泡）→ 进漫画页预览。
 * 图与文字只存本机私有目录；出图走「出图设置」里配的云端模型（按张计费）。
 */
class LianshiComicEditActivity : LianshiToolActivity() {

    private var project: LianshiVisualStore.VisualProject? = null
    private lateinit var charsEdit: EditText
    private lateinit var panelsBox: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var drawBtn: TextView
    private var working = false
    private var stopFlag = false
    private var charBusy = false
    private var rendering = false
    private var runId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(LianshiVisualListActivity.EXTRA_ID).orEmpty()
        val p = LianshiVisualStore.load(this, LianshiVisualLogic.TYPE_COMIC, id)
        if (p == null) {
            toast("找不到这个漫画作品")
            finish()
            return
        }
        project = p
        val list = page("AI漫画", p.title) { finish() }

        list.addView(section("角色长相卡（每格出图都会带上，保同一张脸）"))
        charsEdit = editField("还没有角色卡。点下面「AI 生成角色卡」，或自己写：名字：外貌…", p.chars).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            maxLines = 8
            gravity = Gravity.TOP or Gravity.START
        }
        list.addView(charsEdit)
        val charBtns = hbox(this)
        charBtns.addView(smallBtn("AI 生成角色卡") { aiChars() }, weighted(1f))
        charBtns.addView(smallBtn("保存角色卡") { saveChars(true) }, weighted(1f, dp(8)))
        list.addView(charBtns)

        list.addView(section("分格（点「改」改字，「重画这一格」只重画一格）"))
        panelsBox = vbox(this)
        list.addView(panelsBox)
        list.addView(smallBtn("＋ 加一格") { editPanel(-1) })

        list.addView(section("出图"))
        statusText = tv("", 12.5f, muted).apply {
            setLineSpacing(dp(3).toFloat(), 1.15f)
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }
        list.addView(statusText)
        drawBtn = primaryBtn("全部出图") { onDrawClick() }
        list.addView(drawBtn)
        list.addView(primaryBtn("排版成漫画页") { makePages() })
        list.addView(note(
            "出图按张计费：先出几张看看，不满意单独重画。人物长相以角色卡为准，" +
                "但 AI 偶尔会漂，重画或改角色卡可以改善。拼好的漫画页可以预览、保存到相册。"
        ))
        refreshPanels()
        updateDrawButton()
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

    private fun weighted(w: Float = 1f, leftMargin: Int = 0): LinearLayout.LayoutParams =
        lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            weight = w
            if (leftMargin > 0) this.leftMargin = leftMargin
        }

    private fun refreshPanels() {
        val p = project ?: return
        panelsBox.removeAllViews()
        if (p.panels.isEmpty()) {
            panelsBox.addView(note("还没有分格。点下面「＋ 加一格」手写，或返回重新让 AI 拆。"))
            return
        }
        val style = LianshiVisualLogic.style(p.styleId)
        p.panels.forEachIndexed { idx, panel ->
            val card = vbox(this).apply {
                background = rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
                setPadding(dp(14), dp(12), dp(14), dp(10))
                elevation = dp(2).toFloat()
            }
            val head = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(tv("第 ${idx + 1} 格", 15f, maroon, bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
            head.addView(tv(panel.shot.ifBlank { style.name }, 12f, gold))
            card.addView(head)
            val imgFile = LianshiVisualStore.imageFile(this, LianshiVisualLogic.TYPE_COMIC, p.id, idx)
            if (imgFile.isFile) {
                val bmp = LianshiVisualUi.decodeSampled(imgFile, 900)
                if (bmp != null) {
                    val iv = ImageView(this).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        contentDescription = "第${idx + 1}格预览图"
                        setOnClickListener { showImage(imgFile) }
                    }
                    card.addView(iv, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)).apply {
                        topMargin = dp(8)
                        bottomMargin = dp(8)
                    })
                }
            } else {
                card.addView(tv("（这一格还没出图）", 12f, muted).apply { setPadding(0, dp(6), 0, dp(2)) })
            }
            card.addView(tv(panel.desc, 14.5f, ink).apply {
                setLineSpacing(dp(3).toFloat(), 1.15f)
                setPadding(0, dp(2), 0, dp(4))
            })
            card.addView(tv("出场：${panel.cast.ifBlank { "—" }} · 景别：${panel.shot.ifBlank { "—" }}", 12f, muted))
            if (panel.line.isNotBlank()) {
                card.addView(tv("台词/旁白：${panel.line}", 13f, LianshiUi.accent).apply {
                    setPadding(0, dp(4), 0, 0)
                    setLineSpacing(dp(2).toFloat(), 1.15f)
                })
            }
            val btns = hbox(this).apply { setPadding(0, dp(10), 0, 0) }
            btns.addView(smallBtn("改") { editPanel(idx) }, weighted(1f))
            btns.addView(smallBtn(if (imgFile.isFile) "重画这一格" else "出图") { drawSingle(idx) }, weighted(1f, dp(6)))
            btns.addView(smallBtn("删") { deletePanel(idx) }, weighted(1f, dp(6)))
            card.addView(btns)
            panelsBox.addView(card, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            })
        }
    }

    private fun showImage(file: java.io.File) {
        val bmp = LianshiVisualUi.decodeSampled(file, 1600) ?: return
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val dialog = AlertDialog.Builder(this).setView(iv).create()
        iv.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun fieldLabel(text: String): TextView =
        tv(text, 12.5f, gold, bold = true).apply { setPadding(dp(2), dp(8), 0, dp(2)) }

    private fun editPanel(index: Int) {
        val p = project ?: return
        val cur = p.panels.getOrNull(index)
        val box = vbox(this).apply { setPadding(dp(20), dp(6), dp(20), dp(4)) }
        fun field(hint: String, value: String, multiline: Boolean = false): EditText {
            return EditText(this).apply {
                this.hint = hint
                setText(value)
                textSize = 15f
                setTextColor(ink)
                setSingleLine(false)
                if (multiline) {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    minLines = 2
                    maxLines = 5
                    gravity = Gravity.TOP or Gravity.START
                }
            }
        }
        val descF = field("画面：地点、谁在做什么、表情动作、道具（必填）", cur?.desc.orEmpty(), multiline = true)
        val castF = field("出场角色，多个用顿号隔开（可空）", cur?.cast.orEmpty())
        val lineF = field("台词或旁白（可空；写 旁白：… 会画成旁白框）", cur?.line.orEmpty())
        val shotF = field("景别：远景/全景/中景/近景/特写（可空）", cur?.shot.orEmpty())
        box.addView(fieldLabel("画面（必填）"))
        box.addView(descF)
        box.addView(fieldLabel("出场角色"))
        box.addView(castF)
        box.addView(fieldLabel("台词或旁白"))
        box.addView(lineF)
        box.addView(fieldLabel("景别"))
        box.addView(shotF)
        val scroll = ScrollView(this).apply { addView(box) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (index < 0) "加一格" else "改第 ${index + 1} 格")
            .setView(scroll)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val desc = descF.text.toString().trim()
                if (desc.isEmpty()) {
                    toast("画面不能空着")
                    return@setOnClickListener
                }
                val panel = LianshiVisualLogic.Panel(
                    desc = desc,
                    cast = castF.text.toString().trim(),
                    line = lineF.text.toString().trim(),
                    shot = shotF.text.toString().trim()
                )
                val list = p.panels.toMutableList()
                if (index < 0) list.add(panel) else list[index] = panel
                project = LianshiVisualStore.save(this@LianshiComicEditActivity, p.copy(panels = list))
                dialog.dismiss()
                refreshPanels()
                updateDrawButton()
                toast("已保存")
            }
        }
        dialog.show()
    }

    private fun deletePanel(index: Int) {
        val p = project ?: return
        val oldCount = p.panels.size
        AlertDialog.Builder(this)
            .setTitle("删掉第 ${index + 1} 格？")
            .setMessage("这一格的文字和已经出的图都会删掉。")
            .setPositiveButton("删除") { _, _ ->
                val list = p.panels.toMutableList()
                if (index in list.indices) list.removeAt(index)
                LianshiVisualStore.shiftImagesAfterDelete(this, LianshiVisualLogic.TYPE_COMIC, p.id, index, oldCount)
                project = LianshiVisualStore.save(this, p.copy(panels = list))
                refreshPanels()
                updateDrawButton()
                toast("已删除")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun drawSingle(idx: Int) {
        if (working) {
            toast("正在批量出图，等这一轮结束或先点停止")
            return
        }
        val cfg = LianshiVisualUi.needImageConfig(this) ?: return
        val p = project ?: return
        if (idx !in p.panels.indices) return
        if (LianshiVisualStore.hasImage(this, LianshiVisualLogic.TYPE_COMIC, p.id, idx)) {
            AlertDialog.Builder(this)
                .setTitle("重画第 ${idx + 1} 格？")
                .setMessage("会覆盖这张图，并按张重新计费。")
                .setPositiveButton("重画") { _, _ -> startDraw(cfg, listOf(idx)) }
                .setNegativeButton("取消", null)
                .show()
        } else {
            startDraw(cfg, listOf(idx))
        }
    }

    private fun onDrawClick() {
        if (working) {
            stopFlag = true
            drawBtn.text = "正在停（这张出完就停）"
            return
        }
        val p = project ?: return
        if (p.panels.isEmpty()) {
            toast("还没有分格，先点上面「＋ 加一格」")
            return
        }
        val cfg = LianshiVisualUi.needImageConfig(this) ?: return
        val missing = p.panels.indices.filter { !LianshiVisualStore.hasImage(this, LianshiVisualLogic.TYPE_COMIC, p.id, it) }
        if (missing.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("全部重画？")
                .setMessage("${p.panels.size} 格都已经有图了。全部重画会覆盖旧图，并按张重新计费。")
                .setPositiveButton("全部重画") { _, _ -> startDraw(cfg, p.panels.indices.toList()) }
                .setNegativeButton("取消", null)
                .show()
        } else {
            startDraw(cfg, missing)
        }
    }

    private fun updateDrawButton() {
        val p = project ?: return
        if (working) {
            drawBtn.text = "停止出图"
            drawBtn.isEnabled = true
            drawBtn.alpha = 1f
            return
        }
        val missing = p.panels.indices.count { !LianshiVisualStore.hasImage(this, LianshiVisualLogic.TYPE_COMIC, p.id, it) }
        drawBtn.text = when {
            p.panels.isEmpty() -> "全部出图"
            missing > 0 -> "逐格出图（还差 $missing 格）"
            else -> "全部重画（覆盖已有 ${p.panels.size} 张）"
        }
        drawBtn.isEnabled = true
        drawBtn.alpha = 1f
    }

    private fun startDraw(cfg: LianshiImageLogic.ImageConfig, indices: List<Int>) {
        val cur0 = project ?: return
        saveChars(false)
        val cur = project ?: cur0
        working = true
        stopFlag = false
        val run = ++runId
        drawBtn.text = "停止出图"
        statusText.text = "正在出图 0/${indices.size}…"
        val style = LianshiVisualLogic.style(cur.styleId)
        Thread {
            var done = 0
            var failed = 0
            var lastErr: Exception? = null
            for ((step, idx) in indices.withIndex()) {
                if (stopFlag) break
                val panel = cur.panels.getOrNull(idx) ?: continue
                try {
                    val prompt = LianshiVisualLogic.buildComicPrompt(style, cur.chars, panel)
                    val bytes = LianshiImageApi.generate(cfg, prompt, LianshiImageLogic.Ratio.SQUARE)
                    if (LianshiVisualStore.saveImage(this, LianshiVisualLogic.TYPE_COMIC, cur.id, idx, bytes)) {
                        done++
                    } else {
                        failed++
                        lastErr = IllegalStateException("图片存到手机失败（可能空间满了）")
                    }
                } catch (e: Exception) {
                    failed++
                    lastErr = e
                }
                val progress = "正在出图 ${step + 1}/${indices.size}…（成功 $done，失败 $failed）"
                runOnUiThread { if (run == runId && working) statusText.text = progress }
            }
            runOnUiThread {
                if (run != runId) return@runOnUiThread
                val stopped = stopFlag
                working = false
                stopFlag = false
                updateDrawButton()
                statusText.text = buildString {
                    append(
                        when {
                            stopped -> "已停止（出了 $done 张）"
                            failed > 0 && done == 0 -> "出图失败 $failed 张"
                            else -> "出图结束：成功 $done 张"
                        }
                    )
                    if (failed > 0) append("，失败 $failed 张：").append(LianshiVisualUi.friendly(lastErr))
                }
                if (failed > 0) toast("有 $failed 张没出成功，可点那一格「重画」再试")
                refreshPanels()
            }
        }.start()
    }

    private fun makePages() {
        if (rendering) {
            toast("正在排版，稍等")
            return
        }
        val p = project ?: return
        if (p.panels.isEmpty()) {
            toast("还没有分格")
            return
        }
        val missing = p.panels.indices.count { !LianshiVisualStore.hasImage(this, LianshiVisualLogic.TYPE_COMIC, p.id, it) }
        if (missing > 0) {
            AlertDialog.Builder(this)
                .setTitle("还有 $missing 格没出图")
                .setMessage("照样排版的话，空位会显示「这一格还没出图」。也可以先回去出图再来。")
                .setPositiveButton("照样排版") { _, _ -> buildPages(p) }
                .setNegativeButton("先去出图", null)
                .show()
        } else {
            buildPages(p)
        }
    }

    private fun buildPages(p: LianshiVisualStore.VisualProject) {
        rendering = true
        statusText.text = "正在把 ${p.panels.size} 格拼成漫画页…"
        async(work = {
            val sizes = LianshiVisualLogic.paginate(p.panels.size)
            var start = 0
            val out = ArrayList<ByteArray>()
            for (size in sizes) {
                val bmps = ArrayList<Bitmap?>()
                val lines = ArrayList<String>()
                for (j in 0 until size) {
                    val idx = start + j
                    val f = LianshiVisualStore.imageFile(this, LianshiVisualLogic.TYPE_COMIC, p.id, idx)
                    bmps.add(if (f.isFile) LianshiVisualUi.decodeSampled(f, 1200) else null)
                    lines.add(p.panels.getOrNull(idx)?.line.orEmpty())
                }
                val page = LianshiComicRenderer.renderPage(bmps, lines)
                val bos = ByteArrayOutputStream()
                page.compress(Bitmap.CompressFormat.JPEG, 92, bos)
                out.add(bos.toByteArray())
                page.recycle()
                start += size
            }
            LianshiVisualStore.savePages(this, LianshiVisualLogic.TYPE_COMIC, p.id, out)
        }) { ok, err ->
            rendering = false
            statusText.text = ""
            if (err != null || ok != true) {
                toast("排版失败：${err?.let { LianshiVisualUi.friendly(it) } ?: "存不下图片，可能空间满了"}")
                return@async
            }
            startActivity(Intent(this, LianshiComicPagesActivity::class.java).apply {
                putExtra(LianshiVisualListActivity.EXTRA_ID, p.id)
            })
        }
    }

    private fun aiChars() {
        if (charBusy) return
        val p = project ?: return
        if (p.source.isBlank()) {
            toast("没有素材原文，没法生成角色卡")
            return
        }
        val model = LianshiNovelAiUi.needModel(this) ?: return
        charBusy = true
        toast("AI 正在写角色卡…")
        async(work = {
            LianshiBrainApi.ask(
                model, LianshiVisualLogic.comicSystem(), emptyList(),
                LianshiVisualLogic.charsPrompt(p.source), maxTokens = 900
            )
        }) { raw, err ->
            charBusy = false
            if (err != null) {
                toast("生成失败：${LianshiVisualUi.friendly(err)}")
                return@async
            }
            val list = LianshiVisualLogic.parseCharacters(raw)
            if (list.isEmpty()) {
                toast("AI 没按格式回角色卡，再试一次或自己写一段")
                return@async
            }
            charsEdit.setText(list.joinToString("\n"))
            saveChars(false)
            toast("已生成并保存 ${list.size} 个角色，可以继续改，退出也会自动存")
        }
    }

    private fun saveChars(showToast: Boolean) {
        val p = project ?: return
        if (!::charsEdit.isInitialized) return
        val text = charsEdit.text.toString().trim()
        if (text == p.chars) {
            if (showToast) toast("角色卡没变")
            return
        }
        project = LianshiVisualStore.save(this, p.copy(chars = text))
        if (showToast) toast("已保存角色卡")
    }

    override fun onPause() {
        super.onPause()
        if (!working) saveChars(false)
    }

    override fun onDestroy() {
        runId++
        stopFlag = true
        super.onDestroy()
    }
}
