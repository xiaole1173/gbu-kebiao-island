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
    // 底色用主题 surface（浅色 #F5F7FA / 深色 #101418），不是纯白纯黑：
    // 卡片是白色/深色面板，底色同为纯白时两者完全融在一起，看不出任何层次。
    val base = if (appearance.dark) Color(0xFF101418) else Color(0xFFF5F7FA)
    val desktopThrough = bg is ResolvedBackground.Drawn &&
        bg.kind == ResolvedBackground.Drawn.Kind.WALLPAPER &&
        bg.image == null
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .then(if (desktopThrough) Modifier else Modifier.background(base))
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
        // 压暗层只用于"照片类背景"（自定义图片 / 桌面壁纸）：
        // 照片明暗不可控，必须压一层才能保证文字可读。
        // 内置色调是我们自己挑的颜色，对比度已经可控，再加压暗会把它糊成一片灰
        // （旧版就是在这里对内置色无条件叠 16%/42% 黑，导致所有色调看起来都一样）。
        val photoLike = when (val b = appearance.background) {
            is ResolvedBackground.Drawn ->
                b.kind == ResolvedBackground.Drawn.Kind.IMAGE ||
                    b.kind == ResolvedBackground.Drawn.Kind.WALLPAPER
            else -> false
        }
        if (photoLike) {
            // 「透明度」滑块直接控制背景被盖住多少：
            //   0%   = 完全透明，后方 / 壁纸完全可见
            //   100% = 几乎完全遮住，回到接近纯色底
            // 旧版这里把 alpha 写死了（深色固定 32% 黑），所以滑块拖到哪都没反应——
            // 这正是"调整之后完全没有区别"的原因。
            val veil = (if (appearance.dark) Color(0xFF101418) else Color(0xFFF5F7FA))
                .copy(alpha = (appearance.scrimAlpha * 0.94f).coerceIn(0f, 0.94f))
            Box(Modifier.fillMaxSize().background(veil))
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
            // 拿不到壁纸位图（MIUI / Android 13+ 会拒绝读取壁纸，见 WallpaperLoad 日志）。
            // 退化成一层次色调渐变，至少不会白屏；界面上会提示用户改用「自定义图片」。
            val primary = com.gbu.classisland.ui.theme.themePalettePrimary(
                appearance.palette, appearance.dark
            )
            ComposeCanvas(Modifier.fillMaxSize()) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            primary.copy(alpha = if (appearance.dark) 0.26f else 0.16f),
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

    private const val TAG = "WallpaperLoad"

    fun load(
        context: Context,
        onReady: (Bitmap?) -> Unit
    ): Handle {
        var cancelled = false
        val handler = Handler(Looper.getMainLooper())
        val thread = Thread {
            val bmp = readWallpaper(context)
            if (!cancelled) handler.post { if (!cancelled) onReady(bmp) }
        }
        thread.isDaemon = true
        thread.start()
        return Handle { cancelled = true }
    }

    /**
     * 读系统壁纸，按成功率从高到低尝试三条路。
     *
     * - drawable：普通静态壁纸，最常用
     * - getWallpaperFile(FLAG_SYSTEM)：直接拿壁纸文件解码，绕过 Drawable 包装
     *   （drawable 为空的 ROM 上这条路往往能成功）
     *
     * 读不到最常见的原因是**动态壁纸**：Live Wallpaper 没有静态位图，任何 API 都拿不到。
     * 这时返回 null，由界面退化成渐变底并提示用户。
     */
    fun readWallpaper(context: Context): Bitmap? {
        val wm = runCatching { android.app.WallpaperManager.getInstance(context) }.getOrElse {
            android.util.Log.w(TAG, "getInstance failed: " + it.message)
            return null
        }
        val maxW = 1080

        // ① Drawable
        runCatching {
            val d = wm.drawable
            if (d == null) {
                android.util.Log.w(TAG, "① drawable == null")
            } else {
                val w = d.intrinsicWidth.coerceAtLeast(1)
                val h = d.intrinsicHeight.coerceAtLeast(1)
                val sc = if (w > maxW) maxW.toFloat() / w else 1f
                val tw = (w * sc).toInt().coerceAtLeast(1)
                val th = (h * sc).toInt().coerceAtLeast(1)
                val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                d.setBounds(Rect(0, 0, tw, th))
                d.draw(Canvas(out))
                android.util.Log.i(TAG, "① drawable OK " + tw + "x" + th)
                return out
            }
        }.onFailure { android.util.Log.w(TAG, "① drawable threw: " + it) }

        // ③ getWallpaperFile → 解码
        runCatching {
            val pfd = wm.getWallpaperFile(android.app.WallpaperManager.FLAG_SYSTEM)
            if (pfd == null) {
                android.util.Log.w(TAG, "③ wallpaperFile == null（很可能是动态壁纸）")
            } else {
                pfd.use { fd ->
                    val opts = android.graphics.BitmapFactory.Options()
                    val b = android.graphics.BitmapFactory.decodeFileDescriptor(fd.fileDescriptor, null, opts)
                    if (b != null) {
                        val sc = if (b.width > maxW) maxW.toFloat() / b.width else 1f
                        val out = if (sc < 1f) Bitmap.createScaledBitmap(
                            b, (b.width * sc).toInt(), (b.height * sc).toInt(), true
                        ) else b
                        android.util.Log.i(TAG, "③ wallpaperFile OK " + out.width + "x" + out.height)
                        return out
                    }
                }
            }
        }.onFailure { android.util.Log.w(TAG, "③ wallpaperFile threw: " + it) }

        android.util.Log.e(TAG, "all paths failed; isWallpaperSupported=" +
            runCatching { wm.isWallpaperSupported }.getOrNull())
        return null
    }
}

/** 卡片/面板的"表面"颜色：毛玻璃时半透明，普通模式不透明。 */
@Composable
fun surfaceColor(appearance: AppearanceState, baseAlpha: Float = 0.62f): Color =
    appearance.surface(baseAlpha)

/** 底部导航栏底色。 */
fun navSurfaceColor(appearance: AppearanceState): Color = appearance.navSurface()