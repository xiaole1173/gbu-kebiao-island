// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.edu

import androidx.room.withTransaction
import com.gbu.classisland.data.AcademicFetchStateEntity
import com.gbu.classisland.data.AcademicMetaEntity
import com.gbu.classisland.data.AppDatabase
import com.gbu.classisland.data.toEntity
import com.gbu.classisland.data.toItem
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 缓存快照：items 可能为空（已成功查询到空结果），fetchedAt 是该 (类型, 学期) 最后成功刷新时间。 */
data class AcademicCacheSnapshot<T>(val items: List<T>, val fetchedAt: Long)

/**
 * 考试 / 成绩数据仓库：负责登录（一次刷新只登录一次）、严格取数、分页、本地缓存原子替换。
 *
 * 缓存按 accountHash 隔离；只有成功拿到完整结果才替换对应学期的缓存，
 * 网络 / 登录失败保留旧缓存并在上层报告错误。
 */
class AcademicRepository(
    private val api: EduApi,
    private val db: AppDatabase,
    private val accountHash: String,
    private val userName: String,
    private val password: String
) {
    private val dao = db.academicDao()
    private val json = Json { ignoreUnknownKeys = true }
    private val loginMutex = Mutex()
    private var loggedIn = false

    // ── 登录 ────────────────────────────────────────────────────────────────

    private suspend fun ensureLoggedIn(force: Boolean) {
        if (loggedIn && !force) return
        loginMutex.withLock {
            if (!loggedIn || force) {
                when (val result = api.login(userName, password)) {
                    is EduApi.LoginResult.Success -> loggedIn = true
                    is EduApi.LoginResult.WrongCredentials -> {
                        loggedIn = false
                        throw AcademicException(AcademicErrorKind.AUTH, result.msg ?: "账号或密码错误")
                    }
                    is EduApi.LoginResult.NetworkError -> {
                        loggedIn = false
                        throw AcademicException(
                            AcademicErrorKind.NETWORK, result.cause?.message, result.cause
                        )
                    }
                }
            }
        }
    }

    /** 带自动重登一次的授权调用：会话过期时重新走统一认证，再重试一次。 */
    private suspend fun <T> authed(block: suspend () -> T): T {
        ensureLoggedIn(force = false)
        return try {
            block()
        } catch (e: AcademicException) {
            if (e.kind != AcademicErrorKind.AUTH) throw e
            loggedIn = false
            ensureLoggedIn(force = true)
            block()
        }
    }

    // ── 学期列表 / 考试类型（元数据缓存） ────────────────────────────────────

    private suspend inline fun <reified T> readMetaList(metaKey: String): List<T>? {
        val meta = dao.getMeta(accountHash, metaKey) ?: return null
        return runCatching { json.decodeFromString<List<T>>(meta.payloadJson) }.getOrNull()
    }

    private suspend inline fun <reified T> writeMetaList(metaKey: String, value: List<T>) {
        dao.upsertMeta(
            AcademicMetaEntity(
                accountHash = accountHash,
                metaKey = metaKey,
                payloadJson = json.encodeToString(value),
                fetchedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun cachedSemesters(): List<SemesterInfo>? = readMetaList(META_SEMESTERS)

    suspend fun fetchSemestersAndCache(): List<SemesterInfo> = authed {
        val list = api.fetchSemestersStrict().mapNotNull { x ->
            val xn = x.XN.trim()
            val xq = x.XQ.trim()
            if (xn.isBlank() || xq.isBlank()) null
            else SemesterInfo(
                id = semesterIdFor(xn, xq),
                xn = xn,
                xq = xq,
                label = semesterLabelFor(xn, xq),
                isCurrent = x.SFDQXQ.trim() == "1"
            )
        }.distinctBy { it.id }.sortedWith(SEMESTER_DISPLAY_ORDER)
        writeMetaList(META_SEMESTERS, list)
        list
    }

    suspend fun cachedExamTypes(): List<ExamTypeInfo>? = readMetaList(META_EXAM_TYPES)

    suspend fun fetchExamTypesAndCache(): List<ExamTypeInfo> = authed {
        val types = api.fetchExamTypesStrict()
        if (types.isNotEmpty()) writeMetaList(META_EXAM_TYPES, types)
        types
    }

    // ── 考试 ────────────────────────────────────────────────────────────────

    /** 某类成绩各学期最后成功刷新时间（semesterId → fetchedAt），用于跨页面存活期的刷新频率限制。 */
    suspend fun cachedFetchTimes(kind: GradeKind): Map<String, Long> =
        dao.getFetchStates(accountHash, kind.storageKey).associate { it.semesterId to it.fetchedAt }

    suspend fun cachedExams(semesterId: String): AcademicCacheSnapshot<ExamItem>? {
        val state = dao.getFetchState(accountHash, KIND_EXAMS, semesterId) ?: return null
        val items = dao.getExams(accountHash, semesterId).map { it.toItem() }
        return AcademicCacheSnapshot(items, state.fetchedAt)
    }

    /** 刷新某学期的全部考试（不限类型，一次取完；类型筛选在本地做，减少请求）。 */
    suspend fun refreshExams(semester: SemesterInfo): List<ExamItem> = authed {
        val all = mutableListOf<ExamItem>()
        var page = 1
        while (page <= MAX_PAGES) {
            val res = api.fetchExamsPage(semester.xn, semester.xq, examType = "", pageNum = page, pageSize = PAGE_SIZE)
            res.rows.forEach { row ->
                all += parseExamRow(row, semester.id, all.size)
            }
            if (res.rows.isEmpty()) break
            if (res.pages > 0 && page >= res.pages) break
            if (res.total > 0 && all.size >= res.total) break
            if (res.pages <= 0 && res.total <= 0 && res.rows.size < PAGE_SIZE) break
            page++
        }
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.deleteExams(accountHash, semester.id)
            if (all.isNotEmpty()) dao.insertExams(all.map { it.toEntity(accountHash) })
            dao.upsertFetchState(AcademicFetchStateEntity(accountHash, KIND_EXAMS, semester.id, now))
        }
        all
    }

    // ── 成绩（总评 / 期中） ─────────────────────────────────────────────────

    suspend fun cachedGrades(kind: GradeKind, semesterId: String): AcademicCacheSnapshot<GradeItem>? {
        val state = dao.getFetchState(accountHash, kind.storageKey, semesterId) ?: return null
        val items = dao.getGrades(accountHash, kind.storageKey, semesterId).map { it.toItem(kind) }
        return AcademicCacheSnapshot(items, state.fetchedAt)
    }

    /** 刷新某学期某类成绩（总评 / 期中），自动翻完所有页。 */
    suspend fun refreshGrades(kind: GradeKind, semester: SemesterInfo): List<GradeItem> = authed {
        val all = mutableListOf<GradeItem>()
        var page = 1
        while (page <= MAX_PAGES) {
            val res = when (kind) {
                GradeKind.FINAL -> api.fetchGradesPage(
                    semester.xn, semester.xq, pageNum = page, pageSize = PAGE_SIZE
                )
                GradeKind.MIDTERM -> api.fetchMidtermsPage(
                    semester.xn, semester.xq, pageNum = page, pageSize = PAGE_SIZE
                )
            }
            res.rows.forEach { raw ->
                all += parseGradeRow(kind, raw.dto, raw.rawJson, semester.id, all.size)
            }
            if (res.rows.isEmpty()) break
            if (res.pages > 0 && page >= res.pages) break
            if (res.total > 0 && all.size >= res.total) break
            if (res.pages <= 0 && res.total <= 0 && res.rows.size < PAGE_SIZE) break
            page++
        }
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.deleteGrades(accountHash, kind.storageKey, semester.id)
            if (all.isNotEmpty()) dao.insertGrades(all.map { it.toEntity(accountHash) })
            dao.upsertFetchState(
                AcademicFetchStateEntity(accountHash, kind.storageKey, semester.id, now)
            )
        }
        all
    }

    companion object {
        const val KIND_EXAMS = "exams"
        const val META_SEMESTERS = "semesters"
        const val META_EXAM_TYPES = "exam_types"
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 200

        /** 当前学期排最前，其余按学年/学期倒序（未来学期在旧学期之前，当前学期之后）。 */
        val SEMESTER_DISPLAY_ORDER: Comparator<SemesterInfo> =
            compareByDescending<SemesterInfo> { it.isCurrent }
                .thenByDescending { it.xn }
                .thenByDescending { it.xq.toIntOrNull() ?: 0 }
    }
}
