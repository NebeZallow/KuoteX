package com.example.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpringProfileHeaderMathTest {

    @Test
    fun `clampProgress bounds values between min overscroll and collapsed`() {
        assertEquals(SpringProfileHeaderMath.MIN_OVERSCROLL_PROGRESS, SpringProfileHeaderMath.clampProgress(-2.5f), 0.0001f)
        assertEquals(SpringProfileHeaderMath.COLLAPSED_PROGRESS, SpringProfileHeaderMath.clampProgress(1.8f), 0.0001f)
        assertEquals(-0.5f, SpringProfileHeaderMath.clampProgress(-0.5f), 0.0001f)
    }

    @Test
    fun `expand and overscroll fractions map accurately across hero range`() {
        assertEquals(0f, SpringProfileHeaderMath.computeExpandFraction(0f), 0.0001f)
        assertEquals(0f, SpringProfileHeaderMath.computeExpandFraction(0.5f), 0.0001f)
        assertEquals(0.5f, SpringProfileHeaderMath.computeExpandFraction(-0.5f), 0.0001f)
        assertEquals(1f, SpringProfileHeaderMath.computeExpandFraction(-1.0f), 0.0001f)
        assertEquals(1f, SpringProfileHeaderMath.computeExpandFraction(-1.25f), 0.0001f)

        assertEquals(0f, SpringProfileHeaderMath.computeOverscrollStretch(-1.0f), 0.0001f)
        assertEquals(0.5f, SpringProfileHeaderMath.computeOverscrollStretch(-1.175f), 0.001f)
        assertEquals(1f, SpringProfileHeaderMath.computeOverscrollStretch(-1.35f), 0.0001f)
    }

    @Test
    fun `avatar collapses before buttons sequentially during upward swipe`() {
        // At 0.0 -> neither collapsed
        assertEquals(0f, SpringProfileHeaderMath.computeAvatarCollapseFraction(0f), 0.0001f)
        assertEquals(0f, SpringProfileHeaderMath.computeButtonsCollapseFraction(0f), 0.0001f)

        // At 0.30 -> avatar ~52% collapsed, buttons still 0%
        assertTrue(SpringProfileHeaderMath.computeAvatarCollapseFraction(0.30f) > 0.5f)
        assertEquals(0f, SpringProfileHeaderMath.computeButtonsCollapseFraction(0.30f), 0.0001f)

        // At 0.65 -> avatar 100% collapsed into TopBar, buttons actively collapsing
        assertEquals(1f, SpringProfileHeaderMath.computeAvatarCollapseFraction(0.65f), 0.0001f)
        val midButtonsCollapse = SpringProfileHeaderMath.computeButtonsCollapseFraction(0.65f)
        assertTrue(midButtonsCollapse in 0.35f..0.45f)

        // At 1.0 -> both 100% collapsed
        assertEquals(1f, SpringProfileHeaderMath.computeAvatarCollapseFraction(1f), 0.0001f)
        assertEquals(1f, SpringProfileHeaderMath.computeButtonsCollapseFraction(1f), 0.0001f)
    }

    @Test
    fun `applyDelta applies rubber-band damping beyond expanded hero`() {
        val normalDelta = SpringProfileHeaderMath.applyDelta(
            currentProgress = 0f,
            deltaY = 200f,
            expandTravelPx = 400f,
            collapseTravelPx = 500f
        )
        assertEquals(-0.5f, normalDelta, 0.0001f)

        val dampedOverscroll = SpringProfileHeaderMath.applyDelta(
            currentProgress = -1.1f,
            deltaY = 200f,
            expandTravelPx = 400f,
            collapseTravelPx = 500f
        )
        // Without damping it would be -1.6 -> clamped to -1.35; with damping it stays well above -1.35
        assertTrue(dampedOverscroll < -1.1f)
        assertTrue(dampedOverscroll > -1.35f)
    }

    @Test
    fun `resolveSnapTarget settles cleanly to expanded, resting, or collapsed detents`() {
        // Overscroll always bounces back to expanded hero unless flung hard up
        assertEquals(
            SpringProfileHeaderMath.EXPANDED_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(-1.25f, 0f),
            0.0001f
        )
        assertEquals(
            SpringProfileHeaderMath.RESTING_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(-1.1f, -1500f),
            0.0001f
        )

        // Between expanded and resting
        assertEquals(
            SpringProfileHeaderMath.EXPANDED_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(-0.5f, 0f),
            0.0001f
        )
        assertEquals(
            SpringProfileHeaderMath.RESTING_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(-0.2f, 0f),
            0.0001f
        )
        assertEquals(
            SpringProfileHeaderMath.EXPANDED_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(-0.15f, 600f),
            0.0001f
        )

        // Between resting and collapsed
        assertEquals(
            SpringProfileHeaderMath.COLLAPSED_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(0.55f, 0f),
            0.0001f
        )
        assertEquals(
            SpringProfileHeaderMath.RESTING_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(0.25f, 0f),
            0.0001f
        )
        assertEquals(
            SpringProfileHeaderMath.COLLAPSED_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(0.15f, -650f),
            0.0001f
        )
        // Guard against accidental Hero overshoot from scrolled-down list
        assertEquals(
            SpringProfileHeaderMath.RESTING_PROGRESS,
            SpringProfileHeaderMath.resolveSnapTarget(0.2f, 2200f, allowExpandFromScroll = false),
            0.0001f
        )
    }
}
