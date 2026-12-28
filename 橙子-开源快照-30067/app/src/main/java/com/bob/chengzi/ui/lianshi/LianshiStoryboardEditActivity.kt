package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import com.bob.chengzi.ui.lianshi.LianshiVisualLogic.TYPE_SHOT

/**
 * AI出图（视频分镜）编辑页：角色长相卡 + 镜头表（镜号/景别/运镜/时长/画面/台词）
 * + 逐镜出 16:9 图（可停、单镜重画）+ 每镜提示词可复制 + 全部图片保存到相册。
 * 提示词含画风 + 角色卡 + 这一镜画面，复制去图生视频或别家出图直接用。
 */
class LianshiStoryboardEditActivity : LianshiToolActivity() {

    private var project: LianshiVisualStore.VisualProject? = null
    private lateinit var charsEdit: EditText
    private lateinit var shotsBox: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var drawBtn: TextView
    private var working = false
    private var stopFlag = false
    private var charBusy = false
    private var saving = false
    private var runId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(LianshiVisualListActivity.EXTRA_ID).orEmpty()
        val p = LianshiVisualStore.load(this, TYPE_SHOT, id)
        if (p == null) {
            toast("找不到这个分镜作品")
            finish()
            return
        }
        project = p
        val list = page("AI出图", p.title) { finish() }

        list.addView(section("角色长相卡（每镜出图都会带上，保同一张脸）"))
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
        list.addView(smallBtn("改提示词（拆镜 / 首帧 / 视频动作 / 角色卡）") {
            startActivity(android.content.Intent(this, LianshiVisualPromptsActivity::class.java))
        })

        list.addView(section("镜头表（一镜一张 16:9 首帧图，用来做图生视频）"))
        shotsBox = vbox(this)
        list.addView(shotsBox)
        list.addView(smallBtn("＋ 加一镜") { editShot(-1) })

        list.addView(section("出图"))
        statusText = tv("", 12.5f, muted).apply {
            setLineSpacing(dp(3).toFloat(), 1.15f)
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }
        list.addView(statusText)
        drawBtn = primaryBtn("全部出图") { onDrawClick() }
        list.addView(drawBtn)
        list.addView(smallBtn("保存全部图片到相册") { saveAllToGallery() })
        list.addView(note(
            "出图按张计费：先出几张看看，不满意单独重画。每张图下面的「复制首帧提示词」带画风+角色卡+构图要求；" +
                "「复制视频提示词」是这一镜的图生视频动作提示词。本页只出首帧图和提示词，图生视频请复制去视频工具做。"
        ))
        refreshShots()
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

    private fun refreshShots() {
        val p = project ?: return
        shotsBox.removeAllViews()
        if (p.shots.isEmpty()) {
            shotsBox.addView(note("还没有镜头。点下面「＋ 加一镜」手写，或返回重新让 AI 拆。"))
            return
        }
        val style = LianshiVisualLogic.style(p.styleId)
        p.shots.forEachIndexed { idx, shot ->
            val card = vbox(this).apply {
                background = rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
                setPadding(dp(14), dp(12), dp(14), dp(10))
                elevation = dp(2).toFloat()
            }
            val head = hbox(this).apply { gravity = Gravity.CENTER_VERTICAL }
            head.addView(
                tv("第 ${idx + 1} 镜", 15f, maroon, bold = true),
                lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f }
            )
            head.addView(tv("${shot.shot} · ${shot.duration} 秒", 12f, gold))
            card.addView(head)
            addShotImage(card, p, idx, shot)
            shotsBox.addView(card, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(12)
            })
        }
    }

    private fun addShotImage(card: LinearLayout, p: LianshiVisualStore.VisualProject, idx: Int, shot: LianshiVisualLogic.Shot) {
        val style = LianshiVisualLogic.style(p.styleId)
        val imgFile = LianshiVisualStore.imageFile(this, TYPE_SHOT, p.id, idx)
        if (imgFile.isFile) {
            val bmp = LianshiVisualUi.decodeSampled(imgFile, 1200)
            if (bmp != null) {
                val iv = ImageView(this).apply {
                    setImageBitmap(bmp)
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = "第${idx + 1}镜预览图"
                    setOnClickListener { showImage(imgFile) }
                }
                card.addView(iv, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(8)
                    bottomMargin = dp(8)
                })
            }
        } else {
            card.addView(tv("（这一镜还没出图）", 12f, muted).apply { setPadding(0, dp(6), 0, dp(2)) })
        }
        card.addView(tv(shot.desc, 14.5f, ink).apply {
            setLineSpacing(dp(3).toFloat(), 1.15f)
            setPadding(0, dp(2), 0, dp(4))
        })
        card.addView(tv("运镜：${shot.move.ifBlank { "—" }} · 画风：${style.name}", 12f, muted))
        if (shot.line.isNotBlank()) {
            card.addView(tv("台词/旁白：${shot.line}", 13f, LianshiUi.accent).apply {
                setPadding(0, dp(4), 0, 0)
                setLineSpacing(dp(2).toFloat(), 1.15f)
            })
        }
        val row1 = hbox(this).apply { setPadding(0, dp(10), 0, 0) }
        row1.addView(smallBtn(if (imgFile.isFile) "重画这一镜" else "出图") { drawSingle(idx) }, weighted(1f))
        row1.addView(smallBtn("复制首帧提示词") { copyPrompt(idx) }, weighted(1f, dp(6)))
        card.addView(row1)
        val row2 = hbox(this).apply { setPadding(0, dp(0), 0, 0) }
        row2.addView(smallBtn("复制视频提示词") { copyVideoPrompt(idx) }, weighted(1f))
        row2.addView(smallBtn("改") { editShot(idx) }, weighted(1f, dp(6)))
        row2.addView(smallBtn("删") { deleteShot(idx) }, weighted(1f, dp(6)))
        card.addView(row2)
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

    private fun editShot(index: Int) {
        val p = project ?: return
        val cur = p.shots.getOrNull(index)
        val box = vbox(this).apply { setPadding(dp(20), dp(6), dp(20), dp(4)) }
        fun field(hint: String, value: String, multiline: Boolean = false): EditText =
            EditText(this).apply {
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
        val shotF = field("景别：远景/全景/中景/近景/特写", cur?.shot ?: "中景")
        val moveF = field("运镜：固定镜头/缓推/缓拉/横移/跟拍…", cur?.move ?: "固定镜头")
        val durF = field("时长（秒，1–30）", cur?.duration ?: "4")
        val descF = field("画面：这一镜最关键的首帧（必填）", cur?.desc.orEmpty(), multiline = true)
        val lineF = field("台词或旁白（可空）", cur?.line.orEmpty())
        box.addView(fieldLabel("景别"))
        box.addView(shotF)
        box.addView(fieldLabel("运镜"))
        box.addView(moveF)
        box.addView(fieldLabel("时长（秒）"))
        box.addView(durF)
        box.addView(fieldLabel("画面（必填）"))
        box.addView(descF)
        box.addView(fieldLabel("台词或旁白"))
        box.addView(lineF)
        val scroll = ScrollView(this).apply { addView(box) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (index < 0) "加一镜" else "改第 ${index + 1} 镜")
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
                val shot = LianshiVisualLogic.Shot(
                    shot = shotF.text.toString().trim().ifEmpty { "中景" },
                    move = moveF.text.toString().trim(),
                    duration = LianshiVisualLogic.normalizeDuration(durF.text.toString()),
                    desc = desc,
                    line = lineF.text.toString().trim()
                )
                val list = p.shots.toMutableList()
                if (index < 0) list.add(shot) else list[index] = shot
                project = LianshiVisualStore.save(this@LianshiStoryboardEditActivity, p.copy(shots = list))
                dialog.dismiss()
                refreshShots()
                updateDrawButton()
                toast("已保存")
            }
        }
        dialog.show()
    }

    private fun deleteShot(index: Int) {
        val p = project ?: return
        val oldCount = p.shots.size
        AlertDialog.Builder(this)
            .setTitle("删掉第 ${index + 1} 镜？")
            .setMessage("这一镜的文字和已经出的图都会删掉。")
            .setPositiveButton("删除") { _, _ ->
                val list = p.shots.toMutableList()
                if (index in list.indices) list.removeAt(index)
                LianshiVisualStore.shiftImagesAfterDelete(this, TYPE_SHOT, p.id, index, oldCount)
                project = LianshiVisualStore.save(this, p.copy(shots = list))
                refreshShots()
                updateDrawButton()
                toast("已删除")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun copyPrompt(index: Int) {
        val p = project ?: return
        val shot = p.shots.getOrNull(index) ?: return
        val prompt = LianshiVisualLogic.buildShotPrompt(
            LianshiVisualLogic.style(p.styleId), p.chars, shot,
            LianshiVisualStore.visualPromptOf(this, LianshiVisualLogic.P_SHOT_FRAME)
        )
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("分镜首帧提示词", prompt))
        toast("首帧提示词已复制（含画风 + 角色卡 + 构图要求）")
    }

    private fun copyVideoPrompt(index: Int) {
        val p = project ?: return
        val shot = p.shots.getOrNull(index) ?: return
        val prompt = LianshiVisualLogic.buildShotVideoPrompt(
            shot, p.chars,
            LianshiVisualStore.visualPromptOf(this, LianshiVisualLogic.P_SHOT_VIDEO)
        )
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("图生视频动作提示词", prompt))
        toast("图生视频动作提示词已复制（带时长、运镜、画面、角色卡）")
    }

    private fun drawSingle(idx: Int) {
        if (working) {
            toast("正在批量出图，等这一轮结束或先点停止")
            return
        }
        val cfg = LianshiVisualUi.needImageConfig(this) ?: return
        val p = project ?: return
        if (idx !in p.shots.indices) return
        if (LianshiVisualStore.hasImage(this, TYPE_SHOT, p.id, idx)) {
            AlertDialog.Builder(this)
                .setTitle("重画第 ${idx + 1} 镜？")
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
        if (p.shots.isEmpty()) {
            toast("还没有镜头，先点上面「＋ 加一镜」")
            return
        }
        val cfg = LianshiVisualUi.needImageConfig(this) ?: return
        val missing = p.shots.indices.filter { !LianshiVisualStore.hasImage(this, TYPE_SHOT, p.id, it) }
        if (missing.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("全部重画？")
                .setMessage("${p.shots.size} 镜都已经有图了。全部重画会覆盖旧图，并按张重新计费。")
                .setPositiveButton("全部重画") { _, _ -> startDraw(cfg, p.shots.indices.toList()) }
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
        val missing = p.shots.indices.count { !LianshiVisualStore.hasImage(this, TYPE_SHOT, p.id, it) }
        drawBtn.text = when {
            p.shots.isEmpty() -> "全部出图"
            missing > 0 -> "逐镜出图（还差 $missing 镜）"
            else -> "全部重画（覆盖已有 ${p.shots.size} 张）"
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
                val shot = cur.shots.getOrNull(idx) ?: continue
                try {
                    val prompt = LianshiVisualLogic.buildShotPrompt(
                        style, cur.chars, shot,
                        LianshiVisualStore.visualPromptOf(this, LianshiVisualLogic.P_SHOT_FRAME)
                    )
                    val bytes = LianshiImageApi.generate(cfg, prompt, LianshiImageLogic.Ratio.LANDSCAPE)
                    if (LianshiVisualStore.saveImage(this, TYPE_SHOT, cur.id, idx, bytes)) {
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
                if (failed > 0) toast("有 $failed 张没出成功，可点那一镜「重画这一镜」再试")
                refreshShots()
            }
        }.start()
    }

    private fun saveAllToGallery() {
        if (saving) {
            toast("正在保存，稍等")
            return
        }
        val p = project ?: return
        val items = p.shots.indices.filter { LianshiVisualStore.hasImage(this, TYPE_SHOT, p.id, it) }
        if (items.isEmpty()) {
            toast("还没有出好的图")
            return
        }
        saving = true
        val base = LianshiVisualLogic.safeFileName(p.title).ifBlank { "分镜" }
        statusText.text = "正在保存 ${items.size} 张到相册…"
        async(work = {
            var ok = 0
            for (i in items) {
                val f = LianshiVisualStore.imageFile(this, TYPE_SHOT, p.id, i)
                val bmp = LianshiVisualUi.decodeSampled(f, 1800) ?: continue
                if (LianshiVisualUi.saveToGallery(this, bmp, "${base}_第${i + 1}镜") != null) ok++
            }
            ok
        }) { ok, err ->
            saving = false
            statusText.text = ""
            if (err != null || ok == null) {
                toast("保存失败：${err?.let { LianshiVisualUi.friendly(it) } ?: "读图出错"}")
            } else {
                toast("已保存 $ok 张到相册（Pictures/Lianshi）")
            }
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
                model, LianshiVisualLogic.shotSystem(), emptyList(),
                LianshiVisualLogic.buildShotCharsPrompt(
                    p.source, LianshiVisualStore.visualPromptOf(this, LianshiVisualLogic.P_SHOT_CHARS)
                ), maxTokens = 900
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

