package com.example.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.FirestoreChatRepositoryImpl
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

internal const val HEARTBEAT_MS = 45_000L
internal const val ONLINE_TTL_MS = 105_000L
private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

internal data class PresenceStatus(val label: String, val online: Boolean = false)

private fun plural(n: Long, one: String, few: String, many: String) = when {
    n % 100 in 11L..14L -> many
    n % 10 == 1L -> one
    n % 10 in 2L..4L -> few
    else -> many
}

internal fun UserPresence.statusAt(now: Long): PresenceStatus? {
    if (lastSeen <= 0L) return null
    val age = (now - lastSeen).coerceAtLeast(0L)
    if (isOnline && age < ONLINE_TTL_MS) return PresenceStatus("В сети", true)
    val minutes = age / MINUTE
    val hours = age / HOUR
    val days = age / DAY
    val since = when {
        minutes < 5 -> "недавно"
        hours == 0L -> "$minutes ${plural(minutes, "минуту", "минуты", "минут")} назад"
        hours == 1L -> "час назад"
        days == 0L -> "$hours ${plural(hours, "час", "часа", "часов")} назад"
        days == 1L -> "вчера"
        days < 7 -> "$days ${plural(days, "день", "дня", "дней")} назад"
        days < 14 -> "неделю назад"
        days < 30 -> "${days / 7} недели назад"
        days < 60 -> "месяц назад"
        days < 90 -> "2 месяца назад"
        else -> "давно"
    }
    return PresenceStatus("был(а) $since")
}

// Re-evaluate only at the next label boundary, even if Firestore goes quiet.
internal fun UserPresence.nextChange(now: Long): Long? {
    val age = (now - lastSeen).coerceAtLeast(0L)
    return when {
        lastSeen <= 0 -> null
        isOnline && age < ONLINE_TTL_MS -> ONLINE_TTL_MS - age
        age < 5 * MINUTE -> 5 * MINUTE - age
        age < HOUR -> MINUTE - age % MINUTE
        age < DAY -> HOUR - age % HOUR
        age < 90 * DAY -> DAY - age % DAY
        else -> null
    }
}

internal fun peerForPresence(id: String, viewer: String?): String? {
    if (id.isBlank() || id == "saved_messages" || '/' in id || viewer.isNullOrBlank()) return null
    return if (id.startsWith("direct_")) FirestoreChatRepositoryImpl.resolveOtherUserId(id, viewer) else id
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun presenceUpdates(source: Flow<UserPresence?>, clock: () -> Long = System::currentTimeMillis) =
    source.flatMapLatest { record ->
        flow {
            do {
                val now = clock()
                emit(record?.statusAt(now))
                val wait = record?.nextChange(now) ?: break
                delay(wait)
            } while (true)
        }
    }.distinctUntilChanged()

@Composable
internal fun rememberPresence(id: String?, viewer: String? = LocalActiveAccount.current?.id): PresenceStatus? {
    val userId = id?.let { peerForPresence(it, viewer) } ?: return null
    return key(viewer, userId) {
        val updates = remember(viewer, userId) {
            presenceUpdates(flow {
                // Do not replay an old account's cached presence after resuming.
                emit(null)
                while (true) {
                    emitAll(PresenceManager.observePresence(userId))
                    // A permission change ends the listener. Retry only while visible.
                    delay(60_000L)
                }
            })
        }
        updates.collectAsStateWithLifecycle(initialValue = null).value
    }
}

@Composable
internal fun PresenceLabel(
    text: String,
    online: Boolean,
    style: TextStyle,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onPhoto: Boolean = false
) {
    val accent = if (onPhoto || MaterialTheme.colorScheme.surface.luminance() < 0.45f)
        Color(0xFF60E6B0) else Color(0xFF007653)
    val tint by animateColorAsState(if (online) accent else color, tween(240), label = "presence tint")
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = online,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
        ) {
            PresenceDot(accent)
        }
        // Keep a single semantics node even when another event interrupts the transition.
        val reveal = remember { Animatable(1f) }
        var previous by remember { mutableStateOf(text) }
        LaunchedEffect(text) {
            if (text != previous) {
                previous = text
                reveal.snapTo(0f)
                reveal.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
            }
        }
        Text(
            text = text,
            modifier = Modifier.graphicsLayer {
                alpha = 0.64f + 0.36f * reveal.value
                translationY = (1f - reveal.value) * 2.dp.toPx()
            },
            style = style,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Member lists also use eager Columns. Subscribe only while the row is visible. */
@Composable
internal fun MemberPresence(id: String, color: Color, size: TextUnit, fallback: String = "") {
    var visible by remember(id) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        val status = if (visible) rememberPresence(id) else null
        PresenceLabel(status?.label ?: fallback, status?.online == true, TextStyle(fontSize = size), color)
    }
}

@Composable
internal fun OnlineAvatarDot(modifier: Modifier = Modifier) {
    Box(modifier.size(17.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
        contentAlignment = Alignment.Center) {
        PresenceDot(Color(0xFF23BB7A), avatar = true)
    }
}

@Composable
private fun PresenceDot(accent: Color, avatar: Boolean = false) {
    val pulse = rememberInfiniteTransition(label = "online")
    val phase by pulse.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2100, easing = LinearEasing)),
        label = "online halo"
    )
    Canvas(Modifier.size(16.dp)) {
        val radius = size.minDimension / 2
        drawCircle(accent.copy(alpha = 0.32f * (1f - phase)), radius * (0.46f + 0.54f * phase))
        drawCircle(accent, radius * if (avatar) 0.72f else 0.42f)
    }
}
