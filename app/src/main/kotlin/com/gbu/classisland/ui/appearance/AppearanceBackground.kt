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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.gbu.classisland.ui.theme.colors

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
                        // 照片明暗不可控：按整张图的明暗选一层很薄的压暗/提亮层，
                        // 让浮在背景上的文字统一用浅色或深色前景（见 AppearanceState.photoForegroundIsLight）。
                        // 毛玻璃下薄层很轻，壁纸的颜色和明暗都保留下来；不再用整页白底盖住壁纸。
                        val fgLight = appearance.photoForegroundIsLight() ?: false
                        val a = photoScrimAlpha(appearance.dark, appearance.isGlass, fgLight)
                        if (a > 0f) {
                            val scrim = photoScrimColor(appearance.dark, fgLight).copy(alpha = a)
                            Box(Modifier.fillMaxSize().background(scrim))
                        }
                    }
                }
                ResolvedBackground.Drawn.Kind.AMBIENT -> {
                    AmbientBackdrop(appearance, Modifier.fillMaxSize())
                }
            }
            ResolvedBackground.None -> Unit
        }
        content()
    }
}

/**
 * 纯白/纯黑模式下没有选任何背景、但打开了毛玻璃时的默认「主题氛围底」：
 * 以当前色板的主色/辅色在浅底（或深底）上铺一层柔和的渐变光晕。
 * 它只作为磨砂玻璃下方的底图，颜色克制，不抢内容；切回普通风格即恢复纯净底色。
 */
@Composable
private fun AmbientBackdrop(appearance: AppearanceState, modifier: Modifier = Modifier) {
    val dark = appearance.dark
    val p = appearance.palette.colors(dark)
    val base = if (dark) Color(0xFF0C1219) else Color(0xFFF3F6FB)
    val c1 = lerp(base, p.primary, if (dark) 0.34f else 0.20f)
    val c2 = lerp(base, p.secondary, if (dark) 0.24f else 0.12f)
    val glowA = p.primary.copy(alpha = if (dark) 0.38f else 0.24f)
    val glowB = p.secondary.copy(alpha = if (dark) 0.28f else 0.16f)
    ComposeCanvas(modifier) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(c1, base, c2),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(glowA, Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.08f),
                radius = size.width * 0.95f
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(glowB, Color.Transparent),
                center = Offset(size.width * 0.92f, size.height * 0.72f),
                radius = size.width * 1.05f
            )
        )
    }
}
