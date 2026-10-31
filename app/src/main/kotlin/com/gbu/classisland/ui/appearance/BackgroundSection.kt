// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbu.classisland.R
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.data.settings.AppearanceSettings
import com.gbu.classisland.data.settings.CustomBackground

/**
 * 背景小节：内置底色 / 自定义图片（可存多张）/ 桌面壁纸，外加透明度滑杆。
 *
 * 自定义背景的导入走系统相册选择器（GetContent），不需要读存储权限。
 */
@Composable
fun BackgroundSection(
    appearance: AppearanceState,
    settings: AppearanceSettings,
    onBuiltin: (String) -> Unit,
    onWallpaper: () -> Unit,
    onImport: (Uri, String, Float) -> Unit,
    onSelectCustom: (String) -> Unit,
    onRemoveCustom: (CustomBackground) -> Unit,
    onAlpha: (Float) -> Unit,
    onFullBleed: (Boolean) -> Unit
) {
    val context = LocalContext.current
    // 滑杆拖动时只改本地值，松手才提交，避免连续写 DataStore 卡顿
    var localAlpha by remember(settings.scrimAlpha) { mutableFloatStateOf(settings.scrimAlpha) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val name = queryDisplayName(context, uri)
            onImport(uri, name, localAlpha)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppearanceSectionTitle("背景", "纯白/纯黑模式各自的底色，或换成你自己的图片")

        // 背景来源切换
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BackgroundModeChip(
                label = "内置底色",
                selected = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_BUILTIN ||
                    settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_NONE,
                modifier = Modifier.weight(1f)
            ) { onBuiltin(settings.builtinBackgroundId) }
            BackgroundModeChip(
                label = "自定义图片",
                selected = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_IMAGE,
                modifier = Modifier.weight(1f)
            ) {
                picker.launch("image/*")
            }
            BackgroundModeChip(
                label = "桌面壁纸",
                selected = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_WALLPAPER,
                modifier = Modifier.weight(1f)
            ) { onWallpaper() }
        }

        // 「桌面壁纸」在部分机型上读不到系统壁纸（MIUI / Android 13+ 会拒绝，
        // 所以这里给一个等价的可靠做法：从相册选一张壁纸图，自动套毛玻璃。
        if (settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_WALLPAPER) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "当前机型不允许读取桌面壁纸，可改用相册里的壁纸图",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { picker.launch("image/*") },
                        modifier = Modifier.height(36.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)
                    ) { Text("选一张壁纸图", fontSize = 12.sp) }
                }
            }
        }

        // 内置底色横排预览
        Text("内置底色", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(BuiltinBackgrounds.ALL.filter { !(it.darkOnly && !appearance.dark) }) { bg ->
                val selected = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_BUILTIN &&
                    settings.builtinBackgroundId == bg.id
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg.brush(appearance.dark))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onBuiltin(bg.id) }
                    )
                    Text(bg.label, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                }
            }
        }

        // 已保存的自定义背景（多张，可切换）
        if (settings.backgrounds.isNotEmpty()) {
            Text(
                "我的背景（" + settings.backgrounds.size + " 张）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(settings.backgrounds, key = { it.id }) { bg ->
                    val selected = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_IMAGE &&
                        settings.currentBackgroundId == bg.id
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF2A3038))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectCustom(bg.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.lucide_image),
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            bg.name,
                            fontSize = 10.sp,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        TextButton(
                            onClick = { onRemoveCustom(bg) },
                            modifier = Modifier.height(28.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                        ) {
                            Text("删除", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch("image/*") }, modifier = Modifier.height(40.dp)) {
                Icon(
                    painter = painterResource(R.drawable.lucide_plus),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("添加背景图片", fontSize = 13.sp)
            }
            if (settings.backgrounds.isNotEmpty() &&
                settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_IMAGE
            ) {
                OutlinedButton(
                    onClick = { onRemoveCurrent(settings, onRemoveCustom) },
                    modifier = Modifier.height(40.dp)
                ) { Text("删除当前", fontSize = 13.sp) }
            }
        }

        // 透明度：只对"照片类"背景有意义（内置色调是纯色，不调透明度）
        val alphaRelevant = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_IMAGE ||
            settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_WALLPAPER
        if (alphaRelevant) {
            Text(
                "透明度 " + (localAlpha * 100).toInt() + "%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
            Slider(
                value = localAlpha,
                onValueChange = { localAlpha = it },
                onValueChangeFinished = { onAlpha(localAlpha) },
                valueRange = 0f..1f
            )
            Text(
                "越小越透（0% = 完全透明，100% = 完全不透明）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                fontSize = 11.sp
            )
        }

        // 整页铺满
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("背景铺满整个界面", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "开：背景铺到底部菜单栏与状态栏后面；关：只铺内容区",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    fontSize = 11.sp
                )
            }
            Switch(checked = settings.backgroundFullBleed, onCheckedChange = onFullBleed)
        }
    }
}

/** 删除"当前选中的那张"，避免用户还要去列表里找。 */
private fun onRemoveCurrent(
    settings: AppearanceSettings,
    onRemoveCustom: (CustomBackground) -> Unit
) {
    settings.backgrounds.firstOrNull { it.id == settings.currentBackgroundId }?.let(onRemoveCustom)
}

/** 从 content Uri 里查文件名，查不到就用兜底名。 */
private fun queryDisplayName(context: android.content.Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull() ?: ("background_" + System.currentTimeMillis())
}

/** 背景来源小胶囊。 */
@Composable
private fun BackgroundModeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else Color.Transparent
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurface
        )
    }
}