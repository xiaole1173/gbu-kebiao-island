// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 全屏背景层：把"当前外观"的背景真正画出来。
 *
 * 放在 Scaffold 之外、内容之下，因此任何页面都会共享同一张底。
 * 结构（自下而上）：底色 → 背景（渐变/图片，可在毛玻璃风格下整体模糊）→ 照片类背景的可读性薄层 → 业务内容。
 *
 * 不透明度只作用在"图片自身"这一层：0% = 只剩底色，100% = 图片完整显示。
 * 不再用一层底色去盖图片（旧版把滑杆值当成遮盖层 alpha，默认 100% 时等于用 94% 的底色把图片糊掉，
 * 所以自定义图片看起来永远是一片白/黑）。
 */
@Composable
fun AppearanceBackground(
    appearance: AppearanceState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val bg = appearance.background
    // 基础底色：浅色 #F5F7FA / 深色 #101418。
    // 底色用主题 surface 而不是纯白纯黑：卡片是白色/深色面板，底色同为纯白时两者完全融在一起，看不出层次。
    val base = if (appearance.dark) Color(0xFF101418) else Color(0xFFF5F7FA)
    val density = LocalDensity.current
    val blurPx = with(density) { appearance.blurRadius.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(base)
    ) {
        when (bg) {
            is ResolvedBackground.Drawn -> when (bg.kind) {
                ResolvedBackground.Drawn.Kind.BUILTIN -> {
                    val brush = bg.builtin?.brush(appearance.dark)
                    if (brush != null) {
                        ComposeCanvas(Modifier.fillMaxSize()) {
                            drawRect(brush = brush, alpha = bg.alpha)
                        }
                    }
                }
                ResolvedBackground.Drawn.Kind.IMAGE -> {
                    val img = bg.image
                    if (img != null && bg.alpha > 0f) {
                        // 毛玻璃：把整张背景图真实模糊（RenderEffect / Skia blur），
                        // 卡片再以半透明表面压在上面，才是"磨砂玻璃"的观感；
                        // 普通风格：原图清晰显示，卡片不透明。
                        val blur = appearance.isGlass && blurPx > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = bg.alpha
                                    if (blur) {
                                        renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                                    }
                                }
                        ) {
                            Image(
                                bitmap = img,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        // 照片明暗不可控：叠一层很薄的主题底色，保证直接浮在背景上的文字可读。
                        // 这层与「不透明度」滑杆无关，固定且克制；毛玻璃已经把背景抹匀，所以更薄。
                        val veil = photoVeil(appearance.dark, bg.luminance, appearance.isGlass)
                        if (veil.alpha > 0f) {
                            Box(Modifier.fillMaxSize().background(veil))
                        }
                    }
                }
            }
            ResolvedBackground.None -> Unit
        }
        content()
    }
}

/**
 * 照片类背景上的可读性薄层颜色。
 *
 * - 浅色外观：底色是浅的、文字是黑的；照片越暗越需要浅色薄层把底提亮。
 * - 深色外观：文字是白的；照片越亮越需要深色薄层压一压。
 * - 毛玻璃风格下背景已被模糊成柔和色块，薄层更轻，保留透出来的颜色。
 */
private fun photoVeil(dark: Boolean, luminance: Float, glass: Boolean): Color {
    return if (dark) {
        val a = when {
            glass -> 0.22f
            luminance > 0.55f -> 0.40f
            else -> 0.26f
        }
        Color(0xFF101418).copy(alpha = a)
    } else {
        val a = when {
            glass -> 0.14f
            luminance < 0.45f -> 0.38f
            else -> 0.14f
        }
        Color(0xFFF5F7FA).copy(alpha = a)
    }
}
