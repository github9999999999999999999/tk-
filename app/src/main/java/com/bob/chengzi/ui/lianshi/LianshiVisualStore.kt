package com.bob.chengzi.ui.lianshi

import android.content.Context
import java.io.File

/**
 * AI 漫画 / AI 出图 的本机存储：filesDir/visual/<comic|shot>/<作品id>/
 * - meta.txt    作品信息（title/styleId/createdAt/updatedAt）
 * - source.txt  素材原文
 * - chars.txt   角色长相卡
 * - panels.txt / shots.txt  分格或镜头表（一行一条）
 * - img/<序号>.img  每格/每镜的图（原样保存接口返回的图片字节）
 * - pages/page_<n>.jpg  拼好的漫画页（漫画用）
 * 与阅读书架无关；覆盖安装不丢，卸载即清。
 */
object LianshiVisualStore {

    data class VisualProject(
        val id: String,
        val type: String,
        val title: String,
        val styleId: String,
        val source: String = "",
        val chars: String = "",
        val panels: List<LianshiVisualLogic.Panel> = emptyList(),
        val shots: List<LianshiVisualLogic.Shot> = emptyList(),
        val createdAt: Long = 0L,
        val updatedAt: Long = 0L
    )

    private fun safeId(id: String) = id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }

    fun typeDir(context: Context, type: String): File = File(context.filesDir, "visual/${safeId(type)}")

    fun projectDir(context: Context, type: String, id: String): File =
        File(typeDir(context, type), safeId(id))

    private fun imgDir(context: Context, type: String, id: String): File =
        File(projectDir(context, type, id), "img")

    private fun pagesDir(context: Context, type: String, id: String): File =
        File(projectDir(context, type, id), "pages")

    fun list(context: Context, type: String): List<VisualProject> {
        val prefix = if (type == LianshiVisualLogic.TYPE_SHOT) "s" else "c"
        val dirs = typeDir(context, type).listFiles { f -> f.isDirectory && f.name.startsWith(prefix) }
            ?: return emptyList()
        return dirs.mapNotNull { runCatching { load(context, type, it.name) }.getOrNull() }
            .sortedWith(
                compareByDescending<VisualProject> { it.updatedAt }
                    .thenByDescending { it.createdAt }
                    .thenBy { it.id }
            )
    }

    fun load(context: Context, type: String, id: String): VisualProject? {
        val dir = projectDir(context, type, id)
        val meta = File(dir, "meta.txt")
        if (!meta.isFile) return null
        var title = ""
        var styleId = ""
        var createdAt = 0L
        var updatedAt = 0L
        runCatching { meta.readText(Charsets.UTF_8) }.getOrNull()?.lineSequence()?.forEach { line ->
            if (line.isEmpty()) return@forEach
            val i = line.indexOf('\t')
            val k = if (i >= 0) line.substring(0, i) else line
            val v = if (i >= 0) line.substring(i + 1) else ""
            when (k) {
                "title" -> title = v.trim()
                "styleId" -> styleId = v.trim()
                "createdAt" -> createdAt = v.trim().toLongOrNull() ?: 0L
                "updatedAt" -> updatedAt = v.trim().toLongOrNull() ?: 0L
            }
        }
        if (title.isEmpty()) title = "未命名"
        val source = runCatching { File(dir, "source.txt").readText(Charsets.UTF_8) }.getOrDefault("")
        val chars = runCatching { File(dir, "chars.txt").readText(Charsets.UTF_8) }.getOrDefault("").trim()
        val panels = LianshiVisualLogic.parsePanels(
            runCatching { File(dir, "panels.txt").readText(Charsets.UTF_8) }.getOrNull()
        )
        val shots = LianshiVisualLogic.parseShots(
            runCatching { File(dir, "shots.txt").readText(Charsets.UTF_8) }.getOrNull()
        )
        return VisualProject(
            id = safeId(id), type = type, title = title, styleId = styleId,
            source = source, chars = chars, panels = panels, shots = shots,
            createdAt = createdAt, updatedAt = updatedAt
        )
    }

    private fun nextId(context: Context, type: String): String {
        val prefix = if (type == LianshiVisualLogic.TYPE_SHOT) "s" else "c"
        val existing = typeDir(context, type).listFiles()?.map { it.name }.orEmpty()
        var max = 0
        for (n in existing) {
            val m = Regex("^$prefix(\\d+)$").find(n) ?: continue
            max = maxOf(max, m.groupValues[1].toIntOrNull() ?: 0)
        }
        var n = max + 1
        while (existing.contains("$prefix$n")) n++
        return "$prefix$n"
    }

    fun create(
        context: Context,
        type: String,
        title: String,
        source: String,
        styleId: String,
        chars: String,
        panels: List<LianshiVisualLogic.Panel> = emptyList(),
        shots: List<LianshiVisualLogic.Shot> = emptyList()
    ): VisualProject {
        val now = System.currentTimeMillis()
        val id = nextId(context, type)
        val p = VisualProject(
            id = id, type = type, title = title.trim().ifEmpty { "未命名" },
            styleId = styleId, source = source, chars = chars.trim(),
            panels = panels, shots = shots, createdAt = now, updatedAt = now
        )
        projectDir(context, type, id).mkdirs()
        return save(context, p, touch = false)
    }

    fun save(context: Context, p: VisualProject, touch: Boolean = true): VisualProject {
        val n = if (touch) p.copy(updatedAt = System.currentTimeMillis()) else p
        val dir = projectDir(context, n.type, n.id)
        dir.mkdirs()
        fun clean(s: String) = s.replace('\t', ' ').replace(Regex("[\\r\\n]+"), " ").trim()
        val meta = buildString {
            append("title\t").append(clean(n.title)).append('\n')
            append("styleId\t").append(clean(n.styleId)).append('\n')
            append("createdAt\t").append(n.createdAt).append('\n')
            append("updatedAt\t").append(n.updatedAt).append('\n')
        }
        File(dir, "meta.txt").writeText(meta, Charsets.UTF_8)
        File(dir, "source.txt").writeText(n.source, Charsets.UTF_8)
        File(dir, "chars.txt").writeText(n.chars, Charsets.UTF_8)
        if (n.type == LianshiVisualLogic.TYPE_SHOT) {
            File(dir, "shots.txt").writeText(LianshiVisualLogic.encodeShots(n.shots), Charsets.UTF_8)
        } else {
            File(dir, "panels.txt").writeText(LianshiVisualLogic.encodePanels(n.panels), Charsets.UTF_8)
        }
        return n
    }

    fun rename(context: Context, type: String, id: String, newTitle: String): Boolean {
        val p = load(context, type, id) ?: return false
        val t = newTitle.trim()
        if (t.isEmpty()) return false
        save(context, p.copy(title = t))
        return true
    }

    fun delete(context: Context, type: String, id: String): Boolean {
        val dir = projectDir(context, type, id)
        if (!dir.exists()) return false
        return dir.deleteRecursively()
    }

    // ---------- 单格 / 单镜图片 ----------

    fun imageFile(context: Context, type: String, id: String, index: Int): File =
        File(imgDir(context, type, id), "$index.img")

    fun hasImage(context: Context, type: String, id: String, index: Int): Boolean =
        imageFile(context, type, id, index).isFile

    fun saveImage(context: Context, type: String, id: String, index: Int, bytes: ByteArray): Boolean =
        try {
            val d = imgDir(context, type, id)
            d.mkdirs()
            imageFile(context, type, id, index).writeBytes(bytes)
            true
        } catch (_: Exception) {
            false
        }

    fun deleteImage(context: Context, type: String, id: String, index: Int) {
        runCatching { imageFile(context, type, id, index).delete() }
    }

    /** 删掉第 deletedIndex 格后，把后面格子的图往前挪，最后一张删掉。 */
    fun shiftImagesAfterDelete(context: Context, type: String, id: String, deletedIndex: Int, oldCount: Int) {
        for (i in deletedIndex until oldCount - 1) {
            val from = imageFile(context, type, id, i + 1)
            val to = imageFile(context, type, id, i)
            runCatching {
                if (from.isFile) {
                    if (to.exists()) to.delete()
                    from.renameTo(to)
                } else if (to.exists()) {
                    to.delete()
                }
            }
        }
        deleteImage(context, type, id, oldCount - 1)
    }

    // ---------- 漫画页 ----------

    fun pageFiles(context: Context, type: String, id: String): List<File> =
        pagesDir(context, type, id)
            .listFiles { f -> f.isFile && f.name.startsWith("page_") && f.name.endsWith(".jpg") }
            ?.sortedBy { it.name } ?: emptyList()

    fun savePages(context: Context, type: String, id: String, pages: List<ByteArray>): Boolean {
        return try {
            val d = pagesDir(context, type, id)
            if (d.exists()) d.listFiles()?.forEach { it.delete() }
            d.mkdirs()
            pages.forEachIndexed { i, b ->
                val name = "page_" + (i + 1).toString().padStart(2, '0') + ".jpg"
                File(d, name).writeBytes(b)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearPages(context: Context, type: String, id: String) {
        runCatching { pagesDir(context, type, id).listFiles()?.forEach { it.delete() } }
    }

    // ---------- 视频分镜提示词（全局，可改、可恢复默认、留上一版） ----------

    private const val PREFS = "lianshi_tools"
    private const val KEY_PROMPTS = "visual_prompts"
    private const val KEY_PROMPTS_PREV = "visual_prompts_prev"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun encodePromptMap(map: Map<String, String>): String = buildString {
        for (k in LianshiVisualLogic.SHOT_PROMPT_KEYS) {
            val v = map[k]?.trim().orEmpty()
            if (v.isEmpty()) continue
            append(LianshiNovelLogic.esc(k)).append('\t').append(LianshiNovelLogic.esc(v)).append('\n')
        }
    }

    private fun decodePromptMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            val i = line.indexOf('\t')
            if (i <= 0) continue
            val k = LianshiNovelLogic.unesc(line.substring(0, i)).trim()
            val v = LianshiNovelLogic.unesc(line.substring(i + 1)).trim()
            if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
        }
        return out
    }

    fun readVisualPrompts(context: Context): Map<String, String> =
        decodePromptMap(prefs(context).getString(KEY_PROMPTS, null))

    fun saveVisualPrompts(context: Context, map: Map<String, String>, backupPrev: Boolean = true) {
        val p = prefs(context)
        val old = p.getString(KEY_PROMPTS, null)
        val ed = p.edit()
        if (backupPrev && old != null) ed.putString(KEY_PROMPTS_PREV, old)
        ed.putString(KEY_PROMPTS, encodePromptMap(map)).apply()
    }

    fun hasVisualPromptsPrev(context: Context): Boolean = prefs(context).contains(KEY_PROMPTS_PREV)

    fun restoreVisualPromptsPrev(context: Context): Boolean {
        val p = prefs(context)
        val prev = p.getString(KEY_PROMPTS_PREV, null) ?: return false
        val cur = p.getString(KEY_PROMPTS, null) ?: ""
        p.edit().putString(KEY_PROMPTS, prev).putString(KEY_PROMPTS_PREV, cur).apply()
        return true
    }

    fun visualPromptOf(context: Context, key: String): String {
        val custom = readVisualPrompts(context)[key]
        return custom?.takeIf { it.isNotBlank() } ?: LianshiVisualLogic.defaultShotPrompt(key)
    }
}
