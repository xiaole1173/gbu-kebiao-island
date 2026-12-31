package com.gbu.classisland.ui.appearance

import com.gbu.classisland.navigation.pageSlideDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class PageSlideDirectionTest {
    private val order = listOf("week", "today", "more", "settings")

    @Test
    fun moreChildrenEnterFromRightAndReturnFromLeft() {
        for (child in listOf("academic", "appearance", "course_selection", "room_booking")) {
            assertEquals(1, pageSlideDirection("more", child, order))
            assertEquals(-1, pageSlideDirection(child, "more", order))
        }
    }

    @Test
    fun topLevelSlidesFollowCustomOrder() {
        val reordered = listOf("settings", "today", "week", "more")
        assertEquals(1, pageSlideDirection("settings", "week", reordered))
        assertEquals(-1, pageSlideDirection("week", "settings", reordered))
        assertEquals(1, pageSlideDirection("today", "more", reordered))
    }

    @Test
    fun childToAnotherTabUsesItsParentPosition() {
        assertEquals(1, pageSlideDirection("course_selection", "settings", order))
        assertEquals(-1, pageSlideDirection("room_booking", "today", order))
        assertEquals(-1, pageSlideDirection("settings", "academic", order))
    }
}
