package com.example.ui.stars

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

private fun starPath(radius: Float): Path {
    val corners = List(10) { i ->
        val angle = Math.PI * (i / 5.0 - .5)
        val r = radius * if (i % 2 == 0) 1f else .54f
        Offset(cos(angle).toFloat() * r, sin(angle).toFloat() * r)
    }
    return Path().apply {
        val start = corners.first() * .82f + corners.last() * .18f
        moveTo(start.x, start.y)
        corners.forEachIndexed { i, p ->
            val next = corners[(i + 1) % 10]
            val end = p * .82f + next * .18f
            quadraticBezierTo(p.x, p.y, end.x, end.y)
            val edge = p * .18f + next * .82f
            lineTo(edge.x, edge.y)
        }
        close()
    }
}

@Composable
internal fun GoldStar(modifier: Modifier, animate: Boolean = false) {
    val phase = if (animate) rememberInfiniteTransition(label = "gold").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6500, easing = LinearEasing)), label = "spin"
    ) else null
    Canvas(modifier) {
        val t = phase?.value ?: 0f
        val r = size.minDimension * if (animate) .44f else .55f
        val tau = 2f * PI.toFloat()
        if (animate) {
            drawCircle(Brush.radialGradient(listOf(Color(0x38FFAE1D), Color.Transparent), center, r * 1.65f), r * 1.65f)
            repeat(50) { index ->
                val p = (index * .618f + t) % 1f
                val angle = index * 2.4f + .25f * sin(t * tau)
                val x = center.x + cos(angle) * (.2f + p * .33f) * size.width
                val y = center.y + sin(angle) * (.12f + p * .4f) * size.height
                val opacity = sin(p * PI).toFloat().coerceIn(0f, 1f)
                val sparkle = Color(0xFFFFB741).copy(alpha = .85f * opacity)
                val radius = (.014f + index % 6 * .011f) * r * opacity
                drawCircle(sparkle, radius * .43f, Offset(x, y))
                if (index % 3 != 0) {
                    drawLine(sparkle, Offset(x - radius, y), Offset(x + radius, y), radius * .28f)
                    drawLine(sparkle, Offset(x, y - radius), Offset(x, y + radius), radius * .28f)
                }
            }
        }
        val spin = tau * FastOutSlowInEasing.transform(((t - .44f) / .48f).coerceIn(0f, 1f))
        val width = abs(cos(spin)).coerceAtLeast(.045f)
        val depth = r * .17f * sin(spin)
        val star = starPath(r)
        withTransform({
            translate(center.x, center.y + r * .045f * sin(t * tau))
            rotate(10f + sin(t * tau) * 8f, Offset.Zero)
        }) {
            val layers = if (animate) 12 else 1
            for (i in layers downTo 0) {
                withTransform({
                    translate(depth * (i.toFloat() / layers - .5f), i * r * .048f / layers)
                    scale(width, 1f, Offset.Zero)
                }) {
                    if (i != 0) drawPath(star, Color(0xFFDE7D0D))
                    else {
                        drawPath(star, Brush.linearGradient(listOf(Color(0xFFFFF794), Color(0xFFFFDA28), Color(0xFFFF9F10)),
                            Offset(-.5f * r, -.84f * r), Offset(.48f * r, .8f * r)))
                        clipPath(star) {
                            val shine = ((t * 2f) % 1f * 4f - 2f) * r
                            drawLine(Color.White.copy(.35f), Offset(shine + r * .5f, -r), Offset(shine - r * .5f, r), r * .26f)
                        }
                        drawPath(star, Color(0xFFFFE587), style = Stroke(r * .027f))
                    }
                }
            }
        }
    }
}
