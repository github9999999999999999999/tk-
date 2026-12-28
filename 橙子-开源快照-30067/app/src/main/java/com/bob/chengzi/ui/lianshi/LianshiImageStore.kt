package com.bob.chengzi.ui.lianshi

import android.content.Context

/**
 * 出图设置的本机存储：存 lianshi_tools prefs（image_cfg 一行：providerId\tbaseUrl\tmodel\tkeyEnc），
 * Key 用和知识大脑同一个 AndroidKeyStore 别名加密，只存本机、不留明文。
 */
object LianshiImageStore {

    private const val PREFS = "lianshi_tools"
    private const val KEY_CFG = "image_cfg"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): LianshiImageLogic.ImageConfig? {
        val raw = prefs(context).getString(KEY_CFG, null) ?: return null
        val p = raw.split('\t')
        if (p.size < 4) return null
        val providerId = p[0].trim().ifEmpty { "custom" }
        val base = p[1].trim().ifEmpty { LianshiImageLogic.provider(providerId)?.baseUrl.orEmpty() }
        val model = p[2].trim()
        val key = LianshiBrainStore.decryptKey(p[3].trim())
        return LianshiImageLogic.ImageConfig(providerId, base, model, key)
    }

    fun save(context: Context, cfg: LianshiImageLogic.ImageConfig) {
        fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
        val raw = listOf(
            cfg.providerId, clean(cfg.baseUrl), clean(cfg.model),
            LianshiBrainStore.encryptKey(cfg.key.trim())
        ).joinToString("\t")
        prefs(context).edit().putString(KEY_CFG, raw).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_CFG).apply()
    }

    /** 知识大脑里如果配过同一家的 Key，可以一键带过来用。 */
    fun brainKeyFor(context: Context, providerId: String): String =
        LianshiBrainStore.loadModels(context).firstOrNull { it.providerId == providerId }?.key.orEmpty()
}
