// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** 由色板 + 明暗生成完整 ColorScheme；表面色跟随纯白/纯黑观感。 */
fun buildColorScheme(palette: ThemePalette, dark: Boolean): ColorScheme {
    val p = palette.colors(dark)
    return if (dark) {
        darkColorScheme(
            primary = p.primary,
            onPrimary = p.onPrimary,
            primaryContainer = p.primaryContainer,
            onPrimaryContainer = p.onPrimaryContainer,
            secondary = p.secondary,
            onSecondary = p.onSecondary,
            secondaryContainer = p.secondaryContainer,
            onSecondaryContainer = p.onSecondaryContainer,
            tertiary = p.tertiary,
            onTertiary = p.onTertiary,
            surface = IslandBlack,
            onSurface = IslandWhite,
            outline = NeutralGray
        )
    } else {
        lightColorScheme(
            primary = p.primary,
            onPrimary = p.onPrimary,
            primaryContainer = p.primaryContainer,
            onPrimaryContainer = p.onPrimaryContainer,
            secondary = p.secondary,
            onSecondary = p.onSecondary,
            secondaryContainer = p.secondaryContainer,
            onSecondaryContainer = p.onSecondaryContainer,
            tertiary = p.tertiary,
            onTertiary = p.onTertiary,
            surface = IslandWhite,
            onSurface = IslandBlack,
            outline = NeutralGray
        )
    }
}

/**
 * 应用主题。
 *
 * v0.4.0 起颜色不再写死：由 [palette] 选择配色（默认海洋蓝，与旧版一致），
 * [dynamicColor] 为 true 时（Android 12+）才跟随壁纸取色——旧版是无条件开启，
 * 所以机型上"默认蓝"其实会随壁纸变化，用户无法控制。
 */
@Composable
fun ClassIslandTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    palette: ThemePalette = ThemePalette.OCEAN,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> buildColorScheme(palette, darkTheme)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

/** 在动态取色模式下取「实际生效」的 primary，供导航栏/毛玻璃等自绘元素对齐。 */
@Composable
fun effectivePrimary(): Color = MaterialTheme.colorScheme.primary
/** 取某套配色在当前明暗下的主色（非 Composable 上下文可用，供调色预览）。 */
fun themePalettePrimary(palette: ThemePalette, dark: Boolean): Color = palette.colors(dark).primary
