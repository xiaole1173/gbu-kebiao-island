// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbu.classisland.ui.appearance.LocalAppearance

/**
 * 「学业」顶层页：底部只占一个菜单项，页内用「考试 / 成绩」两个分段切换。
 *
 * - 考试：个人考试查询
 * - 成绩：总评成绩（个人成绩查询）+ 期中成绩（期中成绩查询）
 *
 * 两段各自持有独立 ViewModel / 缓存 / 请求生命周期；本页只负责入口切换。
 */
@Composable
fun AcademicScreen(
    onOpenSettings: () -> Unit,
    examViewModel: ExamViewModel = viewModel(),
    gradesViewModel: GradesViewModel = viewModel()
) {
    val appearance = LocalAppearance.current
    val fg = appearance.pageForeground(MaterialTheme.colorScheme.onSurface)
    val accent = appearance.pageAccent(MaterialTheme.colorScheme.primary)
    var tab by rememberSaveable { mutableStateOf("exams") }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp)
        ) {
            Text(
                text = "学业",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = fg
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
            ) {
                AcademicSegmentedTab(
                    text = "考试",
                    selected = tab == "exams",
                    onClick = { tab = "exams" },
                    fg = fg,
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
                AcademicSegmentedTab(
                    text = "成绩",
                    selected = tab == "grades",
                    onClick = { tab = "grades" },
                    fg = fg,
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (tab) {
                "exams" -> ExamScreen(onOpenSettings = onOpenSettings, viewModel = examViewModel)
                else -> GradesScreen(onOpenSettings = onOpenSettings, viewModel = gradesViewModel)
            }
        }
    }
}
