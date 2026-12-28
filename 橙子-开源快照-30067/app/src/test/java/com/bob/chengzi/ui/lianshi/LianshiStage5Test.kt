package com.bob.chengzi.ui.lianshi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** 阶段5：道教圣诞、入口迁移。（更新/翻译测试已随阶段7删除同步移除） */
class LianshiStage5Test {

    private val root = File(System.getProperty("lianshi.root") ?: ".")

    private fun src(path: String) = File(root, path).readText()

    /** 找 2026 年农历 m 月 d 日对应的公历日期（非闰月）。 */
    private fun lunarDate2026(m: Int, d: Int): LocalDate {
        var date = LocalDate.of(2026, 1, 1)
        repeat(400) {
            val l = LianshiLogic.solarToLunar(date)
            if (l[0] == 2026 && l[1] == m && l[2] == d && l[3] == 0) return date
            date = date.plusDays(1)
        }
        error("not found lunar $m/$d")
    }

    private fun specialOn(m: Int, d: Int): String =
        LianshiLogic.specialDayLines(lunarDate2026(m, d), emptyMap(), emptyMap()).first

    @Test
    fun daoistBirthdaysAdded() {
        assertTrue(specialOn(2, 3).contains("文昌帝君圣诞"))
        val s33 = specialOn(3, 3)
        assertTrue(s33.contains("王母娘娘圣诞") && s33.contains("玄天上帝圣诞"))
        val s315 = specialOn(3, 15)
        assertTrue(s315.contains("保生大帝圣诞") && s315.contains("赵公明财神圣诞"))
        assertTrue(specialOn(3, 28).contains("东岳大帝圣诞"))
        assertTrue(specialOn(5, 18).contains("张天师圣诞"))
        assertTrue(specialOn(6, 23).contains("火神祝融圣诞"))
        val s624 = specialOn(6, 24)
        assertTrue(s624.contains("雷祖圣诞") && s624.contains("关圣帝君圣诞"))
        val s99 = specialOn(9, 9)
        assertTrue(s99.contains("斗姆元君圣诞") && s99.contains("重阳节"))
        // 城隍各地圣诞不一，拿不准不加
        assertFalse(specialOn(5, 11).contains("城隍"))
        // 原有不丢
        assertTrue(specialOn(1, 9).contains("玉皇大帝圣诞"))
        assertTrue(specialOn(3, 23).contains("妈祖圣诞"))
    }

    @Test
    fun homeAndModeEntriesMoved() {
        assertEquals(listOf("比价", "金钱鼠", "健康"), LianshiHomeSpec.homeEntries())
        val home = src("app/src/main/java/com/bob/chengzi/ui/lianshi/LianshiHomeActivity.kt")
        assertFalse(home.contains("entryRow(listOf(\"阅读\""))
        assertTrue(home.contains("homeEntries()"))
    }



}
