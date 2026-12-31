package com.gbu.classisland.ui.screens

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.gbu.classisland.edu.AcademicError
import com.gbu.classisland.edu.AcademicErrorKind
import com.gbu.classisland.edu.AcademicException
import com.gbu.classisland.edu.BookingDraft
import com.gbu.classisland.edu.BookingOverview
import com.gbu.classisland.edu.BookingQuery
import com.gbu.classisland.edu.BookingRooms
import com.gbu.classisland.edu.EduBusinessRepository
import com.gbu.classisland.edu.SelectionCourse
import com.gbu.classisland.edu.SelectionOverview
import com.gbu.classisland.edu.SelectionResult
import com.gbu.classisland.edu.SelectionRule
import com.gbu.classisland.edu.SelectionSubmissionUncertainException
import com.gbu.classisland.edu.SemesterInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

abstract class BusinessViewModel(app: Application) : AcademicViewModelBase(app) {
    private var repository: EduBusinessRepository? = null
    private var activeAccount: AcademicAccount? = null

    protected suspend fun business(refresh: Boolean, clearState: () -> Unit): EduBusinessRepository {
        val account = try { currentAccount() } catch (e: Exception) {
            if (e is CancellationException) throw e
            clearState()
            repository = null
            activeAccount = null
            throw e
        }
        if (repository == null || activeAccount != account) {
            clearState()
            repository = EduBusinessRepository(account.baseUrl,account.authBaseUrl,account.userName,account.password)
            activeAccount = account
            if (!refresh) throw AcademicException(AcademicErrorKind.SERVER,"教务账号配置已变更，请刷新页面后再操作")
        }
        return requireNotNull(repository)
    }

    protected fun businessError(error: Throwable): AcademicError {
        val base = errorOf(error)
        return if (error is AcademicException && error.kind == AcademicErrorKind.SERVER && !error.message.isNullOrBlank())
            base.copy(message = error.message.orEmpty()) else base
    }
}

data class SelectionUiState(
    val loading: Boolean = false, val overview: SelectionOverview? = null, val result: SelectionResult? = null,
    val keyword: String = "", val error: AcademicError? = null, val message: String? = null,
    val pendingChanges: List<PendingSelectionChange> = emptyList()
) {
    fun pendingFor(course: SelectionCourse) = pendingChanges.firstOrNull { it.course.sameTask(course) }

    val availableCourses: List<SelectionCourse> get() = result?.courses?.items.orEmpty().map { course ->
        val change = pendingFor(course)
        if (change?.confirmed == true) course.withSelected(!change.withdraw) else course
    }

    val selectedCourses: List<SelectionCourse> get() {
        val selected = result?.selected ?: overview?.selected.orEmpty()
        val confirmed = pendingChanges.filter { it.confirmed }
        return selected.filterNot { course -> confirmed.any { it.withdraw && it.course.sameTask(course) } } +
            confirmed.filter { change -> !change.withdraw && selected.none { it.sameTask(change.course) } }
                .map { it.course.copy(selected = true, canWithdraw = false) }
    }
}

data class PendingSelectionChange(val course: SelectionCourse, val withdraw: Boolean, val confirmed: Boolean = false) {
    fun observedIn(selected: List<SelectionCourse>): Boolean? = when {
        selected.any { it.sameTask(course) } -> true
        withdraw || (course.selectedId.isNotBlank() && selected.all { it.selectedId.isNotBlank() }) -> false
        else -> null
    }
}

/** 可选任务的 id 与已选记录的 id 不同，优先用教务任务号 RWH 对应同一门课。 */
internal fun SelectionCourse.sameTask(other: SelectionCourse): Boolean =
    if (selectedId.isNotBlank() && other.selectedId.isNotBlank()) selectedId == other.selectedId else id == other.id

private fun SelectionCourse.withSelected(value: Boolean): SelectionCourse {
    if (selected == value) return this
    val count = enrolled.toIntOrNull()?.let { (it + if (value) 1 else -1).coerceAtLeast(0).toString() } ?: enrolled
    return copy(selected = value, enrolled = count)
}

/** 仅替换本人选课状态及轮次，保留可选列表的顺序和已加载的分页。 */
internal fun SelectionUiState.withSelectionStatus(updated: SelectionOverview, allowRetry: Boolean = false): SelectionUiState {
    if (overview?.term?.semester?.id != updated.term.semester.id) {
        return copy(overview = updated, result = null, pendingChanges = emptyList())
    }
    val selectedTasks = updated.selected.map { it.selectedId }.filter { it.isNotBlank() }.toSet()
    val selectedRecordIds = updated.selected.map { it.id }.toSet()
    val completeTaskIds = updated.selected.all { it.selectedId.isNotBlank() }
    val refreshedResult = result?.let { previous ->
        val currentRule = updated.rules.firstOrNull { it.id == previous.rule.id } ?: previous.rule.copy(openFlag = false)
        previous.copy(rule = currentRule, selected = updated.selected, courses = previous.courses.copy(
            items = previous.courses.items.map { course ->
                if (course.selectedId in selectedTasks || (course.selectedId.isBlank() && course.id in selectedRecordIds)) course.withSelected(true)
                else if (completeTaskIds && course.selectedId.isNotBlank()) course.withSelected(false)
                else course
            }
        ))
    }
    val unresolved = pendingChanges.filter { change ->
        val observed = change.observedIn(updated.selected)
        observed != !change.withdraw && !(allowRetry && !change.confirmed && observed != null)
    }
    return copy(overview = updated, result = refreshedResult, pendingChanges = unresolved)
}

class SelectionViewModel(app: Application) : BusinessViewModel(app) {
    private val mutable = MutableStateFlow(SelectionUiState())
    val state = mutable.asStateFlow()

    private fun runRequest(refresh: Boolean = false, block: suspend (EduBusinessRepository) -> Unit) {
        if (mutable.value.loading) return
        mutable.value = mutable.value.copy(loading = true, error = null, message = null)
        viewModelScope.launch {
            try { block(business(refresh) { mutable.value = SelectionUiState(loading = true) }) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutable.value = mutable.value.copy(error = businessError(e)) }
            finally { mutable.value = mutable.value.copy(loading = false) }
        }
    }

    fun refresh() = runRequest(refresh = true) { repo ->
        val previous = mutable.value
        val overview = repo.selectionOverview()
        val sameTerm = previous.overview?.term?.semester?.id == overview.term.semester.id
        val rule = overview.rules.firstOrNull { sameTerm && it.id == previous.result?.rule?.id } ?: overview.rules.firstOrNull()
        val sameRule = sameTerm && rule != null && previous.result?.rule?.id == rule.id
        mutable.value = previous.withSelectionStatus(overview, allowRetry = true).let {
            if (sameRule) it else it.copy(result = null)
        }
        if (rule != null) {
            val loadedPages = if (sameRule) previous.result?.courses?.page ?: 1 else 1
            var refreshed = repo.courses(overview.term,rule,mutable.value.keyword)
            while (refreshed.courses.hasMore && refreshed.courses.page < loadedPages) {
                val next = repo.courses(overview.term,refreshed.rule,mutable.value.keyword,refreshed.courses.page+1)
                refreshed = next.copy(courses = next.courses.copy(items = (refreshed.courses.items+next.courses.items).distinctBy { it.id }))
            }
            applyCourseResult(refreshed)
        }
    }

    fun search(rule: SelectionRule, keyword: String) = runRequest { repo ->
        val overview = mutable.value.overview ?: return@runRequest
        mutable.value = mutable.value.copy(result = null, keyword = keyword)
        applyCourseResult(repo.courses(overview.term,rule,keyword))
    }

    fun loadMore() = runRequest { repo ->
        val overview = mutable.value.overview ?: return@runRequest
        val result = mutable.value.result ?: return@runRequest
        if (!result.courses.hasMore) return@runRequest
        val next = repo.courses(overview.term,result.rule,mutable.value.keyword,result.courses.page+1)
        applyCourseResult(next.copy(courses = next.courses.copy(items = (result.courses.items+next.courses.items).distinctBy { it.id })))
    }

    private fun applyCourseResult(result: SelectionResult) {
        val overview = mutable.value.overview ?: return
        val updated = overview.copy(rules = overview.rules.map { if (it.id == result.rule.id) result.rule else it },selected = result.selected)
        mutable.value = mutable.value.copy(result = result).withSelectionStatus(updated)
    }

    fun changeCourse(course: SelectionCourse, withdraw: Boolean) = runRequest { repo ->
        val overview = mutable.value.overview ?: return@runRequest
        val result = mutable.value.result
        if (mutable.value.pendingFor(course) != null) return@runRequest
        val latestCourse = if (withdraw) {
            (result?.selected ?: overview.selected).firstOrNull { it.id == course.id && it.canWithdraw }
        } else result?.courses?.items?.firstOrNull { it.id == course.id && !it.selected }
        if (latestCourse == null) {
            mutable.value = mutable.value.copy(message = "课程状态已变化，请刷新后再操作")
            return@runRequest
        }
        val change = PendingSelectionChange(latestCourse,withdraw)
        val feedback = try {
            if (withdraw) repo.withdraw(overview.term,latestCourse)
            else repo.select(overview.term,result?.rule ?: return@runRequest,latestCourse)
        } catch (e: SelectionSubmissionUncertainException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 教务明确拒绝、或尚未发出写请求：原地提示，其他课程仍可操作。
            mutable.value = mutable.value.copy(message = businessError(e).message)
            return@runRequest
        }
        val pending = change.copy(confirmed = feedback != null)
        mutable.value = mutable.value.copy(pendingChanges = mutable.value.pendingChanges + pending)

        // 只查询本人选课记录，不重新加载可选课程页。结果不确定时再短暂等待并核实一次。
        var recordRead = false
        repeat(if (feedback == null) 2 else 1) { attempt ->
            if (mutable.value.pendingFor(latestCourse) != null) {
                if (attempt > 0) delay(800)
                try {
                    mutable.value = mutable.value.withSelectionStatus(repo.selectionStatus(overview.term))
                    recordRead = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 保留尚未核实的课程及锁定状态，允许继续选择其他课程。
                }
            }
        }
        val stillPending = mutable.value.pendingFor(latestCourse) != null
        val action = if (withdraw) "退课" else "选课"
        val message = when {
            feedback != null && !stillPending -> feedback
            feedback != null -> "$feedback。已选记录暂未同步，可继续操作其他课程。"
            !stillPending -> "教务记录已确认${action}成功"
            recordRead -> "${action}结果暂无法确认。教务记录尚未显示本次操作成功，请稍后刷新核实；其他课程可继续操作。"
            else -> "${action}结果暂无法确认，自动核实暂未成功。请稍后刷新核实该课程；其他课程可继续操作。"
        }
        mutable.value = mutable.value.copy(message = message)
    }

    fun dismissMessage() { mutable.value = mutable.value.copy(message = null) }
}

data class BookingUiState(
    val loading: Boolean = false, val overview: BookingOverview? = null, val result: BookingRooms? = null,
    val error: AcademicError? = null, val message: String? = null
)

class BookingViewModel(app: Application) : BusinessViewModel(app) {
    private val mutable = MutableStateFlow(BookingUiState())
    val state = mutable.asStateFlow()

    private fun runRequest(refresh: Boolean = false, block: suspend (EduBusinessRepository) -> Unit) {
        if (mutable.value.loading) return
        mutable.value = mutable.value.copy(loading = true,error = null,message = null)
        viewModelScope.launch {
            try { block(business(refresh) { mutable.value = BookingUiState(loading = true) }) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutable.value = mutable.value.copy(error = businessError(e)) }
            finally { mutable.value = mutable.value.copy(loading = false) }
        }
    }

    fun refresh(semester: SemesterInfo? = mutable.value.overview?.semester) = runRequest(refresh = true) { repo ->
        val overview = repo.bookingOverview(semester.takeIf { mutable.value.overview != null })
        mutable.value = mutable.value.copy(overview = overview,result = null)
    }

    fun search(query: BookingQuery) = runRequest { repo ->
        mutable.value = mutable.value.copy(result = null)
        mutable.value = mutable.value.copy(result = repo.rooms(query))
    }

    fun loadMoreRooms() = runRequest { repo ->
        val current = mutable.value.result ?: return@runRequest
        if (!current.rooms.hasMore) return@runRequest
        val next = repo.rooms(current.query,current.rooms.page+1)
        mutable.value = mutable.value.copy(result = next.copy(rooms = next.rooms.copy(items = (current.rooms.items + next.rooms.items).distinctBy { it.code })))
    }

    fun loadMoreApplications() = runRequest { repo ->
        val current = mutable.value.overview ?: return@runRequest
        if (!current.applications.hasMore) return@runRequest
        val next = repo.applications(current.semester,current.applications.page+1)
        mutable.value = mutable.value.copy(overview = current.copy(applications = next.copy(items = (current.applications.items+next.items).distinctBy { it.id })))
    }

    fun submit(draft: BookingDraft) = runRequest { repo ->
        val overview = mutable.value.overview ?: return@runRequest
        val search = mutable.value.result
        if (!overview.accepting || search?.query != draft.search.query ||
            search.rooms.items.none { it.code == draft.room.code && it.available }) {
            throw AcademicException(AcademicErrorKind.SERVER,"场地状态已变化，请重新查询后再预约")
        }
        mutable.value = mutable.value.copy(result = null)
        val result = repo.book(overview.profile,draft)
        mutable.value = mutable.value.copy(message = result)
        val applications = repo.applications(overview.semester)
        mutable.value = mutable.value.copy(overview = overview.copy(applications = applications))
    }

    fun dismissMessage() { mutable.value = mutable.value.copy(message = null) }
}
