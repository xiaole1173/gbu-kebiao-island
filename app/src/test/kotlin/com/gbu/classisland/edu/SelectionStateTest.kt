package com.gbu.classisland.edu

import com.gbu.classisland.ui.screens.PendingSelectionChange
import com.gbu.classisland.ui.screens.SelectionUiState
import com.gbu.classisland.ui.screens.withSelectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionStateTest {
    private val term = SelectionTerm(SemesterInfo("2026-2027-1"),emptyMap())
    private val rule = SelectionRule("round","选课","1",true,1L,2L,null,0L,"","","",false,false)
    private val courses = (1..60).map { number ->
        SelectionCourse("task-$number","CODE-$number","课程 $number","","","","1","","40","5","",false,false,"round","rwh-$number","")
    }
    private val target = courses[49]
    private val overview = SelectionOverview(term,listOf(rule),emptyList())
    private val initial = SelectionUiState(overview=overview,result=SelectionResult(rule,BusinessPage(courses,90,2,30),emptyList()),keyword="CODE")

    @Test fun successfulSelectionUpdatesOnlyStatusWithoutLosingTheSecondPage() {
        val waiting = initial.copy(pendingChanges=listOf(PendingSelectionChange(target,false,confirmed=true)))
        assertTrue(waiting.availableCourses[49].selected)
        assertFalse(waiting.selectedCourses.single().canWithdraw)
        assertNotNull(waiting.pendingFor(target))

        val record = target.copy(id="selected-record",selected=true,canWithdraw=true)
        val updated = waiting.withSelectionStatus(overview.copy(selected=listOf(record)))
        assertEquals(courses.map { it.id },updated.availableCourses.map { it.id })
        assertEquals(2,updated.result?.courses?.page)
        assertEquals(90,updated.result?.courses?.total)
        assertEquals("CODE",updated.keyword)
        assertTrue(updated.availableCourses[49].selected)
        assertEquals("6",updated.availableCourses[49].enrolled)
        assertEquals(listOf(record),updated.selectedCourses)
        assertNull(updated.pendingFor(target))
    }

    @Test fun rejectedSelectionKeepsTheLoadedCardsAndAllowsAnotherAttempt() {
        val failed = initial.copy(message="课程已满")
        assertEquals(courses,failed.availableCourses)
        assertEquals(2,failed.result?.courses?.page)
        assertNull(failed.pendingFor(target))
        assertFalse(failed.availableCourses[49].selected)
    }

    @Test fun uncertainSelectionLocksOnlyTheAffectedCourseUntilStatusIsKnown() {
        val waiting = initial.copy(pendingChanges=listOf(PendingSelectionChange(target,false)))
        val unchanged = waiting.withSelectionStatus(overview)
        assertNotNull(unchanged.pendingFor(target))
        assertNull(unchanged.pendingFor(courses[0]))
        assertEquals(courses,unchanged.availableCourses)

        val confirmed = unchanged.withSelectionStatus(overview.copy(selected=listOf(target.copy(id="record",selected=true))))
        assertTrue(confirmed.availableCourses[49].selected)
        assertNull(confirmed.pendingFor(target))

        val manuallyChecked = unchanged.withSelectionStatus(overview,allowRetry=true)
        assertNull(manuallyChecked.pendingFor(target))
        assertFalse(manuallyChecked.availableCourses[49].selected)
    }

    @Test fun confirmedWithdrawalUpdatesBothTabsWithoutResettingTheAvailableList() {
        val record = target.copy(id="record",selected=true,canWithdraw=true)
        val before = initial.withSelectionStatus(overview.copy(selected=listOf(record)))
        val waiting = before.copy(pendingChanges=listOf(PendingSelectionChange(record,true,confirmed=true)))
        assertTrue(waiting.selectedCourses.isEmpty())
        assertFalse(waiting.availableCourses[49].selected)
        assertNotNull(waiting.pendingFor(target))
        val updated = waiting.withSelectionStatus(overview)
        assertEquals(courses,updated.availableCourses)
        assertEquals(2,updated.result?.courses?.page)
        assertNull(updated.pendingFor(target))
    }
}
