// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import com.gbu.classisland.data.settings.AppearanceSettings
import com.gbu.classisland.data.settings.normalizeStartRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 底部菜单顺序归一化：顺序必须合法、稳定，且不能把用户关在 app 外面。 */
class NavOrderTest {

    @Test
    fun defaultOrderHasAllEntries() {
        val r = normalizeNavOrder(listOf("week", "today", "academic", "appearance", "settings"))
        assertEquals(
            listOf(
                NavEntry.WEEK, NavEntry.TODAY, NavEntry.MORE, NavEntry.SETTINGS
            ),
            r
        )
    }

    @Test
    fun customOrderIsKept() {
        val r = normalizeNavOrder(listOf("settings", "academic", "week", "today"))
        assertEquals(
            listOf(NavEntry.SETTINGS, NavEntry.MORE, NavEntry.WEEK, NavEntry.TODAY),
            r
        )
    }

    @Test
    fun legacyAppearanceBecomesMore() {
        val r = normalizeNavOrder(listOf("week", "today", "appearance", "settings"))
        assertEquals(
            listOf(
                NavEntry.WEEK, NavEntry.TODAY, NavEntry.MORE, NavEntry.SETTINGS
            ),
            r
        )
    }

    @Test
    fun legacyOrderWithoutAppearanceGetsMoreBeforeSettings() {
        val r = normalizeNavOrder(listOf("week", "today", "settings"))
        assertEquals(
            listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.MORE, NavEntry.SETTINGS),
            r
        )
    }

    @Test
    fun oldSeparateExamAndGradeEntriesCollapseIntoMore() {
        val r = normalizeNavOrder(
            listOf("week", "today", "exams", "grades", "appearance", "settings")
        )
        assertEquals(
            listOf(
                NavEntry.WEEK, NavEntry.TODAY, NavEntry.MORE, NavEntry.SETTINGS
            ),
            r
        )
    }

    @Test
    fun missingRequiredEntriesAreRestored() {
        // 只保存了 today：周课表 / 学业 / 设置必须补回来，否则用户可能无法回到这些入口
        val r = normalizeNavOrder(listOf("today"))
        assertTrue(r.contains(NavEntry.WEEK))
        assertTrue(r.contains(NavEntry.TODAY))
        assertTrue(r.contains(NavEntry.MORE))
        assertTrue(r.contains(NavEntry.SETTINGS))
        assertEquals(NavEntry.WEEK, r.first())
    }

    @Test
    fun duplicatesAndUnknownAreDropped() {
        val r = normalizeNavOrder(listOf("week", "week", "bogus", "today"))
        assertEquals(r.distinct(), r)
        assertFalse(r.any { it.route == "bogus" })
    }

    @Test
    fun featureRoutesNeverBecomeIndependentTabs() {
        val r = normalizeNavOrder(listOf("week", "more", "today", "academic", "appearance", "course_selection", "room_booking", "settings"))
        assertEquals(listOf(NavEntry.WEEK, NavEntry.MORE, NavEntry.TODAY, NavEntry.SETTINGS), r)
    }

    @Test
    fun emptyOrderFallsBackToRequired() {
        val r = normalizeNavOrder(emptyList())
        assertEquals(
            listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.MORE, NavEntry.SETTINGS),
            r
        )
    }

    @Test
    fun oldStartupPagesResolveToMore() {
        for (route in listOf("academic", "appearance", "course_selection", "room_booking", "exams", "grades")) {
            assertEquals("more", normalizeStartRoute(route))
        }
        assertEquals("today", normalizeStartRoute("today"))
        assertEquals("settings", normalizeStartRoute("settings"))
        assertEquals("week", normalizeStartRoute("unknown"))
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
