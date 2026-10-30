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
    fun defaultOrderHasFourEntries() {
        val r = normalizeNavOrder(listOf("week", "today", "appearance", "settings"), true)
        assertEquals(
            listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.APPEARANCE, NavEntry.SETTINGS),
            r
        )
    }

    @Test
    fun customOrderIsKept() {
        val r = normalizeNavOrder(listOf("settings", "week", "today"), false)
        assertEquals(listOf(NavEntry.SETTINGS, NavEntry.WEEK, NavEntry.TODAY), r)
    }

    @Test
    fun missingRequiredEntriesAreRestored() {
        // 只保存了 today：周课表与设置必须补回来，否则用户可能无法回到课表或设置
        val r = normalizeNavOrder(listOf("today"), false)
        assertTrue(r.contains(NavEntry.WEEK))
        assertTrue(r.contains(NavEntry.TODAY))
        assertTrue(r.contains(NavEntry.SETTINGS))
        assertEquals(NavEntry.TODAY, r.first())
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
        assertEquals(listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.SETTINGS), r)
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
