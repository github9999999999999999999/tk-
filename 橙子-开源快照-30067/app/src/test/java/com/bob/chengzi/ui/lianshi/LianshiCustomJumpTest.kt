package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 自定义跳转（「选一个打开」页加自己的 APP）：存储格式纯函数 + 入口接线静态检查。 */
class LianshiCustomJumpTest {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private fun src(path: String) = File(root, path).readText()
    private fun exists(path: String) = File(root, path).exists()

    @Test
    fun codecRoundTripAndTolerant() {
        val items = listOf(
            LianshiCustomJumps.Item("com.tencent.mm", "微信"),
            LianshiCustomJumps.Item("com.ss.android.ugc.aweme", "抖音")
        )
        assertEquals(items, LianshiCustomJumps.parse(LianshiCustomJumps.encode(items)))
        // 空输入
        assertEquals(emptyList<LianshiCustomJumps.Item>(), LianshiCustomJumps.parse(null))
        assertEquals(emptyList<LianshiCustomJumps.Item>(), LianshiCustomJumps.parse(""))
        // 脏输入不崩：无 tab 时名字回退包名；重复包名去重；空包名跳过
        val dirty = "com.a\ncom.b\t\ncom.a\t重复\n\t空包名\n\ncom.c\t名字\t带制表"
        val parsed = LianshiCustomJumps.parse(dirty)
        assertEquals(listOf("com.a", "com.b", "com.c"), parsed.map { it.packageName })
        assertEquals("com.a", parsed[0].label)
        assertEquals("com.b", parsed[1].label)
        // 名字里的换行/制表在 encode 时清洗，再解析不串行
        val messy = listOf(
            LianshiCustomJumps.Item("com.x", "名\n字\t"),
            LianshiCustomJumps.Item("com.y", "  ")
        )
        val again = LianshiCustomJumps.parse(LianshiCustomJumps.encode(messy))
        assertEquals(listOf("com.x", "com.y"), again.map { it.packageName })
        assertTrue(again.none { it.label.contains('\n') || it.label.contains('\t') })
    }

    @Test
    fun customJumpWiring() {
        // 存储：lianshi_tools 私有 prefs，覆盖安装不丢；移除只删图标不卸载 APP
        val jumps = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiCustomJumps.kt")
        assertTrue(jumps.contains("\"lianshi_tools\""))
        assertTrue(jumps.contains("jump_custom_apps"))
        assertTrue(jumps.contains("getLaunchIntentForPackage"))
        assertTrue(jumps.contains("confirmRemove"))
        assertFalse(jumps.contains("deletePackage"))
        // 跳转页：无预置图标，只有自定义网格 + 添加格 + 选择结果回填
        val jump = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiJumpActivity.kt")
        assertFalse(jump.contains("jumpTargets")) // 不预置固定图标，全是用户自选
        assertTrue(jump.contains("LianshiCustomJumps.load"))
        assertTrue(jump.contains("LianshiCustomJumps.open"))
        assertTrue(jump.contains("LianshiCustomJumps.confirmRemove"))
        assertTrue(jump.contains("LianshiAppPickerActivity"))
        assertTrue(jump.contains("onActivityResult"))
        assertTrue(jump.contains("选一个打开"))
        assertTrue(jump.contains("添加"))
        assertFalse(jump.contains("AlertDialog"))
        // 选择页：本机启动器应用列表、APP 自己的名字、搜索过滤、不联网
        assertTrue(exists("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiAppPickerActivity.kt"))
        val picker = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiAppPickerActivity.kt")
        assertTrue(picker.contains("queryIntentActivities"))
        assertTrue(picker.contains("CATEGORY_LAUNCHER"))
        assertTrue(picker.contains("loadLabel"))
        assertTrue(picker.contains("filter("))
        assertTrue(picker.contains("setResult(RESULT_OK)"))
        assertFalse(picker.contains("http"))
        // 清单：注册页面 + 包可见性（否则 Android 11+ 看不到别的 APP）
        val manifest = src("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("LianshiAppPickerActivity"))
        assertTrue(manifest.contains("android.permission.QUERY_ALL_PACKAGES"))
    }
}
