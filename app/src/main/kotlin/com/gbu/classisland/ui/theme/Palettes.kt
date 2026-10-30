// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 外观的「颜色风格」（v0.4.0 外观中心）。
 *
 * 设计约定：色板只定义「主色 primary + 主色容器 primaryContainer」，
 * 其余 onXxx / 次级色 / 第三色都由 [ThemePalette] 的派生函数按明暗自动算出，
 * 这样新增一套配色只需填两项，且深浅两种模式都不会出现颜色对不上、看不清的问题。
 */
enum class ThemePalette(val id: String, val label: String) {
    /** 原有品牌色：海洋蓝（默认，与 v0.3.x 观感一致） */
    OCEAN("ocean", "海洋蓝"),
    /** 青绿：清新课表感 */
    TEAL("teal", "青绿"),
    /** 紫罗兰 */
    VIOLET("violet", "紫罗兰"),
    /** 樱花粉 */
    ROSE("rose", "樱花粉"),
    /** 橙沙 */
    AMBER("amber", "暖橙"),
    /** 森林绿 */
    FOREST("forest", "森林绿"),
    /** 石墨灰：低饱和，适合长时间看课表 */
    GRAPHITE("graphite", "石墨灰");

    companion object {
        fun fromId(id: String?): ThemePalette =
            entries.firstOrNull { it.id == id } ?: OCEAN
    }
}

/** 一套配色在浅色/深色下实际使用的全部颜色。 */
data class PaletteColors(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color
)

/** 浅色模式：主色取较深一档，容器取浅一档。 */
private fun lightOf(p: ThemePalette): PaletteColors = when (p) {
    // 海洋蓝：secondary/tertiary 都取蓝色系内的相邻色（青蓝 / 淡天蓝），
    // 旧版这里用的是绿色 + 橙棕色，和主色完全不搭，是"卡片突然变绿"的根源。
    ThemePalette.OCEAN -> PaletteColors(
        primary = OceanBlue, onPrimary = IslandWhite,
        primaryContainer = OceanBlueContainer, onPrimaryContainer = OceanBlueOnContainer,
        secondary = Color(0xFF2F7EA8), onSecondary = IslandWhite,
        secondaryContainer = Color(0xFFD8ECF7), onSecondaryContainer = Color(0xFF0B3346),
        tertiary = Color(0xFF4A6FA5), onTertiary = IslandWhite
    )
    ThemePalette.TEAL -> PaletteColors(
        primary = Color(0xFF0F766E), onPrimary = IslandWhite,
        primaryContainer = Color(0xFFCCFBF1), onPrimaryContainer = Color(0xFF053B37),
        secondary = Color(0xFF0E7490), onSecondary = IslandWhite,
        secondaryContainer = Color(0xFFCFFAFE), onSecondaryContainer = Color(0xFF083344),
        tertiary = Color(0xFFB45309), onTertiary = IslandWhite
    )
    ThemePalette.VIOLET -> PaletteColors(
        primary = Color(0xFF6D28D9), onPrimary = IslandWhite,
        primaryContainer = Color(0xFFEDE9FE), onPrimaryContainer = Color(0xFF2E1065),
        secondary = Color(0xFFBE185D), onSecondary = IslandWhite,
        secondaryContainer = Color(0xFFFCE7F3), onSecondaryContainer = Color(0xFF500724),
        tertiary = Color(0xFF0F766E), onTertiary = IslandWhite
    )
    ThemePalette.ROSE -> PaletteColors(
        primary = Color(0xFFBE123C), onPrimary = IslandWhite,
        primaryContainer = Color(0xFFFFE4E6), onPrimaryContainer = Color(0xFF4C0519),
        secondary = Color(0xFF9D174D), onSecondary = IslandWhite,
        secondaryContainer = Color(0xFFFCE7F3), onSecondaryContainer = Color(0xFF500724),
        tertiary = Color(0xFF7C3AED), onTertiary = IslandWhite
    )
    ThemePalette.AMBER -> PaletteColors(
        primary = Color(0xFFB45309), onPrimary = IslandWhite,
        primaryContainer = Color(0xFFFEF3C7), onPrimaryContainer = Color(0xFF451A03),
        secondary = Color(0xFFA16207), onSecondary = IslandWhite,
        secondaryContainer = Color(0xFFFEF9C3), onSecondaryContainer = Color(0xFF422006),
        tertiary = Color(0xFF0F766E), onTertiary = IslandWhite
    )
    ThemePalette.FOREST -> PaletteColors(
        primary = Color(0xFF166534), onPrimary = IslandWhite,
        primaryContainer = Color(0xFFDCFCE7), onPrimaryContainer = Color(0xFF052E16),
        secondary = Color(0xFF4D7C0F), onSecondary = IslandWhite,
        secondaryContainer = Color(0xFFECFCCB), onSecondaryContainer = Color(0xFF1A2E05),
        tertiary = Color(0xFFB45309), onTertiary = IslandWhite
    )
    ThemePalette.GRAPHITE -> PaletteColors(
        primary = Color(0xFF374151), onPrimary = IslandWhite,
        primaryContainer = Color(0xFFE5E7EB), onPrimaryContainer = Color(0xFF111827),
        secondary = Color(0xFF4B5563), onSecondary = IslandWhite,
        secondaryContainer = Color(0xFFF3F4F6), onSecondaryContainer = Color(0xFF1F2937),
        tertiary = Color(0xFF6B7280), onTertiary = IslandWhite
    )
}

/** 深色模式：主色整体提亮，容器用深色半透明，保证深底上可读。 */
private fun darkOf(p: ThemePalette): PaletteColors = when (p) {
    ThemePalette.OCEAN -> PaletteColors(
        primary = OceanBlueDark, onPrimary = OceanBlueOnContainer,
        primaryContainer = OceanBlueOnContainer.copy(alpha = 0.7f), onPrimaryContainer = IslandWhite,
        secondary = Color(0xFF7FC1E8), onSecondary = Color(0xFF062031),
        secondaryContainer = Color(0xFF153A4E), onSecondaryContainer = Color(0xFFD8ECF7),
        tertiary = Color(0xFFA8C2E8), onTertiary = Color(0xFF0D2340)
    )
    ThemePalette.TEAL -> PaletteColors(
        primary = Color(0xFF5EEAD4), onPrimary = Color(0xFF042F2E),
        primaryContainer = Color(0xFF134E4A), onPrimaryContainer = Color(0xFFCCFBF1),
        secondary = Color(0xFF67E8F9), onSecondary = Color(0xFF083344),
        secondaryContainer = Color(0xFF155E75), onSecondaryContainer = Color(0xFFCFFAFE),
        tertiary = Color(0xFFFBBF24), onTertiary = Color(0xFF451A03)
    )
    ThemePalette.VIOLET -> PaletteColors(
        primary = Color(0xFFC4B5FD), onPrimary = Color(0xFF2E1065),
        primaryContainer = Color(0xFF4C1D95), onPrimaryContainer = Color(0xFFEDE9FE),
        secondary = Color(0xFFF9A8D4), onSecondary = Color(0xFF500724),
        secondaryContainer = Color(0xFF831843), onSecondaryContainer = Color(0xFFFCE7F3),
        tertiary = Color(0xFF5EEAD4), onTertiary = Color(0xFF042F2E)
    )
    ThemePalette.ROSE -> PaletteColors(
        primary = Color(0xFFFDA4AF), onPrimary = Color(0xFF4C0519),
        primaryContainer = Color(0xFF881337), onPrimaryContainer = Color(0xFFFFE4E6),
        secondary = Color(0xFFF0ABFC), onSecondary = Color(0xFF500724),
        secondaryContainer = Color(0xFF701A45), onSecondaryContainer = Color(0xFFFCE7F3),
        tertiary = Color(0xFFC4B5FD), onTertiary = Color(0xFF2E1065)
    )
    ThemePalette.AMBER -> PaletteColors(
        primary = Color(0xFFFCD34D), onPrimary = Color(0xFF451A03),
        primaryContainer = Color(0xFF78350F), onPrimaryContainer = Color(0xFFFEF3C7),
        secondary = Color(0xFFFDE68A), onSecondary = Color(0xFF422006),
        secondaryContainer = Color(0xFF713F12), onSecondaryContainer = Color(0xFFFEF9C3),
        tertiary = Color(0xFF5EEAD4), onTertiary = Color(0xFF042F2E)
    )
    ThemePalette.FOREST -> PaletteColors(
        primary = Color(0xFF86EFAC), onPrimary = Color(0xFF052E16),
        primaryContainer = Color(0xFF14532D), onPrimaryContainer = Color(0xFFDCFCE7),
        secondary = Color(0xFFBEF264), onSecondary = Color(0xFF1A2E05),
        secondaryContainer = Color(0xFF365314), onSecondaryContainer = Color(0xFFECFCCB),
        tertiary = Color(0xFFFCD34D), onTertiary = Color(0xFF451A03)
    )
    ThemePalette.GRAPHITE -> PaletteColors(
        primary = Color(0xFFD1D5DB), onPrimary = Color(0xFF111827),
        primaryContainer = Color(0xFF374151), onPrimaryContainer = Color(0xFFF9FAFB),
        secondary = Color(0xFF9CA3AF), onSecondary = Color(0xFF111827),
        secondaryContainer = Color(0xFF4B5563), onSecondaryContainer = Color(0xFFF3F4F6),
        tertiary = Color(0xFFE5E7EB), onTertiary = Color(0xFF111827)
    )
}

/** 取某套配色在指定明暗下的颜色。 */
fun ThemePalette.colors(dark: Boolean): PaletteColors = if (dark) darkOf(this) else lightOf(this)

/** 枚举在 Compose 里的展示顺序（设置页按此排列）。 */
val ThemePalette.Companion.all: List<ThemePalette> get() = ThemePalette.entries