// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth

/**
 * 全屏背景层：把"当前外观"的背景真正画出来。
 *
 * 放在 Scaffold 之外、内容之下，因此任何页面都会共享同一张底。
 * 三层结构（自下而上）：背景图/渐变 → 半透明压暗层（保证文字可读）→ 业务内容。
 */
@Composable
fun AppearanceBackground(
    appearance: AppearanceState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val bg = appearance.background
    // 基础底色：纯白模式 = 白，纯黑模式 = 黑。
    // 没有这一层时，Scaffold 的 containerColor 是透明，会露出系统窗口背景（灰色）。
    val base = if (appearance.dark) Color(0xFF000000) else Color(0xFFFFFFFF)
    Box(modifier = modifier.fillMaxSize().clipToBounds().background(base)) {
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
                    if (img != null) {
                        // 毛玻璃风格下，自定义图片背景同样要模糊——这才是"毛玻璃型透明自定义"。
                        val blurDp = if (appearance.isGlass) appearance.blurRadius else 0f
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = bg.alpha }) {
                            Image(
                                bitmap = img,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (blurDp > 0f) Modifier.blur(blurDp.dp) else Modifier)
                            )
                        }
                    }
                }
                ResolvedBackground.Drawn.Kind.WALLPAPER -> {
                    WallpaperBackdrop(appearance = appearance, modifier = Modifier.fillMaxSize())
                }
            }
            ResolvedBackground.None -> Unit
        }
        // 压暗/提亮层：背景太亮时用深色 scrim，太暗时用浅色 scrim，
        // 保证前景文字在任何背景下都有对比度（这是毛玻璃风格能用的前提）。
        if (appearance.hasBackground) {
            val scrim = if (appearance.dark) {
                Color.Black.copy(alpha = 0.42f)
            } else if (appearance.needsDarkScrim()) {
                Color.Black.copy(alpha = 0.16f)
            } else {
                Color.White.copy(alpha = 0.10f)
            }
            Box(Modifier.fillMaxSize().background(scrim))
        }
        content()
    }
}

/**
 * 实时读取系统壁纸并绘制。
 *
 * 安卓没有"读取当前桌面实时合成画面"的公开 API，能拿到的是壁纸本身
 * （WallpaperManager.drawable）。配合 [Modifier.blur] 就是"毛玻璃透出桌面"的效果：
 * 显示的是壁纸而不是 app 后面其它窗口的实时画面——后者需要无障碍截屏，功耗与稳定性都不合适。
 */
@Composable
fun WallpaperBackdrop(appearance: AppearanceState, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var bitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    DisposableEffect(reloadKey) {
        val handle = WallpaperLoader.load(context) { bmp ->
            bitmap = bmp?.asImageBitmap()
        }
        onDispose { handle.cancel() }
    }

    val blurDp = appearance.blurRadius
    Box(modifier.fillMaxSize()) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(Modifier),
                alpha = appearance.scrimAlpha
            )
        } else {
            // 读不到壁纸（部分模拟器/精简 ROM 没有壁纸服务）：退化成主题渐变兜底，
            // 至少毛玻璃风格下仍有层次感，而不是一片纯黑。
            ComposeCanvas(Modifier.fillMaxSize()) {
                val primary = com.gbu.classisland.ui.theme.themePalettePrimary(
                    appearance.palette, appearance.dark
                )
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            primary.copy(alpha = if (appearance.dark) 0.30f else 0.20f),
                            if (appearance.dark) Color(0xFF0B0F14) else Color(0xFFF2F6FB),
                            if (appearance.dark) Color(0xFF05070A) else Color(0xFFFAFCFF)
                        )
                    )
                )
            }
        }
    }
}

/** 壁纸加载：主线程外解码 + 可取消。 */
object WallpaperLoader {

    class Handle(private val cancelled: () -> Unit) {
        fun cancel() = cancelled()
    }

    fun load(
        context: Context,
        onReady: (Bitmap?) -> Unit
    ): Handle {
        var cancelled = false
        val handler = Handler(Looper.getMainLooper())
        val thread = Thread {
            val bmp: Bitmap? = runCatching {
                val wm = android.app.WallpaperManager.getInstance(context)
                var out: Bitmap? = null
                // 第一条路：drawable（兼容性最好）
                runCatching {
                    val d = wm.drawable
                    if (d != null) {
                        val w = d.intrinsicWidth.coerceAtLeast(1)
                        val h = d.intrinsicHeight.coerceAtLeast(1)
                        val sc = if (w > 1080) 1080f / w else 1f
                        val tw = (w * sc).toInt().coerceAtLeast(1)
                        val th = (h * sc).toInt().coerceAtLeast(1)
                        val bmpOut = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                        val cv = Canvas(bmpOut)
                        d.setBounds(Rect(0, 0, tw, th))
                        d.draw(cv)
                        out = bmpOut
                    }
                }
                out
            }.getOrNull()
            if (!cancelled) handler.post { if (!cancelled) onReady(bmp) }
        }
        thread.isDaemon = true
        thread.start()
        return Handle { cancelled = true }
    }
}

/** 卡片/面板的"表面"颜色：毛玻璃时半透明，普通模式不透明。 */
@Composable
fun surfaceColor(appearance: AppearanceState, baseAlpha: Float = 0.62f): Color =
    appearance.surface(baseAlpha)

/** 底部导航栏底色。 */
fun navSurfaceColor(appearance: AppearanceState): Color = appearance.navSurface()