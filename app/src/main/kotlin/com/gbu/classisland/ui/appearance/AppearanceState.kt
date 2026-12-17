// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.data.settings.AppearanceSettings
import com.gbu.classisland.ui.theme.ThemePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 毛玻璃风格下卡片的半透明度：让背景的模糊影像透出来，同时保证卡内文字可读。 */
const val GLASS_CARD_ALPHA = 0.62f

/**
 * 外观渲染状态：把 [AppearanceSettings] 解析成 UI 直接可用的稳定快照。
 *
 * 之所以单独包一层：设置是异步流，界面每帧都去算"当前背景是哪张图/什么颜色"既慢又会让
 * 重组不稳定；这里集中算一次，其余地方只读。
 */
@Immutable
data class AppearanceState(
    val settings: AppearanceSettings,
    val dark: Boolean,
    val palette: ThemePalette,
    val styleMode: String,
    val background: ResolvedBackground,
    val blurRadius: Float
) {
    /** 毛玻璃风格：背景整体模糊，卡片/面板同时半透明。 */
    val isGlass: Boolean get() = styleMode == AppearanceRepository.STYLE_GLASS
    val hasBackground: Boolean get() = background is ResolvedBackground.Drawn

    /**
     * 卡片等"表面"的颜色。
     *
     * - 普通风格：始终不透明（干净、文字对比度最高）。
     * - 毛玻璃风格且有背景：半透明，让模糊后的背景透上来。
     *   「卡片半透明」不再是独立开关——它就是毛玻璃风格的一部分。
     */
    fun surface(alpha: Float = if (isGlass && hasBackground) GLASS_CARD_ALPHA else 1f): Color =
        // 卡片色必须比页面底色亮/暗一档，否则同色融在一起看不出层次：
        // 浅色底 #F5F7FA → 卡片纯白；深色底 #101418 → 卡片 #1B2026。
        (if (dark) Color(0xFF1B2026) else Color(0xFFFFFFFF)).copy(alpha = alpha)

    /**
     * 底部导航栏背后是否偏暗（true = 图标/文字应该用浅色）。
     *
     * - 没有背景、或内置底色：返回 null，沿用主题自己的配色（内置底色本就跟随明暗各有一套）。
     * - 自定义图片：按图片底部区域的亮度 + 压暗/提亮薄层 + 图片自身不透明度估算最终亮度，
     *   深色返回 true、浅色返回 false。这样导航栏不需要任何底板/渐变，直接浮在背景上也看得清。
     */
    fun navForegroundIsLight(): Boolean? {
        val bg = background as? ResolvedBackground.Drawn ?: return null
        if (bg.kind != ResolvedBackground.Drawn.Kind.IMAGE || bg.image == null) return null
        return effectiveNavLuminance(dark, isGlass, bg.alpha, bg.luminance, bg.bottomLuminance) < 0.46f
    }

}

/** 估算自定义图片背景在底部导航栏处的最终亮度（含图片不透明度与可读性薄层）。 */
internal fun effectiveNavLuminance(
    dark: Boolean,
    glass: Boolean,
    alpha: Float,
    luminance: Float,
    bottomLuminance: Float
): Float {
    val veil = photoVeilAlpha(dark, luminance, glass)
    val base = if (dark) 0.02f else 0.93f
    val under = alpha * bottomLuminance + (1 - alpha) * base
    return veil * base + (1 - veil) * under
}

/**
 * 照片背景上那层可读性薄层的 alpha（浅色模式用浅色薄层提亮，深色模式用深色薄层压暗）。
 * 毛玻璃风格下背景已被模糊抹匀，薄层更轻；普通风格按照片平均亮度自适应。
 */
internal fun photoVeilAlpha(dark: Boolean, luminance: Float, glass: Boolean): Float =
    if (dark) {
        when {
            glass -> 0.22f
            luminance > 0.55f -> 0.40f
            else -> 0.26f
        }
    } else {
        when {
            glass -> 0.14f
            luminance < 0.45f -> 0.38f
            else -> 0.14f
        }
    }

/** 解析后的背景：要么不画，要么画一层渐变/图片。 */
sealed class ResolvedBackground {
    /** 不画背景（沿用主题 surface）。 */
    data object None : ResolvedBackground()

    /** 画一层渐变或图片。 */
    class Drawn(
        val kind: Kind,
        val builtin: BuiltinBackground? = null,
        val image: ImageBitmap? = null,
        val imagePath: String = "",
        /** 图片自身的不透明度（0 = 只剩底色，1 = 完整显示）；内置渐变恒为 1。 */
        val alpha: Float = 1f,
        /** 图片平均亮度（0..1），决定照片背景上叠多厚的可读性薄层。 */
        val luminance: Float = 0.5f,
        /** 图片底部区域的亮度（0..1），用于决定底部导航栏用浅色还是深色图标。 */
        val bottomLuminance: Float = 0.5f
    ) : ResolvedBackground() {
        enum class Kind { BUILTIN, IMAGE }

        // 手写 equals/hashCode：不比较 ImageBitmap 对象本身（每轮解码都是新对象），
        // 只比较"画哪种、哪张图、多透明"。否则图像对象一换，整棵 UI 就被判定为变化而重建。
        override fun equals(other: Any?): Boolean =
            other is Drawn &&
                kind == other.kind &&
                builtin?.id == other.builtin?.id &&
                imagePath == other.imagePath &&
                alpha == other.alpha &&
                luminance == other.luminance &&
                bottomLuminance == other.bottomLuminance

        override fun hashCode(): Int {
            var h = kind.hashCode()
            h = 31 * h + (builtin?.id?.hashCode() ?: 0)
            h = 31 * h + imagePath.hashCode()
            h = 31 * h + alpha.hashCode()
            h = 31 * h + luminance.hashCode()
            h = 31 * h + bottomLuminance.hashCode()
            return h
        }
    }
}

/**
 * 从设置计算出渲染状态。
 *
 * 图片解码是有代价的，这里按 path+mtime 做进程级缓存，避免每次重组都重新 decode。
 */
object AppearanceResolver {

    private class Cached(val image: ImageBitmap, val luminance: Float, val bottomLuminance: Float)

    private val bitmapCache = LinkedHashMap<String, Cached>()
    private const val MAX_CACHE = 4

    fun resolve(ctx: Context, s: AppearanceSettings, dark: Boolean): AppearanceState {
        val palette = ThemePalette.fromId(s.paletteId)
        val bg = when (s.backgroundMode) {
            AppearanceRepository.BACKGROUND_MODE_IMAGE -> {
                val entry = s.backgrounds.firstOrNull { it.id == s.currentBackgroundId }
                val cached = entry?.let { loadCached(it.path) }
                if (entry != null && cached != null) {
                    ResolvedBackground.Drawn(
                        kind = ResolvedBackground.Drawn.Kind.IMAGE,
                        image = cached.image,
                        imagePath = entry.path,
                        alpha = entry.opacity.coerceIn(0f, 1f),
                        luminance = cached.luminance,
                        bottomLuminance = cached.bottomLuminance
                    )
                } else {
                    // 图没了（用户清了数据/文件被删）→ 回到干净的主题底色，不让界面变成空白
                    ResolvedBackground.None
                }
            }
            AppearanceRepository.BACKGROUND_MODE_BUILTIN -> {
                val builtin = BuiltinBackgrounds.byId(s.builtinBackgroundId)
                // 「纯净底色」= 不画背景层，直接露出主题的白底/黑底。
                if (builtin.id == BuiltinBackgrounds.PLAIN.id) {
                    ResolvedBackground.None
                } else {
                    ResolvedBackground.Drawn(
                        kind = ResolvedBackground.Drawn.Kind.BUILTIN,
                        builtin = builtin,
                        // 内置色调是"选一个颜色"，不是照片，固定不透明。
                        alpha = 1f
                    )
                }
            }
            else -> ResolvedBackground.None
        }
        return AppearanceState(
            settings = s,
            dark = dark,
            palette = palette,
            styleMode = s.styleMode,
            background = bg,
            blurRadius = s.blurRadius.coerceIn(0f, 40f)
        )
    }

    private fun loadCached(path: String): Cached? {
        val f = File(path)
        if (!f.exists()) return null
        val key = path + "#" + f.lastModified() + "#" + f.length()
        bitmapCache[key]?.let { hit ->
            // 命中后挪到队尾，实现 LRU
            bitmapCache.remove(key)
            bitmapCache[key] = hit
            return hit
        }
        val bmp = decodeSampled(f) ?: return null
        val (lum, bottomLum) = averageLuminance(bmp)
        val cached = Cached(bmp.asImageBitmap(), lum, bottomLum)
        bitmapCache[key] = cached
        while (bitmapCache.size > MAX_CACHE) {
            val oldest = bitmapCache.keys.firstOrNull() ?: break
            bitmapCache.remove(oldest)
        }
        return cached
    }

    /** 按屏幕量级降采样解码，避免 4000x3000 的原图直接把内存吃满。 */
    private fun decodeSampled(f: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        // 目标最长边 2048 足够铺满手机屏，再大只是浪费内存
        while (longest / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(f.absolutePath, opts)
    }.getOrNull()

    /**
     * 采样 12×12 个点估算图片平均亮度，以及底部三行（屏幕底部导航栏背后大致位置）的平均亮度。
     * 只用于决定薄层厚度与导航栏图标明暗，不参与任何精确计算。
     */
    private fun averageLuminance(bmp: Bitmap): Pair<Float, Float> = runCatching {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return@runCatching (0.5f to 0.5f)
        var sum = 0.0
        var n = 0
        var bottomSum = 0.0
        var bottomN = 0
        for (iy in 0 until 12) {
            val y = ((iy + 0.5f) * h / 12f).toInt().coerceIn(0, h - 1)
            for (ix in 0 until 12) {
                val x = ((ix + 0.5f) * w / 12f).toInt().coerceIn(0, w - 1)
                val l = Color(bmp.getPixel(x, y)).luminance()
                sum += l
                n++
                if (iy >= 9) {
                    bottomSum += l
                    bottomN++
                }
            }
        }
        val avg = if (n == 0) 0.5f else (sum / n).toFloat()
        val bottom = if (bottomN == 0) 0.5f else (bottomSum / bottomN).toFloat()
        avg to bottom
    }.getOrDefault(0.5f to 0.5f)

    /** 导入用户选的图片：拷到私有目录，返回可长期使用的路径。 */
    suspend fun importImage(ctx: Context, source: android.net.Uri, name: String): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.filesDir, "backgrounds").apply { mkdirs() }
                val safe = name.substringBeforeLast('.').take(24)
                    .replace(Regex("[^\\p{L}\\p{N}_-]"), "_")
                    .ifBlank { "bg" }
                val dest = File(dir, "bg_" + System.currentTimeMillis() + "_" + safe + ".img")
                ctx.contentResolver.openInputStream(source)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                } ?: return@runCatching null
                if (dest.length() <= 0L) {
                    dest.delete()
                    return@runCatching null
                }
                dest
            }.getOrNull()
        }

    /** 删除背景文件（删条目时同步清理磁盘）。 */
    fun deleteFile(path: String) {
        runCatching { File(path).takeIf { it.exists() }?.delete() }
    }
}

/** 供 Composition 读取的当前外观状态（App 根部注入）。 */
val LocalAppearance = staticCompositionLocalOf<AppearanceState> {
    error("LocalAppearance 未注入：应由 ProvideAppearance 在根部提供")
}

@Composable
fun rememberAppearance(repo: AppearanceRepository, systemDark: Boolean): AppearanceState {
    val context = LocalContext.current
    val settings by repo.appearance.collectAsState(initial = AppearanceSettings())
    // 直接按（设置 + 当前系统明暗）计算：位图有进程级缓存，不会重复解码。
    // 不能把 systemDark 关进只认 context 的 remember 里，否则运行中切换系统明暗时不会跟着变。
    return remember(context, settings, systemDark) {
        AppearanceResolver.resolve(context, settings, settings.isDark(systemDark))
    }
}
