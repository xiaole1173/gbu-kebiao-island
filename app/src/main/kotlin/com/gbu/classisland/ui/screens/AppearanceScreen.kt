// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbu.classisland.R
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.ui.appearance.AppearanceCard
import com.gbu.classisland.ui.appearance.AppearanceSectionTitle
import com.gbu.classisland.ui.appearance.BackgroundSection
import com.gbu.classisland.ui.appearance.DragReorderColumn
import com.gbu.classisland.ui.appearance.LocalAppearance
import com.gbu.classisland.ui.appearance.NavEntry
import com.gbu.classisland.ui.appearance.SimpleDropdown
import com.gbu.classisland.ui.appearance.normalizeNavOrder
import com.gbu.classisland.ui.theme.ThemePalette

/**
 * 「外观」页：明暗 / 颜色风格 / 风格（毛玻璃）/ 背景 / 底部菜单定制。
 *
 * 所有改动立即生效并落盘（DataStore），没有"保存"按钮——外观这类偏好边看边调更直觉。
 */
@Composable
fun AppearanceScreen(viewModel: AppearanceViewModel = viewModel()) {
    val settings by viewModel.appearance.collectAsState()
    val app = LocalAppearance.current
    val message by viewModel.message.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)
    ) {
        // ── 明暗模式 ─────────────────────────────────────────────────────
        item(key = "mode") {
            AppearanceCard(app) {
                AppearanceSectionTitle("明暗模式")
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ModeTile(
                        label = "纯白",
                        icon = R.drawable.lucide_sun,
                        selected = settings.themeMode == AppearanceRepository.THEME_LIGHT,
                        modifier = Modifier.weight(1f)
                    ) { viewModel.setThemeMode(AppearanceRepository.THEME_LIGHT) }
                    ModeTile(
                        label = "纯黑",
                        icon = R.drawable.lucide_moon,
                        selected = settings.themeMode == AppearanceRepository.THEME_DARK,
                        modifier = Modifier.weight(1f)
                    ) { viewModel.setThemeMode(AppearanceRepository.THEME_DARK) }
                    ModeTile(
                        label = "跟随系统",
                        icon = R.drawable.lucide_smartphone,
                        selected = settings.themeMode == AppearanceRepository.THEME_SYSTEM,
                        modifier = Modifier.weight(1f)
                    ) { viewModel.setThemeMode(AppearanceRepository.THEME_SYSTEM) }
                }
            }
        }

        // ── 颜色风格 ─────────────────────────────────────────────────────
        item(key = "palette") {
            AppearanceCard(app) {
                AppearanceSectionTitle("颜色风格")
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ThemePalette.entries.forEach { p ->
                        val selected = settings.paletteId == p.id && !settings.paletteDynamic
                        // 深色玻璃面板上用浅色系色板，避免深色圆点融进深色玻璃
                        val swatch = com.gbu.classisland.ui.theme.themePalettePrimary(p, app.glassToneIsDark())
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        if (settings.paletteDynamic) viewModel.setPaletteDynamic(false)
                                        viewModel.setPalette(p.id)
                                    }
                            )
                            Text(
                                p.label,
                                fontSize = 9.sp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.outline,
                                maxLines = 1,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }
                // 跟随系统壁纸取色是 Android 12+ 的系统能力（Material You），
                // 不读取壁纸文件、不需要权限，也不受动态壁纸影响；低版本没有该能力，直接不显示开关。
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("跟随壁纸取色", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.paletteDynamic,
                            onCheckedChange = viewModel::setPaletteDynamic
                        )
                    }
                }
            }
        }

        // ── 风格（毛玻璃）────────────────────────────────────────────────
        item(key = "style") {
            AppearanceCard(app) {
                AppearanceSectionTitle("风格")
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("毛玻璃", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "背景模糊 · 卡片半透明",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.styleMode == AppearanceRepository.STYLE_GLASS,
                        onCheckedChange = { on ->
                            viewModel.setStyleMode(
                                if (on) AppearanceRepository.STYLE_GLASS
                                else AppearanceRepository.STYLE_NORMAL
                            )
                        }
                    )
                }
                if (settings.styleMode == AppearanceRepository.STYLE_GLASS) {
                    if (!app.hasBackground) {
                        Text(
                            "选择背景后可见效果",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    BlurSlider(settings.blurRadius, viewModel::setBlurRadius)
                }
            }
        }

        // ── 背景 ─────────────────────────────────────────────────────────
        item(key = "background") {
            AppearanceCard(app) {
                BackgroundSection(
                    appearance = app,
                    settings = settings,
                    onBuiltin = viewModel::setBuiltinBackground,
                    onPickImage = { uri, name -> viewModel.importBackground(uri, name) },
                    onSelectCustom = viewModel::setCurrentBackground,
                    onRemoveCustom = viewModel::removeBackground,
                    onAlpha = viewModel::setBackgroundAlpha
                )
            }
        }

        // ── 底部菜单定制 ─────────────────────────────────────────────────
        item(key = "nav") {
            AppearanceCard(app) {
                AppearanceSectionTitle("底部菜单")
                Spacer(Modifier.height(6.dp))
                val navEntries = normalizeNavOrder(
                    settings.navOrder,
                    settings.appearanceNavIndex >= 0
                )
                DragReorderColumn(
                    items = navEntries,
                    keyOf = { it.route },
                    onReorder = { list -> viewModel.setNavOrder(list.map { it.route }) }
                ) { entry, dragging, index ->
                    NavOrderRow(entry = entry, dragging = dragging, index = index)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "在底部菜单显示「外观」",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = settings.appearanceNavIndex >= 0,
                        onCheckedChange = viewModel::setAppearanceInNav
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))

                // 启动默认页
                val startOptions = if (settings.appearanceNavIndex >= 0) {
                    NavEntry.entries.toList()
                } else {
                    NavEntry.entries.filter { it != NavEntry.APPEARANCE }
                }
                val startEntry = startOptions.firstOrNull { it.route == settings.startRoute }
                    ?: NavEntry.WEEK
                SimpleDropdown(
                    label = "打开 app 时进入",
                    options = startOptions,
                    selected = startEntry,
                    optionLabel = { it.label },
                    onSelect = { viewModel.setStartRoute(it.route) }
                )
            }
        }

        if (message != null) {
            item(key = "message") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        Modifier.padding(12.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            message ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = viewModel::clearMessage, modifier = Modifier.height(32.dp)) {
                            Text("知道了", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

/** 明暗模式的三选一卡片。 */
@Composable
private fun ModeTile(
    label: String,
    icon: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else Color.Transparent
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurface
        )
        Text(
            label,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 4.dp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** 磨砂强度（模糊半径）滑杆。 */
@Composable
private fun BlurSlider(value: Float, onChange: (Float) -> Unit) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(top = 6.dp)) {
        Text(
            "磨砂强度 " + local.toInt(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline
        )
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = 0f..40f
        )
    }
}

/** 菜单顺序里的单行。 */
@Composable
private fun NavOrderRow(entry: NavEntry, dragging: Boolean, index: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (dragging) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
                else Color.Transparent
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            painter = painterResource(entry.iconRes),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurface
        )
        Text(entry.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            (index + 1).toString(),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.outline
        )
        // 拖动手柄（纯文字）
        Text("≡", fontSize = 18.sp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.8f))
    }
}
