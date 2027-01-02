package com.example.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationTransitionsTest {

    @Test
    fun mainSectionIndex_mapsOrderedRoutes() {
        assertEquals(0, mainSectionIndex(AppDestinations.CHAT_LIST))
        assertEquals(1, mainSectionIndex(AppDestinations.CONTACTS))
        assertEquals(2, mainSectionIndex(AppDestinations.CALLS))
        assertEquals(3, mainSectionIndex(AppDestinations.MY_PROFILE))
        assertEquals(4, mainSectionIndex(AppDestinations.SETTINGS))
        assertEquals(-1, mainSectionIndex(AppDestinations.CHAT))
        assertEquals(-1, mainSectionIndex(null))
    }

    @Test
    fun sectionTransitionDirection_returnsExpectedSlideSign() {
        assertEquals(1, sectionTransitionDirection(AppDestinations.CHAT_LIST, AppDestinations.CONTACTS))
        assertEquals(1, sectionTransitionDirection(AppDestinations.CHAT_LIST, AppDestinations.SETTINGS))
        assertEquals(-1, sectionTransitionDirection(AppDestinations.SETTINGS, AppDestinations.CHAT_LIST))
        assertEquals(-1, sectionTransitionDirection(AppDestinations.CALLS, AppDestinations.CONTACTS))
        assertEquals(0, sectionTransitionDirection(AppDestinations.CHAT_LIST, AppDestinations.CHAT_LIST))
        assertEquals(0, sectionTransitionDirection(AppDestinations.CHAT_LIST, AppDestinations.CHAT))
    }

    @Test
    fun resolveBottomBarSwipeTarget_handlesSlowDragsFlingsAndBounds() {
        // Small drag snaps back
        assertEquals(1, resolveBottomBarSwipeTarget(1, 0.25f, 0.1f, 5))
        // Drag past halfway advances
        assertEquals(2, resolveBottomBarSwipeTarget(1, 0.6f, 0f, 5))
        // Quick fling right advances even on short drag
        assertEquals(2, resolveBottomBarSwipeTarget(1, 0.2f, 2.5f, 5))
        // Quick fling left moves back
        assertEquals(0, resolveBottomBarSwipeTarget(1, -0.2f, -2.5f, 5))
        // Clamps safely at boundaries
        assertEquals(0, resolveBottomBarSwipeTarget(0, -3.0f, -5.0f, 5))
        assertEquals(4, resolveBottomBarSwipeTarget(4, 3.0f, 5.0f, 5))
    }
}
