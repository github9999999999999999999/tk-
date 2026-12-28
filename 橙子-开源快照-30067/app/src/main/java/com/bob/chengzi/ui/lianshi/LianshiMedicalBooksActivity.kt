package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar

/**
 * 本地医书库页：既用于「我的医书」，也用于健康页「读经典 · 学养生」下 4 张卡片
 * 各自的独立本地库（中医经典书目 / 四季养生与日常起居 / 常用穴位 / 经典名方源流）。
 * 文件只存本机私有目录：我的医书用 filesDir/health_books，其余分类用
 * filesDir/health_libs/<分类 id>；元数据分别存 lianshi_tools prefs。
 * 不写入任何阅读数据库；阅读走 LianshiMedicalReaderActivity（橙子自写阅读器），
 * 不进入任何书架、不跳外部包。
 * 兼容旧版 health_books_json：首次进入「我的医书」时把旧记录迁移过来（文件保留）。
 */
class LianshiMedicalBooksActivity : LianshiToolActivity() {

    private lateinit var listBox: LinearLayout
    private val libraryId: String by lazy {
        normalizeLibraryId(intent.getStringExtra(EXTRA_LIBRARY_ID))
    }
    private val libraryTitle: String by lazy {
        intent.getStringExtra(EXTRA_LIBRARY_TITLE)?.takeIf { it.isNotBlank() }
            ?: LIBRARY_TITLES[libraryId] ?: "我的医书"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showLibrary()
        val pendingUris = if (savedInstanceState == null) {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(EXTRA_IMPORT_URIS) ?: emptyList()
        } else emptyList()
        // 先迁旧记录再导入，避免两个后台线程同时读写医书库 JSON。
        async(work = { if (libraryId == LIB_MEDICAL) migrateLegacy() }) { _, _ ->
            if (isFinishing || isDestroyed) return@async
            refreshList()
            if (pendingUris.isNotEmpty()) importBookFiles(pendingUris)
        }
    }

    private fun showLibrary() {
        val list = page(libraryTitle, null) { finish() }
        list.addView(section("医书库"))
        listBox = vbox(this)
        list.addView(listBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refreshList()
    }

    // ---------- 本机医书库存储 ----------

    private fun libraryDir(): File = libraryDirFor(filesDir, libraryId).apply { if (!exists()) mkdirs() }

    private fun booksPrefKey(): String =
        if (libraryId == LIB_MEDICAL) KEY_BOOKS else "${KEY_BOOKS}_$libraryId"

    private fun loadBooks(): JSONArray = try {
        JSONArray(prefString(booksPrefKey(), "[]"))
    } catch (_: Exception) { JSONArray() }

    private fun saveBooks(arr: JSONArray) {
        putPref(booksPrefKey(), arr.toString())
    }

    /** 旧版把医书塞进了旧书架；迁移到独立医书库。 */
    private fun migrateLegacy() {
        val oldText = prefString(KEY_LEGACY, "[]")
        if (oldText.isBlank() || oldText == "[]") return
        val old = runCatching { JSONArray(oldText) }.getOrNull() ?: return
        val cur = loadBooks()
        val known = HashSet<String>()
        val out = JSONArray()
        for (i in 0 until cur.length()) {
            val o = cur.optJSONObject(i) ?: continue
            known.add(o.optString("fileName"))
            out.put(o)
        }
        for (i in 0 until old.length()) {
            val o = old.optJSONObject(i) ?: continue
            val url = o.optString("bookUrl")
            if (url.isBlank()) continue
            val path = if (url.startsWith("file:")) Uri.parse(url).path else url
            val file = path?.let { File(it) }
            if (file != null && file.exists() && file.name !in known) {
                out.put(JSONObject().apply {
                    put("name", o.optString("name").ifBlank { file.nameWithoutExtension })
                    put("fileName", file.name)
                    put("format", o.optString("format").ifBlank { file.extension }.lowercase())
                    put("importedAt", o.optLong("importedAt").takeIf { it > 0 } ?: System.currentTimeMillis())
                    put("size", file.length())
                })
                known.add(file.name)
            }
        }
        saveBooks(out)
        putPref(KEY_LEGACY, "[]")
    }

    private fun refreshList() {
        if (!::listBox.isInitialized) return
        val dir = libraryDir()
        val arr = loadBooks()
        val kept = JSONArray()
        listBox.removeAllViews()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val f = File(dir, o.optString("fileName"))
            if (f.exists()) {
                kept.put(o)
                listBox.addView(bookCard(o, f))
            }
        }
        if (kept.length() != arr.length()) saveBooks(kept)
        if (kept.length() == 0) {
            val emptyHint = if (libraryId == LIB_MEDICAL) {
                "医书库还是空的。回健康页点「我的医书」选文件导入；支持 ${LianshiBookText.SUPPORTED_LABEL}，" +
                    "以及 ${LianshiBookText.ARCHIVE_LABEL}（包内的书自动导入）。"
            } else {
                "「$libraryTitle」的本地书库还是空的。回健康页点「$libraryTitle」卡片选文件导入；" +
                    "支持 ${LianshiBookText.SUPPORTED_LABEL}，以及 ${LianshiBookText.ARCHIVE_LABEL}（包内的书自动导入）。"
            }
            listBox.addView(note(emptyHint))
        }
    }

    private fun bookCard(o: JSONObject, file: File): LinearLayout {
        val name = o.optString("name").ifBlank { file.nameWithoutExtension }
        val format = o.optString("format").ifBlank { file.extension }.uppercase()
        val importedAt = o.optLong("importedAt")
        val desc = buildString {
            append(format).append(" · 点开在书房内阅读")
            if (importedAt > 0) {
                val c = Calendar.getInstance().apply { timeInMillis = importedAt }
                append(" · 导入于 %04d-%02d-%02d".format(
                    c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)))
            }
        }
        val c = card(name, desc) { openReader(file, name) }
        c.addView(tv("移除这本医书", 13f, maroon, bold = true).apply {
            setPadding(0, dp(8), 0, 0)
            isClickable = true
            setOnClickListener { confirmRemove(file, name) }
        })
        return c
    }

    private fun openReader(file: File, title: String) {
        if (!file.exists()) {
            toast("文件不在了，请重新导入")
            refreshList()
            return
        }
        startActivity(Intent(this, LianshiMedicalReaderActivity::class.java).apply {
            putExtra("fileName", file.name)
            putExtra("title", title)
            putExtra(EXTRA_LIBRARY_ID, libraryId)
            putExtra(EXTRA_LIBRARY_TITLE, libraryTitle)
        })
    }

    private fun confirmRemove(file: File, title: String) {
        AlertDialog.Builder(this)
            .setTitle("移除这本医书？")
            .setMessage("「$title」会从医书库删除，手机里原来的文件不受影响。")
            .setPositiveButton("移除") { _, _ ->
                async(work = { removeBook(file) }) { _, err ->
                    toast(if (err == null) "已移除" else "移除失败：${err.localizedMessage ?: "未知错误"}")
                    if (!isFinishing && !isDestroyed) refreshList()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun removeBook(file: File) {
        if (file.exists()) file.delete()
        val arr = loadBooks()
        val next = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("fileName") != file.name) next.put(o)
        }
        saveBooks(next)
    }

    // ---------- 导入（只进独立医书库，不写阅读数据库） ----------

    private fun importBookFiles(uris: List<Uri>) {
        listBox.removeAllViews()
        listBox.addView(note("正在导入 ${uris.size} 个文件，请稍候…"))
        async(work = { doImport(uris) }) { msg, err ->
            toast(if (err != null) "导入失败：${err.localizedMessage ?: "未知错误"}"
            else msg ?: "没有可导入的书籍")
            if (!isFinishing && !isDestroyed) refreshList()
        }
    }

    private fun doImport(uris: List<Uri>): String {
        val bookDir = libraryDir()
        val added = ArrayList<String>()
        val skipped = ArrayList<String>()
        val failed = ArrayList<String>()
        for (uri in uris) {
            val displayName = queryDisplayName(uri)?.let { safeFileName(it) } ?: "未命名文件"
            val ext = displayName.substringAfterLast('.', "").lowercase()
            try {
                when {
                    ext in ARCHIVE_EXTENSIONS -> {
                        val workDir = File(cacheDir, "medicine_import/${System.nanoTime()}").apply { mkdirs() }
                        try {
                            val packed = File(workDir, displayName)
                            copyUriToFile(uri, packed)
                            val files = LianshiBookText.extractZipBooks(
                                packed,
                                File(workDir, "out").apply { mkdirs() }
                            )
                            if (files.isEmpty()) {
                                skipped.add("$displayName（压缩包里没有支持的书籍格式）")
                            } else {
                                for (f in files) {
                                    val dest = uniqueFile(bookDir, safeFileName(f.name))
                                    f.copyTo(dest, overwrite = true)
                                    recordBook(dest)
                                    added.add(dest.nameWithoutExtension)
                                }
                            }
                        } finally {
                            workDir.deleteRecursively()
                        }
                    }
                    ext in BOOK_EXTENSIONS -> {
                        val dest = uniqueFile(bookDir, displayName)
                        copyUriToFile(uri, dest)
                        recordBook(dest)
                        added.add(dest.nameWithoutExtension)
                    }
                    else -> skipped.add(
                        "$displayName（不支持 .$ext；支持 ${LianshiBookText.SUPPORTED_LABEL} 和 ${LianshiBookText.ARCHIVE_LABEL}）"
                    )
                }
            } catch (e: Exception) {
                failed.add("$displayName（${e.localizedMessage ?: "导入出错"}）")
            }
        }
        val sb = StringBuilder()
        if (added.isNotEmpty()) {
            sb.append("已导入 ${added.size} 本：").append(added.joinToString("、").take(60))
        }
        if (skipped.isNotEmpty()) {
            if (sb.isNotEmpty()) sb.append("\n")
            sb.append("跳过 ${skipped.size} 个：").append(skipped.joinToString("；").take(100))
        }
        if (failed.isNotEmpty()) {
            if (sb.isNotEmpty()) sb.append("\n")
            sb.append("失败 ${failed.size} 个：").append(failed.joinToString("；").take(100))
        }
        return sb.toString().ifBlank { "没有导入任何书籍" }
    }

    private fun recordBook(file: File) {
        val arr = loadBooks()
        val next = JSONArray()
        val record = JSONObject().apply {
            put("name", file.nameWithoutExtension)
            put("fileName", file.name)
            put("format", file.extension.lowercase())
            put("importedAt", System.currentTimeMillis())
            put("size", file.length())
        }
        next.put(record)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("fileName") != file.name) next.put(o)
        }
        saveBooks(next)
    }

    private fun uniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        var n = 2
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
            n++
        }
        return candidate
    }

    private fun queryDisplayName(uri: Uri): String? {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun copyUriToFile(uri: Uri, dest: File) {
        dest.parentFile?.mkdirs()
        val input = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法读取所选文件")
        input.use { ins ->
            FileOutputStream(dest).use { out -> ins.copyTo(out) }
        }
    }

    private fun safeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.')
        return cleaned.ifBlank { "未命名书籍.txt" }
    }

    companion object {
        const val EXTRA_IMPORT_URIS = "import_uris"
        const val EXTRA_LIBRARY_ID = "library_id"
        const val EXTRA_LIBRARY_TITLE = "library_title"

        const val LIB_MEDICAL = "medical"
        const val LIB_CLASSICS = "classics"
        const val LIB_YANGSHENG = "yangsheng"
        const val LIB_ACUPOINTS = "acupoints"
        const val LIB_FORMULAS = "formulas"

        val LIBRARY_TITLES: Map<String, String> = mapOf(
            LIB_MEDICAL to "我的医书",
            LIB_CLASSICS to "中医经典书目",
            LIB_YANGSHENG to "四季养生与日常起居",
            LIB_ACUPOINTS to "常用穴位",
            LIB_FORMULAS to "经典名方源流"
        )

        /** 合法分类 id 才会被用于目录名；其余一律回退到「我的医书」。 */
        fun normalizeLibraryId(id: String?): String =
            if (id != null && LIBRARY_TITLES.containsKey(id)) id else LIB_MEDICAL

        /** 每个本地库独立目录：我的医书沿用 health_books（兼容旧数据），其余放 health_libs/<id>。 */
        fun libraryDirFor(filesDir: File, libraryId: String): File {
            val safeId = normalizeLibraryId(libraryId)
            return if (safeId == LIB_MEDICAL) File(filesDir, "health_books")
            else File(File(filesDir, "health_libs"), safeId)
        }

        private const val KEY_BOOKS = "medicine_books_json"
        private const val KEY_LEGACY = "health_books_json"
        private val BOOK_EXTENSIONS = LianshiBookText.SUPPORTED_EXTS
        private val ARCHIVE_EXTENSIONS = LianshiBookText.ARCHIVE_EXTS
    }
}
