// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.compose.ui.graphics.luminance
import com.gbu.classisland.data.settings.AppearanceKeys
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.data.settings.AppearanceSettings
import com.gbu.classisland.data.settings.decodeAppearance
import com.gbu.classisland.data.settings.normalizeBackgroundMode
import com.gbu.classisland.ui.theme.ThemePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 外观设置解码 / 旧数据迁移 / 表面透明度语义。 */
class AppearanceLogicTest {

    @Test
    fun defaultsAreCleanBuiltinPlain() {
        val s = mutablePreferencesOf().decodeAppearance()
        assertEquals(AppearanceRepository.BACKGROUND_MODE_BUILTIN, s.backgroundMode)
        assertEquals("plain", s.builtinBackgroundId)
        assertEquals(AppearanceRepository.STYLE_NORMAL, s.styleMode)
        assertFalse(s.paletteDynamic)
        // 默认设置下解析结果应为「无背景」，卡片不透明
        val app = AppearanceState(
            settings = s,
            dark = false,
            palette = ThemePalette.OCEAN,
            styleMode = s.styleMode,
            background = ResolvedBackground.None,
            blurRadius = s.blurRadius
        )
        assertEquals(1f, app.surface().alpha)
    }

    @Test
    fun legacyNoneModeBecomesPlainBuiltin() {
        val (mode, forcedId) = normalizeBackgroundMode("none")
        assertEquals("builtin", mode)
        assertEquals("plain", forcedId)
        val s = mutablePreferencesOf(
            AppearanceKeys.BACKGROUND_MODE to "none",
            AppearanceKeys.BUILTIN_BG_ID to "warm-paper"
        ).decodeAppearance()
        assertEquals("builtin", s.backgroundMode)
        assertEquals("plain", s.builtinBackgroundId)
    }

    @Test
    fun removedWallpaperModeFallsBackToBuiltin() {
        val (mode, forcedId) = normalizeBackgroundMode("wallpaper")
        assertEquals("builtin", mode)
        assertEquals(null, forcedId)
        val s = mutablePreferencesOf(
            AppearanceKeys.BACKGROUND_MODE to "wallpaper",
            AppearanceKeys.BUILTIN_BG_ID to "mist"
        ).decodeAppearance()
        assertEquals("builtin", s.backgroundMode)
        assertEquals("mist", s.builtinBackgroundId)
    }

    @Test
    fun imageModeIsPreserved() {
        val (mode, forcedId) = normalizeBackgroundMode("image")
        assertEquals("image", mode)
        assertEquals(null, forcedId)
    }

    @Test
    fun legacyBackgroundAlphaIsIgnoredAndDefaultsToFullyVisible() {
        // 旧版把不透明度错误地写进了 alpha 并且可能为 0；升级后必须默认完整显示
        val json = """[{"id":"a","name":"旧图","path":"/data/x/a.jpg","alpha":0.0,"createdAt":1}]"""
        val s = mutablePreferencesOf(
            AppearanceKeys.BACKGROUND_MODE to "image",
            AppearanceKeys.CURRENT_BG_ID to "a",
            AppearanceKeys.BACKGROUNDS to json
        ).decodeAppearance()
        val bg = s.backgrounds.single()
        assertEquals(1f, bg.opacity)
        assertEquals("a", s.currentBackgroundId)
    }

    @Test
    fun newOpacityIsDecoded() {
        val json = """[{"id":"a","name":"图","path":"/data/x/a.img","opacity":0.42,"createdAt":1}]"""
        val s = mutablePreferencesOf(AppearanceKeys.BACKGROUNDS to json).decodeAppearance()
        assertEquals(0.42f, s.backgrounds.single().opacity)
    }

    @Test
    fun glassMakesCardsTranslucentOnlyWhenBackgroundExists() {
        val settings = AppearanceSettings(styleMode = AppearanceRepository.STYLE_GLASS)
        val drawn = ResolvedBackground.Drawn(
            kind = ResolvedBackground.Drawn.Kind.BUILTIN,
            builtin = BuiltinBackgrounds.WARM_PAPER
        )
        val withBg = AppearanceState(
            settings = settings,
            dark = false,
            palette = ThemePalette.OCEAN,
            styleMode = AppearanceRepository.STYLE_GLASS,
            background = drawn,
            blurRadius = 18f
        )
        assertTrue(withBg.isGlass)
        // 浅色模式 + 内置浅色底：浅色玻璃
        assertFalse(withBg.glassToneIsDark())
        assertEquals(GLASS_LIGHT_FILL_ALPHA, withBg.surface().alpha, 0.01f)
        // 深色模式 + 内置深色底：深色玻璃（白字）
        val darkGlass = withBg.copy(dark = true)
        assertTrue(darkGlass.glassToneIsDark())
        assertEquals(GLASS_DARK_FILL_ALPHA, darkGlass.surface().alpha, 0.01f)
        assertTrue(darkGlass.surface().luminance() < 0.1f)

        val noBg = withBg.copy(background = ResolvedBackground.None)
        assertEquals(1f, noBg.surface().alpha)
    }

    @Test
    fun normalStyleKeepsCardsOpaqueEvenWithBackground() {
        val drawn = ResolvedBackground.Drawn(
            kind = ResolvedBackground.Drawn.Kind.BUILTIN,
            builtin = BuiltinBackgrounds.MIST
        )
        val app = AppearanceState(
            settings = AppearanceSettings(),
            dark = true,
            palette = ThemePalette.OCEAN,
            styleMode = AppearanceRepository.STYLE_NORMAL,
            background = drawn,
            blurRadius = 18f
        )
        assertFalse(app.isGlass)
        assertEquals(1f, app.surface().alpha)
    }

    @Test
    fun drawnBackgroundEqualityUsesOpacity() {
        val a = ResolvedBackground.Drawn(ResolvedBackground.Drawn.Kind.IMAGE, imagePath = "/x", alpha = 1f)
        val b = ResolvedBackground.Drawn(ResolvedBackground.Drawn.Kind.IMAGE, imagePath = "/x", alpha = 0.5f)
        assertFalse(a == b)
    }

    @Test
    fun darkPhotoGetsLightNavForegroundInBothModes() {
        // 浅色模式 + 深色照片：背景偏暗 → 文字/图标用浅色（白）
        assertTrue(photoForegroundIsLight(dark = false, alpha = 1f, luminance = 0.08f))
        // 深色模式 + 深色照片 → 同样用浅色
        assertTrue(photoForegroundIsLight(dark = true, alpha = 1f, luminance = 0.08f))
    }

    @Test
    fun brightPhotoGetsDarkNavForeground() {
        // 亮底 → 深色前景，否则白字看不见
        assertFalse(photoForegroundIsLight(dark = false, alpha = 1f, luminance = 0.85f))
        assertFalse(photoForegroundIsLight(dark = true, alpha = 1f, luminance = 0.9f))
    }

    @Test
    fun transparentImageFallsBackToThemeBaseForNav() {
        // 图片被调到全透明时露出浅色主题底 → 用深色前景
        assertFalse(photoForegroundIsLight(dark = false, alpha = 0f, luminance = 0.1f))
        // 深色主题全透明时是深底 → 用浅色前景
        assertTrue(photoForegroundIsLight(dark = true, alpha = 0f, luminance = 0.5f))
    }

    @Test
    fun photoScrimReinforcesChosenForeground() {
        // 深色照片（浅色主题）+ 毛玻璃：用深色薄层，且比普通风格更轻，保留壁纸
        assertTrue(photoScrimAlpha(darkTheme = false, glass = true, foregroundLight = true) <
            photoScrimAlpha(darkTheme = false, glass = false, foregroundLight = true))
        // 浅色照片（浅色主题）：薄层是浅色，托住深色字
        val lightScrim = photoScrimColor(darkTheme = false, foregroundLight = false)
        val darkScrim = photoScrimColor(darkTheme = false, foregroundLight = true)
        assertTrue(lightScrim.luminance() > 0.8f)
        assertTrue(darkScrim.luminance() < 0.1f)
    }
}
