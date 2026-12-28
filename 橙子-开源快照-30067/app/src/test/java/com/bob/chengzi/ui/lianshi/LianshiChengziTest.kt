package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * 橙子版交付约束测试：
 * 改名「橙子」、橙子图标、无阅读引擎、选一个打开只留 AI读书、聚合搜索删 6 个、包名签名可覆盖。
 */
class LianshiChengziTest {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private fun src(path: String) = File(root, path).readText()
    private fun exists(path: String) = File(root, path).exists()
    private val manifest by lazy { src("app/src/main/AndroidManifest.xml") }

    @Test
    fun appNameIsChengziAndBrandCleaned() {
        val strings = src("app/src/main/res/values/strings.xml")
        assertTrue(strings.contains("<string name=\"app_name\">橙子</string>"))
        assertTrue(manifest.contains("android:label=\"@string/app_name\""))
        // 全部莲师代码/资源/清单里不再出现旧品牌字样
        val lianshiDir = File(root, "app/src/main/java/com/bob/chengzi/ui/lianshi")
        assertEquals("应只有莲师模块目录", 1, File(root, "app/src/main/java/com/bob/chengzi/ui").listFiles()!!.size)
        for (f in lianshiDir.listFiles()!!) {
            assertFalse("${f.name} 仍含旧品牌", f.readText().contains("莲师"))
        }
        assertFalse("清单仍含旧品牌", manifest.contains("莲师"))
        assertFalse("strings 仍含旧品牌", strings.contains("莲师"))
    }

    @Test
    fun onlyLianshiActivitiesAndNoReadingEngine() {
        // 干净工程只有莲师模块目录
        val javaRoot = File(root, "app/src/main/java/com/bob/chengzi")
        assertEquals(listOf("ui"), javaRoot.listFiles()!!.map { it.name })
        assertFalse(exists("app/src/main/java/com/bob/chengzi/ui/book"))
        assertFalse(exists("app/src/main/java/com/bob/chengzi/ui/main"))
        assertFalse(exists("app/src/main/java/com/bob/chengzi/ui/welcome"))
        assertFalse(exists("app/src/main/java/com/bob/chengzi/data"))
        assertFalse(exists("app/src/main/java/com/bob/chengzi/model"))
        assertFalse(exists("app/src/main/java/com/bob/chengzi/service"))
        assertFalse(exists("app/src/main/java/io"))

        // 清单里不再有阅读引擎/书架/欢迎页/文件关联/共享接收/朗读服务等
        for (bad in listOf(
            "ReadBookActivity", "MainActivity", "WelcomeActivity", "activity-alias",
            "Launcher1", "ReadMangaActivity", "ReaderProvider", "SharedReceiver",
            "FileAssociation", "OnLineImport", "AutoTaskJobService", "MediaButtonReceiver",
            "BookSource", "RssActivity", "ui.book", "ui.main"
        )) {
            assertFalse("清单不应再有 $bad", manifest.contains(bad))
        }
        // 清单里声明的所有 activity 都在莲师模块下
        val names = Regex("android:name=\"\\.([^\"]+)\"").findAll(manifest).map { it.groupValues[1] }.toList()
        assertTrue(names.isNotEmpty())
        for (n in names) {
            if (n.contains("Activity") || n.contains("Service") || n.contains("Provider") || n.contains("Receiver")) {
                assertTrue("清单组件应只在莲师模块: $n", n.startsWith("ui.lianshi."))
            }
        }
        // 只有一个桌面入口，直挂橙子首页
        assertEquals(1, Regex("android.intent.category.LAUNCHER").findAll(manifest).count())
        assertTrue(manifest.contains("android:name=\".ui.lianshi.LianshiHomeActivity\""))
        // 只保留必要权限
        assertTrue(manifest.contains("android.permission.INTERNET"))
        assertFalse(manifest.contains("MANAGE_EXTERNAL_STORAGE"))
        assertFalse(manifest.contains("READ_PHONE_STATE"))
        assertFalse(manifest.contains("FOREGROUND_SERVICE"))
    }

    @Test
    fun appIdAndVersionKeepOverwriteUpgrade() {
        val gradle = src("app/build.gradle")
        assertTrue(gradle.contains("applicationId 'com.bob.lianshi.reader'"))
        assertTrue(gradle.contains("versionCode 30067"))
        assertTrue(gradle.contains("storeFile file(signingProps['storeFile'])"))
        // 签名配置在本地未入库文件里，源码不硬编码密码
        assertFalse(gradle.contains("123456"))
    }

    @Test
    fun orangeIconReplacesAllThreeSpots() {
        // 桌面图标 + 首页底部 + 搜索页知识大脑卡片：同一张 R.mipmap.ic_launcher
        val home = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiHomeActivity.kt")
        val hub = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiSearchHubActivity.kt")
        assertTrue(home.contains("R.mipmap.ic_launcher"))
        assertTrue(hub.contains("R.mipmap.ic_launcher"))
        // 各密度 PNG 与自适应图标齐全，尺寸正确
        val expect = mapOf("mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192)
        for ((d, size) in expect) {
            val f = File(root, "app/src/main/res/mipmap-$d/ic_launcher.png")
            assertTrue("缺 $d 图标", f.exists())
            val bytes = f.readBytes()
            val w = ByteBuffer.wrap(bytes, 16, 4).int
            val h = ByteBuffer.wrap(bytes, 20, 4).int
            assertEquals("$d 宽", size, w)
            assertEquals("$d 高", size, h)
            assertTrue("缺 $d 自适应前景", File(root, "app/src/main/res/mipmap-$d/ic_launcher_fg.png").exists())
        }
        val adaptive = src("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml")
        assertTrue(adaptive.contains("<adaptive-icon"))
        assertTrue(adaptive.contains("@mipmap/ic_launcher_fg"))
        assertTrue(adaptive.contains("@color/ic_launcher_bg"))
    }

    @Test
    fun jumpPageKeepsOnlyAiReadingAndAdd() {
        val jump = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiJumpActivity.kt")
        val ext = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiExternal.kt")
        // 预置仅 AI读书 → Gemini Notebook
        assertTrue(jump.contains("aiReadingCell"))
        assertTrue(jump.contains("LianshiExternal.aiReadingTarget"))
        assertTrue(jump.contains("LianshiCustomJumps.load"))
        assertTrue(jump.contains("addCell"))
        assertTrue(ext.contains("val aiReadingTarget = JumpTarget("))
        assertTrue(ext.contains("label = \"AI读书\""))
        assertTrue(ext.contains("appName = \"Gemini Notebook\""))
        assertTrue(ext.contains("com.google.android.apps.labs.language.tailwind"))
        assertTrue(manifest.contains("com.google.android.apps.labs.language.tailwind"))
        // 不再预置看书/影视/漫画 App
        for (bad in listOf("com.legado.app.release", "com.fongmi.android.tv", "io.github.kyosee.venera", "喵公子", "Venera", "FongMi")) {
            assertFalse("不应再预置 $bad", ext.contains(bad) || jump.contains(bad))
        }
        assertFalse(manifest.contains("com.legado.app.release"))
        assertFalse(manifest.contains("com.fongmi.android.tv"))
        assertFalse(manifest.contains("io.github.kyosee.venera"))
        // 首页与入口文案
        val home = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiHomeActivity.kt")
        assertTrue(home.contains("点橙子 · 常用 App"))
        assertFalse(home.contains("小说影视漫画"))
        // 首页两行入口保持不变
        assertEquals(listOf("比价", "金钱鼠", "健康"), LianshiHomeSpec.homeEntries())
        assertEquals(listOf("AI漫画", "写小说", "AI出图"), LianshiHomeSpec.homeEntriesRow2())
    }

    @Test
    fun searchHubRemovedSixEntries() {
        val groups = LianshiNav.defaultGroups()
        assertEquals(listOf(3, 6, 5, 14, 4, 3, 4), groups.map { it.items.size })
        assertEquals(39, groups.sumOf { it.items.size })
        val names = groups.flatMap { it.items }.joinToString(" ") { it.name }
        for (removed in listOf("DuckDuckGo", "神马", "Ahmia", "Venice", "NoTrack", "Duck.ai")) {
            assertFalse("搜索入口不应再有 $removed", names.contains(removed))
        }
        assertTrue(names.contains("Bing"))
        assertTrue(names.contains("ChatGPT"))
        assertTrue(names.contains("DeepSeek"))
    }

    @Test
    fun localReaderStaysSelfWrittenAndSupportsNewFormats() {
        val reader = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiMedicalReaderActivity.kt")
        assertTrue(reader.contains("PdfRenderer"))
        assertTrue(reader.contains("ZoomablePdfView"))
        assertTrue(reader.contains("loadConverted"))
        assertFalse(reader.contains("UmdFile"))
        assertFalse(reader.contains("MobiFile"))
        assertFalse(reader.contains("Legado"))
        // 知识大脑/医书库格式文案已换新
        val health = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiHealthActivity.kt")
        val category = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainCategoryActivity.kt")
        assertTrue(health.contains("LianshiBookText.SUPPORTED_LABEL"))
        assertTrue(category.contains("LianshiBookText.SUPPORTED_LABEL"))
        // 压缩包解压也换成自写实现
        val store = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiBrainStore.kt")
        val books = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiMedicalBooksActivity.kt")
        assertTrue(store.contains("LianshiBookText.extractZipBooks"))
        assertTrue(books.contains("LianshiBookText.extractZipBooks"))
        assertFalse(store.contains("ArchiveUtils"))
        assertFalse(books.contains("ArchiveUtils"))
        assertFalse(store.contains("appDb"))
        assertFalse(books.contains("appDb"))
    }

    @Test
    fun sourcesNeverMentionOldReadingProject() {
        val dir = File(root, "app/src/main/java/com/bob/chengzi")
        val offenders = dir.walkTopDown().filter { it.isFile }.filter {
            val t = it.readText()
            t.contains("io.legado") || t.contains("Legado") || t.contains("legado")
        }.map { it.name }.toList()
        assertTrue("仍引用旧工程: $offenders", offenders.isEmpty())
        // build.gradle 也没有旧工程依赖
        val gradle = src("app/build.gradle")
        assertFalse(gradle.contains("legado"))
        assertFalse(gradle.contains("cronet"))
        assertFalse(gradle.contains("firebase"))
    }
}
