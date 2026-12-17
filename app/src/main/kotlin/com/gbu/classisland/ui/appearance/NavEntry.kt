// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbu.classisland.navigation.Screen

/** 底部菜单里可以出现的全部条目（含"外观"）。 */
enum class NavEntry(val route: String, val label: String, val iconRes: Int) {
    WEEK("week", "周课表", com.gbu.classisland.R.drawable.lucide_calendar),
    TODAY("today", "今日", com.gbu.classisland.R.drawable.lucide_clock),
    APPEARANCE("appearance", "外观", com.gbu.classisland.R.drawable.lucide_palette),
    SETTINGS("settings", "设置", com.gbu.classisland.R.drawable.lucide_settings);

    companion object {
        fun fromRoute(route: String): NavEntry? = entries.firstOrNull { it.route == route }
    }
}

/**
 * 把保存的菜单顺序归一化成一个"一定合法"的列表：
 * 去掉重复与未知项，补上漏掉的项，并保证 周课表/今日/设置 一定在（否则用户可能把自家 app 锁进死角）。
 * 「外观」是否出现由 [appearanceInNav] 决定，位置按保存的顺序尽量保留。
 */
fun normalizeNavOrder(saved: List<String>, appearanceInNav: Boolean): List<NavEntry> {
    val required = listOf(NavEntry.WEEK, NavEntry.TODAY, NavEntry.SETTINGS)
    val seen = LinkedHashSet<NavEntry>()
    saved.forEach { r ->
        NavEntry.fromRoute(r)?.let { e ->
            if (e != NavEntry.APPEARANCE || appearanceInNav) seen.add(e)
        }
    }
    required.forEach { seen.add(it) }
    return seen.toList()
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
 * 外观体系的"表面"：一层干净的圆角底色，无阴影。
 *
 * 普通风格不透明、毛玻璃风格半透明；所有会随外观变透明的卡片/面板都应走这里，
 * 不要再套 Material3 Card，否则半透明时会露出一圈深色轮廓。
 */
@Composable
fun AppearanceSurface(
    appearance: AppearanceState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    color: Color = appearance.surface(),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color, shape),
        content = content
    )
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
