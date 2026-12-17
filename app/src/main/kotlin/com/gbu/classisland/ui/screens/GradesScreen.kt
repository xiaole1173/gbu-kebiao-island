// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbu.classisland.edu.GradeItem
import com.gbu.classisland.edu.GradeKind
import com.gbu.classisland.edu.SemesterInfo
import com.gbu.classisland.edu.gradeCreditLine
import com.gbu.classisland.edu.gradeDetailFields
import com.gbu.classisland.edu.gradeTags
import com.gbu.classisland.edu.primaryGradeScore
import com.gbu.classisland.ui.appearance.AppearanceSurface
import com.gbu.classisland.ui.appearance.LocalAppearance

/** 成绩页：个人成绩查询（总评）+ 期中成绩查询，两段数据分开展示。 */
@Composable
fun GradesScreen(
    onOpenSettings: () -> Unit,
    viewModel: GradesViewModel = viewModel()
) {
    val state by viewModel.ui.collectAsState()
    LaunchedEffect(Unit) { viewModel.onEnter() }
    val appearance = LocalAppearance.current
    val fg = appearance.pageForeground(MaterialTheme.colorScheme.onSurface)
    val accent = appearance.pageAccent(MaterialTheme.colorScheme.primary)

    val section = state.section(state.tab)
    val filtered = remember(section.items, state.query) { filterGrades(section.items, state.query) }
    var detailItem by remember { mutableStateOf<GradeItem?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        AcademicPageHeader(
            title = "成绩",
            subtitle = "教务成绩查询",
            fetchedAt = section.fetchedAt,
            loading = state.loading,
            fg = fg,
            accent = accent,
            onRefresh = viewModel::refresh,
            showTitle = false
        )
        Spacer(Modifier.height(6.dp))

        // 一级分段：总评成绩 / 期中成绩（两类数据口径不同，绝不合并）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AcademicSegmentedTab(
                text = "总评成绩",
                selected = state.tab == GradeKind.FINAL,
                onClick = { viewModel.selectTab(GradeKind.FINAL) },
                fg = fg,
                accent = accent,
                modifier = Modifier.weight(1f)
            )
            AcademicSegmentedTab(
                text = "期中成绩",
                selected = state.tab == GradeKind.MIDTERM,
                onClick = { viewModel.selectTab(GradeKind.MIDTERM) },
                fg = fg,
                accent = accent,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))

        AcademicSemesterDropdown(
            options = state.semesters,
            selectedId = state.selectedSemesterId,
            includeAll = true,
            allLabel = "全部学期",
            onSelect = viewModel::selectSemester,
            fg = fg,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            singleLine = true,
            placeholder = { Text("搜索课程名或课程代码", fontSize = 14.sp) },
            modifier = Modifier.fillMaxWidth(),
            textStyle = TextStyle(fontSize = 14.sp),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = fg,
                unfocusedTextColor = fg,
                cursorColor = fg,
                focusedBorderColor = fg.copy(alpha = 0.7f),
                unfocusedBorderColor = fg.copy(alpha = 0.45f),
                focusedPlaceholderColor = fg.copy(alpha = 0.5f),
                unfocusedPlaceholderColor = fg.copy(alpha = 0.5f)
            )
        )

        if (state.tab == GradeKind.MIDTERM) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "期中成绩仅反映期中考核，最终成绩以总评成绩为准。",
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.68f),
                fontSize = 12.sp
            )
        }

        if (state.error != null) {
            Spacer(Modifier.height(8.dp))
            AcademicErrorBanner(
                error = state.error!!,
                onRetry = viewModel::refresh,
                onOpenSettings = onOpenSettings,
                accent = accent
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            when {
                !section.loaded && (state.loading || state.error == null) -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.dp)
                        Text(
                            "正在查询成绩…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = fg.copy(alpha = 0.72f)
                        )
                    }
                }
                !section.loaded -> {
                    AcademicEmptyState(
                        title = "暂时无法获取成绩",
                        subtitle = "请检查网络连接或教务登录状态后重试。",
                        fg = fg,
                        accent = accent
                    )
                }
                section.items.isEmpty() -> {
                    GradeEmptyState(
                        state = state,
                        fg = fg,
                        accent = accent,
                        onSwitchTab = { viewModel.selectTab(it) },
                        onShowAllSemesters = { viewModel.selectSemester(null) }
                    )
                }
                filtered.isEmpty() -> {
                    AcademicEmptyState(
                        title = "没有符合条件的课程",
                        subtitle = "换个关键词试试，或清空搜索。",
                        fg = fg,
                        accent = accent,
                        actionLabel = "清空搜索",
                        onAction = { viewModel.setQuery("") }
                    )
                }
                else -> {
                    val grouped = remember(filtered) { filtered.groupBy { it.semesterId } }
                    val labelById = remember(state.semesters) {
                        state.semesters.associate { it.id to it.label }
                    }
                    val showHeaders = state.selectedSemesterId == null
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        grouped.forEach { (semesterId, group) ->
                            if (showHeaders) {
                                item(key = "header-$semesterId") {
                                    Text(
                                        text = labelById[semesterId] ?: semesterId,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fg.copy(alpha = 0.82f),
                                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                    )
                                }
                            }
                            items(
                                items = group,
                                key = { "${state.tab.storageKey}-${it.semesterId}-${it.recordKey}" }
                            ) { item ->
                                GradeCard(
                                    item = item,
                                    kind = state.tab,
                                    onClick = { detailItem = item }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    detailItem?.let { item ->
        val rows = remember(item, state.semesters) { gradeDialogRows(item, state.semesters) }
        AcademicDetailDialog(
            title = item.courseName.ifBlank { item.courseCode.ifBlank { "成绩详情" } },
            rows = rows,
            onDismiss = { detailItem = null }
        )
    }
}

@Composable
private fun GradeEmptyState(
    state: GradesUiState,
    fg: Color,
    accent: Color,
    onSwitchTab: (GradeKind) -> Unit,
    onShowAllSemesters: () -> Unit
) {
    val otherKind = if (state.tab == GradeKind.FINAL) GradeKind.MIDTERM else GradeKind.FINAL
    val otherItems = state.section(otherKind).items
    val otherLoaded = state.section(otherKind).loaded

    if (state.tab == GradeKind.FINAL && otherLoaded && otherItems.isNotEmpty()) {
        AcademicEmptyState(
            title = "总评成绩尚未公布",
            subtitle = "已公布 ${otherItems.size} 条期中成绩，可切到「期中成绩」查看。",
            fg = fg,
            accent = accent,
            actionLabel = "查看期中成绩",
            onAction = { onSwitchTab(GradeKind.MIDTERM) }
        )
        return
    }

    val tabName = if (state.tab == GradeKind.FINAL) "总评成绩" else "期中成绩"
    val allSemesters = state.selectedSemesterId == null
    val title = when {
        allSemesters && state.tab == GradeKind.FINAL -> "教务暂未公布总评成绩"
        allSemesters -> "暂无已公布的期中成绩"
        state.tab == GradeKind.FINAL -> "该学期暂无已公布的总评成绩"
        else -> "该学期暂无已公布的期中成绩"
    }
    val subtitle = when {
        allSemesters && state.tab == GradeKind.FINAL -> "总评成绩公布后会显示在这里。"
        allSemesters -> "该学期仅显示教务已登记的期中成绩。"
        state.selectedSemester?.isCurrent == true && state.tab == GradeKind.FINAL ->
            "期末成绩公布后会显示在这里；可切换到「全部学期」查看其他学期。"
        state.tab == GradeKind.FINAL -> "可以切换到「全部学期」查看其他学期。"
        else -> "可以切换到「全部学期」查看其他学期，或稍后刷新重试。"
    }
    AcademicEmptyState(
        title = title,
        subtitle = subtitle,
        fg = fg,
        accent = accent,
        actionLabel = if (!allSemesters) "查看全部学期" else null,
        onAction = if (!allSemesters) onShowAllSemesters else null
    )
}

@Composable
private fun GradeCard(item: GradeItem, kind: GradeKind, onClick: () -> Unit) {
    val appearance = LocalAppearance.current
    val glass = appearance.isGlass && appearance.hasBackground
    val shape = RoundedCornerShape(if (glass) 18.dp else 14.dp)
    val onSurface = MaterialTheme.colorScheme.onSurface
    AppearanceSurface(
        appearance = appearance,
        modifier = Modifier.fillMaxWidth(),
        shape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.courseName.ifBlank { item.courseCode.ifBlank { "未命名课程" } },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = onSurface
                )
                val subParts = listOf(item.courseCode, item.nature, item.category)
                    .filter { it.isNotBlank() }
                if (subParts.isNotEmpty()) {
                    Text(
                        text = subParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = onSurface.copy(alpha = 0.64f),
                        fontSize = 12.sp
                    )
                }
                val creditLine = gradeCreditLine(item)
                if (creditLine.isNotBlank()) {
                    Text(
                        text = creditLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = onSurface.copy(alpha = 0.72f),
                        fontSize = 12.sp
                    )
                }
                val tags = gradeTags(item)
                if (tags.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.forEach { tag ->
                            val tagShape = RoundedCornerShape(50)
                            Box(
                                modifier = Modifier
                                    .clip(tagShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = tag,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            val (score, label) = primaryGradeScore(item, kind)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = score.ifBlank { "--" },
                    fontSize = when {
                        score.length <= 4 -> 24.sp
                        score.length <= 8 -> 18.sp
                        else -> 14.sp
                    },
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End
                )
                Text(
                    text = label,
                    fontSize = 11.sp,
                    color = onSurface.copy(alpha = 0.62f),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

private fun gradeDialogRows(item: GradeItem, semesters: List<SemesterInfo>): List<Pair<String, String>> {
    val rows = mutableListOf<Pair<String, String>>()
    fun add(label: String, value: String) {
        if (value.isNotBlank()) rows += label to value
    }
    add("课程代码", item.courseCode)
    if (item.courseNameEn.isNotBlank()) add("英文名称", item.courseNameEn)
    add("学年学期", semesters.firstOrNull { it.id == item.semesterId }?.label ?: item.semesterId)
    add("开课院系", item.college)
    add("学分", item.credits)
    add("学时", item.hours)
    add("课程性质", item.nature)
    add("课程类别", item.category)
    gradeDetailFields(item).forEach { (label, value) -> rows += label to value }
    return rows
}
