package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** AI漫画 / AI出图：页面接线与清单的静态检查。 */
class LianshiVisualWiringTest {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private fun src(path: String) = File(root, path).readText()
    private fun exists(path: String) = File(root, path).exists()
    private val mainSrc = "app/src/main/java/com/bob/chengzi/ui/lianshi"

    @Test
    fun filesAndManifestExist() {
        listOf(
            "LianshiVisualLogic.kt", "LianshiVisualStore.kt", "LianshiVisualUi.kt",
            "LianshiComicRenderer.kt", "LianshiVisualListActivity.kt",
            "LianshiVisualSourceActivity.kt", "LianshiComicEditActivity.kt",
            "LianshiComicPagesActivity.kt", "LianshiStoryboardEditActivity.kt",
            "LianshiImageLogic.kt", "LianshiImageApi.kt", "LianshiImageStore.kt",
            "LianshiImageSettingsActivity.kt"
        ).forEach { assertTrue("缺文件 $it", exists("$mainSrc/$it")) }

        val manifest = src("app/src/main/AndroidManifest.xml")
        listOf(
            "LianshiVisualListActivity", "LianshiVisualSourceActivity",
            "LianshiComicEditActivity", "LianshiComicPagesActivity",
            "LianshiStoryboardEditActivity", "LianshiImageSettingsActivity"
        ).forEach { assertTrue("清单缺 $it", manifest.contains("$it")) }
    }

    @Test
    fun homeRoutesToComicAndStoryboard() {
        val home = src("$mainSrc/LianshiHomeActivity.kt")
        assertTrue(home.contains("Target.COMIC"))
        assertTrue(home.contains("Target.STORYBOARD"))
        assertTrue(home.contains("LianshiVisualLogic.TYPE_COMIC"))
        assertTrue(home.contains("LianshiVisualLogic.TYPE_SHOT"))
        assertTrue(home.contains("LianshiVisualListActivity.EXTRA_KIND"))

        val nav = src("$mainSrc/LianshiNav.kt")
        assertTrue(nav.contains("\"AI漫画\" to 21") || nav.contains("AI漫画"))
        assertTrue(nav.contains("AI出图"))

        val logic = src("$mainSrc/LianshiLogic.kt")
        assertTrue(logic.contains("COMIC"))
        assertTrue(logic.contains("STORYBOARD"))
    }

    @Test
    fun sourcePageAllowsOwnTextAndNovelChapter() {
        val source = src("$mainSrc/LianshiVisualSourceActivity.kt")
        assertTrue(source.contains("LianshiNovelStore"))
        assertTrue(source.contains("pickChapter"))
        assertTrue(source.contains("sourceEdit"))
        // 两种素材都走同一入口：直接打字/粘贴也放进同一个素材框
        assertTrue(source.contains("LianshiVisualLogic.styles"))
        assertTrue(source.contains("startDecompose"))
        assertTrue(source.contains("decomposePanelsPrompt"))
        assertTrue(source.contains("buildShotDecomposePrompt"))
        assertTrue(source.contains("buildShotCharsPrompt"))
    }

    @Test
    fun storageIsPrivateAndNeverTouchesBookshelf() {
        val store = src("$mainSrc/LianshiVisualStore.kt")
        assertTrue(store.contains("filesDir"))
        assertTrue(store.contains("visual/"))
        assertFalse(store.contains("appDb"))
        assertFalse(store.contains("bookDao"))
        assertFalse(store.contains("ReadBookActivity"))
    }

    @Test
    fun imageSettingsAndApiWiring() {
        val store = src("$mainSrc/LianshiImageStore.kt")
        assertTrue(store.contains("lianshi_tools"))
        assertTrue(store.contains("encryptKey"))
        assertTrue(store.contains("decryptKey"))
        assertTrue(store.contains("brainKeyFor"))

        val api = src("$mainSrc/LianshiImageApi.kt")
        assertTrue(api.contains("/images/generations"))
        assertTrue(api.contains("image_size"))
        assertTrue(api.contains("responseModalities"))
        assertTrue(api.contains("generateContent"))

        val ui = src("$mainSrc/LianshiVisualUi.kt")
        assertTrue(ui.contains("LianshiImageSettingsActivity"))
        assertTrue(ui.contains("还没配好出图模型"))

        val comic = src("$mainSrc/LianshiComicEditActivity.kt")
        assertTrue(comic.contains("按张"))
        assertTrue(comic.contains("重画"))
        val shot = src("$mainSrc/LianshiStoryboardEditActivity.kt")
        assertTrue(shot.contains("按张"))
        assertTrue(shot.contains("Ratio.LANDSCAPE"))
        assertTrue(shot.contains("copyPrompt"))
        assertTrue(shot.contains("Pictures/Lianshi") || shot.contains("saveToGallery"))
    }
}
