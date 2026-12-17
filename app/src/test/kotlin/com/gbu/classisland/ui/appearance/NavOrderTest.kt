// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import com.gbu.classisland.data.settings.AppearanceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 底部菜单顺序归一化：顺序必须合法、稳定，且不能把用户关在 app 外面。 */
class NavOrderTest {

    @Test
    fun defaultOrderHasAllEntries() {
        val r = normalizeNavOrder(
            listOf("week", "today", "academic", "appearance", "settings"), true
        )
        assertEquals(
            listOf(
                NavEntry.WEEK, NavEntry.TODAY, NavEntry.ACADEMIC,
                NavEntry.APPEARANCE, NavEntry.SETTINGS
            ),
            r
        )
    }

    @Test
    fun customOrderIsKept() {
        val r = normalizeNavOrder(listOf("settings", "academic", "week", "today"), false)
        assertEquals(
            listOf(NavEntry.SETTINGS, NavEntry.ACADEMIC, NavEntry.WEEK, NavEntry.TODAY),
            r
        )
    }

    @Test
    fun legacyDefaultOrderGetsAcademicBeforeAppearance() {
        // 0.4.x 老用户保存的默认顺序：补上合并后的「学业」，且排在「外观 / 设置」前
        val r = normalizeNavOrder(listOf("week", "today", "appearance", "settings"), true)
        assertEquals(
            listOf(
                NavEntry.WEEK, NavEntry.TODAY, NavEntry.ACADEMIC,
                NavEntry.APPEARANCE, NavEntry.SETTINGS
            ),
            r
        )
    }

    @Test
    fun legacyOrderWithoutAppearanceGetsAcademicBeforeSettings() {
        val r = normalizeNavOrder(listOf("week", "today", "settings"), false)
        assertEquals(
            listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.ACADEMIC, NavEntry.SETTINGS),
            r
        )
    }

    @Test
    fun oldSeparateExamAndGradeEntriesCollapseIntoAcademic() {
        // 若本机曾保存过拆开的「考试 / 成绩」两项，升级后合并成一个「学业」，不会重复占位
        val r = normalizeNavOrder(
            listOf("week", "today", "exams", "grades", "appearance", "settings"), true
        )
        assertEquals(
            listOf(
                NavEntry.WEEK, NavEntry.TODAY, NavEntry.ACADEMIC,
                NavEntry.APPEARANCE, NavEntry.SETTINGS
            ),
            r
        )
    }

    @Test
    fun missingRequiredEntriesAreRestored() {
        // 只保存了 today：周课表 / 学业 / 设置必须补回来，否则用户可能无法回到这些入口
        val r = normalizeNavOrder(listOf("today"), false)
        assertTrue(r.contains(NavEntry.WEEK))
        assertTrue(r.contains(NavEntry.TODAY))
        assertTrue(r.contains(NavEntry.ACADEMIC))
        assertTrue(r.contains(NavEntry.SETTINGS))
        assertEquals(NavEntry.WEEK, r.first())
    }

    @Test
    fun duplicatesAndUnknownAreDropped() {
        val r = normalizeNavOrder(listOf("week", "week", "bogus", "today"), false)
        assertEquals(r.distinct(), r)
        assertFalse(r.any { it.route == "bogus" })
    }

    @Test
    fun appearanceHiddenWhenDisabled() {
        val r = normalizeNavOrder(listOf("week", "today", "appearance", "settings"), false)
        assertFalse(r.contains(NavEntry.APPEARANCE))
    }

    @Test
    fun emptyOrderFallsBackToRequired() {
        val r = normalizeNavOrder(emptyList(), false)
        assertEquals(
            listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.ACADEMIC, NavEntry.SETTINGS),
            r
        )
    }
}

/** 明暗模式解析。 */
class AppearanceDarkTest {

    @Test
    fun systemFollowsSystem() {
        val s = AppearanceSettings(themeMode = "system")
        assertTrue(s.isDark(true))
        assertFalse(s.isDark(false))
    }

    @Test
    fun lightAndDarkOverrideSystem() {
        assertFalse(AppearanceSettings(themeMode = "light").isDark(true))
        assertTrue(AppearanceSettings(themeMode = "dark").isDark(false))
    }
}
