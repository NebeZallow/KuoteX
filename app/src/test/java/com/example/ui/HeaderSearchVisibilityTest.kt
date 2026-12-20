package com.example.ui

import org.junit.Assert.*
import org.junit.Test

class HeaderSearchVisibilityTest {
    @Test fun shownInitiallyAndHidesAsListMovesDown() {
        val action = HeaderSearchVisibility()
        assertTrue(action.visible)
        action.onScroll(-6f, 10f)
        assertTrue(action.visible)
        action.onScroll(-5f, 10f)
        assertFalse(action.visible)
        action.onScroll(12f, 10f)
        assertTrue(action.visible)
    }

    @Test fun directionChangesDoNotAccumulateJitter() {
        val action = HeaderSearchVisibility()
        repeat(12) {
            action.onScroll(-7f, 10f)
            action.onScroll(2f, 10f)
        }
        assertTrue(action.visible)
        action.onScroll(-100f, 10f)
        action.onScroll(1f, 10f)
        assertFalse(action.visible)
    }
}
