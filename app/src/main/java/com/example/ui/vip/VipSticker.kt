package com.example.ui.vip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val coats = listOf(0xFF4BB8F4, 0xFFFF8945, 0xFFF4BA64, 0xFFF0EEF8, 0xFFFFCE47, 0xFFB588F3)
private val outline = Color(0xFF352643)

@Composable
internal fun VipSticker(symbol: String, phase: Float) {
    val kind = vipStickers.indexOf(symbol).coerceAtLeast(0)
    Canvas(Modifier.size(146.dp).semantics { contentDescription = "Стикер $symbol" }) {
        val cycle = phase * (2 * PI).toFloat()
        val wave = sin(cycle)
        val bounce = abs(wave)
        val coat = Color(coats[kind])
        val scale = size.minDimension / 152f
        withTransform({
            scale(scale, scale, center)
            translate(center.x - 76f, center.y - 68f - 13f * bounce)
            rotate(7f * wave, Offset(76f, 80f))
        }) {
            fun disk(x: Float, y: Float, r: Float, color: Color, rim: Float = 4f) {
                drawCircle(Color.White, r + rim, Offset(x, y))
                drawCircle(color, r, Offset(x, y))
            }
            for (side in listOf(-1f, 1f)) {
                val x = 76f + side * 36f
                when (kind) {
                    1, 2 -> {
                        val ear = Path().apply {
                            moveTo(x + side * 9f, 24f)
                            lineTo(x + side * 10f, 71f)
                            lineTo(x - side * 25f, 46f)
                            close()
                        }
                        drawPath(ear, Color.White, style = Stroke(7f))
                        drawPath(ear, coat)
                        drawCircle(Color(0xFFFFBEBC), 8f, Offset(x, 44f))
                    }
                    3 -> disk(x, 45f, 18f, outline)
                    4 -> {
                        disk(x + side * 11f, 61f + side * wave * 12f, 18f, Color(0xFFA1E4FF))
                        drawLine(outline, Offset(x - side * 12f, 50f), Offset(x, 24f), 4f)
                        disk(x, 24f, 6f, outline, 2f)
                    }
                    0 -> {
                        disk(x + side * 15f, 94f + side * wave * 10f, 13f, coat)
                        disk(76f + side * 11f, 21f - side * wave * 9f, 6f, Color(0xFF68DAEC), 2f)
                    }
                    else -> repeat(3) { i ->
                        disk(76f + side * (9f + i * 17f), 115f + 6f * sin(cycle * 2 + i), 11f, coat)
                    }
                }
            }
            drawOval(Color.White, Offset(22f, 33f), Size(108f, 95f))
            drawOval(coat, Offset(26f, 37f), Size(100f, 87f))
            if (kind == 4) {
                for (y in listOf(47f, 59f)) drawLine(outline, Offset(62f, y), Offset(90f, y), 6f, StrokeCap.Round)
            }
            if (kind in 0..2) drawOval(Color(0xFFFFF3DE), Offset(44f, 87f), Size(64f, 36f))
            for (x in listOf(55f, 97f)) {
                if (kind == 3) drawCircle(outline, 15f, Offset(x, 79f))
                val eye = if (kind == 3) Color.White else outline
                if (phase in 0.32f..0.41f || (x == 97f && phase in 0.65f..0.82f)) {
                    drawLine(eye, Offset(x - 5f, 80f), Offset(x + 5f, 80f), 4f, StrokeCap.Round)
                } else {
                    drawOval(eye, Offset(x - 5f, 72f), Size(11f, 15f))
                    drawCircle(if (kind == 3) outline else Color.White, 2.3f, Offset(x + 1f, 76f))
                }
                drawOval(Color(0xF0FF8493), Offset(x - 8f, 94f), Size(16f, 8f))
            }
            drawArc(outline, 10f, 160f, false, Offset(66f, 84f), Size(20f, 17f), style = Stroke(4f, cap = StrokeCap.Round))
        }
    }
}
