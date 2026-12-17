// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.appearance

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbu.classisland.R
import com.gbu.classisland.data.settings.AppearanceRepository
import com.gbu.classisland.data.settings.AppearanceSettings
import com.gbu.classisland.data.settings.CustomBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 背景小节：内置底色 / 自定义图片（可存多张、可切换、可删）。
 *
 * - 自定义背景的导入走系统相册选择器（GetContent），不需要读存储权限。
 * - 「背景强度」只属于自定义图片本身：0% = 只剩主题底色，100% = 原图完整显示；
 *   图片在最底层、后面只有纯白/纯黑主题底色，所以降低强度看起来像图片变亮/变暗，本质是向底色淡出。
 * - 桌面壁纸读取已移除（MIUI / 动态壁纸下不可靠）。
 */
@Composable
fun BackgroundSection(
    appearance: AppearanceState,
    settings: AppearanceSettings,
    onBuiltin: (String) -> Unit,
    onPickImage: (Uri, String) -> Unit,
    onSelectCustom: (String) -> Unit,
    onRemoveCustom: (CustomBackground) -> Unit,
    onAlpha: (String, Float) -> Unit
) {
    val context = LocalContext.current
    val currentBg = settings.backgrounds.firstOrNull { it.id == settings.currentBackgroundId }
    val imageActive = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_IMAGE && currentBg != null
    // 滑杆拖动时只改本地值，松手才提交，避免连续写 DataStore 卡顿
    var localAlpha by remember(currentBg?.id, currentBg?.opacity) {
        mutableFloatStateOf(currentBg?.opacity ?: 1f)
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) onPickImage(uri, queryDisplayName(context, uri))
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppearanceSectionTitle("背景")

        // 背景来源：只有两种
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BackgroundModeChip(
                label = "内置底色",
                selected = !imageActive,
                modifier = Modifier.weight(1f)
            ) { onBuiltin(settings.builtinBackgroundId) }
            BackgroundModeChip(
                label = "自定义图片",
                selected = imageActive,
                modifier = Modifier.weight(1f)
            ) {
                if (settings.backgrounds.isEmpty()) {
                    picker.launch("image/*")
                } else {
                    onSelectCustom(currentBg?.id?.takeIf { it.isNotBlank() } ?: settings.backgrounds.first().id)
                }
            }
        }

        if (!imageActive) {
            // 内置底色：选一个色调
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(BuiltinBackgrounds.ALL.filter { !(it.darkOnly && !appearance.dark) }) { bg ->
                    val selected = settings.backgroundMode == AppearanceRepository.BACKGROUND_MODE_BUILTIN &&
                        settings.builtinBackgroundId == bg.id
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(bg.brush(appearance.dark))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onBuiltin(bg.id) }
                        )
                        Text(
                            bg.label,
                            fontSize = 10.sp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        } else {
            // 已保存的自定义背景：真实缩略图，点一下切换
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(settings.backgrounds, key = { it.id }) { bg ->
                    val selected = bg.id == currentBg?.id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(60.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectCustom(bg.id) }
                        ) {
                            BackgroundThumbnail(path = bg.path, modifier = Modifier.fillMaxSize())
                        }
                        Text(
                            bg.name,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.width(60.dp).padding(top = 2.dp)
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { picker.launch("image/*") },
                    modifier = Modifier.height(38.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.lucide_plus),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("添加图片", fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = { currentBg?.let(onRemoveCustom) },
                    modifier = Modifier.height(38.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) { Text("删除当前", fontSize = 13.sp) }
            }

            // 背景强度：只作用于当前这张图片（底层是主题底色，降低强度=向底色淡出，不是调色温/滤镜）
            val shown = (localAlpha * 100).toInt().coerceIn(0, 100)
            Text(
                "背景强度 $shown%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
            Slider(
                value = localAlpha,
                onValueChange = { localAlpha = it },
                onValueChangeFinished = { currentBg?.id?.let { onAlpha(it, localAlpha) } },
                valueRange = 0f..1f,
                modifier = Modifier.height(32.dp)
            )
            Text(
                "100% 原图，越低越融入底色",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                fontSize = 11.sp
            )
        }
    }
}

/** 相册图片的缩略图：后台小图解码，不占用大图缓存，也不阻塞主线程。 */
@Composable
private fun BackgroundThumbnail(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) { decodeThumbnail(path) }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFF2A3038)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.lucide_image),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun decodeThumbnail(path: String): ImageBitmap? = runCatching {
    val f = File(path)
    if (!f.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val target = 144
    while (minOf(bounds.outWidth, bounds.outHeight) / sample > target * 2) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
}.getOrNull()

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
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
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
