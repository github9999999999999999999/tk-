package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阶段4固定测试：启动入口清单、微信入口与老导航合并、莲师更新判定/哈希、
 * 长截图切段与 OCR 合并去重、上游更新残留审计。
 */
class LianshiStage4Test {

    private val root = File(System.getProperty("lianshi.root") ?: ".")
    private val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()

    private fun blocks(): List<String> =
        Regex("""<activity(?:-alias)?\b[^>]*?/>|<activity(?:-alias)?\b[^>]*>.*?</activity(?:-alias)?>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest).map { it.value }.toList()

    @Test
    fun launcherDirectlyOnLianshiHomeOnly() {
        val launchers = blocks().filter { it.contains("android.intent.category.LAUNCHER") }
        assertEquals("桌面 LAUNCHER 入口应只有一个: $launchers", 1, launchers.size)
        val only = launchers.single()
        assertTrue(only.startsWith("<activity\n") || only.startsWith("<activity "))
        assertTrue(only.contains("""android:name=".ui.lianshi.LianshiHomeActivity""""))
        assertTrue(only.contains("""android:exported="true""""))
        // 干净工程不再保留旧版桌面别名：只剩 1 个启动入口
        assertFalse(manifest.contains("activity-alias"))
        // 微信包可见性（Android 11+ 查微信是否安装）
        assertTrue(manifest.contains("""<package android:name="com.tencent.mm" />"""))
    }

    @Test
    fun wechatEntryInDefaultNav() {
        val groups = LianshiNav.defaultGroups()
        val all = groups.flatMap { it.items }
        val wechat = all.filter { it.id == LianshiNav.WECHAT_ID }
        assertEquals(1, wechat.size)
        assertTrue(wechat.single().name.contains("微信"))
        assertTrue(wechat.single().copy)
        // 只留微信单入口：不加搜狗微信 / site 限定凑数
        assertFalse(all.any { it.name.contains("搜狗微信") })
        assertFalse(all.any { it.url.contains("weixin.sogou") })
        // 放在社区与生活组
        val community = groups.first { it.group == "社区与生活" }
        assertTrue(community.items.any { it.id == LianshiNav.WECHAT_ID })
        // id 随 nav_json 编解码往返不丢
        assertEquals(groups, LianshiNav.decode(LianshiNav.encode(groups)))
    }

    @Test
    fun wechatMergeIntoOldNavOnceAndRespectDeletion() {
        // 老用户 nav_json（无微信、无 id 字段）解码后合并注入一次
        val oldJson = """[{"group":"社区与生活","items":[{"name":"微博搜索","desc":"d","url":"https://s.weibo.com/weibo?q=%s","home":"https://weibo.com/","copy":false}]},{"group":"全网搜索","items":[]}]"""
        val old = LianshiNav.decode(oldJson)
        assertEquals(2, old.size)
        val merged = LianshiNav.mergeWechatEntry(old, alreadyInjected = false)
        assertTrue(merged.injected)
        assertTrue(merged.markInjected)
        val community = merged.groups.first { it.group == "社区与生活" }
        assertEquals(LianshiNav.WECHAT_ID, community.items.first().id)
        assertEquals(2, community.items.size)
        // 已有微信入口时不重复注入
        val again = LianshiNav.mergeWechatEntry(merged.groups, alreadyInjected = true)
        assertFalse(again.injected)
        assertEquals(1, again.groups.flatMap { it.items }.count { it.id == LianshiNav.WECHAT_ID })
        // 用户删过（标记位已置、无微信入口）尊重删除，不重加
        val deleted = LianshiNav.mergeWechatEntry(old, alreadyInjected = true)
        assertFalse(deleted.injected)
        assertFalse(deleted.groups.flatMap { it.items }.any { it.id == LianshiNav.WECHAT_ID })
        // 社区组被用户删掉时新建组注入，不丢其他组
        val noCommunity = listOf(LianshiNav.Group("全网搜索", emptyList()))
        val created = LianshiNav.mergeWechatEntry(noCommunity, alreadyInjected = false)
        assertTrue(created.injected)
        assertTrue(created.groups.any { g -> g.items.any { it.id == LianshiNav.WECHAT_ID } })
        assertTrue(created.groups.any { it.group == "全网搜索" })
    }

    @Test
    fun longImagePlanSegmentsAndNarrowReject() {
        // 54px 宽已压坏：不可读并给原因
        val narrow = LianshiLongImage.plan(54, 3000)
        assertFalse(narrow.readable)
        assertTrue(narrow.reason.contains("54"))
        assertTrue(narrow.segments.isEmpty())
        assertFalse(LianshiLongImage.plan(0, 1000).readable)
        assertFalse(LianshiLongImage.plan(1080, 0).readable)
        // 普通截图单段
        val single = LianshiLongImage.plan(1080, 1920)
        assertTrue(single.readable)
        assertEquals(1, single.segments.size)
        assertEquals(0, single.segments[0].top)
        assertEquals(1920, single.segments[0].bottom)
        // 长图多段：覆盖全高、相邻重叠、段高不超上限、末段贴底
        val plan = LianshiLongImage.plan(1080, 10000)
        assertTrue(plan.readable)
        assertTrue(plan.segments.size in 2..30)
        assertEquals(0, plan.segments.first().top)
        assertEquals(10000, plan.segments.last().bottom)
        for (i in 1 until plan.segments.size) {
            assertTrue("相邻段应重叠", plan.segments[i].top < plan.segments[i - 1].bottom)
            assertTrue(plan.segments[i].top > plan.segments[i - 1].top)
        }
        for (seg in plan.segments) {
            assertTrue(seg.bottom - seg.top <= plan.segmentHeight)
            assertTrue(seg.bottom > seg.top)
        }
        assertEquals(plan.segments.map { it.index }, plan.segments.indices.toList())
        // 超长图超最大段数：不可读给原因，不硬切
        val tooLong = LianshiLongImage.plan(1080, 500000)
        assertFalse(tooLong.readable)
        assertTrue(tooLong.reason.isNotBlank())
    }

    @Test
    fun ocrMergeDedupOverlapAndMarks() {
        val merged = LianshiLongImage.mergeOcr(
            listOf(
                LianshiLongImage.OcrSegment(0, "第一行\n第二行\n第三行", 0.95f),
                LianshiLongImage.OcrSegment(1, "第二行\n第三行\n第四行", 0.5f),
                LianshiLongImage.OcrSegment(2, "  \n ", null),
                LianshiLongImage.OcrSegment(3, "第四行\n第五行", 0.9f)
            )
        )
        assertEquals("第一行\n第二行\n第三行\n第四行\n第五行", merged.text)
        assertEquals(listOf(1), merged.lowConfidenceIndices)
        assertEquals(listOf(2), merged.emptyIndices)
        // 段序乱了按 index 排
        val shuffled = LianshiLongImage.mergeOcr(
            listOf(
                LianshiLongImage.OcrSegment(1, "乙\n丙", 0.9f),
                LianshiLongImage.OcrSegment(0, "甲\n乙", 0.9f)
            )
        )
        assertEquals("甲\n乙\n丙", shuffled.text)
        // 整段重复只留一份；无置信度不算低置信
        val dup = LianshiLongImage.mergeOcr(
            listOf(
                LianshiLongImage.OcrSegment(0, "甲\n乙", null),
                LianshiLongImage.OcrSegment(1, "甲\n乙", null)
            )
        )
        assertEquals("甲\n乙", dup.text)
        assertTrue(dup.lowConfidenceIndices.isEmpty())
        assertEquals("", LianshiLongImage.mergeOcr(emptyList()).text)
    }
}
