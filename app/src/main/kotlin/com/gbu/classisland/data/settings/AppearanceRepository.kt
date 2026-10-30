// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.data.settings

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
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
    /** 这张背景单独记住的透明度（0..1，1 = 完全不透明覆盖在模式底色上） */
    val alpha: Float = 1f,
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
    /** 是否跟随壁纸动态取色（Android 12+）。默认关：用户选了颜色就该是那个颜色 */
    val paletteDynamic: Boolean = false,

    /** 整体风格：normal / glass */
    val styleMode: String = "normal",
    /** 背景层：none / builtin / image / wallpaper */
    val backgroundMode: String = "none",
    /** 内置纯色背景 id（见 ui.appearance.BuiltinBackgrounds） */
    val builtinBackgroundId: String = "warm-paper",
    /** 当前选中的自定义背景 id */
    val currentBackgroundId: String = "",
    /** 已保存的全部自定义背景 */
    val backgrounds: List<CustomBackground> = emptyList(),
    /** 背景铺满还是铺当前页面（false = 整个 app 共享一张底） */
    val backgroundFullBleed: Boolean = false,

    /** 底色不透明度：纯白/纯黑模式下 1（不透），自定义背景/毛玻璃下可调 */
    val scrimAlpha: Float = 1f,
    /** 卡片是否半透明（让背景透上来，配合毛玻璃风格） */
    val translucentCards: Boolean = true,
    /** 毛玻璃模糊半径（dp），0 = 不模糊 */
    val blurRadius: Float = 18f,

    /** 底部菜单项顺序（Screen.route 列表；缺项或乱序时由 UI 侧归一化） */
    val navOrder: List<String> = listOf("week", "today", "appearance", "settings"),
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
    val PALETTE_DYNAMIC = androidx.datastore.preferences.core.booleanPreferencesKey("ap_palette_dynamic")
    val STYLE_MODE = stringPreferencesKey("ap_style_mode")
    val BACKGROUND_MODE = stringPreferencesKey("ap_background_mode")
    val BUILTIN_BG_ID = stringPreferencesKey("ap_builtin_bg_id")
    val CURRENT_BG_ID = stringPreferencesKey("ap_current_bg_id")
    val BACKGROUNDS = stringPreferencesKey("ap_backgrounds_json")
    val FULL_BLEED = androidx.datastore.preferences.core.booleanPreferencesKey("ap_full_bleed")
    val SCRIM_ALPHA = floatPreferencesKey("ap_scrim_alpha")
    val TRANSLUCENT_CARDS = androidx.datastore.preferences.core.booleanPreferencesKey("ap_translucent_cards")
    val BLUR_RADIUS = floatPreferencesKey("ap_blur_radius")
    val NAV_ORDER = stringPreferencesKey("ap_nav_order")
    val APPEARANCE_NAV_INDEX = androidx.datastore.preferences.core.intPreferencesKey("ap_appearance_nav_index")
    val START_ROUTE = stringPreferencesKey("ap_start_route")
    /** 旧版设置里就存在的明暗键，升级时迁移过来（保留用户已经做过的选择） */
    val LEGACY_THEME_MODE = stringPreferencesKey("theme_mode")
}

private val appearanceJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal fun Preferences.decodeAppearance(): AppearanceSettings {
    val d = AppearanceSettings()
    val bgRaw = this[AppearanceKeys.BACKGROUNDS]
    val backgrounds = if (bgRaw.isNullOrBlank()) emptyList() else runCatching {
        appearanceJson.decodeFromString<List<CustomBackground>>(bgRaw)
    }.getOrDefault(emptyList())
    val navRaw = this[AppearanceKeys.NAV_ORDER]
    val navOrder = if (navRaw.isNullOrBlank()) d.navOrder
    else navRaw.split(",").map { it.trim() }.filter { it.isNotBlank() }
    return AppearanceSettings(
        themeMode = this[AppearanceKeys.THEME_MODE] ?: this[AppearanceKeys.LEGACY_THEME_MODE] ?: d.themeMode,
        paletteId = this[AppearanceKeys.PALETTE_ID] ?: d.paletteId,
        paletteDynamic = this[AppearanceKeys.PALETTE_DYNAMIC] ?: d.paletteDynamic,
        styleMode = this[AppearanceKeys.STYLE_MODE] ?: d.styleMode,
        backgroundMode = this[AppearanceKeys.BACKGROUND_MODE] ?: d.backgroundMode,
        builtinBackgroundId = this[AppearanceKeys.BUILTIN_BG_ID] ?: d.builtinBackgroundId,
        currentBackgroundId = this[AppearanceKeys.CURRENT_BG_ID] ?: d.currentBackgroundId,
        backgrounds = backgrounds,
        backgroundFullBleed = this[AppearanceKeys.FULL_BLEED] ?: d.backgroundFullBleed,
        scrimAlpha = this[AppearanceKeys.SCRIM_ALPHA] ?: d.scrimAlpha,
        translucentCards = this[AppearanceKeys.TRANSLUCENT_CARDS] ?: d.translucentCards,
        blurRadius = this[AppearanceKeys.BLUR_RADIUS] ?: d.blurRadius,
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
 * 所以这里通过 [SettingsRepository.access] 复用它的实例。
 */
class AppearanceRepository(private val settings: SettingsRepository) {

    val appearance: Flow<AppearanceSettings> = settings.rawData.map { it.decodeAppearance() }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        settings.rawAccess.edit { block(it) }
    }

    suspend fun setThemeMode(mode: String) = edit { it[AppearanceKeys.THEME_MODE] = mode }

    suspend fun setPaletteId(id: String) = edit { it[AppearanceKeys.PALETTE_ID] = id }

    suspend fun setPaletteDynamic(enabled: Boolean) = edit { it[AppearanceKeys.PALETTE_DYNAMIC] = enabled }

    suspend fun setStyleMode(mode: String) = edit { it[AppearanceKeys.STYLE_MODE] = mode }

    suspend fun setBackgroundMode(mode: String) = edit { it[AppearanceKeys.BACKGROUND_MODE] = mode }

    suspend fun setBuiltinBackgroundId(id: String) = edit { it[AppearanceKeys.BUILTIN_BG_ID] = id }

    suspend fun setCurrentBackgroundId(id: String) = edit {
        it[AppearanceKeys.CURRENT_BG_ID] = id
        // 选了某张自定义背景，背景层自动切到 image，免得用户还得再点一次
        if (id.isNotBlank()) it[AppearanceKeys.BACKGROUND_MODE] = BACKGROUND_MODE_IMAGE
    }

    suspend fun setBackgroundFullBleed(full: Boolean) = edit { it[AppearanceKeys.FULL_BLEED] = full }

    suspend fun setScrimAlpha(alpha: Float) = edit { it[AppearanceKeys.SCRIM_ALPHA] = alpha.coerceIn(0f, 1f) }

    suspend fun setTranslucentCards(enabled: Boolean) = edit { it[AppearanceKeys.TRANSLUCENT_CARDS] = enabled }

    suspend fun setBlurRadius(radius: Float) = edit { it[AppearanceKeys.BLUR_RADIUS] = radius.coerceIn(0f, 40f) }

    suspend fun setNavOrder(routes: List<String>) =
        edit { it[AppearanceKeys.NAV_ORDER] = routes.joinToString(",") }

    suspend fun setAppearanceNavIndex(index: Int) = edit { it[AppearanceKeys.APPEARANCE_NAV_INDEX] = index }

    suspend fun setStartRoute(route: String) = edit { it[AppearanceKeys.START_ROUTE] = route }

    /** 新增一张背景并把它设为当前背景。 */
    suspend fun addBackground(bg: CustomBackground): Unit = edit { prefs ->
        val current = prefs[AppearanceKeys.BACKGROUNDS]
        val list = if (current.isNullOrBlank()) emptyList() else runCatching {
            appearanceJson.decodeFromString<List<CustomBackground>>(current)
        }.getOrDefault(emptyList())
        val next = list + bg
        prefs[AppearanceKeys.BACKGROUNDS] = appearanceJson.encodeToString(next)
        prefs[AppearanceKeys.CURRENT_BG_ID] = bg.id
        prefs[AppearanceKeys.BACKGROUND_MODE] = BACKGROUND_MODE_IMAGE
        prefs[AppearanceKeys.SCRIM_ALPHA] = bg.alpha.coerceIn(0f, 1f)
    }

    /** 删除一张背景；如果删的是当前背景，回退到内置纯色。 */
    suspend fun removeBackground(id: String) = edit { prefs ->
        val raw = prefs[AppearanceKeys.BACKGROUNDS]
        val list = if (raw.isNullOrBlank()) emptyList() else runCatching {
            appearanceJson.decodeFromString<List<CustomBackground>>(raw)
        }.getOrDefault(emptyList())
        val next = list.filterNot { it.id == id }
        prefs[AppearanceKeys.BACKGROUNDS] = appearanceJson.encodeToString(next)
        if (prefs[AppearanceKeys.CURRENT_BG_ID] == id) {
            prefs[AppearanceKeys.CURRENT_BG_ID] = ""
            prefs[AppearanceKeys.BACKGROUND_MODE] = BACKGROUND_MODE_BUILTIN
        }
    }

    /** 单独更新某张背景的相对透明度（列表里逐张记住）。 */
    suspend fun updateBackgroundAlpha(id: String, alpha: Float) = edit { prefs ->
        val raw = prefs[AppearanceKeys.BACKGROUNDS]
        val list = if (raw.isNullOrBlank()) emptyList() else runCatching {
            appearanceJson.decodeFromString<List<CustomBackground>>(raw)
        }.getOrDefault(emptyList())
        val next = list.map { if (it.id == id) it.copy(alpha = alpha.coerceIn(0f, 1f)) else it }
        prefs[AppearanceKeys.BACKGROUNDS] = appearanceJson.encodeToString(next)
        if (prefs[AppearanceKeys.CURRENT_BG_ID] == id) {
            prefs[AppearanceKeys.SCRIM_ALPHA] = alpha.coerceIn(0f, 1f)
        }
    }

    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        const val STYLE_NORMAL = "normal"
        const val STYLE_GLASS = "glass"

        const val BACKGROUND_MODE_NONE = "none"
        const val BACKGROUND_MODE_BUILTIN = "builtin"
        const val BACKGROUND_MODE_IMAGE = "image"
        const val BACKGROUND_MODE_WALLPAPER = "wallpaper"
    }
}