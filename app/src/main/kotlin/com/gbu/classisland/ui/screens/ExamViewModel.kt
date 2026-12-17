// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.gbu.classisland.data.settings.SettingsRepository
import com.gbu.classisland.edu.AcademicError
import com.gbu.classisland.edu.AcademicErrorKind
import com.gbu.classisland.edu.AcademicRepository
import com.gbu.classisland.edu.DEFAULT_EXAM_TYPES
import com.gbu.classisland.edu.ExamItem
import com.gbu.classisland.edu.ExamTypeInfo
import com.gbu.classisland.edu.SemesterInfo
import com.gbu.classisland.edu.sortExams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExamUiState(
    val semesters: List<SemesterInfo> = emptyList(),
    val selectedSemesterId: String? = null,
    val examTypes: List<ExamTypeInfo> = DEFAULT_EXAM_TYPES,
    val selectedType: String = "",
    /** 当前学期全部考试（已按日期时间排序）；exams 为经类型筛选后的展示列表。 */
    val allExams: List<ExamItem> = emptyList(),
    val exams: List<ExamItem> = emptyList(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val fetchedAt: Long? = null,
    val error: AcademicError? = null
) {
    val selectedSemester: SemesterInfo?
        get() = semesters.firstOrNull { it.id == selectedSemesterId }

    /** 类型筛选：全部 + 教务字典 + 数据里出现但字典没有的类型。 */
    val typeFilters: List<ExamTypeInfo>
        get() {
            val known = examTypes.ifEmpty { DEFAULT_EXAM_TYPES }
            val extra = allExams.map {
                ExamTypeInfo(it.examTypeCode, it.examTypeName.ifBlank { it.examTypeCode })
            }.filter { it.code.isNotBlank() && known.none { k -> k.code == it.code } }
            return (listOf(ExamTypeInfo("", "全部")) + (known + extra)).distinctBy { it.code }
        }
}

class ExamViewModel(app: Application) : AcademicViewModelBase(app) {

    private val _ui = MutableStateFlow(ExamUiState())
    val ui: StateFlow<ExamUiState> = _ui.asStateFlow()

    private var loadJob: Job? = null
    private var lastAttemptAt = 0L

    /**
     * 页面进入时调用：先从本地缓存恢复并判断是否过期；
     * 缓存 10 分钟内直接复用（不登录、不请求教务），只有过期 / 无缓存才联网刷新。
     */
    fun onEnter() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch { initialLoad() }
    }

    /** 手动刷新：重新拉学期列表、考试类型与当前学期考试。 */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { refreshInternal() }
    }

    fun selectSemester(id: String) {
        val st = _ui.value
        if (id == st.selectedSemesterId) return
        if (st.semesters.none { it.id == id }) return
        loadJob?.cancel()
        _ui.update {
            withExams(
                it.copy(
                    selectedSemesterId = id,
                    loaded = false,
                    fetchedAt = null,
                    error = null,
                    loading = true
                ),
                emptyList()
            )
        }
        loadJob = viewModelScope.launch { refreshSelected(id) }
    }

    fun selectType(code: String) {
        _ui.update { st ->
            st.copy(selectedType = code, exams = filterExams(st.allExams, code))
        }
    }

    // ── 内部流程 ────────────────────────────────────────────────────────────

    private fun filterExams(all: List<ExamItem>, type: String): List<ExamItem> =
        if (type.isBlank()) all else all.filter { it.examTypeCode == type }

    private fun withExams(st: ExamUiState, items: List<ExamItem>): ExamUiState {
        val sorted = sortExams(items)
        return st.copy(allExams = sorted, exams = filterExams(sorted, st.selectedType))
    }

    private fun defaultSemester(sems: List<SemesterInfo>): SemesterInfo? {
        val saved = SettingsRepository.cached?.currentSemesterId
        return sems.firstOrNull { it.isCurrent }
            ?: sems.firstOrNull { it.id == saved }
            ?: sems.firstOrNull()
    }

    private fun applySemesters(st: ExamUiState, sems: List<SemesterInfo>): ExamUiState {
        val keep = st.selectedSemesterId?.takeIf { id -> sems.any { it.id == id } }
        val newSelected = keep ?: defaultSemester(sems)?.id
        if (newSelected != st.selectedSemesterId) {
            return withExams(
                st.copy(
                    semesters = sems,
                    selectedSemesterId = newSelected,
                    loaded = false,
                    fetchedAt = null
                ),
                emptyList()
            )
        }
        return st.copy(
            semesters = sems,
            selectedSemesterId = newSelected
        )
    }

    private suspend fun loadCachedExams(repo: AcademicRepository, semesterId: String) {
        val snap = runCatching { repo.cachedExams(semesterId) }.getOrNull()
        if (_ui.value.selectedSemesterId != semesterId) return
        if (snap != null) {
            _ui.update {
                withExams(
                    it.copy(loaded = true, fetchedAt = snap.fetchedAt, error = null),
                    snap.items
                )
            }
        } else {
            _ui.update {
                withExams(it.copy(loaded = false, fetchedAt = null), emptyList())
            }
        }
    }

    private suspend fun initialLoad() {
        val account = try {
            currentAccount()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _ui.update { it.copy(loading = false, error = errorOf(e)) }
            return
        }
        val repo = newRepository(account)

        // 1) 先展示本地缓存（上次的学期列表、考试类型、上次所选学期的考试）
        val cachedSems = runCatching { repo.cachedSemesters() }.getOrNull().orEmpty()
        val cachedTypes = runCatching { repo.cachedExamTypes() }.getOrNull().orEmpty()
        if (cachedTypes.isNotEmpty()) _ui.update { it.copy(examTypes = cachedTypes) }
        if (cachedSems.isNotEmpty()) {
            _ui.update { applySemesters(it, cachedSems) }
            _ui.value.selectedSemesterId?.let { loadCachedExams(repo, it) }
        }

        // 2) 缓存仍在新鲜期内：直接使用，不重新登录/请求
        val st = _ui.value
        val now = System.currentTimeMillis()
        if (st.loaded && st.fetchedAt != null && now - st.fetchedAt < STALE_MS) {
            _ui.update { it.copy(loading = false, error = null) }
            return
        }
        // 刚失败过：短时间内重复进入不自动重试（手动点「刷新」不受限）
        if (st.error != null && now - lastAttemptAt < 20_000L) {
            _ui.update { it.copy(loading = false) }
            return
        }
        lastAttemptAt = now
        _ui.update { it.copy(loading = true, error = null) }
        // 3) 缓存过期 / 无缓存：联网刷新
        refreshNetwork(repo)
    }

    private suspend fun refreshInternal() {
        lastAttemptAt = System.currentTimeMillis()
        _ui.update { it.copy(loading = true, error = null) }
        val account = try {
            currentAccount()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _ui.update { it.copy(loading = false, error = errorOf(e)) }
            return
        }
        val repo = newRepository(account)
        if (!_ui.value.loaded) {
            _ui.value.selectedSemesterId?.let { loadCachedExams(repo, it) }
        }
        refreshNetwork(repo)
    }

    private suspend fun refreshNetwork(repo: AcademicRepository) {
        try {
            val sems = repo.fetchSemestersAndCache()
            if (sems.isEmpty()) {
                _ui.update {
                    it.copy(
                        loading = false,
                        error = AcademicError(AcademicErrorKind.SERVER, "教务未返回学期列表，请稍后重试")
                    )
                }
                return
            }
            _ui.update { applySemesters(it, sems) }
            // 考试类型只是筛选辅助：失败不阻塞考试列表
            try {
                val types = repo.fetchExamTypesAndCache()
                if (types.isNotEmpty()) _ui.update { it.copy(examTypes = types) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
            val targetId = _ui.value.selectedSemesterId
            val semester = _ui.value.semesters.firstOrNull { it.id == targetId }
            if (targetId == null || semester == null) {
                _ui.update { it.copy(loading = false, loaded = true, error = null) }
                return
            }
            val items = repo.refreshExams(semester)
            val snap = repo.cachedExams(targetId)
            _ui.update { st ->
                if (st.selectedSemesterId != targetId) return@update st.copy(loading = false)
                withExams(
                    st.copy(
                        loaded = true,
                        fetchedAt = snap?.fetchedAt,
                        error = null,
                        loading = false
                    ),
                    items
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _ui.update { it.copy(loading = false, error = errorOf(e)) }
        }
    }

    private suspend fun refreshSelected(targetId: String) {
        val account = try {
            currentAccount()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (_ui.value.selectedSemesterId == targetId) {
                _ui.update { it.copy(loading = false, error = errorOf(e)) }
            }
            return
        }
        val repo = newRepository(account)
        loadCachedExams(repo, targetId)
        val semester = _ui.value.semesters.firstOrNull { it.id == targetId }
        if (semester == null) {
            if (_ui.value.selectedSemesterId == targetId) _ui.update { it.copy(loading = false) }
            return
        }
        // 该学期缓存仍新鲜：只看本地，不联网
        val cachedState = _ui.value
        val now = System.currentTimeMillis()
        if (targetId == cachedState.selectedSemesterId &&
            cachedState.loaded && cachedState.fetchedAt != null &&
            now - cachedState.fetchedAt < STALE_MS
        ) {
            _ui.update { it.copy(loading = false, error = null) }
            return
        }
        lastAttemptAt = now
        try {
            val items = repo.refreshExams(semester)
            val snap = repo.cachedExams(targetId)
            if (_ui.value.selectedSemesterId == targetId) {
                _ui.update {
                    withExams(
                        it.copy(
                            loaded = true,
                            fetchedAt = snap?.fetchedAt,
                            error = null,
                            loading = false
                        ),
                        items
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (_ui.value.selectedSemesterId == targetId) {
                _ui.update { it.copy(loading = false, error = errorOf(e)) }
            }
        }
    }
}
