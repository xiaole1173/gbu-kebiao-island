// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.data.settings.AppearanceSettings
import com.gbu.classisland.data.settings.CustomBackground
import com.gbu.classisland.data.settings.SettingsRepository
import com.gbu.classisland.ui.appearance.AppearanceResolver
import com.gbu.classisland.ui.appearance.newBackgroundId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 「外观」页的 ViewModel。
 *
 * 所有写入都直接落到 AppearanceRepository（DataStore），界面通过 StateFlow 回流，
 * 因此在底部菜单栏上拖拽排序后，外观页里看到的顺序也是新的。
 */
class AppearanceViewModel(app: Application) : AndroidViewModel(app) {

    private val settingsRepo = SettingsRepository(app)
    private val repo = AppearanceRepository(settingsRepo)

    val appearance: StateFlow<AppearanceSettings> =
        repo.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceSettings())

    /** 导入图片失败时的提示（不能静默失败）。 */
    val message = MutableStateFlow<String?>(null)

    fun clearMessage() { message.value = null }

    // ── 明暗 ────────────────────────────────────────────────────────────
    fun setThemeMode(mode: String) = viewModelScope.launch { repo.setThemeMode(mode) }

    // ── 颜色风格 ────────────────────────────────────────────────────────
    fun setPalette(paletteId: String) = viewModelScope.launch { repo.setPaletteId(paletteId) }

    fun setPaletteDynamic(enabled: Boolean) =
        viewModelScope.launch { repo.setPaletteDynamic(enabled) }

    // ── 风格 / 毛玻璃 ───────────────────────────────────────────────────
    fun setStyleMode(mode: String) = viewModelScope.launch { repo.setStyleMode(mode) }

    fun setBlurRadius(radius: Float) = viewModelScope.launch { repo.setBlurRadius(radius) }

    // ── 背景 ────────────────────────────────────────────────────────────
    fun setBuiltinBackground(id: String) = viewModelScope.launch {
        repo.setBuiltinBackgroundId(id)
    }

    fun setCurrentBackground(id: String) = viewModelScope.launch { repo.setCurrentBackgroundId(id) }

    /** 导入一张自定义背景：拷贝到私有目录并加入列表、立即选中。 */
    fun importBackground(uri: Uri, displayName: String) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val file = AppearanceResolver.importImage(ctx, uri, displayName)
        if (file == null) {
            message.value = "无法读取这张图片"
            return@launch
        }
        val bg = CustomBackground(
            id = newBackgroundId(),
            name = displayName.substringBeforeLast('.').ifBlank { "自定义背景" }.take(20),
            path = file.absolutePath,
            opacity = 1f,
            createdAt = System.currentTimeMillis()
        )
        repo.addBackground(bg)
        message.value = null
    }

    /** 删除一张自定义背景（同时删掉私有目录里的副本）。 */
    fun removeBackground(bg: CustomBackground) = viewModelScope.launch {
        repo.removeBackground(bg.id)
        AppearanceResolver.deleteFile(bg.path)
    }

    /** 调整某张自定义背景的不透明度（0 = 只剩底色，1 = 完整显示）。 */
    fun setBackgroundAlpha(id: String, alpha: Float) =
        viewModelScope.launch { repo.updateBackgroundAlpha(id, alpha) }

    // ── 底部菜单顺序 / 默认页 ───────────────────────────────────────────
    fun setNavOrder(routes: List<String>) = viewModelScope.launch { repo.setNavOrder(routes) }

    /** 是否把「外观」放进底部菜单。关掉时若启动页正是外观，回退到周课表，避免启动进不去。 */
    fun setAppearanceInNav(show: Boolean) = viewModelScope.launch {
        if (show) {
            if (!appearance.value.navOrder.contains("appearance")) {
                val cur = appearance.value.navOrder.filter { it != "appearance" }
                // 放回「设置」前（与默认顺序一致）；没有设置项时放末尾
                val settingsIdx = cur.indexOf("settings")
                val idx = if (settingsIdx >= 0) settingsIdx else cur.size
                repo.setNavOrder(cur.take(idx) + "appearance" + cur.drop(idx))
            }
        } else {
            repo.setNavOrder(appearance.value.navOrder.filter { it != "appearance" })
            if (appearance.value.startRoute == "appearance") repo.setStartRoute("week")
        }
    }

    fun setStartRoute(route: String) = viewModelScope.launch {
        repo.setStartRoute(route)
        // 同步镜像一份，供下次冷启动时同步读取（DataStore 只能异步读）
        com.gbu.classisland.AppearanceStartRoute.write(getApplication(), route)
    }
}
