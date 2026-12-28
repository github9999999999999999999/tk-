package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 出图设置：AI 漫画 / AI 出图 用哪个云端出图模型。
 * 与知识大脑的「文字模型」分开：文字拆解照旧用知识大脑；这里只管画图。
 * 选厂商 → Base URL / 模型名 / Key（与知识大脑同一套本机加密）→ 保存 → 可测试出图。
 */
class LianshiImageSettingsActivity : LianshiToolActivity() {

    private var providerId = "openai"
    private var existingKey = ""
    private lateinit var providerBtn: TextView
    private lateinit var providerNote: TextView
    private lateinit var baseEdit: EditText
    private lateinit var modelEdit: EditText
    private lateinit var keyEdit: EditText
    private lateinit var keyHint: TextView
    private lateinit var brainKeyBtn: TextView
    private lateinit var testStatus: TextView
    private lateinit var testBox: LinearLayout
    private lateinit var testBtn: TextView
    private var testing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = LianshiImageStore.load(this)
        providerId = saved?.providerId?.takeIf { LianshiImageLogic.provider(it) != null } ?: "openai"
        existingKey = saved?.key.orEmpty()
        val preset = LianshiImageLogic.provider(providerId) ?: LianshiImageLogic.provider("openai")!!
        val initBase = saved?.baseUrl?.takeIf { it.isNotBlank() } ?: preset.baseUrl
        val initModel = saved?.model?.takeIf { it.isNotBlank() } ?: preset.defaultModel

        val list = page("出图设置", "AI 漫画 / AI 出图 的画图模型 · 云端按张计费") { finish() }
        list.addView(note(
            "文字拆解还是用「知识大脑」里配好的文字模型；这里只配「画图」用的模型。" +
                "出图按张收费，先小范围试，别一上来批量出太多。"
        ))

        list.addView(fieldLabel("① 选一家出图接口"))
        providerBtn = tv(preset.name, 15.5f, maroon, bold = true).apply {
            background = rounded(Color.rgb(255, 253, 247), 14, goldLight, 1)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            isClickable = true
            isFocusable = true
            contentDescription = "选择出图厂商"
            setOnClickListener { chooseProvider() }
        }
        list.addView(providerBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
        providerNote = tv(preset.note, 12.5f, muted).apply {
            setLineSpacing(dp(3).toFloat(), 1.15f)
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        list.addView(providerNote)

        list.addView(fieldLabel("② 接口地址（Base URL）"))
        baseEdit = editField("如 https://api.openai.com/v1", initBase)
        list.addView(baseEdit)

        list.addView(fieldLabel("③ 模型名"))
        modelEdit = editField("如 gpt-image-1", initModel)
        list.addView(modelEdit)

        list.addView(fieldLabel("④ API Key"))
        keyEdit = editField("粘贴出图模型的 API Key（只存本机加密）", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        list.addView(keyEdit)
        keyHint = tv(keyHintText(), 12f, muted).apply { setPadding(dp(4), 0, dp(4), dp(6)) }
        list.addView(keyHint)

        brainKeyBtn = smallAction("") {
            val k = LianshiImageStore.brainKeyFor(this, providerId)
            if (k.isBlank()) {
                toast("知识大脑里没有这家的 Key，手动粘贴即可")
                return@smallAction
            }
            existingKey = k
            keyEdit.setText("")
            keyHint.text = keyHintText()
            toast("已带入知识大脑里这家的 Key（点「保存」才生效）")
        }
        list.addView(brainKeyBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })
        updateBrainKeyBtn()

        list.addView(primaryBtn("保存") {
            if (save()) toast("已保存出图设置")
        })
        testBtn = smallAction("测试出图（会花一张的钱）") { doTest() }
        list.addView(testBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        testStatus = tv("", 12.5f, muted).apply { setPadding(dp(4), dp(8), dp(4), dp(4)) }
        list.addView(testStatus)
        testBox = vbox(this)
        list.addView(testBox)
        list.addView(note(
            "各家 Key 到官网自己申请：OpenAI 官方、Google AI Studio、火山方舟、硅基流动、智谱、阿里百炼。" +
                "Key 只发到你自己填的接口，App 不内置、不中转、不记录。"
        ))
    }

    private fun fieldLabel(text: String): TextView =
        tv(text, 12.5f, gold, bold = true).apply { setPadding(dp(4), dp(10), 0, dp(4)) }

    private fun smallAction(text: String, onClick: () -> Unit): TextView =
        tv(text, 13.5f, maroon, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(255, 253, 247), 12, goldLight, 1)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            isClickable = true
            isFocusable = true
            contentDescription = text
            setOnClickListener { onClick() }
        }

    private fun keyHintText(): String {
        if (existingKey.isBlank()) return "现在还没存 Key"
        val tail = if (existingKey.length <= 4) "****" else "****" + existingKey.takeLast(4)
        return "当前已存 Key（尾号 $tail）；这里留空 = 不改原来的 Key"
    }

    private fun updateBrainKeyBtn() {
        val k = LianshiImageStore.brainKeyFor(this, providerId)
        if (k.isNotBlank()) {
            val tail = if (k.length <= 4) "****" else "****" + k.takeLast(4)
            brainKeyBtn.text = "用知识大脑里同家的 Key（$tail）"
            brainKeyBtn.isEnabled = true
            brainKeyBtn.alpha = 1f
        } else {
            brainKeyBtn.text = "知识大脑里没有这家的 Key，手动粘贴即可"
            brainKeyBtn.isEnabled = false
            brainKeyBtn.alpha = 0.5f
        }
    }

    private fun chooseProvider() {
        val providers = LianshiImageLogic.providers
        AlertDialog.Builder(this)
            .setTitle("选出图厂商 / 接口")
            .setItems(providers.map { it.name }.toTypedArray()) { _, i -> applyProvider(providers[i].id) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun applyProvider(id: String) {
        val p = LianshiImageLogic.provider(id) ?: return
        providerId = id
        providerBtn.text = p.name
        providerNote.text = p.note
        baseEdit.setText(p.baseUrl)
        modelEdit.setText(p.defaultModel)
        existingKey = LianshiImageStore.load(this)?.takeIf { it.providerId == id }?.key.orEmpty()
        keyEdit.setText("")
        keyHint.text = keyHintText()
        updateBrainKeyBtn()
        toast("已切成「${p.name}」，Base URL 和模型名填了默认值，可自己改")
    }

    private fun save(): Boolean {
        val base = baseEdit.text.toString().trim()
        val model = modelEdit.text.toString().trim()
        val typed = keyEdit.text.toString().trim()
        val key = if (typed.isNotEmpty()) typed else existingKey
        val cfg = LianshiImageLogic.ImageConfig(providerId, base, model, key)
        val err = LianshiImageLogic.validate(cfg)
        if (err != null) {
            toast(err)
            return false
        }
        LianshiImageStore.save(this, cfg)
        existingKey = key
        keyEdit.setText("")
        keyHint.text = keyHintText()
        return true
    }

    private fun doTest() {
        if (testing) return
        if (!save()) return
        val cfg = LianshiImageStore.load(this) ?: return
        testing = true
        testBtn.isEnabled = false
        testBtn.alpha = 0.5f
        testStatus.text = "正在测试出图…（可能要 10–60 秒，别退出）"
        val t0 = System.currentTimeMillis()
        async(work = {
            LianshiImageApi.generate(
                cfg,
                "一只戴着小佛珠的橘猫端坐在蒲团上，暖色纸背景，简洁可爱插画",
                LianshiImageLogic.Ratio.SQUARE
            )
        }) { bytes, err ->
            testing = false
            testBtn.isEnabled = true
            testBtn.alpha = 1f
            if (err != null) {
                testStatus.text = "测试失败：${LianshiVisualUi.friendly(err)}"
                return@async
            }
            val bmp = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
            if (bmp == null) {
                testStatus.text = "测试失败：接口返回的不是图片（检查是不是出图模型）"
                return@async
            }
            val sec = (System.currentTimeMillis() - t0) / 1000
            testStatus.text = "测试成功，用时约 ${sec} 秒。这张只用于测试，会按张计费。"
            testBox.removeAllViews()
            testBox.addView(ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(240)).apply { topMargin = dp(6); bottomMargin = dp(10) })
        }
    }
}
