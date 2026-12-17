// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.edu

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId

/** 教务的日期/时间一律按中国标准时间解释（服务器返回的 KSRQ 是 UTC）。 */
val ACADEMIC_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

/** 教务相关错误的类别：界面据此决定是「去设置」还是「重试」，以及空态不冒充无数据。 */
enum class AcademicErrorKind { NOT_CONFIGURED, NEED_LOGIN, AUTH, NETWORK, SERVER, PARSE }

data class AcademicError(
    val kind: AcademicErrorKind,
    val message: String,
    val partial: Boolean = false
)

class AcademicException(
    val kind: AcademicErrorKind,
    message: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)

/** 把异常转成界面可展示的错误（不把原始堆栈 / 登录页 HTML 暴露给用户）。 */
fun Throwable.toAcademicError(): AcademicError = when (this) {
    is AcademicException -> AcademicError(
        kind = kind,
        message = when (kind) {
            AcademicErrorKind.NOT_CONFIGURED -> "请先在设置中填写统一认证与教务系统地址"
            AcademicErrorKind.NEED_LOGIN -> "请先在设置中登录教务账号"
            AcademicErrorKind.AUTH -> "教务登录失败或已过期，请到设置检查账号密码"
            AcademicErrorKind.NETWORK -> "无法连接教务系统（可能不在校园网或需要校园 VPN）"
            AcademicErrorKind.SERVER -> "教务系统返回异常，请稍后重试"
            AcademicErrorKind.PARSE -> "教务返回的数据格式异常，请稍后重试"
        }
    )
    else -> AcademicError(AcademicErrorKind.NETWORK, "无法连接教务系统（可能不在校园网或需要校园 VPN）")
}

/** 学期（来自 component/queryxnxqdata）；id 与 App 其他模块一致为 "XN-XQ"。 */
@Serializable
data class SemesterInfo(
    val id: String = "",
    val xn: String = "",
    val xq: String = "",
    val label: String = "",
    val isCurrent: Boolean = false
)

@Serializable
data class ExamTypeInfo(val code: String = "", val name: String = "")

/** 可展示的考试类型兜底（实测来自 component/queryKssjdByPylx）。 */
val DEFAULT_EXAM_TYPES: List<ExamTypeInfo> = listOf(
    ExamTypeInfo("01", "期中考试"),
    ExamTypeInfo("04", "期末考试"),
    ExamTypeInfo("03", "补考")
)

enum class GradeKind(val storageKey: String) {
    FINAL("final"),
    MIDTERM("midterm")
}

fun semesterIdFor(xn: String, xq: String): String = "${xn.trim()}-${xq.trim()}"

/** 学期标签："2026-2027" + "1" → "2026-2027 秋季"。 */
fun semesterLabelFor(xn: String, xq: String): String {
    val term = when (xq.trim()) {
        "1" -> "秋季"
        "2" -> "春季"
        "3" -> "夏季"
        "9" -> "暑假"
        else -> if (xq.isBlank()) "" else "第${xq.trim()}学期"
    }
    return listOf(xn.trim(), term).filter { it.isNotBlank() }.joinToString(" ")
}

/** 缓存隔离键：不把学号/账号明文写进考试成绩缓存表。 */
fun accountCacheHash(baseUrl: String, userName: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("${baseUrl.trim().trimEnd('/').lowercase()}|${userName.trim()}".toByteArray(Charsets.UTF_8))
    return digest.take(12).joinToString("") { "%02x".format(it) }
}

/** 一行考试（原始字段见 EduApi 的考试接口说明）。 */
data class ExamItem(
    val semesterId: String,
    val examKey: String,
    val courseCode: String = "",
    val courseName: String = "",
    val courseNameEn: String = "",
    val examNumber: String = "",
    val examTypeCode: String = "",
    val examTypeName: String = "",
    /** 北京时间日期 yyyy-MM-dd；无法解析时为空串 */
    val examDate: String = "",
    /** 服务端给的短日期文本（可能没有年份），仅在 examDate 为空时兜底 */
    val dateText: String = "",
    val weekdayText: String = "",
    val timeText: String = "",
    val weekOfTerm: Int? = null,
    val startSection: Int? = null,
    val endSection: Int? = null,
    val building: String = "",
    val room: String = "",
    val seat: String = "",
    val remark: String = "",
    val college: String = ""
)

/** 一行总评成绩或期中成绩；分数字段原样保存为字符串，不在本地换算。 */
data class GradeItem(
    val kind: GradeKind,
    val semesterId: String,
    val recordKey: String,
    val position: Int = 0,
    val courseCode: String = "",
    val courseName: String = "",
    val courseNameEn: String = "",
    val college: String = "",
    val hours: String = "",
    val credits: String = "",
    val nature: String = "",
    val category: String = "",
    /** zzcj：总评成绩 */
    val totalScore: String = "",
    /** zzzscj：最终成绩 */
    val finalScore: String = "",
    /** xscj：登记成绩（可能是等级） */
    val registeredScore: String = "",
    /** xszscj：登记折算成绩 */
    val convertedScore: String = "",
    /** cjbzmc：成绩备注 */
    val scoreRemark: String = "",
    /** xscjlb：成绩记录类别 */
    val recordType: String = "",
    /** bkcx：补考重修标记 */
    val retakeFlag: String = "",
    /** khfs：考核方式 */
    val examMethod: String = "",
    /** sffx：0 主修 / 1 辅修 */
    val minorFlag: String = "",
    /** 原始 JSON 行，供后续接入「成绩明细」时复用 */
    val rawJson: String = ""
)

// ── 解析辅助（纯函数，可单测） ───────────────────────────────────────────────

/**
 * 把教务 KSRQ 转成北京时间日期。
 * 实测 KSRQ 是 UTC ISO（如 2026-12-28T16:00:00.000+00:00 = 北京时间 12-29），
 * 不能直接截取前 10 位，也不能依赖设备时区。
 */
fun examDateFromKsrq(raw: String?): String {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return ""
    runCatching {
        return OffsetDateTime.parse(s).atZoneSameInstant(ACADEMIC_ZONE).toLocalDate().toString()
    }
    runCatching {
        return LocalDateTime.parse(s).toLocalDate().toString()
    }
    val head = s.take(10)
    if (Regex("""\d{4}-\d{2}-\d{2}""").matches(head) && runCatching { LocalDate.parse(head) }.isSuccess) {
        return head
    }
    return ""
}

private val WEEKDAY_CN = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

fun weekdayLabelForDate(isoDate: String): String = runCatching {
    val d = LocalDate.parse(isoDate)
    WEEKDAY_CN[d.dayOfWeek.value - 1]
}.getOrDefault("")

/** 备注可能带简单 HTML（官方按 HTML 列渲染）；这里清成纯文本，绝不原样执行。 */
fun plainTextFromHtml(raw: String?): String {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return ""
    if (!s.contains('<') && !s.contains('&')) return s
    var out = s.replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p\\s*>"), "\n")
        .replace(Regex("(?i)</div\\s*>"), "\n")
        .replace(Regex("<[^>]*>"), "")
    out = out.replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
    return out.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n").trim()
}

/** 地点展示：CDMC 往往已含「座位号：xx号」，此时不再追加 ZWH；缺失时以「待定」兜底。 */
fun examLocationText(item: ExamItem): String {
    val building = item.building.trim()
    val room = item.room.trim()
    val seat = item.seat.trim()
    val main = when {
        building.isBlank() -> room
        room.isBlank() -> building
        room.contains(building) -> room
        else -> "$building $room"
    }
    val withSeat = if (seat.isNotBlank() && !main.contains("座位")) {
        if (main.isBlank()) "座位号：$seat" else "$main · 座位号：$seat"
    } else {
        main
    }
    return withSeat.ifBlank { "待定" }
}

/** 考试默认排序：日期升序、同日按时间文本升序；日期待定的排最后。 */
fun sortExams(items: List<ExamItem>): List<ExamItem> = items.sortedWith(
    compareBy<ExamItem> { it.examDate.ifBlank { "9999-12-31" } }
        .thenBy { it.timeText.ifBlank { "99:99" } }
        .thenBy { it.courseCode }
)

private val TIME_RANGE_REGEX = Regex("""(\d{1,2}):(\d{2})""")

/** 从 "09:00-11:00" 这类文本里取开始/结束时间；解析不了返回 null。 */
fun parseExamTimes(timeText: String): Pair<LocalTime?, LocalTime?> {
    val matches = TIME_RANGE_REGEX.findAll(timeText.trim()).toList()
    if (matches.isEmpty()) return null to null
    fun toTime(m: MatchResult): LocalTime? = runCatching {
        LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())
    }.getOrNull()
    val start = toTime(matches[0])
    val end = matches.getOrNull(1)?.let { toTime(it) }
    return start to end
}

/** 考试结束时刻（北京时间转 Instant）；无日期返回 null；无时间按当天 23:59 处理。 */
fun examEndInstant(item: ExamItem): Instant? {
    val date = runCatching { LocalDate.parse(item.examDate) }.getOrNull() ?: return null
    val (start, end) = parseExamTimes(item.timeText)
    val local = when {
        end != null -> LocalDateTime.of(date, end)
        start != null -> LocalDateTime.of(date, start).plusHours(2)
        else -> date.atTime(23, 59)
    }
    return local.atZone(ACADEMIC_ZONE).toInstant()
}

/** 「下一场考试」：已排序列表里第一场尚未结束的考试；日期待定或已过去的跳过。 */
fun pickNextExam(sortedItems: List<ExamItem>, now: Instant): ExamItem? {
    for (item in sortedItems) {
        if (item.examDate.isBlank()) continue
        val end = examEndInstant(item) ?: continue
        if (end.isAfter(now)) return item
    }
    return null
}

/** 考试日期块的展示（日期缺失时返回 "待定"）。 */
fun examDateParts(item: ExamItem): Triple<String, String, String> {
    val d = runCatching { LocalDate.parse(item.examDate) }.getOrNull() ?: return Triple("", "", "")
    return Triple(d.year.toString(), "${d.monthValue}月", d.dayOfMonth.toString())
}

/** 中文星期：优先用接口给的，缺失时按解析出的日期推。 */
fun examWeekdayText(item: ExamItem): String =
    item.weekdayText.ifBlank { weekdayLabelForDate(item.examDate) }

/**
 * 成绩卡主分数：展示教务原始分数字段，不换算、不合成。
 * 总评按「最终成绩 → 总评成绩 → 登记成绩 → 登记折算成绩」取第一个有值的字段；
 * 期中一律标「期中成绩」。
 */
fun primaryGradeScore(item: GradeItem, kind: GradeKind): Pair<String, String> {
    val hit = listOf(
        item.finalScore to "最终成绩",
        item.totalScore to "总评成绩",
        item.registeredScore to "登记成绩",
        item.convertedScore to "登记折算成绩"
    ).firstOrNull { it.first.isNotBlank() }
    val score = hit?.first.orEmpty()
    if (kind == GradeKind.MIDTERM) {
        return if (score.isNotBlank()) score to "期中成绩" else "" to "暂未公布"
    }
    return hit ?: ("" to "暂未公布")
}

/** 成绩详情里展示的原始字段（标签 → 值），只列出有值的项。 */
fun gradeDetailFields(item: GradeItem): List<Pair<String, String>> {
    val all = listOf(
        "总评成绩" to item.totalScore,
        "最终成绩" to item.finalScore,
        "登记成绩" to item.registeredScore,
        "登记折算成绩" to item.convertedScore,
        "成绩备注" to item.scoreRemark,
        "成绩记录类别" to item.recordType,
        "补考重修标记" to item.retakeFlag,
        "考核方式" to item.examMethod,
        "辅修标记" to when (item.minorFlag.trim()) {
            "0" -> "主修"
            "1" -> "辅修"
            else -> item.minorFlag
        }
    )
    return all.filter { it.second.isNotBlank() }
}

/** 课内标签（只展示含义明确的）：记录类别 / 补考重修标记 / 辅修。 */
fun gradeTags(item: GradeItem): List<String> {
    val tags = mutableListOf<String>()
    if (item.recordType.isNotBlank()) tags += item.recordType
    if (item.retakeFlag.isNotBlank() && item.retakeFlag != "0") tags += item.retakeFlag
    if (item.minorFlag == "1") tags += "辅修"
    return tags
}

/** 学分/学时一行，如「5 学分 · 64 学时」；缺失项跳过。 */
fun gradeCreditLine(item: GradeItem): String {
    val parts = mutableListOf<String>()
    if (item.credits.isNotBlank()) parts += "${item.credits} 学分"
    if (item.hours.isNotBlank()) parts += "${item.hours} 学时"
    return parts.joinToString(" · ")
}
