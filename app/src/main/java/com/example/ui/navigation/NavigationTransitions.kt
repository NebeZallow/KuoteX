package com.example.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry

/**
 * Ordered routes belonging to the floating bottom navigation bar.
 * Index determines the horizontal slide direction when switching tabs.
 */
internal val MAIN_SECTION_ROUTES: List<String> = listOf(
    AppDestinations.CHAT_LIST,
    AppDestinations.CONTACTS,
    AppDestinations.CALLS,
    AppDestinations.MY_PROFILE,
    AppDestinations.SETTINGS
)

internal const val PUSH_ENTER_DURATION_MS = 260
internal const val PUSH_EXIT_DURATION_MS = 240
internal const val SECTION_SLIDE_DURATION_MS = 220

/**
 * Returns the bottom-bar tab index for [route], or -1 if [route] is not a top-level section.
 */
internal fun mainSectionIndex(route: String?): Int {
    if (route == null) return -1
    return MAIN_SECTION_ROUTES.indexOf(route)
}

/**
 * Returns the slide direction between two bottom-bar sections:
 * +1 when moving right (e.g. Chats -> Contacts), -1 when moving left, 0 if not a section switch.
 */
internal fun sectionTransitionDirection(fromRoute: String?, toRoute: String?): Int {
    val from = mainSectionIndex(fromRoute)
    val to = mainSectionIndex(toRoute)
    if (from < 0 || to < 0 || from == to) return 0
    return if (to > from) 1 else -1
}

/**
 * Resolves the destination bottom-bar index after a horizontal drag gesture.
 * Combines the continuous drag position with fling velocity so both gentle drags
 * and quick flicks land intuitively on the expected tab.
 */
internal fun resolveBottomBarSwipeTarget(
    currentIndex: Int,
    dragOffsetTabs: Float,
    velocityTabsPerSecond: Float,
    sectionCount: Int
): Int {
    if (sectionCount <= 0) return 0
    val maxIndex = sectionCount - 1
    val safeCurrent = currentIndex.coerceIn(0, maxIndex)
    val projected = safeCurrent + dragOffsetTabs
    val rawTarget = when {
        velocityTabsPerSecond > 1.8f -> kotlin.math.floor(projected + 0.85f).toInt()
        velocityTabsPerSecond < -1.8f -> kotlin.math.ceil(projected - 0.85f).toInt()
        else -> kotlin.math.round(projected).toInt()
    }
    return rawTarget.coerceIn(0, maxIndex)
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.kuoteXEnterTransition(): EnterTransition {
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val sectionDir = sectionTransitionDirection(fromRoute, toRoute)
    return if (sectionDir != 0) {
        slideInHorizontally(
            animationSpec = tween(SECTION_SLIDE_DURATION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { fullWidth -> (fullWidth * 0.24f * sectionDir).toInt() }
        ) + fadeIn(tween(190, easing = FastOutSlowInEasing))
    } else {
        slideInHorizontally(
            animationSpec = tween(PUSH_ENTER_DURATION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { fullWidth -> fullWidth }
        )
    }
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.kuoteXExitTransition(): ExitTransition {
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val sectionDir = sectionTransitionDirection(fromRoute, toRoute)
    return if (sectionDir != 0) {
        slideOutHorizontally(
            animationSpec = tween(SECTION_SLIDE_DURATION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { fullWidth -> (-fullWidth * 0.18f * sectionDir).toInt() }
        ) + fadeOut(tween(160, easing = FastOutSlowInEasing))
    } else {
        slideOutHorizontally(
            animationSpec = tween(PUSH_ENTER_DURATION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { fullWidth -> -(fullWidth * 0.22f).toInt() }
        )
    }
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.kuoteXPopEnterTransition(): EnterTransition {
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val sectionDir = sectionTransitionDirection(fromRoute, toRoute)
    return if (sectionDir != 0) {
        slideInHorizontally(
            animationSpec = tween(SECTION_SLIDE_DURATION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { fullWidth -> (fullWidth * 0.24f * sectionDir).toInt() }
        ) + fadeIn(tween(190, easing = FastOutSlowInEasing))
    } else {
        slideInHorizontally(
            animationSpec = tween(PUSH_EXIT_DURATION_MS, easing = FastOutSlowInEasing),
            initialOffsetX = { fullWidth -> -(fullWidth * 0.22f).toInt() }
        )
    }
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.kuoteXPopExitTransition(): ExitTransition {
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val sectionDir = sectionTransitionDirection(fromRoute, toRoute)
    return if (sectionDir != 0) {
        slideOutHorizontally(
            animationSpec = tween(SECTION_SLIDE_DURATION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { fullWidth -> (-fullWidth * 0.18f * sectionDir).toInt() }
        ) + fadeOut(tween(160, easing = FastOutSlowInEasing))
    } else {
        slideOutHorizontally(
            animationSpec = tween(PUSH_EXIT_DURATION_MS, easing = FastOutSlowInEasing),
            targetOffsetX = { fullWidth -> fullWidth }
        )
    }
}
