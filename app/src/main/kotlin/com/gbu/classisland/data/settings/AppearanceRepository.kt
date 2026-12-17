// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.data.settings

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 一张用户保存的自定义背景。
 *
 * [path] 指向应用私有目录里的图片副本（导入时已落盘拷贝，不依赖系统相册的临时授权 URI——
 * 那样重启或清理缓存后就再也读不到图了）。
 */
@Serializable
data class CustomBackground(
    val id: String,
    /** 用户在列表里看到的名字，默认用导入时的文件名 */
    val name: String,
    /** 私有目录里的绝对路径 */
    val path: String,
    /**
     * 这张背景自身的强度 / 图层 alpha（0..1，1 = 原图完整显示，0 = 完全融入主题底色）。
     * 界面文案叫「背景强度」：底层是纯白/纯黑底色，降低它视觉上像明暗变化，本质是向底色淡出。
     *
     * 注意字段名是 opacity 而不是旧版的 alpha：旧版把「不透明度」错误地叠加到了压暗层上，
     * 存下来的 alpha 值不可信；换字段名后旧 JSON 里的 alpha 会被忽略，已保存的图片按 1 正常显示。
     */
    val opacity: Float = 1f,
    /** 创建时间，用于列表排序 */
    val createdAt: Long = 0L
)

/**
 * 外观相关设置（v0.4.0「外观」中心）。
 *
 * 单独拆一份而不是塞进 [AppSettings]：外观改动频率高（拖滑杆会连续写盘），
 * 而课表页/提醒调度订阅的是 [AppSettings]，混在一起会让课表无谓重组。
 */
data class AppearanceSettings(
    /** 明暗模式：system / light / dark */
    val themeMode: String = "system",
    /** 颜色风格（见 ui.theme.ThemePalette） */
    val paletteId: String = "ocean",
    /** 是否跟随系统壁纸取色（Android 12+ 的 Material You，由系统提供色板，不读取壁纸本身） */
    val paletteDynamic: Boolean = false,

    /** 整体风格：normal / glass（glass = 背景模糊 + 卡片半透明） */
    val styleMode: String = "normal",
    /** 背景层：builtin / image（旧版的 none、wallpaper 在解码时归一化） */
    val backgroundMode: String = "builtin",
    /** 内置底色 id（见 ui.appearance.BuiltinBackgrounds）；plain = 纯净底色 */
    val builtinBackgroundId: String = "plain",
    /** 当前选中的自定义背景 id */
    val currentBackgroundId: String = "",
    /** 已保存的全部自定义背景 */
    val backgrounds: List<CustomBackground> = emptyList(),
    /** 毛玻璃模糊半径（dp），0 = 不模糊 */
    val blurRadius: Float = 18f,

    /** 底部菜单项顺序（Screen.route 列表；缺项或乱序时由 UI 侧归一化） */
    val navOrder: List<String> = listOf("week", "today", "academic", "appearance", "settings"),
    /** 「外观」入口在底部菜单的位置；-1 = 不显示在底部菜单（只从设置页进） */
    val appearanceNavIndex: Int = 3,
    /** 启动默认进入的界面 route */
    val startRoute: String = "week"
) {
    /** 是否为深色外观（system 时按系统）。 */
    fun isDark(systemDark: Boolean): Boolean = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
}

object AppearanceKeys {
    val THEME_MODE = stringPreferencesKey("ap_theme_mode")
    val PALETTE_ID = stringPreferencesKey("ap_palette_id")
    val PALETTE_DYNAMIC = booleanPreferencesKey("ap_palette_dynamic")
    val STYLE_MODE = stringPreferencesKey("ap_style_mode")
    val BACKGROUND_MODE = stringPreferencesKey("ap_background_mode")
    val BUILTIN_BG_ID = stringPreferencesKey("ap_builtin_bg_id")
    val CURRENT_BG_ID = stringPreferencesKey("ap_current_bg_id")
    val BACKGROUNDS = stringPreferencesKey("ap_backgrounds_json")
    val BLUR_RADIUS = floatPreferencesKey("ap_blur_radius")
    val NAV_ORDER = stringPreferencesKey("ap_nav_order")
    val APPEARANCE_NAV_INDEX = intPreferencesKey("ap_appearance_nav_index")
    val START_ROUTE = stringPreferencesKey("ap_start_route")
    /** 旧版设置里就存在的明暗键，升级时迁移过来（保留用户已经做过的选择） */
    val LEGACY_THEME_MODE = stringPreferencesKey("theme_mode")
}

private const val BUILTIN_PLAIN = "plain"

private val appearanceJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private fun Preferences.readBackgrounds(): List<CustomBackground> {
    val raw = this[AppearanceKeys.BACKGROUNDS]
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching { appearanceJson.decodeFromString<List<CustomBackground>>(raw) }
        .getOrDefault(emptyList())
        .filter { it.id.isNotBlank() && it.path.isNotBlank() }
}

/** 把旧版本（含已删除的 none / wallpaper）的存储值归一化成现行模型。 */
internal fun normalizeBackgroundMode(rawMode: String?): Pair<String, String?> {
    return when (rawMode) {
        "image" -> "image" to null
        "builtin" -> "builtin" to null
        // 旧默认值：没有任何背景层 → 现在等同于「纯净底色」，而不是暖纸
        "none" -> "builtin" to BUILTIN_PLAIN
        // 「桌面壁纸」已删除：回退到内置底色（保留用户上次选的内置色）
        "wallpaper" -> "builtin" to null
        else -> "builtin" to BUILTIN_PLAIN
    }
}

internal fun Preferences.decodeAppearance(): AppearanceSettings {
    val d = AppearanceSettings()
    val navRaw = this[AppearanceKeys.NAV_ORDER]
    val navOrder = if (navRaw.isNullOrBlank()) d.navOrder
    else navRaw.split(",").map { it.trim() }.filter { it.isNotBlank() }

    val rawMode = this[AppearanceKeys.BACKGROUND_MODE] ?: d.backgroundMode
    val (normalizedMode, forcedBuiltinId) = normalizeBackgroundMode(rawMode)
    var builtinId = forcedBuiltinId
        ?: this[AppearanceKeys.BUILTIN_BG_ID]?.takeIf { it.isNotBlank() }
        ?: d.builtinBackgroundId
    val backgrounds = readBackgrounds()
    val currentId = this[AppearanceKeys.CURRENT_BG_ID] ?: d.currentBackgroundId
    var mode = normalizedMode
    // 记录的是 image 但已经找不到对应条目 → 回到纯净底色，避免停在一个空状态
    if (mode == AppearanceRepository.BACKGROUND_MODE_IMAGE &&
        backgrounds.none { it.id == currentId }
    ) {
        mode = AppearanceRepository.BACKGROUND_MODE_BUILTIN
        builtinId = BUILTIN_PLAIN
    }

    return AppearanceSettings(
        themeMode = this[AppearanceKeys.THEME_MODE] ?: this[AppearanceKeys.LEGACY_THEME_MODE] ?: d.themeMode,
        paletteId = this[AppearanceKeys.PALETTE_ID] ?: d.paletteId,
        paletteDynamic = this[AppearanceKeys.PALETTE_DYNAMIC] ?: d.paletteDynamic,
        styleMode = this[AppearanceKeys.STYLE_MODE] ?: d.styleMode,
        backgroundMode = mode,
        builtinBackgroundId = builtinId,
        currentBackgroundId = currentId,
        backgrounds = backgrounds,
        blurRadius = (this[AppearanceKeys.BLUR_RADIUS] ?: d.blurRadius).coerceIn(0f, 40f),
        navOrder = navOrder,
        appearanceNavIndex = this[AppearanceKeys.APPEARANCE_NAV_INDEX] ?: d.appearanceNavIndex,
        startRoute = this[AppearanceKeys.START_ROUTE] ?: d.startRoute
    )
}

/**
 * 外观设置的读写。
 *
 * 和 [SettingsRepository] 共用同一个 preferencesDataStore("settings") 文件：
 * 同一个 Context 上不能声明两个同名 DataStore（会抛 IllegalStateException），
 * 所以这里通过 [SettingsRepository.rawAccess] 复用它的实例。
 */
class AppearanceRepository(private val settings: SettingsRepository) {

    val appearance: Flow<AppearanceSettings> = settings.rawData.map { it.decodeAppearance() }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        settings.rawAccess.edit { block(it) }
    }

    suspend fun setThemeMode(mode: String) = edit { it[AppearanceKeys.THEME_MODE] = mode }

    suspend fun setPaletteId(id: String) = edit { it[AppearanceKeys.PALETTE_ID] = id }

    suspend fun setPaletteDynamic(enabled: Boolean) = edit { it[AppearanceKeys.PALETTE_DYNAMIC] = enabled }

    suspend fun setStyleMode(mode: String) = edit { it[AppearanceKeys.STYLE_MODE] = mode }

    suspend fun setBackgroundMode(mode: String) = edit { it[AppearanceKeys.BACKGROUND_MODE] = mode }

    suspend fun setBuiltinBackgroundId(id: String) = edit {
        it[AppearanceKeys.BUILTIN_BG_ID] = id
        it[AppearanceKeys.BACKGROUND_MODE] = BACKGROUND_MODE_BUILTIN
    }

    suspend fun setCurrentBackgroundId(id: String) = edit {
        if (id.isNotBlank()) {
            it[AppearanceKeys.CURRENT_BG_ID] = id
            // 选了某张自定义背景，背景层自动切到 image
            it[AppearanceKeys.BACKGROUND_MODE] = BACKGROUND_MODE_IMAGE
        }
    }

    suspend fun setBlurRadius(radius: Float) = edit { it[AppearanceKeys.BLUR_RADIUS] = radius.coerceIn(0f, 40f) }

    suspend fun setNavOrder(routes: List<String>) =
        edit { it[AppearanceKeys.NAV_ORDER] = routes.joinToString(",") }

    suspend fun setAppearanceNavIndex(index: Int) = edit { it[AppearanceKeys.APPEARANCE_NAV_INDEX] = index }

    suspend fun setStartRoute(route: String) = edit { it[AppearanceKeys.START_ROUTE] = route }

    /** 新增一张背景并把它设为当前背景（默认完整显示）。 */
    suspend fun addBackground(bg: CustomBackground): Unit = edit { prefs ->
        val next = prefs.readBackgrounds() + bg.copy(opacity = bg.opacity.coerceIn(0f, 1f))
        prefs[AppearanceKeys.BACKGROUNDS] = appearanceJson.encodeToString(next)
        prefs[AppearanceKeys.CURRENT_BG_ID] = bg.id
        prefs[AppearanceKeys.BACKGROUND_MODE] = BACKGROUND_MODE_IMAGE
    }

    /** 删除一张背景；如果删的是当前背景，回退到内置底色。 */
    suspend fun removeBackground(id: String) = edit { prefs ->
        val next = prefs.readBackgrounds().filterNot { it.id == id }
        prefs[AppearanceKeys.BACKGROUNDS] = appearanceJson.encodeToString(next)
        if (prefs[AppearanceKeys.CURRENT_BG_ID] == id) {
            prefs[AppearanceKeys.CURRENT_BG_ID] = ""
            prefs[AppearanceKeys.BACKGROUND_MODE] = BACKGROUND_MODE_BUILTIN
        }
    }

    /** 单独更新某张背景的强度（每张背景各自记住）。 */
    suspend fun updateBackgroundAlpha(id: String, opacity: Float) = edit { prefs ->
        val next = prefs.readBackgrounds().map {
            if (it.id == id) it.copy(opacity = opacity.coerceIn(0f, 1f)) else it
        }
        prefs[AppearanceKeys.BACKGROUNDS] = appearanceJson.encodeToString(next)
    }

    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        const val STYLE_NORMAL = "normal"
        const val STYLE_GLASS = "glass"

        const val BACKGROUND_MODE_BUILTIN = "builtin"
        const val BACKGROUND_MODE_IMAGE = "image"
    }
}
