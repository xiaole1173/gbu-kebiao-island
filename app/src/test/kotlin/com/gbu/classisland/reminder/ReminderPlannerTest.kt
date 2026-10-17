// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.reminder

import com.gbu.classisland.data.Course
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 提醒排程的回归测试（纯 JVM，不涉及 AlarmManager）。
 *
 * 覆盖曾经的线上 bug：跨周时用"今天"的周次去匹配下周的课 → 单双周/短学期课程被误排提醒，
 * 于是出现"提醒的课和当前时间十万八千里"的诡异行为。
 */
class ReminderPlannerTest {

    private val termStart = LocalDate.of(2026, 9, 7) // 第 1 周周一

    private fun course(
        name: String,
        day: Int,
        startSection: Int,
        endSection: Int,
        weeks: String
    ) = Course(
        name = name,
        dayOfWeek = day,
        startSection = startSection,
        endSection = endSection,
        weeks = weeks,
        semesterId = "2026-2027-1",
        source = "edu"
    )

    @Test
    fun `跨周排程必须用目标日期所在教学周`() {
        // 2026-10-18 周日（第 6 周）20:00
        val now = LocalDateTime.of(2026, 10, 18, 20, 0)
        // 只在第 6 周上课的周一课程：下周一已经是第 7 周，不该排
        val onlyWeek6 = course("只在第6周", day = 1, startSection = 1, endSection = 2, weeks = "6")
        assertNull(ReminderScheduler.planNext(listOf(onlyWeek6), termStart, now, 10))

        // 只在第 7 周上课的周一课程：应该排到下周一
        val onlyWeek7 = course("只在第7周", day = 1, startSection = 1, endSection = 2, weeks = "7")
        val plan = ReminderScheduler.planNext(listOf(onlyWeek7), termStart, now, 10)
        assertNotNull(plan)
        assertEquals(LocalDate.of(2026, 10, 19), plan!!.start.toLocalDate())
    }

    @Test
    fun `触发时间是上课时间减去提前分钟`() {
        val now = LocalDateTime.of(2026, 10, 18, 20, 0)
        val c = course("高等数学", day = 1, startSection = 1, endSection = 2, weeks = "7")
        val plan = ReminderScheduler.planNext(listOf(c), termStart, now, 10)!!
        // DefaultSections 第 1 节 08:00 开始
        assertEquals(LocalDateTime.of(2026, 10, 19, 8, 0), plan.start)
        assertEquals(LocalDateTime.of(2026, 10, 19, 7, 50), plan.trigger)
    }

    @Test
    fun `校历节假日当天不排提醒`() {
        // 2026-09-30 周三（第 4 周）；10/1-10/7 国庆停课，下一个周四是 10/8（第 5 周）
        val now = LocalDateTime.of(2026, 9, 30, 20, 0)
        val thu = course("大学物理", day = 4, startSection = 1, endSection = 2, weeks = "4,5")
        val plan = ReminderScheduler.planNext(listOf(thu), termStart, now, 10)
        assertNotNull(plan)
        assertEquals(LocalDate.of(2026, 10, 8), plan!!.start.toLocalDate())
    }

    @Test
    fun `已经开始的课不会再排提醒`() {
        // 周一 08:20，第 1 节（08:00）已经开课，第 3 节（09:30）还来得及
        val now = LocalDateTime.of(2026, 10, 19, 8, 20)
        val first = course("第1节", day = 1, startSection = 1, endSection = 2, weeks = "7")
        val third = course("第3节", day = 1, startSection = 3, endSection = 4, weeks = "7")
        assertNull(ReminderScheduler.planNext(listOf(first), termStart, now, 10))
        val plan = ReminderScheduler.planNext(listOf(first, third), termStart, now, 10)!!
        assertEquals(LocalDateTime.of(2026, 10, 19, 9, 30), plan.start)
        assertEquals(LocalDateTime.of(2026, 10, 19, 9, 20), plan.trigger)
    }

    @Test
    fun `空课表时没有提醒`() {
        val now = LocalDateTime.of(2026, 10, 17, 12, 0)
        assertNull(ReminderScheduler.planNext(emptyList(), termStart, now, 10))
    }

    @Test
    fun `开学前也要把开学第一天的课排上`() {
        // 开学前一周就打开过 App：应排上 9/7（第 1 周周一）的第一节课，而不是"周次=0 直接放弃"
        val now = LocalDateTime.of(2026, 9, 1, 12, 0)
        val c = course("高等数学", day = 1, startSection = 1, endSection = 2, weeks = "1")
        val plan = ReminderScheduler.planNext(listOf(c), termStart, now, 10)
        assertNotNull(plan)
        assertEquals(LocalDate.of(2026, 9, 7), plan!!.start.toLocalDate())
    }

    @Test
    fun `超出向前查找窗口时不排提醒`() {
        val now = LocalDateTime.of(2026, 10, 17, 12, 0) // 第 6 周周六
        // 第 12 周周一 = 2026-11-23，距此 37 天，超出默认 30 天窗口
        val far = course("第12周的课", day = 1, startSection = 1, endSection = 2, weeks = "12")
        assertNull(ReminderScheduler.planNext(listOf(far), termStart, now, 10))
        // 放宽窗口后能排上，证明只是窗口限制而不是周次算错
        val plan = ReminderScheduler.planNext(listOf(far), termStart, now, 10, horizonDays = 60)
        assertNotNull(plan)
        assertEquals(LocalDate.of(2026, 11, 23), plan!!.start.toLocalDate())
    }
}
