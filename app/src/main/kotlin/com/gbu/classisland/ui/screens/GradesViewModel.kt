// SPDX-License-Identifier: MIT
// Copyright (C) 2026 影 / Shadow / xiaole1173
package com.gbu.classisland.ui.screens

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.gbu.classisland.edu.AcademicError
import com.gbu.classisland.edu.AcademicErrorKind
import com.gbu.classisland.edu.AcademicException
import com.gbu.classisland.edu.AcademicRepository
import com.gbu.classisland.edu.GradeItem
import com.gbu.classisland.edu.GradeKind
import com.gbu.classisland.edu.SemesterInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 某一类成绩（总评 / 期中）在当前学期范围下的展示状态。 */
data class GradeSectionState(
    val items: List<GradeItem> = emptyList(),
    val loaded: Boolean = false,
    val fetchedAt: Long? = null
)

data class GradesUiState(
    val semesters: List<SemesterInfo> = emptyList(),
    /** null = 全部学期 */
    val selectedSemesterId: String? = null,
    val tab: GradeKind = GradeKind.FINAL,
    val query: String = "",
    val final: GradeSectionState = GradeSectionState(),
    val midterm: GradeSectionState = GradeSectionState(),
    val loading: Boolean = false,
    val error: AcademicError? = null
) {
    fun section(kind: GradeKind): GradeSectionState = if (kind == GradeKind.FINAL) final else midterm

    val selectedSemester: SemesterInfo?
        get() = semesters.firstOrNull { it.id == selectedSemesterId }

    val selectedScopeLabel: String
        get() = selectedSemester?.label ?: "全部学期"
}

/** 课程名 / 课程代码 / 英文名本地模糊过滤（不按输入发请求）。 */
fun filterGrades(items: List<GradeItem>, query: String): List<GradeItem> {
    val q = query.trim()
    if (q.isEmpty()) return items
    return items.filter {
        it.courseName.contains(q, ignoreCase = true) ||
            it.courseCode.contains(q, ignoreCase = true) ||
            it.courseNameEn.contains(q, ignoreCase = true)
    }
}

class GradesViewModel(app: Application) : AcademicViewModelBase(app) {

    private val _ui = MutableStateFlow(GradesUiState())
    val ui: StateFlow<GradesUiState> = _ui.asStateFlow()

    private var loadJob: Job? = null
    private var lastAttemptAt = 0L

    /**
     * 页面进入时调用：先从本地缓存恢复并判断是否过期；
     * 当前学期范围的缓存 10 分钟内直接复用（不登录、不请求教务），过期 / 无缓存才联网刷新。
     */
    fun onEnter() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch { initialLoad() }
    }

    /** 手动刷新：重新拉学期列表与当前范围的全部成绩。 */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { refreshInternal() }
    }

    fun selectTab(kind: GradeKind) {
        if (_ui.value.tab == kind) return
        _ui.update { it.copy(tab = kind) }
    }

    fun setQuery(text: String) {
        _ui.update { it.copy(query = text) }
    }

    /** 选择学期范围；null = 全部学期。切换后先展示该范围缓存，再刷新。 */
    fun selectSemester(id: String?) {
        if (_ui.value.selectedSemesterId == id) return
        loadJob?.cancel()
        _ui.update {
            it.copy(
                selectedSemesterId = id,
                final = GradeSectionState(),
                midterm = GradeSectionState(),
                error = null,
                loading = true
            )
        }
        loadJob = viewModelScope.launch { selectScopeLoad(id) }
    }

    // ── 内部流程 ────────────────────────────────────────────────────────────

    private fun applySemesters(st: GradesUiState, sems: List<SemesterInfo>): GradesUiState {
        val keep = st.selectedSemesterId?.takeIf { id -> sems.any { it.id == id } }
        return st.copy(semesters = sems, selectedSemesterId = keep)
    }

    private fun targetsFor(state: GradesUiState, scopeId: String?): List<SemesterInfo> =
        if (scopeId == null) state.semesters else state.semesters.filter { it.id == scopeId }

    /** 当前范围内的每个学期、两类成绩都成功拉取过且在新鲜期内，才算新鲜（可完全跳过网络）。 */
    private suspend fun isScopeFresh(repo: AcademicRepository, scopeId: String?): Boolean {
        val targets = targetsFor(_ui.value, scopeId)
        if (targets.isEmpty()) return false
        val now = System.currentTimeMillis()
        for (kind in GradeKind.entries) {
            val times = runCatching { repo.cachedFetchTimes(kind) }.getOrDefault(emptyMap())
            for (sem in targets) {
                val ts = times[sem.id] ?: return false
                if (now - ts >= STALE_MS) return false
            }
        }
        return true
    }

    /** 从本地缓存拼出当前范围的「总评」「期中」两段；某些学期没缓存过则该学期不贡献数据。 */
    private suspend fun snapshotFor(
        repo: AcademicRepository,
        kind: GradeKind,
        targets: List<SemesterInfo>
    ): GradeSectionState {
        val items = mutableListOf<GradeItem>()
        var any = false
        var latest: Long? = null
        for (sem in targets) {
            val snap = runCatching { repo.cachedGrades(kind, sem.id) }.getOrNull() ?: continue
            any = true
            items += snap.items
            if (latest == null || snap.fetchedAt > latest) latest = snap.fetchedAt
        }
        return GradeSectionState(
            items = if (any) items else emptyList(),
            loaded = any,
            fetchedAt = if (any) latest else null
        )
    }

    private suspend fun loadCachedScope(repo: AcademicRepository, scopeId: String?) {
        val state = _ui.value
        val targets = targetsFor(state, scopeId)
        val finalSection = snapshotFor(repo, GradeKind.FINAL, targets)
        val midSection = snapshotFor(repo, GradeKind.MIDTERM, targets)
        if (_ui.value.selectedSemesterId != scopeId) return
        _ui.update {
            if (it.selectedSemesterId != scopeId) it
            else it.copy(final = finalSection, midterm = midSection)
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

        // 1) 缓存：学期列表 → 全部学期的成绩
        val cachedSems = runCatching { repo.cachedSemesters() }.getOrNull().orEmpty()
        if (cachedSems.isNotEmpty()) _ui.update { applySemesters(it, cachedSems) }
        loadCachedScope(repo, _ui.value.selectedSemesterId)

        // 2) 缓存仍新鲜：只读本地，不登录不请求
        val now = System.currentTimeMillis()
        if (isScopeFresh(repo, _ui.value.selectedSemesterId)) {
            _ui.update { it.copy(loading = false, error = null) }
            return
        }
        // 刚失败过：短时间内重复进入不自动重试（手动点「刷新」不受限）
        if (_ui.value.error != null && now - lastAttemptAt < 20_000L) {
            _ui.update { it.copy(loading = false) }
            return
        }
        lastAttemptAt = now
        _ui.update { it.copy(loading = true, error = null) }

        // 3) 网络
        runNetwork(repo, reloadSemesters = true)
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
        if (!_ui.value.final.loaded && !_ui.value.midterm.loaded) {
            loadCachedScope(repo, _ui.value.selectedSemesterId)
        }
        runNetwork(repo, reloadSemesters = true)
    }

    private suspend fun selectScopeLoad(scopeId: String?) {
        val account = try {
            currentAccount()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (_ui.value.selectedSemesterId == scopeId) {
                _ui.update { it.copy(loading = false, error = errorOf(e)) }
            }
            return
        }
        val repo = newRepository(account)
        loadCachedScope(repo, scopeId)
        if (_ui.value.selectedSemesterId != scopeId) return
        // 该范围缓存仍新鲜：只看本地，不联网
        if (isScopeFresh(repo, scopeId)) {
            _ui.update { it.copy(loading = false, error = null) }
            return
        }
        lastAttemptAt = System.currentTimeMillis()
        refreshScope(repo, scopeId)
    }

    private suspend fun runNetwork(repo: AcademicRepository, reloadSemesters: Boolean) {
        try {
            if (reloadSemesters) {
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
            }
            refreshScope(repo, _ui.value.selectedSemesterId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _ui.update { it.copy(loading = false, error = errorOf(e)) }
        }
    }

    /**
     * 刷新指定学期范围的总评 + 期中。
     * 逐学期替换缓存：成功一个写一个；失败不动该学期旧缓存。
     * 全部失败 → 显示错误（有缓存仍可见）；部分失败 → 显示 partial 警告并保留已成功/旧缓存数据。
     */
    private suspend fun refreshScope(repo: AcademicRepository, scopeId: String?) {
        val targets = targetsFor(_ui.value, scopeId)
        if (targets.isEmpty()) {
            if (_ui.value.selectedSemesterId == scopeId) {
                _ui.update { it.copy(loading = false, error = null) }
            }
            return
        }
        var successCount = 0
        val failedSemesters = mutableListOf<String>()
        var firstError: Throwable? = null
        var hardStop = false

        for ((index, sem) in targets.withIndex()) {
            var semesterFailed = false
            for (kind in GradeKind.entries) {
                try {
                    repo.refreshGrades(kind, sem)
                    successCount++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    semesterFailed = true
                    if (firstError == null) firstError = e
                    val hard = e is AcademicException &&
                        (e.kind == AcademicErrorKind.AUTH || e.kind == AcademicErrorKind.NETWORK)
                    if (hard) {
                        hardStop = true
                        break
                    }
                }
            }
            if (semesterFailed) {
                failedSemesters += sem.id
            }
            if (hardStop) {
                // 后面的学期不再请求，按失败计（保留各自旧缓存）
                for (rest in targets.drop(index + 1)) {
                    failedSemesters += rest.id
                }
                break
            }
        }

        if (_ui.value.selectedSemesterId != scopeId) return

        // 用缓存重建展示：成功的学期是新数据，失败的学期（若有旧缓存）仍保留旧数据
        loadCachedScope(repo, scopeId)
        val baseError = firstError?.let { errorOf(it) }
        val error = when {
            failedSemesters.isEmpty() -> null
            successCount == 0 -> baseError
            baseError != null -> {
                val isAuthIssue = baseError.kind == AcademicErrorKind.AUTH ||
                    baseError.kind == AcademicErrorKind.NEED_LOGIN ||
                    baseError.kind == AcademicErrorKind.NOT_CONFIGURED
                baseError.copy(
                    partial = true,
                    message = if (isAuthIssue) {
                        "部分学期更新失败，教务登录可能已过期，请到设置检查账号密码"
                    } else {
                        "部分学期更新失败（${failedSemesters.size}/${targets.size}），已显示成功获取或本地缓存的数据"
                    }
                )
            }
            else -> null
        }
        _ui.update { it.copy(loading = false, error = error) }
    }
}
