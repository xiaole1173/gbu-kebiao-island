// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.edu

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** 考试 / 成绩数据解析的纯 JVM 单测（样本均为脱敏的模拟数据，结构来自实测接口）。 */
class AcademicModelsTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    @Test
    fun examUtcDateIsConvertedToShanghaiDate() {
        assertEquals("2026-12-29", examDateFromKsrq("2026-12-28T16:00:00.000+00:00"))
        assertEquals("2027-01-06", examDateFromKsrq("2027-01-05T16:00:00.000+00:00"))
        // 纯本地日期（首页接口）原样保留
        assertEquals("2026-12-29", examDateFromKsrq("2026-12-29"))
        assertEquals("", examDateFromKsrq(""))
        assertEquals("", examDateFromKsrq(null))
        assertEquals("", examDateFromKsrq("not-a-date"))
    }

    @Test
    fun parseExamRowKeepsDateWeekdayLocationAndStripsRemarkHtml() {
        val dto = json.decodeFromString<ExamRowDto>(
            """
            {
              "ROW_ID": 3, "KSBH": "MOCK-EXAM-0001",
              "KCDM": "MATH101", "KCMC": "高等数学1", "KCMC_EN": "Advanced Mathematics I",
              "KSSJD": "04", "KSSJDMC": "期末考试", "KSSJDMC_EN": "Final exam",
              "KSRQ": "2026-12-28T16:00:00.000+00:00", "KSRQ2": "12月29日",
              "KSRQ_EN": "29 December 2026", "DJZ": 17, "XQJMC": "星期二",
              "KSJC": 2, "JSJC": 5, "KSJTSJ": "09:00-11:00",
              "JXLMC": "教学楼", "CDDM": "B304", "CDMC": "B304 座位号：12号", "ZWH": "12",
              "JKJSBZ": "<p>携带计算器<br/>提前十分钟到场</p>", "KKYXMC": "理学院",
              "XH": "00000000", "XM": "测试"
            }
            """.trimIndent()
        )
        val item = parseExamRow(dto, "2026-2027-1", 0)
        assertEquals("2026-2027-1", item.semesterId)
        assertEquals("0000-3", item.examKey)
        assertEquals("2026-12-29", item.examDate)
        assertEquals("12月29日", item.dateText)
        assertEquals("星期二", item.weekdayText)
        assertEquals(17, item.weekOfTerm)
        assertEquals("09:00-11:00", item.timeText)
        assertEquals("期末考试", item.examTypeName)
        assertEquals("04", item.examTypeCode)
        assertEquals("MATH101", item.courseCode)
        assertEquals("高等数学1", item.courseName)
        assertEquals("Advanced Mathematics I", item.courseNameEn)
        assertEquals("教学楼 B304 座位号：12号", examLocationText(item))
        assertEquals("携带计算器\n提前十分钟到场", item.remark)
    }

    @Test
    fun examKeyFallsBackAndStaysUniqueByIndex() {
        val dto = json.decodeFromString<ExamRowDto>(
            """{"KCDM":"CS101","KCMC":"计算机科学导论（上）","KSRQ":null,"KSRQ2":"","DJZ":null,"KSJC":null,"JSJC":null}"""
        )
        val a = parseExamRow(dto, "2026-2027-1", 0)
        val b = parseExamRow(dto, "2026-2027-1", 1)
        assertEquals("0000-CS101", a.examKey)
        assertEquals("0001-CS101", b.examKey)
        assertEquals("", a.examDate)
        assertNull(a.weekOfTerm)
        assertEquals("待定", examLocationText(a))
    }

    @Test
    fun locationDoesNotDuplicateSeatNumber() {
        val base = ExamItem("s", "k", building = "教学楼", room = "B304 座位号：12号", seat = "12")
        assertEquals("教学楼 B304 座位号：12号", examLocationText(base))
        assertEquals(
            "教学楼 B304 · 座位号：12",
            examLocationText(base.copy(room = "B304"))
        )
        assertEquals(
            "教学楼 · 座位号：12",
            examLocationText(base.copy(room = ""))
        )
        assertEquals("B304 座位号：12号", examLocationText(base.copy(building = "", seat = "")))
        assertEquals("待定", examLocationText(base.copy(building = "", room = "", seat = "")))
        // CDMC 已含教学楼名时不再重复拼楼名
        assertEquals(
            "教学楼B304 座位号：12号",
            examLocationText(base.copy(room = "教学楼B304 座位号：12号"))
        )
    }

    @Test
    fun examsSortByDateThenTimeWithUnknownDateLast() {
        val a = ExamItem("s", "a", examDate = "2026-12-31", timeText = "09:00-11:00", courseCode = "B")
        val b = ExamItem("s", "b", examDate = "2026-12-29", timeText = "14:00-16:00", courseCode = "C")
        val c = ExamItem("s", "c", examDate = "2026-12-29", timeText = "09:00-11:00", courseCode = "D")
        val d = ExamItem("s", "d", examDate = "", timeText = "", courseCode = "A")
        assertEquals(listOf("c", "b", "a", "d"), sortExams(listOf(d, a, b, c)).map { it.examKey })
    }

    @Test
    fun pickNextExamSkipsFinishedAndUnknownDate() {
        val finished = ExamItem("s", "done", examDate = "2026-12-29", timeText = "09:00-11:00")
        val ongoing = ExamItem("s", "now", examDate = "2026-12-29", timeText = "14:00-16:00")
        val next = ExamItem("s", "next", examDate = "2027-01-06", timeText = "09:30-12:00")
        val unknown = ExamItem("s", "tbd", examDate = "", timeText = "")
        val sorted = sortExams(listOf(finished, ongoing, next, unknown))
        val now = LocalDateTime.of(2026, 12, 29, 15, 0).atZone(ACADEMIC_ZONE).toInstant()
        assertEquals("now", pickNextExam(sorted, now)?.examKey)
        val afterOngoing = LocalDateTime.of(2026, 12, 29, 16, 1).atZone(ACADEMIC_ZONE).toInstant()
        assertEquals("next", pickNextExam(sorted, afterOngoing)?.examKey)
        val afterAll = LocalDateTime.of(2027, 1, 7, 0, 0).atZone(ACADEMIC_ZONE).toInstant()
        assertNull(pickNextExam(sorted, afterAll))
    }

    @Test
    fun examWithMissingTimeIsUpcomingUntilEndOfThatDay() {
        val item = ExamItem("s", "tbd-time", examDate = "2026-12-30", timeText = "")
        val morning = LocalDateTime.of(2026, 12, 30, 8, 0).atZone(ACADEMIC_ZONE).toInstant()
        val nextDay = LocalDateTime.of(2026, 12, 31, 0, 5).atZone(ACADEMIC_ZONE).toInstant()
        assertEquals("tbd-time", pickNextExam(listOf(item), morning)?.examKey)
        assertNull(pickNextExam(listOf(item), nextDay))
    }

    @Test
    fun parseExamTimesHandlesMissingOrMalformedText() {
        assertEquals("09:00" to "11:00", parseExamTimes("09:00-11:00").let { (s, e) -> s.toString() to e.toString() })
        assertNull(parseExamTimes("待定").first)
        assertNull(parseExamTimes("待定").second)
        val (start, end) = parseExamTimes("09:30-12:00")
        assertNotNull(start)
        assertNotNull(end)
        assertEquals("12:00", end.toString())
    }

    @Test
    fun parseMidtermRowWithMixedJsonTypes() {
        val dto = json.decodeFromString<GradeRowDto>(
            """
            {
              "xs": "64", "kcmc": "高等数学1", "kcdm": "MATH101", "xnxqmc": "2026秋季",
              "xnxq": null, "xnxqx": "2026-20271", "rwh": "2026-2027-1-MATH101-002",
              "kcxz": "必修", "kclb": "专业必修课", "zzcj": "73", "zzzscj": "73",
              "yxmc": "理学院", "xf": 5, "xscj": null, "xszscj": null,
              "cjbzmc": null, "xscjlb": null, "bkcx": null, "khfs": null, "sffx": null,
              "sfjg": "1", "rwid": "MOCKROWID"
            }
            """.trimIndent()
        )
        val raw = dto.toString()
        val item = parseGradeRow(GradeKind.MIDTERM, dto, raw, "2026-2027-1", 0)
        assertEquals("2026-2027-1", item.semesterId)
        assertEquals("0000-MATH101", item.recordKey)
        assertEquals("64", item.hours)
        assertEquals("5", item.credits)
        assertEquals("73", item.totalScore)
        assertEquals("73", item.finalScore)
        assertEquals("", item.registeredScore)
        assertEquals("", item.convertedScore)
        assertEquals("必修", item.nature)
        assertEquals("专业必修课", item.category)
        assertEquals("5 学分 · 64 学时", gradeCreditLine(item))
        assertEquals("73" to "期中成绩", primaryGradeScore(item, GradeKind.MIDTERM))
        assertEquals("73" to "最终成绩", primaryGradeScore(item, GradeKind.FINAL))
        val labels = gradeDetailFields(item).map { it.first }
        assertEquals(listOf("总评成绩", "最终成绩"), labels)
    }

    @Test
    fun finalScorePriorityAndFallbacks() {
        val base = GradeItem(kind = GradeKind.FINAL, semesterId = "s", recordKey = "r")
        assertEquals("", primaryGradeScore(base, GradeKind.FINAL).first)
        assertEquals("暂未公布", primaryGradeScore(base, GradeKind.FINAL).second)

        assertEquals(
            "91" to "最终成绩",
            primaryGradeScore(base.copy(finalScore = "91", totalScore = "88"), GradeKind.FINAL)
        )
        assertEquals(
            "88" to "总评成绩",
            primaryGradeScore(base.copy(totalScore = "88", registeredScore = "B+"), GradeKind.FINAL)
        )
        assertEquals(
            "B+" to "登记成绩",
            primaryGradeScore(base.copy(registeredScore = "B+", convertedScore = "86"), GradeKind.FINAL)
        )
        assertEquals(
            "86" to "登记折算成绩",
            primaryGradeScore(base.copy(convertedScore = "86"), GradeKind.FINAL)
        )
        // 期中一律标「期中成绩」，不冒充最终成绩
        assertEquals(
            "77" to "期中成绩",
            primaryGradeScore(base.copy(finalScore = "77"), GradeKind.MIDTERM)
        )
    }

    @Test
    fun gradeTagsOnlyShowMeaningfulFields() {
        val base = GradeItem(kind = GradeKind.FINAL, semesterId = "s", recordKey = "r")
        assertTrue(gradeTags(base).isEmpty())
        assertEquals(
            listOf("重修", "初修", "辅修"),
            gradeTags(base.copy(recordType = "重修", retakeFlag = "初修", minorFlag = "1"))
        )
        // 标记为 "0" 的补考重修位不显示
        assertTrue(gradeTags(base.copy(retakeFlag = "0", minorFlag = "0")).isEmpty())
        val detail = gradeDetailFields(base.copy(scoreRemark = "缓考", examMethod = "考试", minorFlag = "1"))
        assertEquals(
            listOf("成绩备注" to "缓考", "考核方式" to "考试", "辅修标记" to "辅修"),
            detail
        )
    }

    @Test
    fun plainTextFromHtmlHandlesCommonMarkup() {
        assertEquals("", plainTextFromHtml(null))
        assertEquals("普通文本", plainTextFromHtml(" 普通文本 "))
        assertEquals("A & B", plainTextFromHtml("A &amp; B"))
        assertEquals("第一行\n第二行", plainTextFromHtml("<p>第一行</p><p>第二行</p>"))
        assertEquals("提示：带计算器", plainTextFromHtml("提示：带计算器"))
    }

    @Test
    fun semesterLabelsAndIds() {
        assertEquals("2026-2027-1", semesterIdFor("2026-2027", "1"))
        assertEquals("2026-2027 秋季", semesterLabelFor("2026-2027", "1"))
        assertEquals("2025-2026 春季", semesterLabelFor("2025-2026", "2"))
        assertEquals("2025-2026 夏季", semesterLabelFor("2025-2026", "3"))
        assertEquals("2025-2026 暑假", semesterLabelFor("2025-2026", "9"))
        assertEquals("2026-2027 第4学期", semesterLabelFor("2026-2027", "4"))
        assertEquals("2026-2027", semesterLabelFor("2026-2027", ""))
    }

    @Test
    fun weekdayDerivedFromDateWhenMissing() {
        val item = ExamItem("s", "k", examDate = "2026-12-29", weekdayText = "")
        assertEquals("周二", examWeekdayText(item))
        val (year, month, day) = examDateParts(item)
        assertEquals("2026", year)
        assertEquals("12月", month)
        assertEquals("29", day)
        assertEquals(Triple("", "", ""), examDateParts(item.copy(examDate = "")))
    }

    @Test
    fun accountHashIsStableAndDoesNotContainPlaintextAccount() {
        val h1 = accountCacheHash("https://jwxt.example.edu.cn/", "MOCK-USER-001")
        val h2 = accountCacheHash("https://JWXT.example.edu.cn", "MOCK-USER-001")
        val h3 = accountCacheHash("https://jwxt.example.edu.cn", "MOCK-USER-002")
        assertEquals(24, h1.length)
        assertEquals(h1, h2)
        assertFalse(h1 == h3)
        assertFalse(h1.contains("MOCK"))
    }

    @Test
    fun futureInstantComparisonIsTimezoneAware() {
        val item = ExamItem("s", "k", examDate = "2026-12-29", timeText = "09:00-11:00")
        val end = examEndInstant(item)
        assertNotNull(end)
        // 北京时间 11:00 结束 = UTC 03:00
        assertEquals(Instant.parse("2026-12-29T03:00:00Z"), end)
        assertEquals("2026-12-29", LocalDate.parse(item.examDate).toString())
    }
}
