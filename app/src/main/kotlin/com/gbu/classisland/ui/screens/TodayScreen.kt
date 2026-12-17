// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbu.classisland.ui.appearance.AppearanceSurface
import com.gbu.classisland.ui.appearance.GLASS_DARK_FILL
import com.gbu.classisland.ui.appearance.LocalAppearance
import com.gbu.classisland.ui.common.swipeForPage
import com.gbu.classisland.ui.theme.colors
import com.gbu.classisland.util.UpcomingClass
import java.time.format.DateTimeFormatter

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

/** 今日视图：日期切换（带动画）+ 下一节课卡片 + 当天课程时间线。 */
@Composable
fun TodayScreen(viewModel: TodayViewModel = viewModel()) {
    val date by viewModel.selectedDate.collectAsState()
    val week by viewModel.currentWeek.collectAsState()
    val holiday by viewModel.isHoliday.collectAsState()
    val direction by viewModel.navDirection.collectAsState()
    val changeSeq by viewModel.dateChangeSeq.collectAsState()
    // 进入本页时的"换日序号"：从周课表/设置切到今日时日期并没有变，
    // 不应把整块内容当成新的一天再切一次（旧版靠 remember{false} 每次切页都重播，
    // 看起来就是卡片从屏幕右上角斜着切进来）。只有序号变了才播放滑入动画。
    val enterSeq = remember { changeSeq }
    val today = java.time.LocalDate.now()
    val appearance = LocalAppearance.current
    // 自定义图片背景：整页透明保留壁纸，文字/按钮颜色按照片明暗自适应；否则沿用主题色。
    val fg = appearance.pageForeground(MaterialTheme.colorScheme.onSurface)
    val accent = appearance.pageAccent(MaterialTheme.colorScheme.primary)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            // 左右滑动切换前后天
            .swipeForPage(
                onPrev = { viewModel.previousDay() },
                onNext = { viewModel.nextDay() }
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 日期导航
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { viewModel.previousDay() },
                colors = ButtonDefaults.textButtonColors(contentColor = accent)
            ) { Text("<", fontSize = 20.sp) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "${date.monthValue}月${date.dayOfMonth}日 · " +
                        DAY_NAME_CN[date.dayOfWeek.value - 1] + if (date == today) " · 今天" else "",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fg
                )
                Text(
                    text = if (week > 0) "第 $week 周" else "未开学",
                    style = MaterialTheme.typography.bodySmall,
                    color = fg.copy(alpha = 0.72f)
                )
            }
            TextButton(
                onClick = { viewModel.nextDay() },
                colors = ButtonDefaults.textButtonColors(contentColor = accent)
            ) { Text(">", fontSize = 20.sp) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(
                onClick = { viewModel.backToToday() },
                colors = ButtonDefaults.textButtonColors(contentColor = accent)
            ) {
                Text("回到今天", style = MaterialTheme.typography.bodySmall)
            }
        }

        // 节假日横幅（校历灰色块：当天无课）
        if (holiday) {
            val holidayName = com.gbu.classisland.data.calendar.AcademicCalendar.holidayName(date)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (holidayName != null) "$holidayName 放假" else "今日放假（校历节假日）",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        "校历标注的节假日/停课日，当天没有课程",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f)
                    )
                }
            }
        }

        // 日期内容：用户主动换日时按导航方向整体滑入（文字与卡片一体联动）；
        // 仅仅切到本标签页（enterSeq 未变）则原地呈现，交给页面淡入即可。
        key(date) {
            TodayDayContent(
                viewModel = viewModel,
                week = week,
                fromLeft = direction < 0,
                animateIn = changeSeq != enterSeq
            )
        }
    }
}

/**
 * 某一天的课程内容（下一节卡片 + 课程列表）。
 *
 * 换日滑入用**纯横向位移**（graphicsLayer.translationX）+ 淡入：
 *  - 位移只看 X，绝不会有"斜向 / 从右上角切进来"的观感；
 *  - 不再依赖 AnimatedVisibility 的裁剪与尺寸行为（它决定了"整块内容从哪切进来"，
 *    旧版正是因为这一点看起来像卡片从右上角滑入）；
 *  - [animateIn]=false（只是切到今日标签页，日期没变）时直接原地呈现，不播任何入场动画。
 */
@Composable
private fun TodayDayContent(
    viewModel: TodayViewModel,
    week: Int,
    fromLeft: Boolean,
    animateIn: Boolean
) {
    val sessions by viewModel.daySessions.collectAsState()
    val next by viewModel.nextUpcoming.collectAsState()
    val appearance = LocalAppearance.current
    val fg = appearance.pageForeground(MaterialTheme.colorScheme.onSurface)
    // 0 = 还在屏幕右侧外，1 = 到位
    val enterProgress = remember { Animatable(if (animateIn) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animateIn) {
            enterProgress.animateTo(1f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
        }
    }

    val slideModifier = if (animateIn) {
        Modifier.graphicsLayer {
            val p = enterProgress.value
            translationX = (if (fromLeft) -1f else 1f) * size.width * (1f - p)
            alpha = 0.35f + 0.65f * p
        }
    } else {
        Modifier
    }

    Column(
        modifier = slideModifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (next != null) {
            NextClassCard(next!!)
        }
        if (sessions.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (week <= 0) "还没开学，可切换到开学后的日期查看课表"
                    else "这一天没有课",
                    style = MaterialTheme.typography.bodyLarge,
                    color = fg.copy(alpha = 0.72f)
                )
            }
        } else {
            Text("当日课程", style = MaterialTheme.typography.titleMedium, color = fg)
            sessions.forEach { session ->
                SessionRow(session, highlight = session == next)
            }
        }
    }
}

private val DAY_NAME_CN = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

@Composable
private fun NextClassCard(upcoming: UpcomingClass) {
    val c = upcoming.course
    val ongoing = upcoming.isOngoing
    val appearance = com.gbu.classisland.ui.appearance.LocalAppearance.current
    // 毛玻璃风格下卡片半透明，让底下模糊后的背景透上来；普通风格用不透明的主题容器色
    // 「正在上课」用主色容器，「下一节课」用主色的浅色调，
    // 两者同色系不同深浅 —— 之前用 secondaryContainer 会让卡片显示成另一种颜色（旧版是绿色）。
    // 「正在上课」用主色容器；「下一节课」用主题表面融一点主色。
    // 自定义图片/毛玻璃时不能用低透明度主色（会与照片/模糊背景融在一起，文字看不清）：
    // 先铺一层接近不透明的主题表面，保证卡内黑/白字始终可读。
    val glass = appearance.isGlass && appearance.hasBackground
    val toneDark = appearance.glassToneIsDark()
    val pal = appearance.palette.colors(toneDark)
    val solidBase = if (ongoing) MaterialTheme.colorScheme.primaryContainer
    else androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.primary, 0.14f
    )
    val base = if (ongoing) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val container = when {
        glass -> {
            // 毛玻璃：在深/浅玻璃底里融一点主色作为强调，仍然透出背后的模糊壁纸
            val glassBase = if (toneDark) GLASS_DARK_FILL else Color(0xFFFFFFFF)
            androidx.compose.ui.graphics.lerp(glassBase, pal.primary, if (ongoing) 0.30f else 0.16f)
                .copy(alpha = if (toneDark) 0.64f else 0.55f)
        }
        appearance.isImageBackground -> solidBase
        else -> base
    }
    AppearanceSurface(
        appearance = appearance,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (glass) 18.dp else 12.dp),
        color = container
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (ongoing) "正在上课" else "下一节课",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(c.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = "${upcoming.start.format(timeFmt)} - ${upcoming.end.format(timeFmt)}" +
                    (if (c.location.isNotBlank()) " · ${c.location}" else ""),
                style = MaterialTheme.typography.bodyMedium
            )
            if (c.teacher.isNotBlank()) {
                Text(c.teacher, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f))
            }
        }
    }
}

@Composable
private fun SessionRow(session: UpcomingClass, highlight: Boolean) {
    val c = session.course
    val appearance = LocalAppearance.current
    val fg = appearance.pageForeground(MaterialTheme.colorScheme.onSurface)
    val highlightBg = when {
        !highlight -> Color.Transparent
        // 自定义图片背景：用前景色的淡色叠层（深底=淡白、亮底=淡黑），不再用深蓝主色（深底上看不见）
        appearance.isImageBackground -> fg.copy(alpha = 0.14f)
        appearance.hasBackground -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(highlightBg)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "${session.start.format(timeFmt)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = fg
            )
            Text(
                text = session.end.format(timeFmt),
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.72f)
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = fg)
            Text(
                text = (if (c.location.isNotBlank()) c.location + " · " else "") + c.teacher,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.72f),
                fontSize = 12.sp
            )
        }
    }
}
