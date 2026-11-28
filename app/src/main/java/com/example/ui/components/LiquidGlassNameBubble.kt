package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Elongated "Liquid Glass" pill bubble for profile names/titles across user, personal,
 * channel, group, and bot profile headers.
 * Displays only the name (with optional inline status/verified badge) and uses a single-line
 * horizontal marquee when the name exceeds available width so it never wraps or obstructs UI.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidGlassNameBubble(
    name: String,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier,
    accentColor: Color = Color(0xFF2AABEE),
    isCompact: Boolean = false,
    testTag: String = "profile_name_bubble",
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val pillShape = RoundedCornerShape(percent = 50)
    val minPillWidth = if (isCompact) 108.dp else 156.dp
    val horizontalPad = if (isCompact) 14.dp else 20.dp
    val verticalPad = if (isCompact) 4.dp else 7.dp
    val fontSize = if (isCompact) 15.sp else 19.sp

    Surface(
        shape = pillShape,
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.56f),
                    Color.White.copy(alpha = 0.16f),
                    accentColor.copy(alpha = 0.34f)
                )
            )
        ),
        shadowElevation = if (isCompact) 4.dp else 8.dp,
        modifier = modifier
            .widthIn(min = minPillWidth)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF333C52).copy(alpha = 0.62f),
                            Color(0xFF171C2A).copy(alpha = 0.78f)
                        )
                    )
                )
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.Transparent,
                            accentColor.copy(alpha = 0.12f)
                        )
                    )
                )
                .padding(horizontal = horizontalPad, vertical = verticalPad),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = fontSize,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.15.sp
                    ),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = textModifier
                        .weight(1f, fill = false)
                        .basicMarquee(
                            iterations = Int.MAX_VALUE,
                            repeatDelayMillis = 1400,
                            initialDelayMillis = 900,
                            velocity = 34.dp
                        )
                )

                if (trailingContent != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    trailingContent()
                }
            }
        }
    }
}
