package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun kuoteXSearchColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    unfocusedBorderColor = Color.Transparent,
    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedLeadingIconColor = MaterialTheme.colorScheme.primary
)

@Composable
internal fun UnreadCounter(count: Int, muted: Boolean) {
    val palette = MaterialTheme.colorScheme
    Box(
        Modifier.background(if (muted) palette.surfaceContainerHighest else palette.primary, CircleShape)
            .sizeIn(minWidth = 22.dp, minHeight = 22.dp).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (count > 999) "999+" else count.toString(),
            color = if (muted) palette.onSurfaceVariant else palette.onPrimary,
            style = MaterialTheme.typography.labelMedium,
            fontSize = 12.sp, fontWeight = FontWeight.Bold
        )
    }
}

internal fun messageShape(outgoing: Boolean) = RoundedCornerShape(
    topStart = 18.dp, topEnd = 18.dp,
    bottomStart = if (outgoing) 18.dp else 5.dp,
    bottomEnd = if (outgoing) 5.dp else 18.dp
)

@Composable
internal fun chatBackdrop(): Brush {
    val palette = MaterialTheme.colorScheme
    return Brush.linearGradient(listOf(
        lerp(palette.background, palette.primary, 0.11f),
        palette.background,
        lerp(palette.background, palette.tertiary, 0.12f)
    ))
}

private val portraitColors = listOf(
    0xFF419CDB to 0xFF2268B8, 0xFF947ADB to 0xFF624CB1,
    0xFF35AEAB to 0xFF107775, 0xFFEE896B to 0xFFB54B54,
    0xFF527CDF to 0xFF514BB7, 0xFF43AC83 to 0xFF157553
)

internal fun portraitBrush(name: String): Brush {
    val (start, end) = portraitColors[Math.floorMod(name.hashCode(), portraitColors.size)]
    return Brush.linearGradient(listOf(Color(start), Color(end)))
}
