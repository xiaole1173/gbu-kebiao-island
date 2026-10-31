// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.data.settings.AppearanceSettings
import com.gbu.classisland.data.settings.CustomBackground
import com.gbu.classisland.ui.theme.ThemePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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
    /** 底色不透明度（0 = 全透，1 = 完全不透） */
    val scrimAlpha: Float,
    val translucentCards: Boolean,
    val blurRadius: Float
) {
    val isGlass: Boolean get() = styleMode == AppearanceRepository.STYLE_GLASS
    val hasBackground: Boolean get() = background is ResolvedBackground.Drawn

    /** 卡片等"表面"应该用的颜色：毛玻璃/半透明时留出背景透过来的空间。 */
    fun surface(alpha: Float = if (translucentCards && hasBackground) 0.62f else 1f): Color =
        // 卡片色必须比页面底色亮/暗一档，否则同色融在一起看不出层次：
        // 浅色底 #F5F7FA → 卡片纯白；深色底 #101418 → 卡片 #1B2026。
        (if (dark) Color(0xFF1B2026) else Color(0xFFFFFFFF)).copy(alpha = alpha)

    /** 底部导航栏底色：始终比内容区更实一点，保证图标可读。 */
    fun navSurface(): Color =
        (if (dark) Color(0xFF0C1013) else Color(0xFFFFFFFF))
            .copy(alpha = if (hasBackground) (scrimAlpha * 0.5f + 0.45f).coerceIn(0.55f, 1f) else 1f)
}

/** 解析后的背景：要么不画，要么画一层渐变/图片。 */
sealed class ResolvedBackground {
    /** 不画背景（沿用主题 surface）。 */
    data object None : ResolvedBackground()

    /** 画一层渐变或图片，[alpha] 由用户控制。 */
    class Drawn(
        val kind: Kind,
        val builtin: BuiltinBackground? = null,
        val image: ImageBitmap? = null,
        val imagePath: String = "",
        val alpha: Float = 1f,
        val fullBleed: Boolean = false
    ) : ResolvedBackground() {
        enum class Kind { BUILTIN, IMAGE, WALLPAPER }

        // 手写 equals/hashCode：不比较 ImageBitmap 对象本身（每轮解码都是新对象），
        // 只比较"画哪种、哪张图、多透明"。否则图像对象一换，整棵 UI 就被判定为变化而重建，
        // 表现为切页后旧画面残留。
        override fun equals(other: Any?): Boolean =
            other is Drawn &&
                kind == other.kind &&
                builtin?.id == other.builtin?.id &&
                imagePath == other.imagePath &&
                alpha == other.alpha &&
                fullBleed == other.fullBleed

        override fun hashCode(): Int {
            var h = kind.hashCode()
            h = 31 * h + (builtin?.id?.hashCode() ?: 0)
            h = 31 * h + imagePath.hashCode()
            h = 31 * h + alpha.hashCode()
            h = 31 * h + fullBleed.hashCode()
            return h
        }
    }
}

private const val PREFS_NAME = "appearance_bg_cache"

/**
 * 从设置计算出渲染状态。
 *
 * 图片解码是有代价的，这里按 path+mtime 做进程级缓存，避免每次重组都重新 decode。
 */
object AppearanceResolver {

    private val bitmapCache = LinkedHashMap<String, ImageBitmap>()
    private const val MAX_CACHE = 4

    fun resolve(ctx: Context, s: AppearanceSettings, dark: Boolean): AppearanceState {
        val palette = ThemePalette.fromId(s.paletteId)
        val bg = when (s.backgroundMode) {
            AppearanceRepository.BACKGROUND_MODE_IMAGE -> {
                val entry = s.backgrounds.firstOrNull { it.id == s.currentBackgroundId }
                val bmp = entry?.let { loadCached(it.path) }
                if (entry != null && bmp != null) {
                    ResolvedBackground.Drawn(
                        kind = ResolvedBackground.Drawn.Kind.IMAGE,
                        image = bmp,
                        imagePath = entry.path,
                        alpha = entry.alpha.coerceIn(0f, 1f),
                        fullBleed = s.backgroundFullBleed
                    )
                } else {
                    // 图没了（用户清了数据/文件被删）→ 回退内置，不让界面变成空白
                    ResolvedBackground.Drawn(
                        kind = ResolvedBackground.Drawn.Kind.BUILTIN,
                        builtin = BuiltinBackgrounds.byId(s.builtinBackgroundId),
                        alpha = s.scrimAlpha.coerceIn(0f, 1f),
                        fullBleed = s.backgroundFullBleed
                    )
                }
            }
            AppearanceRepository.BACKGROUND_MODE_BUILTIN -> {
                val builtin = BuiltinBackgrounds.byId(s.builtinBackgroundId)
                // 「纯净底色」= 明确不要任何背景层，直接露出主题的白底/黑底。
                // 这里不能再受"铺满整个界面"开关影响 —— 否则用户开了铺满后
                // 选纯净底色会被当成"有背景"，多压一层灰，再也回不到纯白（旧版的卡死问题）。
                if (builtin.id == BuiltinBackgrounds.PLAIN.id) {
                    ResolvedBackground.None
                } else {
                    ResolvedBackground.Drawn(
                        kind = ResolvedBackground.Drawn.Kind.BUILTIN,
                        builtin = builtin,
                        // 内置色调是"选一个颜色"，不是照片，alpha 固定 1：
                        // 否则透明度滑杆被拖到 0 时所有色调都会变成透明，看起来全是同一个白。
                        alpha = 1f,
                        fullBleed = s.backgroundFullBleed
                    )
                }
            }
            AppearanceRepository.BACKGROUND_MODE_WALLPAPER -> ResolvedBackground.Drawn(
                kind = ResolvedBackground.Drawn.Kind.WALLPAPER,
                alpha = s.scrimAlpha.coerceIn(0f, 1f),
                fullBleed = true
            )
            else -> ResolvedBackground.None
        }
        return AppearanceState(
            settings = s,
            dark = dark,
            palette = palette,
            styleMode = s.styleMode,
            background = bg,
            scrimAlpha = s.scrimAlpha.coerceIn(0f, 1f),
            translucentCards = s.translucentCards,
            blurRadius = s.blurRadius
        )
    }

    private fun loadCached(path: String): ImageBitmap? {
        val f = File(path)
        if (!f.exists()) return null
        val key = path + "#" + f.lastModified()
        bitmapCache[key]?.let { hit ->
            // 命中后挪到队尾，实现 LRU
            bitmapCache.remove(key)
            bitmapCache[key] = hit
            return hit
        }
        val bmp = decodeSampled(f)
        if (bmp == null) {
            return null
        }
        val image = bmp.asImageBitmap()
        bitmapCache[key] = image
        while (bitmapCache.size > MAX_CACHE) {
            val oldest = bitmapCache.keys.firstOrNull() ?: break
            bitmapCache.remove(oldest)
        }
        return image
    }

    /** 按屏幕量级降采样解码，避免 4000x3000 的原图直接把内存吃满。 */
    private fun decodeSampled(f: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        // 目标最长边 2048 足够铺满手机屏，再大只是浪费内存
        while (longest / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(f.absolutePath, opts)
    }.getOrNull()

    /** 导入用户选的图片：拷到私有目录，返回可长期使用的路径。 */
    suspend fun importImage(ctx: Context, source: android.net.Uri, name: String): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.filesDir, "backgrounds").apply { mkdirs() }
                val safe = name.substringBeforeLast('.').take(24)
                    .replace(Regex("[^\\p{L}\\p{N}_-]"), "_")
                    .ifBlank { "bg" }
                val dest = File(dir, "bg_" + System.currentTimeMillis() + "_" + safe + ".jpg")
                ctx.contentResolver.openInputStream(source)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                } ?: return@runCatching null
                dest
            }.getOrNull()
        }

    /** 删除背景文件（删条目时同步清理磁盘）。 */
    fun deleteFile(path: String) {
        runCatching { File(path).takeIf { it.exists() }?.delete() }
    }

    /** 估算一张图的平均亮度，用于自动决定卡片该用浅字还是深字（可选增强）。 */
    fun averageLuminance(bg: ResolvedBackground): Float? {
        if (bg !is ResolvedBackground.Drawn) return null
        if (bg.kind != ResolvedBackground.Drawn.Kind.IMAGE || bg.image == null) return null
        return null
    }
}

/** 供 Composition 读取的当前外观状态（App 根部注入）。 */
val LocalAppearance = staticCompositionLocalOf<AppearanceState> {
    error("LocalAppearance 未注入：应由 outerAppearance() 在根部提供")
}

@Composable
fun rememberAppearance(repo: AppearanceRepository, systemDark: Boolean): AppearanceState {
    val context = LocalContext.current
    val settings by repo.appearance.collectAsState(initial = AppearanceSettings())
    // 用 derivedStateOf 而不是直接 remember：
    // AppearanceState 里带 ImageBitmap，作为 remember 的 key 会因位图对象身份变化而反复重建整棵页面树，
    // 那正是"切页后旧画面残留"的来源。这里只让真正影响渲染的字段驱动重组。
    return remember(context) {
        derivedStateOf {
            AppearanceResolver.resolve(context, settings, settings.isDark(systemDark))
        }
    }.value
}

/** 当前背景是否"偏亮"，决定叠加层要不要压暗以保证文字可读。 */
fun AppearanceState.needsDarkScrim(): Boolean {
    val bg = background
    if (bg !is ResolvedBackground.Drawn) return false
    val base = when (bg.kind) {
        ResolvedBackground.Drawn.Kind.IMAGE -> bg.image?.let { luminanceOf(it) } ?: 0.5f
        ResolvedBackground.Drawn.Kind.BUILTIN -> bg.builtin?.swatch(dark)?.luminance() ?: 0.5f
        else -> 0.5f
    }
    return base > 0.6f && !dark
}

private fun luminanceOf(image: ImageBitmap): Float {
    // 采样 12x12 个点判断整体明暗，比整图逐像素快且足够准（拿到的是 sRGB int）
    return runCatching {
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0) return@runCatching 0.5f
        val pixels = IntArray(w * h)
        image.readPixels(pixels)
        var sum = 0.0
        var n = 0
        val stepX = (w / 12).coerceAtLeast(1)
        val stepY = (h / 12).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                sum += Color(pixels[y * w + x]).luminance()
                n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0) 0.5f else (sum / n).toFloat()
    }.getOrDefault(0.5f)
}

/** 背景候选预览用的代表色。 */
fun CustomBackground.swatch(): Color = Color(0xFF3F4750)