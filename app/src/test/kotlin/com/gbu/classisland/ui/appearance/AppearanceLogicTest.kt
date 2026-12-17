// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import androidx.datastore.preferences.core.mutablePreferencesOf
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
        assertEquals(GLASS_CARD_ALPHA, withBg.surface().alpha, 0.01f)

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
        // 浅色模式 + 深色照片（毛玻璃）：背景仍偏暗 → 导航用浅色图标
        assertTrue(effectiveNavLuminance(dark = false, glass = true, alpha = 1f, luminance = 0.2f, bottomLuminance = 0.2f) < 0.46f)
        // 深色模式 + 深色照片 → 导航用浅色图标
        assertTrue(effectiveNavLuminance(dark = true, glass = true, alpha = 1f, luminance = 0.2f, bottomLuminance = 0.2f) < 0.46f)
    }

    @Test
    fun brightPhotoGetsDarkNavForeground() {
        assertFalse(effectiveNavLuminance(dark = false, glass = true, alpha = 1f, luminance = 0.85f, bottomLuminance = 0.85f) < 0.46f)
        // 深色模式下一张很亮的图（普通风格）→ 导航要用深色图标，否则白字看不见
        assertFalse(effectiveNavLuminance(dark = true, glass = false, alpha = 1f, luminance = 0.9f, bottomLuminance = 0.9f) < 0.46f)
    }

    @Test
    fun transparentImageFallsBackToThemeBaseForNav() {
        // 图片被调到几乎全透明时，导航背后是主题底色：浅色模式下应偏亮 → 深色图标
        assertFalse(effectiveNavLuminance(dark = false, glass = true, alpha = 0f, luminance = 0.1f, bottomLuminance = 0.1f) < 0.46f)
    }
}
