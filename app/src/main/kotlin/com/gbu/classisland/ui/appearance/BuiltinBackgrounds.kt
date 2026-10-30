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
        light = listOf(Color(0xFFFFFBF3), Color(0xFFF7F1E6)),
        dark = listOf(Color(0xFF141210), Color(0xFF0C0B0A))
    )

    val MIST = BuiltinBackground(
        id = "mist",
        label = "薄雾",
        light = listOf(Color(0xFFF7FAFF), Color(0xFFEDF3FA)),
        dark = listOf(Color(0xFF0E1418), Color(0xFF080C10))
    )

    val SAGE = BuiltinBackground(
        id = "sage",
        label = "青苔",
        light = listOf(Color(0xFFF6FAF6), Color(0xFFE8F1E9)),
        dark = listOf(Color(0xFF0D1512), Color(0xFF070D0B))
    )

    val DAWN = BuiltinBackground(
        id = "dawn",
        label = "晨光",
        light = listOf(Color(0xFFFFF7F5), Color(0xFFFDEBE7)),
        dark = listOf(Color(0xFF170F0E), Color(0xFF0C0808))
    )

    val NIGHT = BuiltinBackground(
        id = "night",
        label = "夜色",
        darkOnly = false,
        light = listOf(Color(0xFFF4F6FA), Color(0xFFE9EEF6)),
        dark = listOf(Color(0xFF101826), Color(0xFF070B12))
    )

    val DEEP = BuiltinBackground(
        id = "deep",
        label = "深空",
        darkOnly = true,
        light = listOf(Color(0xFFF2F4F7), Color(0xFFE7EBF2)),
        dark = listOf(Color(0xFF0A0E14), Color(0xFF04060A))
    )

    val ALL: kotlin.collections.List<BuiltinBackground> = kotlin.collections.listOf(PLAIN, WARM_PAPER, MIST, SAGE, DAWN, NIGHT, DEEP)

    fun byId(id: String?): BuiltinBackground = ALL.firstOrNull { it.id == id } ?: PLAIN
}