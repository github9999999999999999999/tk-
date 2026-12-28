package com.bob.chengzi.ui.lianshi

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 橙子 AI · 知识大脑的本机存储：
 * - 模型配置（每家/每套 Key 一条）存 lianshi_tools prefs，Key 用 AndroidKeyStore AES/GCM 加密，只显示尾 4 位；
 * - 知识大脑导入的书放私有目录 brain_books（原文）+ brain_text（提取出的纯文字）；
 * - 书房医书（我的医书 + 4 个分类）只读不动，第一次用到时把纯文字缓存在 brain_cache；
 * - 勾选的书目 id 存 prefs；对话记录不落盘（退出即清）。
 * 覆盖安装更新不丢（同包名同签名同 prefs / 私有目录）。
 */
object LianshiBrainStore {

    private const val PREFS = "lianshi_tools"
    private const val KEY_MODELS = "brain_models"
    private const val KEY_ACTIVE = "brain_active_model"
    private const val KEY_BOOKS = "brain_books_meta"
    private const val KEY_SELECTED = "brain_selected_ids"
    private const val ALIAS = "lianshi_brain_key"

    /** 分类主页 → 分类书库页：传分类 id。 */
    const val EXTRA_CATEGORY_ID = "category_id"

    /** 阅读器：带上这个 extra 表示读分类书库里的书（filesDir/brain_libs/<分类 id>）。 */
    const val EXTRA_BRAIN_CATEGORY_ID = "brain_category_id"

    fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- Key 加密（AndroidKeyStore AES/GCM） ----------

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    internal fun encryptKey(plain: String): String {
        if (plain.isBlank()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(enc, Base64.NO_WRAP)
    }

    internal fun decryptKey(blob: String): String {
        if (blob.isBlank()) return ""
        return try {
            val parts = blob.split(":")
            if (parts.size != 2) return ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val enc = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(enc), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }

    // ---------- 模型配置 ----------

    data class ModelWithKey(
        val id: String,
        val providerId: String,
        val providerName: String,
        val protocol: String,
        val label: String,
        val baseUrl: String,
        val model: String,
        val key: String,
        val keyEnc: String
    ) {
        val keyTail: String
            get() = when {
                key.isBlank() -> ""
                key.length <= 4 -> "****"
                else -> "****" + key.takeLast(4)
            }
    }

    private fun toWithKey(stored: LianshiBrainLogic.StoredModel): ModelWithKey {
        val p = LianshiBrainLogic.provider(stored.providerId)
        return ModelWithKey(
            id = stored.id,
            providerId = stored.providerId,
            providerName = p?.name ?: "自定义",
            protocol = p?.protocol ?: LianshiBrainLogic.PROTO_OPENAI,
            label = stored.label,
            baseUrl = stored.baseUrl.ifBlank { p?.baseUrl.orEmpty() },
            model = stored.model,
            key = decryptKey(stored.keyEnc),
            keyEnc = stored.keyEnc
        )
    }

    fun loadModels(context: Context): List<ModelWithKey> =
        LianshiBrainLogic.parseModels(prefs(context).getString(KEY_MODELS, null)).map(::toWithKey)

    private fun saveModels(context: Context, list: List<ModelWithKey>) {
        val stored = list.map {
            LianshiBrainLogic.StoredModel(it.id, it.providerId, it.label, it.baseUrl, it.model, it.keyEnc)
        }
        prefs(context).edit().putString(KEY_MODELS, LianshiBrainLogic.encodeModels(stored)).apply()
    }

    fun addModel(
        context: Context,
        providerId: String,
        label: String,
        baseUrl: String,
        model: String,
        key: String
    ): ModelWithKey {
        val list = loadModels(context).toMutableList()
        val provider = LianshiBrainLogic.provider(providerId)
        val id = LianshiBrainLogic.nextModelId(list.map { it.id })
        val stored = LianshiBrainLogic.StoredModel(
            id = id,
            providerId = providerId,
            label = label.trim().ifEmpty { provider?.name ?: "我的模型" },
            baseUrl = baseUrl.trim().ifEmpty { provider?.baseUrl.orEmpty() },
            model = model.trim(),
            keyEnc = encryptKey(key.trim())
        )
        val added = toWithKey(stored)
        list.add(added)
        saveModels(context, list)
        if (activeModelId(context).isNullOrEmpty()) {
            prefs(context).edit().putString(KEY_ACTIVE, id).apply()
        }
        return added
    }

    /** newKey 为 null 表示不改原来的 Key；非 null 则覆盖（空串表示清空）。 */
    fun updateModel(
        context: Context,
        id: String,
        label: String,
        baseUrl: String,
        model: String,
        newKey: String?
    ): ModelWithKey? {
        val list = loadModels(context).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val old = list[idx]
        val provider = LianshiBrainLogic.provider(old.providerId)
        val updated = old.copy(
            label = label.trim().ifEmpty { provider?.name ?: "我的模型" },
            baseUrl = baseUrl.trim().ifEmpty { provider?.baseUrl.orEmpty() },
            model = model.trim(),
            keyEnc = if (newKey == null) old.keyEnc else encryptKey(newKey.trim())
        )
        list[idx] = updated
        saveModels(context, list)
        return updated
    }

    fun deleteModel(context: Context, id: String) {
        val next = loadModels(context).filterNot { it.id == id }
        saveModels(context, next)
        if (activeModelId(context) == id) {
            val fallback = next.firstOrNull()?.id
            prefs(context).edit().apply {
                if (fallback == null) remove(KEY_ACTIVE) else putString(KEY_ACTIVE, fallback)
            }.apply()
        }
    }

    fun activeModelId(context: Context): String? =
        prefs(context).getString(KEY_ACTIVE, null)

    fun setActiveModel(context: Context, id: String) {
        prefs(context).edit().putString(KEY_ACTIVE, id).apply()
    }

    /** 当前用哪个模型：选中的那个；没有或已删则用列表第一个；一个都没配返回 null。 */
    fun currentModel(context: Context): ModelWithKey? {
        val list = loadModels(context)
        if (list.isEmpty()) return null
        val active = activeModelId(context)
        return list.firstOrNull { it.id == active } ?: list.first()
    }

    // ---------- 知识大脑书库（导入的书） ----------

    data class BrainBook(
        val fileName: String,
        val name: String,
        val format: String,
        val size: Long,
        val importedAt: Long,
        val status: String,
        val message: String
    ) {
        val id: String get() = "brain:$fileName"
    }

    private fun cleanField(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    fun brainDir(context: Context): File =
        File(context.filesDir, "brain_books").apply { if (!exists()) mkdirs() }

    fun brainTextDir(context: Context): File =
        File(context.filesDir, "brain_text").apply { if (!exists()) mkdirs() }

    private fun brainCacheDir(context: Context): File =
        File(context.filesDir, "brain_cache").apply { if (!exists()) mkdirs() }

    private fun textFile(context: Context, fileName: String): File =
        File(brainTextDir(context), "$fileName.txt")

    fun loadBrainBooks(context: Context): List<BrainBook> {
        val raw = prefs(context).getString(KEY_BOOKS, null) ?: return emptyList()
        val out = ArrayList<BrainBook>()
        val seen = HashSet<String>()
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            val p = line.split('\t')
            if (p.size < 7) continue
            val fileName = p[0].trim()
            if (fileName.isEmpty() || !seen.add(fileName)) continue
            out.add(
                BrainBook(
                    fileName = fileName,
                    name = p[6].trim().ifEmpty { fileName.substringBeforeLast('.') },
                    format = p[1].trim(),
                    size = p[2].trim().toLongOrNull() ?: 0L,
                    importedAt = p[3].trim().toLongOrNull() ?: 0L,
                    status = p[4].trim().ifEmpty { "ok" },
                    message = p[5].trim()
                )
            )
        }
        return out
    }

    private fun saveBrainBooks(context: Context, list: List<BrainBook>) {
        val raw = list.joinToString("\n") { b ->
            listOf(
                b.fileName, b.format, b.size.toString(), b.importedAt.toString(),
                b.status, b.message, b.name
            ).joinToString("\t") { cleanField(it) }
        }
        prefs(context).edit().putString(KEY_BOOKS, raw).apply()
    }

    /** 导入一个手机文件进知识大脑书库，并提取纯文字；返回书目记录（status: ok / notext）。 */
    fun importFromUri(context: Context, uri: Uri): BrainBook {
        val displayName = queryDisplayName(context, uri)?.let(::safeFileName) ?: "未命名.txt"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        if (ext !in LianshiBookText.SUPPORTED_EXTS) {
            throw IllegalStateException("不支持 .$ext；支持 ${LianshiBookText.SUPPORTED_LABEL}")
        }
        val dest = uniqueFile(brainDir(context), displayName)
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("读不到所选文件")
        input.use { ins ->
            FileOutputStream(dest).use { out -> ins.copyTo(out) }
        }
        var status = "ok"
        var message = ""
        try {
            val text = LianshiBookText.extract(context, dest)
            if (text.isBlank()) {
                status = "notext"
                message = "没提取到文字，可能是扫描版 PDF"
            } else {
                textFile(context, dest.name).writeText(text)
            }
        } catch (e: Exception) {
            status = "notext"
            message = e.localizedMessage ?: "提取文字失败"
        }
        val book = BrainBook(
            fileName = dest.name,
            name = dest.nameWithoutExtension,
            format = ext,
            size = dest.length(),
            importedAt = System.currentTimeMillis(),
            status = status,
            message = message.take(80)
        )
        val list = loadBrainBooks(context).toMutableList()
        list.removeAll { it.fileName == book.fileName }
        list.add(0, book)
        saveBrainBooks(context, list)
        if (status == "ok") {
            val sel = loadSelected(context).toMutableSet()
            sel.add(book.id)
            saveSelected(context, sel)
        }
        return book
    }

    fun removeBrainBook(context: Context, fileName: String) {
        File(brainDir(context), fileName).delete()
        textFile(context, fileName).delete()
        saveBrainBooks(context, loadBrainBooks(context).filterNot { it.fileName == fileName })
        val sel = loadSelected(context).toMutableSet()
        sel.remove("brain:$fileName")
        saveSelected(context, sel)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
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

    private fun safeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.')
        return cleaned.ifBlank { "未命名书籍.txt" }
    }

    /** 给人看的所选文件显示名（查不到给 null）。 */
    fun displayName(context: Context, uri: Uri): String? =
        queryDisplayName(context, uri)?.let(::safeFileName)

    // ---------- 书库分类（橙子书房分类页：固定 4 类 + 自定义如「佛教」） ----------

    private const val KEY_CATEGORIES = "brain_categories"
    private val CATEGORY_ARCHIVE_EXTS = LianshiBookText.ARCHIVE_EXTS

    fun loadCustomCategories(context: Context): List<LianshiBrainLogic.Category> =
        LianshiBrainLogic.parseCustomCategories(prefs(context).getString(KEY_CATEGORIES, null))

    private fun saveCustomCategories(context: Context, list: List<LianshiBrainLogic.Category>) {
        prefs(context).edit().putString(
            KEY_CATEGORIES, LianshiBrainLogic.encodeCustomCategories(list)
        ).apply()
    }

    fun allCategories(context: Context): List<LianshiBrainLogic.Category> =
        LianshiBrainLogic.FIXED_CATEGORIES + loadCustomCategories(context)

    fun findCategory(context: Context, categoryId: String): LianshiBrainLogic.Category? =
        allCategories(context).firstOrNull { it.id == categoryId }

    /** 添加自定义分类；成功返回 null，失败返回原因。 */
    fun addCategory(context: Context, rawName: String): String? {
        val all = allCategories(context)
        val err = LianshiBrainLogic.validateCategoryName(rawName, all)
        if (err != null) return err
        val custom = loadCustomCategories(context).toMutableList()
        val id = LianshiBrainLogic.nextCategoryId(all.map { it.id })
        custom.add(
            LianshiBrainLogic.Category(
                id, LianshiBrainLogic.normalizeCategoryName(rawName), custom = true
            )
        )
        saveCustomCategories(context, custom)
        categoryDir(context, id).mkdirs()
        return null
    }

    /** 自定义分类改名；成功返回 null，失败返回原因。固定分类不能改名。 */
    fun renameCategory(context: Context, categoryId: String, rawName: String): String? {
        val all = allCategories(context)
        val target = all.firstOrNull { it.id == categoryId } ?: return "分类不在了"
        if (!target.custom) return "固定分类不能改名"
        val err = LianshiBrainLogic.validateCategoryName(rawName, all, exceptId = categoryId)
        if (err != null) return err
        val name = LianshiBrainLogic.normalizeCategoryName(rawName)
        if (name == target.name) return null
        val custom = loadCustomCategories(context).map {
            if (it.id == categoryId) it.copy(name = name) else it
        }
        saveCustomCategories(context, custom)
        return null
    }

    /** 删除自定义分类：分类里的书、勾选记录一起清掉；固定分类不能删。 */
    fun deleteCategory(context: Context, categoryId: String) {
        val target = loadCustomCategories(context).firstOrNull { it.id == categoryId } ?: return
        saveCustomCategories(context, loadCustomCategories(context).filterNot { it.id == target.id })
        runCatching { categoryDir(context, categoryId).deleteRecursively() }
        val prefix = "lib:$categoryId/"
        val sel = loadSelected(context).filterNot { it.startsWith(prefix) }.toSet()
        saveSelected(context, sel)
    }

    /** 分类书库目录：filesDir/brain_libs/<分类 id>；非法 id 落安全占位目录，防路径穿越。 */
    fun categoryDir(context: Context, categoryId: String): File = categoryDir(context.filesDir, categoryId)

    fun categoryDir(filesDir: File, categoryId: String): File =
        File(
            File(filesDir, "brain_libs"),
            if (LianshiBrainLogic.isValidCategoryId(categoryId)) categoryId else "_invalid"
        )

    data class CategoryBook(
        val categoryId: String,
        val categoryName: String,
        val fileName: String,
        val name: String,
        val format: String,
        val size: Long,
        val importedAt: Long
    ) {
        val id: String get() = LianshiBrainLogic.categoryBookId(categoryId, fileName)
    }

    /** 扫目录列书（新导入的在前）；目录即真相，不另存元数据，不会跟文件对不上。 */
    fun listCategoryBooks(context: Context, categoryId: String): List<CategoryBook> {
        val dir = categoryDir(context, categoryId)
        if (!dir.isDirectory) return emptyList()
        val catName = findCategory(context, categoryId)?.name ?: "书库"
        val files = dir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in LianshiBookText.SUPPORTED_EXTS }
            ?.sortedByDescending { it.lastModified() }
            ?: return emptyList()
        return files.map { f ->
            CategoryBook(
                categoryId = categoryId,
                categoryName = catName,
                fileName = f.name,
                name = f.nameWithoutExtension,
                format = f.extension.lowercase(),
                size = f.length(),
                importedAt = f.lastModified()
            )
        }
    }

    /** 所有分类书库里的书（供「自定义勾选」页分组展示）。 */
    fun allCategoryBooks(context: Context): List<CategoryBook> =
        allCategories(context).flatMap { listCategoryBooks(context, it.id) }

    /** 导入一个手机文件进指定分类书库（ZIP 自动展开）；导入成功的书自动勾上参与问答。 */
    fun importIntoCategory(context: Context, categoryId: String, uri: Uri): List<CategoryBook> {
        if (!LianshiBrainLogic.isValidCategoryId(categoryId) ||
            findCategory(context, categoryId) == null
        ) throw IllegalStateException("分类不在了")
        val dir = categoryDir(context, categoryId).apply { if (!exists()) mkdirs() }
        val displayName = queryDisplayName(context, uri)?.let(::safeFileName) ?: "未命名书籍.txt"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val added = ArrayList<CategoryBook>()
        when {
            ext in CATEGORY_ARCHIVE_EXTS -> {
                val workDir = File(context.cacheDir, "brain_import/${System.nanoTime()}").apply { mkdirs() }
                try {
                    val packed = File(workDir, displayName)
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("读不到所选文件")
                    input.use { ins ->
                        FileOutputStream(packed).use { out -> ins.copyTo(out) }
                    }
                    val files = LianshiBookText.extractZipBooks(
                        packed,
                        File(workDir, "out").apply { mkdirs() }
                    )
                    if (files.isEmpty()) throw IllegalStateException("压缩包里没有支持的书籍格式")
                    for (f in files) {
                        val dest = uniqueFile(dir, safeFileName(f.name))
                        f.copyTo(dest, overwrite = true)
                        added.add(toCategoryBook(context, categoryId, dest))
                    }
                } finally {
                    runCatching { workDir.deleteRecursively() }
                }
            }
            ext in LianshiBookText.SUPPORTED_EXTS -> {
                val dest = uniqueFile(dir, displayName)
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("读不到所选文件")
                input.use { ins -> FileOutputStream(dest).use { out -> ins.copyTo(out) } }
                added.add(toCategoryBook(context, categoryId, dest))
            }
            else -> throw IllegalStateException(
                "不支持 .$ext；支持 ${LianshiBookText.SUPPORTED_LABEL} 和 ${LianshiBookText.ARCHIVE_LABEL}"
            )
        }
        if (added.isNotEmpty()) {
            val sel = loadSelected(context).toMutableSet()
            added.forEach { sel.add(it.id) }
            saveSelected(context, sel)
        }
        return added
    }

    private fun toCategoryBook(context: Context, categoryId: String, file: File): CategoryBook =
        CategoryBook(
            categoryId = categoryId,
            categoryName = findCategory(context, categoryId)?.name ?: "书库",
            fileName = file.name,
            name = file.nameWithoutExtension,
            format = file.extension.lowercase(),
            size = file.length(),
            importedAt = file.lastModified()
        )

    fun removeCategoryBook(context: Context, categoryId: String, fileName: String) {
        runCatching { File(categoryDir(context, categoryId), fileName).delete() }
        val cache = File(brainCacheDir(context), "bc_${categoryId}_$fileName.txt")
        runCatching { cache.delete() }
        runCatching { File(cache.path + ".stamp").delete() }
        val id = LianshiBrainLogic.categoryBookId(categoryId, fileName)
        val sel = loadSelected(context).toMutableSet()
        if (sel.remove(id)) saveSelected(context, sel)
    }

    // ---------- 书房里的医书（只读，不改不搬） ----------

    data class MedBook(
        val libraryId: String,
        val libraryTitle: String,
        val fileName: String,
        val name: String,
        val format: String,
        val size: Long,
        val file: File
    ) {
        val id: String get() = "med:$libraryId/$fileName"
    }

    fun loadMedBooks(context: Context): List<MedBook> {
        val out = ArrayList<MedBook>()
        for ((libId, libTitle) in LianshiMedicalBooksActivity.LIBRARY_TITLES) {
            val dir = LianshiMedicalBooksActivity.libraryDirFor(context.filesDir, libId)
            if (!dir.isDirectory) continue
            val files = dir.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in LianshiBookText.SUPPORTED_EXTS }
                ?.sortedBy { it.name.lowercase() }
                ?: continue
            for (f in files) {
                out.add(
                    MedBook(
                        libraryId = libId,
                        libraryTitle = libTitle,
                        fileName = f.name,
                        name = f.nameWithoutExtension,
                        format = f.extension.lowercase(),
                        size = f.length(),
                        file = f
                    )
                )
            }
        }
        return out
    }

    // ---------- 选中书目 ----------

    fun loadSelected(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_SELECTED, emptySet())?.toSet() ?: emptySet()

    fun saveSelected(context: Context, ids: Set<String>) {
        prefs(context).edit().putStringSet(KEY_SELECTED, ids.toMutableSet()).apply()
    }

    // ---------- 取片段（带纯文字缓存） ----------

    private fun titleOf(context: Context, id: String, brainBooks: List<BrainBook>): String = when {
        id.startsWith("brain:") -> {
            val fileName = id.removePrefix("brain:")
            brainBooks.firstOrNull { it.fileName == fileName }?.name
                ?: fileName.substringBeforeLast('.')
        }
        id.startsWith("med:") -> id.removePrefix("med:").substringAfter('/', "").substringBeforeLast('.')
        id.startsWith("lib:") -> id.removePrefix("lib:").substringAfter('/', "")
            .substringBeforeLast('.').ifBlank { "书" }
        else -> "书"
    }

    private fun loadChunksFor(context: Context, id: String): List<String>? = when {
        id.startsWith("brain:") -> {
            val fileName = id.removePrefix("brain:")
            val tf = textFile(context, fileName)
            if (!tf.isFile) null
            else runCatching { LianshiBrainLogic.chunkText(tf.readText()) }.getOrNull()
        }
        id.startsWith("med:") -> {
            val rest = id.removePrefix("med:")
            val libId = rest.substringBefore('/')
            val fileName = rest.substringAfter('/', "")
            if (libId.isEmpty() || fileName.isEmpty()) null
            else {
                val src = File(LianshiMedicalBooksActivity.libraryDirFor(context.filesDir, libId), fileName)
                chunksFromSource(context, src, "${libId}_$fileName")
            }
        }
        id.startsWith("lib:") -> {
            val rest = id.removePrefix("lib:")
            val catId = rest.substringBefore('/')
            val fileName = rest.substringAfter('/', "")
            if (!LianshiBrainLogic.isValidCategoryId(catId) || fileName.isEmpty()) null
            else {
                val src = File(categoryDir(context.filesDir, catId), fileName)
                chunksFromSource(context, src, "bc_${catId}_$fileName")
            }
        }
        else -> null
    }

    /** 从书源文件取文字并分块：首次提取后缓存到 brain_cache，源文件变了（大小/时间）自动重提。 */
    private fun chunksFromSource(context: Context, src: File, cacheName: String): List<String>? {
        if (!src.isFile) return null
        val cache = File(brainCacheDir(context), "$cacheName.txt")
        val stampFile = File(cache.path + ".stamp")
        val stamp = "${src.length()}:${src.lastModified()}"
        val cached = if (cache.isFile && stampFile.isFile &&
            runCatching { stampFile.readText() }.getOrNull() == stamp
        ) runCatching { cache.readText() }.getOrNull() else null
        val text = if (cached != null) cached else {
            val extracted = runCatching { LianshiBookText.extract(context, src) }.getOrNull()
            if (extracted.isNullOrBlank()) null
            else {
                runCatching {
                    cache.writeText(extracted)
                    stampFile.writeText(stamp)
                }
                extracted
            }
        }
        return if (text == null) null else runCatching { LianshiBrainLogic.chunkText(text) }.getOrNull()
    }

    /** 在选中的书里找与问题最相关的几段（不联网、不外发整本书，只给片段）。 */
    fun collectExcerpts(
        context: Context,
        query: String,
        selected: Set<String>,
        maxExcerpts: Int = 6,
        maxChars: Int = 3600
    ): List<Excerpt> {
        if (query.isBlank() || selected.isEmpty()) return emptyList()
        val brainBooks = loadBrainBooks(context)
        val chunks = ArrayList<String>()
        val owners = ArrayList<String>()
        for (id in selected) {
            val list = loadChunksFor(context, id) ?: continue
            if (list.isEmpty()) continue
            val title = titleOf(context, id, brainBooks)
            for (c in list) {
                chunks.add(c)
                owners.add(title)
            }
        }
        if (chunks.isEmpty()) return emptyList()
        val ranked = LianshiBrainLogic.rankChunks(query, chunks, maxExcerpts * 2)
        val out = ArrayList<Excerpt>()
        var total = 0
        for (i in ranked) {
            if (out.size >= maxExcerpts) break
            val t = chunks[i]
            if (total + t.length > maxChars && out.isNotEmpty()) break
            out.add(Excerpt(owners[i], t))
            total += t.length
        }
        return out
    }

    data class Excerpt(val bookTitle: String, val text: String)
}
