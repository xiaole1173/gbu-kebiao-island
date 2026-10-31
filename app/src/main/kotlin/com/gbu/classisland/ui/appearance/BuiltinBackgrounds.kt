// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 内置背景（无需用户导入图片就能换的底色）。
 *
 * 每个条目在浅色/深色下各有一套渐变，保证"纯白模式"里不刺眼、"纯黑模式"里不发光。
 */
data class BuiltinBackground(
    val id: String,
    val label: String,
    /** 是否只在深色模式候选（如深空黑） */
    val darkOnly: Boolean = false,
    val light: kotlin.collections.List<Color>,
    val dark: kotlin.collections.List<Color>
) {
    /** 取当前明暗下的渐变刷子。 */
    fun brush(dark: Boolean): Brush {
        val colors: kotlin.collections.List<Color> = if (dark) this.dark else this.light
        return if (colors.size == 1) Brush.linearGradient(kotlin.collections.listOf(colors[0], colors[0]))
        else Brush.linearGradient(colors)
    }

    /** 取当前明暗下的代表色（用于列表色块预览）。 */
    fun swatch(dark: Boolean): Color = (if (dark) this.dark else this.light).first()
}

object BuiltinBackgrounds {

    /** 纯色（什么都不铺，回到系统 surface 白底/黑底）。 */
    val PLAIN = BuiltinBackground(
        id = "plain",
        label = "纯净底色",
        light = listOf(Color(0xFFFFFFFF)),
        dark = listOf(Color(0xFF000000))
    )

    val WARM_PAPER = BuiltinBackground(
        id = "warm-paper",
        label = "暖纸",
        light = listOf(Color(0xFFFBF0DC), Color(0xFFF7E9D0)),
        dark = listOf(Color(0xFF241B12), Color(0xFF1A130C))
    )

    val MIST = BuiltinBackground(
        id = "mist",
        label = "薄雾",
        light = listOf(Color(0xFFE7F0FE), Color(0xFFDCE9FB)),
        dark = listOf(Color(0xFF0C1420), Color(0xFF080F18))
    )

    val SAGE = BuiltinBackground(
        id = "sage",
        label = "青苔",
        light = listOf(Color(0xFFE5F3E7), Color(0xFFD9EDDC)),
        dark = listOf(Color(0xFF0D1A12), Color(0xFF09130D))
    )

    val DAWN = BuiltinBackground(
        id = "dawn",
        label = "晨光",
        light = listOf(Color(0xFFFFE9E0), Color(0xFFFDDDD0)),
        dark = listOf(Color(0xFF221310), Color(0xFF170D0A))
    )

    val NIGHT = BuiltinBackground(
        id = "night",
        label = "夜色",
        light = listOf(Color(0xFFE4EBF8), Color(0xFFD8E2F4)),
        dark = listOf(Color(0xFF0C1322), Color(0xFF080D18))
    )

    val DEEP = BuiltinBackground(
        id = "deep",
        label = "深空",
        darkOnly = true,
        light = listOf(Color(0xFFE2E6EE), Color(0xFFD6DBE6)),
        dark = listOf(Color(0xFF070A0F), Color(0xFF04060A))
    )

    val ALL: kotlin.collections.List<BuiltinBackground> = kotlin.collections.listOf(PLAIN, WARM_PAPER, MIST, SAGE, DAWN, NIGHT, DEEP)

    fun byId(id: String?): BuiltinBackground = ALL.firstOrNull { it.id == id } ?: PLAIN
}