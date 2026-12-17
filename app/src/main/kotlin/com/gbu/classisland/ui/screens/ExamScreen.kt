// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbu.classisland.edu.ExamItem
import com.gbu.classisland.edu.examDateParts
import com.gbu.classisland.edu.examLocationText
import com.gbu.classisland.edu.examWeekdayText
import com.gbu.classisland.edu.pickNextExam
import com.gbu.classisland.ui.appearance.AppearanceSurface
import com.gbu.classisland.ui.appearance.LocalAppearance
import java.time.Instant

/** 考试页：个人考试查询（按学期查看，本场考试独立卡片，支持考试类型筛选）。 */
@Composable
fun ExamScreen(
    onOpenSettings: () -> Unit,
    viewModel: ExamViewModel = viewModel()
) {
    val state by viewModel.ui.collectAsState()
    LaunchedEffect(Unit) { viewModel.onEnter() }
    val appearance = LocalAppearance.current
    val fg = appearance.pageForeground(MaterialTheme.colorScheme.onSurface)
    val accent = appearance.pageAccent(MaterialTheme.colorScheme.primary)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        AcademicPageHeader(
            title = "考试",
            subtitle = "个人考试查询",
            fetchedAt = state.fetchedAt,
            loading = state.loading,
            fg = fg,
            accent = accent,
            onRefresh = viewModel::refresh,
            showTitle = false
        )
        Spacer(Modifier.padding(top = 2.dp))
        AcademicSemesterDropdown(
            options = state.semesters,
            selectedId = state.selectedSemesterId,
            includeAll = false,
            onSelect = { id -> if (id != null) viewModel.selectSemester(id) },
            fg = fg,
            modifier = Modifier.fillMaxWidth()
        )

        // 只有数据里出现不止一种考试类型时才展示筛选，避免平时占一排
        val distinctTypes = state.allExams.map { it.examTypeCode }.filter { it.isNotBlank() }.distinct()
        if (state.loaded && distinctTypes.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.typeFilters.forEach { type ->
                    AcademicChip(
                        text = type.name,
                        selected = state.selectedType == type.code,
                        onClick = { viewModel.selectType(type.code) },
                        fg = fg,
                        accent = accent
                    )
                }
            }
        }

        if (state.error != null) {
            Spacer(Modifier.padding(top = 8.dp))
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
                !state.loaded && (state.loading || state.error == null) -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(top = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.dp)
                        Text("正在查询考试安排…", style = MaterialTheme.typography.bodyMedium, color = fg.copy(alpha = 0.72f))
                    }
                }
                !state.loaded -> {
                    AcademicEmptyState(
                        title = "暂时无法获取考试安排",
                        subtitle = "请检查网络连接或教务登录状态后重试。",
                        fg = fg,
                        accent = accent
                    )
                }
                state.exams.isEmpty() -> {
                    val selectedTypeName = state.typeFilters.firstOrNull { it.code == state.selectedType }?.name
                    if (state.selectedType.isNotBlank() && selectedTypeName != null) {
                        AcademicEmptyState(
                            title = "该学期暂无「$selectedTypeName」安排",
                            subtitle = "可以切换回「全部」查看该学期的其他考试。",
                            fg = fg,
                            accent = accent,
                            actionLabel = "查看全部",
                            onAction = { viewModel.selectType("") }
                        )
                    } else {
                        val isCurrent = state.selectedSemester?.isCurrent == true
                        AcademicEmptyState(
                            title = if (isCurrent) "当前学期暂无已排考试" else "该学期暂无已排考试",
                            subtitle = if (isCurrent) "考试安排发布后会显示在这里。" else "该学期没有考试记录。",
                            fg = fg,
                            accent = accent
                        )
                    }
                }
                else -> {
                    val nextKey = remember(state.exams, state.selectedSemesterId) {
                        pickNextExam(state.exams, Instant.now())?.examKey
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.exams, key = { it.examKey }) { exam ->
                            ExamCard(exam = exam, isNext = exam.examKey == nextKey)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamCard(exam: ExamItem, isNext: Boolean) {
    val appearance = LocalAppearance.current
    val glass = appearance.isGlass && appearance.hasBackground
    val shape = RoundedCornerShape(if (glass) 18.dp else 14.dp)
    AppearanceSurface(
        appearance = appearance,
        modifier = Modifier.fillMaxWidth(),
        shape = shape
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            ExamDateBlock(exam)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isNext) {
                    Text(
                        text = "下一场",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = exam.courseName.ifBlank { exam.courseCode.ifBlank { "未命名课程" } },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (exam.examTypeName.isNotBlank()) {
                        val tagShape = RoundedCornerShape(50)
                        Box(
                            modifier = Modifier
                                .clip(tagShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = exam.examTypeName,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
                val subParts = listOfNotNull(
                    exam.courseCode.takeIf { it.isNotBlank() },
                    exam.weekOfTerm?.let { "第${it}周" }
                )
                if (subParts.isNotEmpty()) {
                    Text(
                        text = subParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f),
                        fontSize = 12.sp
                    )
                }
                InfoRow(label = "时间", value = exam.timeText.ifBlank { "待定" })
                InfoRow(label = "地点", value = examLocationText(exam))
                if (exam.remark.isNotBlank()) {
                    Text(
                        text = "备注：${exam.remark}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamDateBlock(exam: ExamItem) {
    val (year, month, day) = examDateParts(exam)
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    Column(
        modifier = Modifier.width(52.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (year.isBlank()) {
            Text(
                text = "待定",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = primary,
                textAlign = TextAlign.Center
            )
            if (exam.dateText.isNotBlank()) {
                Text(
                    text = exam.dateText,
                    fontSize = 11.sp,
                    color = onSurface.copy(alpha = 0.66f),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Text(
                text = year,
                fontSize = 10.sp,
                color = onSurface.copy(alpha = 0.55f)
            )
            Text(
                text = day,
                fontSize = 26.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                color = primary
            )
            Text(
                text = month,
                fontSize = 11.sp,
                color = onSurface.copy(alpha = 0.78f)
            )
            Text(
                text = examWeekdayText(exam),
                fontSize = 11.sp,
                color = onSurface.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
            modifier = Modifier.width(34.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
