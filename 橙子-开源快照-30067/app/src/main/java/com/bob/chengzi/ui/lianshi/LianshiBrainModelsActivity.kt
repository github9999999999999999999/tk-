package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox

/**
 * 模型配置页：可同时存多套模型（不同厂商、或同一厂商多套 Key），
 * 点卡片设为当前使用；Key 用 AndroidKeyStore AES/GCM 加密只存本机，
 * 列表只显示后 4 位；覆盖安装更新不丢。
 * 预设 DeepSeek / 通义千问 / Kimi / 智谱 / 豆包 / MiniMax / 硅基流动 /
 * OpenRouter / OpenAI / Gemini / Claude / Ollama 本机 / 自定义 OpenAI 兼容。
 */
class LianshiBrainModelsActivity : LianshiToolActivity() {

    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val list = page("模型配置", "Key 只存本机加密 · 覆盖更新不丢 · 点卡片设为当前") { finish() }
        list.addView(primaryBtn("＋ 添加模型配置") { chooseProvider() })
        listBox = vbox(this)
        list.addView(
            listBox,
            lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        list.addView(note(
            "内置预设：${LianshiBrainLogic.providers.joinToString("、") { it.name }}。\n" +
                "Key 到各厂商官网自己申请；APP 不内置、不借用任何 Key，也不会把 Key 发到别处。"
        ))
        refresh()
    }

    private fun refresh() {
        val models = LianshiBrainStore.loadModels(this)
        val activeId = LianshiBrainStore.currentModel(this)?.id
        listBox.removeAllViews()
        if (models.isEmpty()) {
            listBox.addView(note("还没配模型。点上面「＋ 添加模型配置」→ 选厂商 → 粘贴官网申请的 Key，保存后回知识大脑就能问。"))
            return
        }
        for (m in models) {
            val isActive = m.id == activeId
            val desc = buildString {
                if (isActive) append("★ 当前使用\n")
                append(m.providerName).append(" · ").append(m.model.ifBlank { "（未填模型名）" })
                append("\nKey ").append(m.keyTail.ifEmpty { "（未填）" }).append(" · 只存本机加密")
            }
            val c = card(m.label, desc) {
                if (!isActive) {
                    LianshiBrainStore.setActiveModel(this, m.id)
                    toast("已切换到「${m.label}」")
                    refresh()
                }
            }
            val btns = hbox(this).apply { setPadding(0, dp(10), 0, 0) }
            btns.addView(actionBtn("编辑") { edit(m) })
            if (!isActive) btns.addView(actionBtn("设为当前", dp(22)) {
                LianshiBrainStore.setActiveModel(this@LianshiBrainModelsActivity, m.id)
                toast("已切换到「${m.label}」")
                refresh()
            })
            btns.addView(actionBtn("删除", if (isActive) 0 else dp(22)) { confirmDelete(m) })
            c.addView(btns)
            listBox.addView(c)
        }
    }

    private fun actionBtn(text: String, leftPad: Int = 0, onClick: () -> Unit): TextView =
        tv(text, 13f, maroon, bold = true).apply {
            setPadding(leftPad, dp(4), dp(4), dp(4))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun edit(m: LianshiBrainStore.ModelWithKey) {
        val provider = LianshiBrainLogic.provider(m.providerId)
            ?: LianshiBrainLogic.provider("custom")!!
        showForm(provider, m)
    }

    private fun confirmDelete(m: LianshiBrainStore.ModelWithKey) {
        AlertDialog.Builder(this)
            .setTitle("删除模型配置？")
            .setMessage("删除「${m.label}」和它在这台手机里加密保存的 Key，不影响别的东西。")
            .setPositiveButton("删除") { _, _ ->
                LianshiBrainStore.deleteModel(this, m.id)
                toast("已删除")
                refresh()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun chooseProvider() {
        val providers = LianshiBrainLogic.providers
        val names = providers.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("选模型厂商 / 接口")
            .setItems(names) { _, i -> showForm(providers[i], null) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showForm(provider: LianshiBrainLogic.Provider, existing: LianshiBrainStore.ModelWithKey?) {
        val box = vbox(this).apply { setPadding(dp(20), dp(10), dp(20), dp(4)) }
        fun field(hint: String, value: String): EditText = EditText(this).apply {
            this.hint = hint
            setText(value)
            textSize = 15f
            setSingleLine(false)
        }
        val labelF = field("备注名（好区分多套 Key）", existing?.label ?: provider.name)
        val baseF = field(
            if (provider.baseUrl.isNotBlank()) "Base URL（如 ${provider.baseUrl}）" else "Base URL（如 https://xxx/v1）",
            existing?.baseUrl ?: provider.baseUrl
        )
        val modelF = field(
            if (provider.modelHints.isNotEmpty()) "模型名（如 ${provider.modelHints.first()}）" else "模型名（按官网写）",
            existing?.model ?: provider.defaultModel
        )
        val keyF = field(
            if (existing != null) "API Key（留空 = 不改原来的 Key）" else "API Key（只存本机加密）",
            ""
        ).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        box.addView(tv(provider.name, 15f, maroon, bold = true))
        if (provider.note.isNotBlank()) {
            box.addView(tv(provider.note, 12.5f, muted).apply {
                setPadding(0, dp(4), 0, dp(6))
                setLineSpacing(dp(2).toFloat(), 1.2f)
            })
        }
        box.addView(fieldLabel("备注名")); box.addView(labelF)
        box.addView(fieldLabel("接口地址（Base URL）")); box.addView(baseF)
        box.addView(fieldLabel("模型名")); box.addView(modelF)
        box.addView(fieldLabel("API Key")); box.addView(keyF)
        if (existing != null && existing.keyTail.isNotEmpty()) {
            box.addView(tv("当前 Key：${existing.keyTail}（不填就继续用）", 12f, muted).apply {
                setPadding(0, dp(2), 0, 0)
            })
        }
        if (provider.keyPage.isNotBlank()) {
            box.addView(tv("点这里去官网申请 Key：${provider.keyPage}", 12f, muted).apply {
                setPadding(0, dp(6), 0, 0)
                isClickable = true
                setOnClickListener {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(provider.keyPage)))
                    }
                }
            })
        }
        val scroll = ScrollView(this).apply { addView(box) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "添加模型配置" else "编辑模型配置")
            .setView(scroll)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val base = baseF.text.toString().trim()
                val model = modelF.text.toString().trim()
                val key = keyF.text.toString().trim()
                if (!base.startsWith("http://") && !base.startsWith("https://")) {
                    toast("Base URL 要以 http:// 或 https:// 开头")
                    return@setOnClickListener
                }
                if (model.isEmpty()) {
                    toast("模型名不能空")
                    return@setOnClickListener
                }
                if (existing == null && LianshiBrainLogic.keyRequired(provider.id) && key.isEmpty()) {
                    toast("请填 API Key（点上面的官网地址申请）")
                    return@setOnClickListener
                }
                if (existing == null) {
                    val added = LianshiBrainStore.addModel(
                        this, provider.id, labelF.text.toString(), base, model, key
                    )
                    toast("已添加「${added.label}」")
                } else {
                    LianshiBrainStore.updateModel(
                        this, existing.id, labelF.text.toString(), base, model,
                        if (key.isEmpty()) null else key
                    )
                    toast("已保存")
                }
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun fieldLabel(text: String): TextView =
        tv(text, 12.5f, gold, bold = true).apply { setPadding(0, dp(8), 0, dp(2)) }
}
