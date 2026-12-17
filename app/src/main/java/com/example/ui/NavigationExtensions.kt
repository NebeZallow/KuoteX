package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavOptionsBuilder

private const val TAG = "NavigationExtensions"

private fun NavController.isCurrentRoute(route: String): Boolean {
    val entry = currentBackStackEntry ?: return false
    val pattern = entry.destination.route ?: return false
    if (pattern == route) return true
    // Navigation 2.8 ignores values of untyped path arguments in getBackStackEntry.
    // Compare decoded IDs first, including nested paths such as channel/{id}/{post}.
    val path = pattern.substringBefore('?').split('/')
    val requested = route.substringBefore('?').split('/')
    if (path.size != requested.size) return false
    for ((index, part) in path.withIndex()) {
        if (part.startsWith('{') && part.endsWith('}')) {
            val name = part.substring(1, part.lastIndex)
            if (entry.arguments?.getString(name) != Uri.decode(requested[index])) return false
        } else if (part != requested[index]) return false
    }
    if ('?' !in pattern) return '?' !in route
    return runCatching { getBackStackEntry(route) }.getOrNull() === entry
}

/**
 * Safely navigates to the given route, preventing multiple rapid navigations,
 * duplicate destinations on top of the stack, and invalid lifecycle transition states.
 */
fun NavController.navigateSafe(route: String, builder: (NavOptionsBuilder.() -> Unit)? = null) {
    try {
        val current = currentBackStackEntry
        if (isCurrentRoute(route)) return
        val lifecycleState = current?.lifecycle?.currentState
        if (lifecycleState == null || lifecycleState.isAtLeast(Lifecycle.State.STARTED)) {
            if (builder != null) {
                navigate(route, builder)
            } else {
                // Different chat IDs share the same destination pattern. SingleTop would
                // replace the previous chat and its saved state instead of pushing the next one.
                navigate(route)
            }
        } else {
            Log.w(TAG, "Skipped navigation to $route because lifecycle is $lifecycleState")
        }
    } catch (e: Exception) {
        Log.e(TAG, "Prevented navigation crash to $route: ${e.message}", e)
    }
}

/**
 * Navigates to a top-level section (Drawer items, main tabs).
 * Pops up to the start destination (chat_list) saving state and launches as single top.
 */
fun NavController.navigateToTopLevel(route: String) {
    try {
        val currentRoute = currentBackStackEntry?.destination?.route
        if (currentRoute == route) {
            return
        }

        val lifecycleState = currentBackStackEntry?.lifecycle?.currentState
        if (lifecycleState == null || lifecycleState.isAtLeast(Lifecycle.State.STARTED)) {
            navigate(route) {
                popUpTo(graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Prevented top-level navigation crash to $route: ${e.message}", e)
    }
}

/**
 * Safely pops the back stack, avoiding double-pop crashes and transitions on missing entries.
 */
fun NavController.popBackStackSafe(): Boolean {
    return try {
        val lifecycleState = currentBackStackEntry?.lifecycle?.currentState
        if (previousBackStackEntry != null && lifecycleState == Lifecycle.State.RESUMED) {
            popBackStack()
        } else {
            false
        }
    } catch (e: Exception) {
        Log.e(TAG, "Prevented popBackStack crash: ${e.message}", e)
        false
    }
}
