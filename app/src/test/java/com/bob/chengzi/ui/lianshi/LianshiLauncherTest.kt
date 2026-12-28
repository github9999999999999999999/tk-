package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 小修版固定测试：桌面入口直达莲师首页，阅读欢迎页彻底摘出启动链。 */
class LianshiLauncherTest {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()

    @Test
    fun launcherEntriesTargetLianshiHome() {
        // 所有带 LAUNCHER 的入口（含旧组件名别名）都必须直达莲师首页
        val blocks = Regex("""<activity(?:-alias)?\b[^>]*?/>|<activity(?:-alias)?\b[^>]*>.*?</activity(?:-alias)?>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest).map { it.value }.toList()
        val launchers = blocks.filter { it.contains("android.intent.category.LAUNCHER") }
        assertTrue("应有桌面入口", launchers.isNotEmpty())
        for (block in launchers) {
            assertTrue(
                "桌面入口未直达莲师首页: $block",
                block.contains("""android:targetActivity=".ui.lianshi.LianshiHomeActivity"""") ||
                    block.contains("""android:name=".ui.lianshi.LianshiHomeActivity"""")
            )
        }
    }

    @Test
    fun noWelcomeActivityInStartupChain() {
        // 清单里不再有欢迎页 Activity 本体（旧组件名只许作别名指向首页，保桌面图标）
        assertFalse(manifest.contains("""<activity
            android:name=".ui.welcome."""))
        assertFalse(
            File(root, "app/src/main/java/com/bob/chengzi/ui/welcome/WelcomeActivity.kt").exists()
        )
        // 代码里不再引用欢迎页类（LauncherIconHelp 里的旧组件名字符串是别名名，
        // 为覆盖安装后桌面图标不失效而保留，不指向任何欢迎页代码）
        val javaRoot = File(root, "app/src/main/java")
        val offenders = javaRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter {
                val text = it.readText()
                text.contains("import com.bob.chengzi.ui.welcome") ||
                    text.contains("WelcomeActivity::") ||
                    text.contains(": WelcomeActivity")
            }
            .map { it.relativeTo(root).path }
            .toList()
        assertTrue("仍引用 WelcomeActivity: $offenders", offenders.isEmpty())
    }
}
