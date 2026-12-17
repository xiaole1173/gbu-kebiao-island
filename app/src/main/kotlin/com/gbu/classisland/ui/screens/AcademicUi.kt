// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gbu.classisland.edu.ACADEMIC_ZONE
import com.gbu.classisland.edu.AcademicError
import com.gbu.classisland.edu.AcademicErrorKind
import com.gbu.classisland.edu.SemesterInfo
import com.gbu.classisland.ui.appearance.AppearanceSurface
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val updatedTimeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val updatedDateFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val updatedFullFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** 更新时间：当天只显示 HH:mm，当年显示 MM-dd HH:mm，跨年带完整年份（按北京时间）。 */
fun formatUpdatedAt(millis: Long): String {
    val dt = Instant.ofEpochMilli(millis).atZone(ACADEMIC_ZONE)
    val today = LocalDate.now(ACADEMIC_ZONE)
    return when {
        dt.toLocalDate() == today -> dt.format(updatedTimeFmt)
        dt.year == today.year -> dt.format(updatedDateFmt)
        else -> dt.format(updatedFullFmt)
    }
}

/** 页面标题栏：标题 + 更新时间/说明 + 刷新（刷新中显示小进度圈，不使用图标字符）。 */
@Composable
fun AcademicPageHeader(
    title: String,
    subtitle: String,
    fetchedAt: Long?,
    loading: Boolean,
    fg: Color,
    accent: Color,
    onRefresh: () -> Unit,
    showTitle: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = if (showTitle) 6.dp else 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (showTitle) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = fg
                )
            }
            val sub = if (fetchedAt != null) "更新于 ${formatUpdatedAt(fetchedAt)}" else subtitle
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.66f),
                fontSize = 12.sp
            )
        }
        TextButton(
            onClick = onRefresh,
            enabled = !loading,
            colors = ButtonDefaults.textButtonColors(contentColor = accent)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = accent
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(if (loading) "刷新中" else "刷新", fontSize = 13.sp)
        }
    }
}

/** 页内一级分段按钮（考试 / 成绩、总评成绩 / 期中成绩共用）。 */
@Composable
fun AcademicSegmentedTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    fg: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.72f) else fg.copy(alpha = 0.24f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) accent else fg.copy(alpha = 0.82f)
        )
    }
}

/** 学期下拉：includeAll 时第一项为「全部学期」（onSelect(null)）。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AcademicSemesterDropdown(
    options: List<SemesterInfo>,
    selectedId: String?,
    includeAll: Boolean,
    allLabel: String = "全部学期",
    onSelect: (String?) -> Unit,
    fg: Color,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.id == selectedId }
    val label = when {
        selected != null -> selected.label + if (selected.isCurrent) "（当前）" else ""
        includeAll -> allLabel
        else -> "选择学期"
    }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = label,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            textStyle = TextStyle(fontSize = 14.sp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = fg,
                unfocusedTextColor = fg,
                disabledTextColor = fg,
                focusedBorderColor = fg.copy(alpha = 0.7f),
                unfocusedBorderColor = fg.copy(alpha = 0.55f),
                disabledBorderColor = fg.copy(alpha = 0.4f),
                cursorColor = fg,
                focusedTrailingIconColor = fg,
                unfocusedTrailingIconColor = fg,
                disabledTrailingIconColor = fg
            )
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            if (includeAll) {
                DropdownMenuItem(
                    text = { Text(allLabel, fontSize = 14.sp) },
                    onClick = {
                        onSelect(null)
                        expanded = false
                    }
                )
            }
            options.forEach { sem ->
                DropdownMenuItem(
                    text = {
                        Text(
                            sem.label + if (sem.isCurrent) "（当前）" else "",
                            fontSize = 14.sp
                        )
                    },
                    onClick = {
                        onSelect(sem.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** 胶囊筛选按钮（文字为主，选中用主题强调色的淡底 + 描边）。 */
@Composable
fun AcademicChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    fg: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.18f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.72f) else fg.copy(alpha = 0.25f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = if (selected) accent else fg.copy(alpha = 0.85f),
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1
        )
    }
}

/** 错误 / 部分失败提示条：登录类问题给「去设置」，网络/服务端问题给「重试」。 */
@Composable
fun AcademicErrorBanner(
    error: AcademicError,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    accent: Color
) {
    val needsSettings = error.kind == AcademicErrorKind.NOT_CONFIGURED ||
        error.kind == AcademicErrorKind.NEED_LOGIN ||
        error.kind == AcademicErrorKind.AUTH
    AppearanceSurface(
        appearance = com.gbu.classisland.ui.appearance.LocalAppearance.current,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = error.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
                lineHeight = 18.sp
            )
            TextButton(
                onClick = { if (needsSettings) onOpenSettings() else onRetry() },
                colors = ButtonDefaults.textButtonColors(contentColor = accent)
            ) {
                Text(if (needsSettings) "去设置" else "重试", fontSize = 13.sp)
            }
        }
    }
}

/** 居中空态 / 不可用态。 */
@Composable
fun AcademicEmptyState(
    title: String,
    subtitle: String?,
    fg: Color,
    accent: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = fg,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                colors = ButtonDefaults.textButtonColors(contentColor = accent)
            ) { Text(actionLabel, fontSize = 13.sp) }
        }
    }
}

/** 成绩详情：按教务原始字段列出（不换算、不合成）。 */
@Composable
fun AcademicDetailDialog(
    title: String,
    rows: List<Pair<String, String>>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rows.forEachIndexed { index, (label, value) ->
                    if (index > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                            modifier = Modifier.width(88.dp)
                        )
                        Text(
                            text = value.ifBlank { "--" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
