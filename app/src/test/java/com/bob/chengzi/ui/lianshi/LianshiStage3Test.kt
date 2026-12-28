package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 阶段3核心还原固定测试：导航数据完整性、图标类型、首页版式常量、模式页契约。 */
class LianshiStage3Test {

    private val root = File(System.getProperty("lianshi.root") ?: ".")

    @Test
    fun navDefaultSevenGroups39Items() {
        val groups = LianshiNav.defaultGroups()
        assertEquals(7, groups.size)
        // 橙子版：去掉 DuckDuckGo / 神马 / Ahmia / Venice / NoTrack / Duck.ai，45 -> 39
        assertEquals(listOf(3, 6, 5, 14, 4, 3, 4), groups.map { it.items.size })
        assertEquals(39, groups.sumOf { it.items.size })
        assertEquals(
            listOf("宗教典籍", "全网搜索", "社区与生活", "AI 搜索", "金融", "网盘资源", "实用网站"),
            groups.map { it.group }
        )
    }

    @Test
    fun navUrlTemplatesValidAndNoDeletedSites() {
        val items = LianshiNav.defaultGroups().flatMap { it.items }
        for (item in items) {
            // 微信搜一搜是复制+跳微信的单入口，无网址，特例明写
            if (item.id == LianshiNav.WECHAT_ID) {
                assertEquals("", item.home)
                assertEquals("", item.url)
                assertTrue(item.copy)
                continue
            }
            assertTrue(item.name, item.home.startsWith("https://"))
            if (item.copy) {
                assertEquals(item.name, "", item.url)
            } else {
                assertTrue(item.name, item.url.startsWith("https://"))
                assertTrue(item.name, item.url.contains("%s"))
            }
        }
        val names = items.joinToString(" ") { it.name }
        for (deleted in listOf("Lotsawa", "百度百科", "维基", "Yandex", "小红书", "知乎", "搜狗微信", "UC")) {
            assertFalse(deleted, names.contains(deleted))
        }
        // 橙子版明确去掉的 6 个入口：DuckDuckGo / 神马 / Ahmia / Venice / NoTrack / Duck.ai
        for (removed in listOf("DuckDuckGo", "神马", "Ahmia", "Venice", "NoTrack", "Duck.ai")) {
            assertFalse("不应再有 $removed", names.contains(removed))
        }
    }

    @Test
    fun navEncodeDecodeRoundTrip() {
        val groups = LianshiNav.defaultGroups()
        val json = LianshiNav.encode(groups)
        assertEquals(groups, LianshiNav.decode(json))
        // 特殊字符转义
        val tricky = listOf(
            LianshiNav.Group(
                "组\"一\\", listOf(
                    LianshiNav.Item("名\n字", "说明\t", "https://a.b/?q=%s", "https://a.b/", false)
                )
            )
        )
        assertEquals(tricky, LianshiNav.decode(LianshiNav.encode(tricky)))
        assertEquals(emptyList<LianshiNav.Group>(), LianshiNav.decode("不是JSON"))
        assertEquals(emptyList<LianshiNav.Group>(), LianshiNav.decode(""))
    }

    @Test
    fun navBuildUrlKeywordEncoding() {
        val item = LianshiNav.Item("显密文库", "", "https://www.bing.com/search?q=site%3Axianmi.co+%s", "https://xianmi.co/", false)
        val url = LianshiNav.buildUrl(item, "莲花生 大士")
        assertTrue(url.startsWith("https://www.bing.com/search?q=site%3Axianmi.co+"))
        assertTrue(url.contains("%20"))
        assertFalse(url.contains("%s"))
        assertEquals("https://xianmi.co/", LianshiNav.buildUrl(item, ""))
        val copyItem = LianshiNav.Item("豆包", "", "", "https://www.doubao.com/chat/", true)
        assertEquals("https://www.doubao.com/chat/", LianshiNav.buildUrl(copyItem, "五加行"))
    }

    @Test
    fun homeSpecMatchesV24() {
        assertEquals(0xFDF6E7, LianshiHomeSpec.PAPER_TOP)
        assertEquals(0xF7E7C7, LianshiHomeSpec.PAPER_BOTTOM)
        assertEquals(0xFCECD5, LianshiHomeSpec.QUOTE_CARD)
        assertEquals(22, LianshiHomeSpec.PAGE_PADDING_H_DP)
        assertEquals(26, LianshiHomeSpec.PAGE_PADDING_TOP_DP)
        assertEquals(58, LianshiHomeSpec.ENTRY_ICON_DP)
        assertEquals(88, LianshiHomeSpec.LIANSHI_ICON_DP)
        assertEquals(54, LianshiHomeSpec.MAGNIFIER_DP)
        assertEquals(17.5f, LianshiHomeSpec.SPECIAL_DAY_SP)
        assertEquals(23f, LianshiHomeSpec.QUOTE_TEXT_SP)
        assertEquals(14.5f, LianshiHomeSpec.ENTRY_LABEL_SP)
        assertEquals(15f, LianshiHomeSpec.STUDY_HINT_SP)
    }

    @Test
    fun entryIconTypesMatchV24() {
        // v24 ModeIconView 类型：阅读5 展开的书 / 比价7 天平 / 金钱鼠8 老鼠抱金币 / 健康9 药葫芦
        assertEquals(5, LianshiHomeSpec.iconTypeFor("阅读"))
        assertEquals(7, LianshiHomeSpec.iconTypeFor("比价"))
        assertEquals(8, LianshiHomeSpec.iconTypeFor("金钱鼠"))
        assertEquals(9, LianshiHomeSpec.iconTypeFor("健康"))
        // 模式页：入门经典0 / 本地导入1 / 感应录2 / 金融3 / 思维4
        assertEquals(0, LianshiHomeSpec.iconTypeFor("入门经典"))
        assertEquals(1, LianshiHomeSpec.iconTypeFor("本地导入"))
        assertEquals(2, LianshiHomeSpec.iconTypeFor("感应录"))
        assertEquals(3, LianshiHomeSpec.iconTypeFor("金融"))
        assertEquals(4, LianshiHomeSpec.iconTypeFor("思维"))
    }

    @Test
    fun entryTargetsStage3Contract() {
        assertEquals(LianshiLogic.Target.MODES, LianshiLogic.targetFor("橙子"))
        assertEquals(LianshiLogic.Target.SEARCH_HUB, LianshiLogic.targetFor("搜索"))
        assertEquals(LianshiLogic.Target.PRICE, LianshiLogic.targetFor("比价"))
        assertEquals(LianshiLogic.Target.FUND, LianshiLogic.targetFor("金钱鼠"))
        assertEquals(LianshiLogic.Target.HEALTH, LianshiLogic.targetFor("健康"))
    }

    @Test
    fun modesEntriesContract() {
        // 模式页与内嵌阅读兜底入口已去掉；点莲师直接外跳三图标整页
        val nav = File(root, "app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiNav.kt").readText()
        assertFalse(nav.contains("modeEntries"))
        assertFalse(File(root, "app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiModesActivity.kt").exists())
    }
}
