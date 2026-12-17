// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.edu

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 考试 / 成绩接口的 DTO 与调用（实测于 2026-12-17，接口契约见 AcademicModels）。
 *
 * - 考试：POST /kscxtj/queryXsksByxhList（form，顶层分页）
 * - 总评成绩：POST /cjgl/grcjcx/grcjcx（JSON，content 包装）
 * - 期中成绩：POST /cjgl/grcjcx/qzcjcx（JSON，content 包装）
 */
private val academicJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    isLenient = true
}

private inline fun <reified T> decodeAcademic(text: String): T = try {
    academicJson.decodeFromString<T>(text)
} catch (e: Exception) {
    throw AcademicException(AcademicErrorKind.PARSE, e.message, e)
}

private inline fun <reified T> decodeAcademicElement(element: JsonElement): T = try {
    academicJson.decodeFromString<T>(element.toString())
} catch (e: Exception) {
    throw AcademicException(AcademicErrorKind.PARSE, e.message, e)
}

/** JsonElement → 展示字符串：字符串取内容、数字/布尔转文本、null/对象/数组为空。 */
internal fun JsonElement?.displayText(): String = when (this) {
    null, JsonNull -> ""
    is JsonPrimitive -> content.trim()
    else -> ""
}

internal fun JsonElement?.displayInt(): Int? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> content.trim().toIntOrNull() ?: content.trim().toDoubleOrNull()?.toInt()
    else -> null
}

@Serializable
internal data class ExamRowDto(
    val ROW_ID: JsonElement? = null,
    val KSBH: String? = null,
    val KCDM: String? = null,
    val KCMC: String? = null,
    val KCMC_EN: String? = null,
    val KSSJD: String? = null,
    val KSSJDMC: String? = null,
    val KSRQ: String? = null,
    val KSRQ2: String? = null,
    val DJZ: JsonElement? = null,
    val XQJMC: String? = null,
    val KSJC: JsonElement? = null,
    val JSJC: JsonElement? = null,
    val KSJTSJ: String? = null,
    val JXLMC: String? = null,
    val CDMC: String? = null,
    val ZWH: String? = null,
    val JKJSBZ: String? = null,
    val KKYXMC: String? = null
)

@Serializable
internal data class ExamPageDto(
    val total: Int = 0,
    val pageNum: Int = 1,
    val pageSize: Int = 0,
    val pages: Int = 0,
    val size: Int = 0,
    val list: List<JsonElement> = emptyList()
)

internal data class ExamPageResult(
    val total: Int,
    val pageNum: Int,
    val pageSize: Int,
    val pages: Int,
    val size: Int,
    val rows: List<ExamRowDto>
)

@Serializable
internal data class GradeRowDto(
    val kcdm: String? = null,
    val kcmc: String? = null,
    val kcmc_en: String? = null,
    val yxmc: String? = null,
    val xs: JsonElement? = null,
    val xf: JsonElement? = null,
    val kcxz: String? = null,
    val kclb: String? = null,
    val zzcj: JsonElement? = null,
    val zzzscj: JsonElement? = null,
    val xscj: JsonElement? = null,
    val xszscj: JsonElement? = null,
    val cjbzmc: JsonElement? = null,
    val xscjlb: JsonElement? = null,
    val bkcx: JsonElement? = null,
    val khfs: JsonElement? = null,
    val sffx: JsonElement? = null
)

@Serializable
internal data class GradeContentDto(
    val total: Int = 0,
    val pageNum: Int = 1,
    val pageSize: Int = 0,
    val pages: Int = 0,
    val size: Int = 0,
    val list: List<JsonElement> = emptyList()
)

@Serializable
internal data class GradeEnvelopeDto(
    val code: Int? = null,
    val msg: String? = null,
    val content: GradeContentDto? = null
)

internal data class RawGradeRow(val dto: GradeRowDto, val rawJson: String)

internal data class GradePageResult(
    val total: Int,
    val pageNum: Int,
    val pageSize: Int,
    val pages: Int,
    val size: Int,
    val rows: List<RawGradeRow>
)

@Serializable
private data class ExamTypeRowDto(val dm: String? = null, val mc: String? = null)

@Serializable
private data class ExamTypesEnvelopeDto(
    val code: Int? = null,
    val msg: String? = null,
    val content: List<ExamTypeRowDto>? = null
)

/** 全量学期列表（严格版：失败抛出 AcademicException，供考试成绩页使用）。 */
suspend fun EduApi.fetchSemestersStrict(): List<EduApi.Xnxq> {
    val text = postForAcademic("component/queryxnxqdata", form = emptyMap())
    return decodeAcademic<List<EduApi.Xnxq>>(text)
}

/** 考试类型字典（01 期中考试 / 04 期末考试 / 03 补考，随学期可能变化）。 */
suspend fun EduApi.fetchExamTypesStrict(): List<ExamTypeInfo> {
    val text = postForAcademic(
        "component/queryKssjdByPylx",
        form = mapOf(
            "pylx" to "1", "kslx" to "", "yxsfkp" to "", "xssfkc" to "", "xn" to "", "xq" to ""
        )
    )
    val env = decodeAcademic<ExamTypesEnvelopeDto>(text)
    if (env.code != null && env.code != 200) {
        throw AcademicException(AcademicErrorKind.SERVER, env.msg ?: "考试类型查询失败")
    }
    return (env.content ?: emptyList())
        .mapNotNull { row ->
            val code = row.dm?.trim().orEmpty()
            if (code.isBlank()) null else ExamTypeInfo(code, row.mc?.trim().orEmpty().ifBlank { code })
        }
        .distinctBy { it.code }
}

/** 个人考试查询单页（form）。examType 传空串表示全部类型。 */
internal suspend fun EduApi.fetchExamsPage(
    xn: String,
    xq: String,
    examType: String = "",
    pageNum: Int = 1,
    pageSize: Int = 100
): ExamPageResult {
    val text = postForAcademic(
        "kscxtj/queryXsksByxhList",
        form = mapOf(
            "ppylx" to "1",
            "pkkyx" to "",
            "pkssjdm" to examType,
            "pxn" to xn,
            "pxq" to xq,
            "pageNum" to pageNum.toString(),
            "pageSize" to pageSize.toString()
        )
    )
    val page = decodeAcademic<ExamPageDto>(text)
    return ExamPageResult(
        total = page.total,
        pageNum = page.pageNum,
        pageSize = page.pageSize,
        pages = page.pages,
        size = page.size,
        rows = page.list.map { decodeAcademicElement<ExamRowDto>(it) }
    )
}

/**
 * 个人成绩查询单页（JSON）。
 * xn/xq 为空表示不限定学期（官方页面初始查询的用法）；按学期查时显式传入。
 */
internal suspend fun EduApi.fetchGradesPage(
    xn: String?,
    xq: String?,
    pageNum: Int = 1,
    pageSize: Int = 100,
    cxbj: String = "-1",
    courseNameLike: String? = null
): GradePageResult {
    val body = buildJsonObject {
        put("xn", if (xn.isNullOrBlank()) JsonNull else JsonPrimitive(xn))
        put("xq", if (xq.isNullOrBlank()) JsonNull else JsonPrimitive(xq))
        put("kcmc", if (courseNameLike.isNullOrBlank()) JsonNull else JsonPrimitive(courseNameLike))
        put("cxbj", cxbj)
        put("pylx", "1")
        put("current", pageNum)
        put("pageSize", pageSize)
        put("sffx", JsonNull)
    }.toString()
    val text = postForAcademic("cjgl/grcjcx/grcjcx", jsonBody = body)
    return parseGradePage(text, pageNum, pageSize)
}

/** 期中成绩查询单页（JSON）。 */
internal suspend fun EduApi.fetchMidtermsPage(
    xn: String?,
    xq: String?,
    pageNum: Int = 1,
    pageSize: Int = 100,
    courseNameLike: String? = null
): GradePageResult {
    val body = buildJsonObject {
        put("xn", xn.orEmpty())
        put("xq", xq.orEmpty())
        put("kcmc", courseNameLike.orEmpty())
        put("pylx", "1")
        put("current", pageNum)
        put("pageSize", pageSize)
    }.toString()
    val text = postForAcademic("cjgl/grcjcx/qzcjcx", jsonBody = body)
    return parseGradePage(text, pageNum, pageSize)
}

private fun parseGradePage(text: String, requestedPage: Int, requestedSize: Int): GradePageResult {
    val env = decodeAcademic<GradeEnvelopeDto>(text)
    if (env.code != null && env.code != 200) {
        throw AcademicException(AcademicErrorKind.SERVER, env.msg ?: "成绩查询失败")
    }
    val content = env.content ?: return GradePageResult(0, requestedPage, requestedSize, 0, 0, emptyList())
    val rows = content.list.mapIndexed { _, element ->
        // 保留原始 JSON，方便后续扩展成绩明细；对象以外的脏数据按解析失败处理
        if (element is JsonObject) {
            RawGradeRow(decodeAcademicElement<GradeRowDto>(element), element.toString())
        } else {
            throw AcademicException(AcademicErrorKind.PARSE, "成绩列表行格式异常")
        }
    }
    return GradePageResult(
        total = content.total,
        pageNum = content.pageNum,
        pageSize = content.pageSize,
        pages = content.pages,
        size = content.size,
        rows = rows
    )
}

// ── DTO → 展示模型的转换（纯函数，可单测） ────────────────────────────────────

internal fun parseExamRow(row: ExamRowDto, semesterId: String, index: Int): ExamItem {
    val date = examDateFromKsrq(row.KSRQ)
    val dateText = row.KSRQ2?.trim().orEmpty()
    val weekday = row.XQJMC?.trim().orEmpty().ifBlank { weekdayLabelForDate(date) }
    val baseKey = listOf(row.ROW_ID.displayText(), row.KSBH?.trim().orEmpty(), row.KCDM?.trim().orEmpty())
        .firstOrNull { it.isNotBlank() } ?: "exam"
    return ExamItem(
        semesterId = semesterId,
        // 行号前缀保证同一学期内重复行不互相覆盖；每次刷新整学期替换，键只要求表内唯一
        examKey = "%04d-%s".format(index, baseKey),
        courseCode = row.KCDM?.trim().orEmpty(),
        courseName = row.KCMC?.trim().orEmpty(),
        courseNameEn = row.KCMC_EN?.trim().orEmpty(),
        examNumber = row.KSBH?.trim().orEmpty(),
        examTypeCode = row.KSSJD?.trim().orEmpty(),
        examTypeName = row.KSSJDMC?.trim().orEmpty(),
        examDate = date,
        dateText = dateText,
        weekdayText = weekday,
        timeText = row.KSJTSJ?.trim().orEmpty(),
        weekOfTerm = row.DJZ.displayInt(),
        startSection = row.KSJC.displayInt(),
        endSection = row.JSJC.displayInt(),
        building = row.JXLMC?.trim().orEmpty(),
        room = row.CDMC?.trim().orEmpty(),
        seat = row.ZWH?.trim().orEmpty(),
        remark = plainTextFromHtml(row.JKJSBZ),
        college = row.KKYXMC?.trim().orEmpty()
    )
}

internal fun parseGradeRow(
    kind: GradeKind,
    row: GradeRowDto,
    rawJson: String,
    semesterId: String,
    index: Int
): GradeItem {
    val baseKey = listOf(row.kcdm?.trim().orEmpty(), row.kcmc?.trim().orEmpty())
        .firstOrNull { it.isNotBlank() } ?: "grade"
    return GradeItem(
        kind = kind,
        semesterId = semesterId,
        recordKey = "%04d-%s".format(index, baseKey),
        position = index,
        courseCode = row.kcdm?.trim().orEmpty(),
        courseName = row.kcmc?.trim().orEmpty(),
        courseNameEn = row.kcmc_en?.trim().orEmpty(),
        college = row.yxmc?.trim().orEmpty(),
        hours = row.xs.displayText(),
        credits = row.xf.displayText(),
        nature = row.kcxz?.trim().orEmpty(),
        category = row.kclb?.trim().orEmpty(),
        totalScore = row.zzcj.displayText(),
        finalScore = row.zzzscj.displayText(),
        registeredScore = row.xscj.displayText(),
        convertedScore = row.xszscj.displayText(),
        scoreRemark = row.cjbzmc.displayText(),
        recordType = row.xscjlb.displayText(),
        retakeFlag = row.bkcx.displayText(),
        examMethod = row.khfs.displayText(),
        minorFlag = row.sffx.displayText(),
        rawJson = rawJson
    )
}
