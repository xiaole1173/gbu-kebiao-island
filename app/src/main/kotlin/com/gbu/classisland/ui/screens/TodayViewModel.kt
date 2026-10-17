// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gbu.classisland.data.AppDatabase
import com.gbu.classisland.data.Course
import com.gbu.classisland.data.settings.AppSettings
import com.gbu.classisland.data.settings.SettingsRepository
import com.gbu.classisland.util.TimetableEngine
import com.gbu.classisland.util.UpcomingClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 今日视图：可切换查看任意一天的课表（默认今天）。
 * 开学前也能选 9/7 等未来日期预览开学第一天的课程。
 */
class TodayViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.get(app)
    private val settingsRepo = SettingsRepository(app)

    private val settings: StateFlow<AppSettings?> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private val courses: StateFlow<List<Course>> =
        combine(db.courseDao().observeAll(), settings) { all, s ->
            val sem = s?.currentSemesterId
            if (sem.isNullOrBlank()) all else all.filter { it.semesterId == sem }
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** 当前查看的日期（默认今天）。 */
    val selectedDate = MutableStateFlow(LocalDate.now())

    /** 日期切换方向：1=去未来（内容从右滑入），-1=回过去（内容从左滑入）。 */
    val navDirection = MutableStateFlow(1)

    /**
     * 日期切换序号：只有用户主动换日（上/下一天、回到今天、跳指定日期）才自增。
     *
     * 今日页用它区分"换了一天"和"刚从别的标签页切过来"：后者日期没变，
     * 不该把整块内容当成新的一天从右侧重新切一遍（旧版每次切页都会重播，看起来像卡片从右上角斜切进来）。
     */
    val dateChangeSeq = MutableStateFlow(0)

    /** 所选日期所在教学周（开学前=0）。 */
    val currentWeek: StateFlow<Int> = combine(settings, selectedDate) { s, d ->
        runCatching { LocalDate.parse(s?.termStartDate ?: "") }.getOrNull()
            ?.let { TimetableEngine.currentWeek(it, d) } ?: 0
    }.stateIn(viewModelScope, SharingStarted.Lazily, 0)

    /** 所选日期是否节假日/停课（校历灰色块，当天无课）。 */
    val isHoliday: StateFlow<Boolean> = selectedDate
        .map { com.gbu.classisland.data.calendar.AcademicCalendar.isHoliday(it) }
        .stateIn(viewModelScope, SharingStarted.Lazily, false)

    /** 所选日期的课程（按开始时间排序），空=那天没课。节假日当天直接为空。 */
    val daySessions: StateFlow<List<UpcomingClass>> =
        combine(courses, settings, selectedDate) { cs, s, d ->
            if (com.gbu.classisland.data.calendar.AcademicCalendar.isHoliday(d)) {
                return@combine emptyList()
            }
            val st = s ?: return@combine emptyList()
            val week = runCatching { LocalDate.parse(st.termStartDate ?: "") }.getOrNull()
                ?.let { TimetableEngine.currentWeek(it, d) } ?: return@combine emptyList()
            if (week <= 0) return@combine emptyList()
            TimetableEngine.coursesOn(cs, d, week).mapNotNull { c ->
                TimetableEngine.sessionTimes(c, d)
                    ?.let { (start, end) -> UpcomingClass(c, d, start, end) }
            }.sortedBy { it.start }
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /**
     * 所选日期的"当前/下一节"：
     * - 看今天：正在进行 或 今天接下来的第一节
     * - 看其他日期：该天第一节（预览用）
     * 节假日当天返回 null（无课）。
     */
    val nextUpcoming: StateFlow<UpcomingClass?> =
        combine(courses, settings, selectedDate) { cs, s, d ->
            if (com.gbu.classisland.data.calendar.AcademicCalendar.isHoliday(d)) {
                return@combine null
            }
            val st = s ?: return@combine null
            val termStart = runCatching { LocalDate.parse(st.termStartDate ?: "") }.getOrNull()
                ?: return@combine null
            val week = TimetableEngine.currentWeek(termStart, d)
            if (week <= 0) return@combine null
            val list = TimetableEngine.coursesOn(cs, d, week).mapNotNull { c ->
                TimetableEngine.sessionTimes(c, d)
                    ?.let { (start, end) -> UpcomingClass(c, d, start, end) }
            }.sortedBy { it.start }
            if (d == LocalDate.now()) {
                val now = LocalDateTime.now()
                list.firstOrNull { it.start <= now && now < it.end }
                    ?: list.firstOrNull { it.start > now }
            } else {
                list.firstOrNull()
            }
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    fun selectDate(date: LocalDate) {
        if (date == selectedDate.value) return
        navDirection.value = if (date.isAfter(selectedDate.value)) 1 else -1
        selectedDate.value = date
        dateChangeSeq.value++
    }

    fun previousDay() {
        navDirection.value = -1
        selectedDate.value = selectedDate.value.minusDays(1)
        dateChangeSeq.value++
    }

    fun nextDay() {
        navDirection.value = 1
        selectedDate.value = selectedDate.value.plusDays(1)
        dateChangeSeq.value++
    }

    fun backToToday() {
        val now = LocalDate.now()
        if (now == selectedDate.value) return // 已经在今天：不必再切一次
        navDirection.value = if (now.isAfter(selectedDate.value)) 1 else -1
        selectedDate.value = now
        dateChangeSeq.value++
    }
}
