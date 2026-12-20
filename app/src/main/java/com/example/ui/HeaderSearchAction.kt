package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** Ignore touch jitter and animation frames when changing the toolbar actions. */
internal class HeaderSearchVisibility {
    var visible by mutableStateOf(true)
        private set
    private var distance = 0f

    fun onScroll(delta: Float, threshold: Float) {
        if (delta == 0f) return
        if (delta * distance < 0) distance = 0f
        distance = (distance + delta).coerceIn(-threshold, threshold)
        if (distance <= -threshold) visible = false
        if (distance >= threshold) visible = true
    }
}

@Composable
internal fun HeaderSearchAction(visible: Boolean, open: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(160)) + scaleIn(initialScale = .8f),
        exit = fadeOut(tween(120)) + scaleOut(targetScale = .8f)
    ) {
        IconButton(onClick = open, modifier = Modifier.testTag("chat_header_search")) {
            Icon(Icons.Filled.Search, contentDescription = "Поиск чатов и людей",
                tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}
