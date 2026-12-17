// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbu.classisland.navigation.Screen
import com.gbu.classisland.ui.theme.buildColorScheme

/** 底部菜单里可以出现的全部条目（含"外观"）。 */
enum class NavEntry(val route: String, val label: String, val iconRes: Int) {
    WEEK("week", "周课表", com.gbu.classisland.R.drawable.lucide_calendar),
    TODAY("today", "今日", com.gbu.classisland.R.drawable.lucide_clock),
    ACADEMIC("academic", "学业", com.gbu.classisland.R.drawable.lucide_graduation_cap),
    APPEARANCE("appearance", "外观", com.gbu.classisland.R.drawable.lucide_palette),
    SETTINGS("settings", "设置", com.gbu.classisland.R.drawable.lucide_settings);

    companion object {
        fun fromRoute(route: String): NavEntry? = entries.firstOrNull { it.route == route }
    }
}

/**
 * 把保存的菜单顺序归一化成一个"一定合法"的列表：
 * 去掉重复与未知项，补上漏掉的项，并保证 周课表/今日/学业/设置 一定在（否则用户可能把自家 app 锁进死角）。
 * 「外观」是否出现由 [appearanceInNav] 决定，位置按保存的顺序尽量保留。
 */
fun normalizeNavOrder(saved: List<String>, appearanceInNav: Boolean): List<NavEntry> {
    val canonical = NavEntry.entries.toList()
    val required = listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.ACADEMIC, NavEntry.SETTINGS)
    val result = mutableListOf<NavEntry>()
    saved.forEach { r ->
        NavEntry.fromRoute(r)?.let { e ->
            if ((e != NavEntry.APPEARANCE || appearanceInNav) && e !in result) result.add(e)
        }
    }
    // 缺失的必备项按规范顺序插入到「它的下一个已存在项」之前（避免新功能总被甩到末尾）
    required.forEach { entry ->
        if (entry !in result) {
            val nextExisting = canonical.drop(canonical.indexOf(entry) + 1)
                .firstOrNull { it in result }
            val index = if (nextExisting != null) result.indexOf(nextExisting) else result.size
            result.add(index, entry)
        }
    }
    return result
}

/** 把外观状态注入 Composition（App 根部调用一次）。 */
@Composable
fun ProvideAppearance(state: AppearanceState, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppearance provides state, content = content)
}

/**
 * 设置页/外观页通用的"卡片"：跟随外观自动决定底色与圆角。
 *
 * 不用 Material3 Card：它在半透明表面下会额外叠阴影/色调，透出后就是卡片四周
 * 一圈发暗的轮廓（小米真机 + 自定义背景 + 毛玻璃实测）。这里直接画一层干净的圆角底色。
 */
@Composable
fun AppearanceCard(
    appearance: AppearanceState,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    AppearanceSurface(appearance = appearance, modifier = modifier) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

/**
 * 外观体系的"表面"：所有卡片/面板的统一入口。
 *
 * - 普通风格：干净的不透明主题表面，无阴影（Material3 Card 会在半透明时露出深色轮廓，故不用它）。
 * - 毛玻璃风格：高质量玻璃面板——背景偏暗时用深色磨砂玻璃 + 白色文字/浅色主色，
 *   背景偏亮时用浅色磨砂玻璃 + 深色文字；带 1dp 高光描边、顶部柔和的玻璃反光渐变、
 *   更大的圆角。面板内部通过局部 MaterialTheme 切换配色，所以卡内的按钮/开关/文字自动跟着变，
 *   不需要每个页面单独写两套颜色。
 */
@Composable
fun AppearanceSurface(
    appearance: AppearanceState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(if (appearance.isGlass) 22.dp else 16.dp),
    color: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = appearance.isGlass && appearance.hasBackground
    val toneDark = appearance.glassToneIsDark()
    val fill = color ?: appearance.surface()
    val borderColor = when {
        !glass -> Color.Transparent
        toneDark -> Color.White.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.72f)
    }
    val body: @Composable () -> Unit = {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(shape)
                .background(fill, shape)
                .then(if (glass) Modifier.border(1.dp, borderColor, shape) else Modifier)
        ) {
            if (glass) {
                // 顶部一层很淡的白色反光，往下迅速消失——玻璃质感的关键，不是整块加白
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(shape)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = if (toneDark) 0.11f else 0.34f),
                                0.32f to Color.White.copy(alpha = 0f),
                                1f to Color.Transparent
                            )
                        )
                )
            }
            content()
        }
    }
    if (glass) {
        val base = buildColorScheme(appearance.palette, toneDark)
        // 提示性文字（outline）在玻璃上不能太暗
        val scheme = if (toneDark) base.copy(outline = Color(0xFFA7B1BD)) else base.copy(outline = Color(0xFF5B6470))
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = body)
        }
    } else {
        body()
    }
}

/** 小节标题。 */
@Composable
fun AppearanceSectionTitle(text: String, hint: String? = null) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    if (hint != null) {
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            fontSize = 12.sp
        )
    }
}

/** 下拉选择（设置页里大量用到，统一封装避免重复代码）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SimpleDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = optionLabel(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = modifier
                .fillMaxWidth()
                .menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(
                    text = { Text(optionLabel(opt), fontSize = 14.sp) },
                    onClick = {
                        onSelect(opt)
                        expanded = false
                    }
                )
            }
        }
    }
}
