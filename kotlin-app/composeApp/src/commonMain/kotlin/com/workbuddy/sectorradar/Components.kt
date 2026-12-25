package com.workbuddy.sectorradar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ScoreRing(score: Double, modifier: Modifier = Modifier) {
    val color = scoreColor(score)
    Box(modifier = modifier.size(58.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(58.dp)) {
            val stroke = 4.dp.toPx()
            drawArc(
                color = Border,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = (score.coerceIn(0.0, 100.0) / 100.0 * 360.0).toFloat(),
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(score.fixed(0), color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("评分", color = TextMuted, fontSize = 9.sp)
        }
    }
}

@Composable
fun Sparkline(values: List<Double>, modifier: Modifier = Modifier.width(76.dp).height(22.dp)) {
    if (values.size < 2) return
    val minValue = values.minOrNull() ?: return
    val maxValue = values.maxOrNull() ?: return
    val span = (maxValue - minValue).takeIf { it != 0.0 } ?: 1.0
    val color = if (values.last() >= values.first()) UpRed else DownGreen
    Canvas(modifier = modifier) {
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = index.toFloat() / (values.size - 1) * size.width
            val y = size.height - 2f - ((value - minValue) / span * (size.height - 4f)).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = color, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun Pill(text: String, color: Color = Accent) {
    Text(
        text = text,
        color = color,
        fontSize = 10.sp,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
fun SignalChip(tag: SignalTag) {
    val color = when (tag.tone) {
        "good" -> UpRed
        "risk" -> Gold
        else -> Accent
    }
    Text(
        tag.text,
        color = color,
        fontSize = 10.sp,
        modifier = Modifier
            .padding(end = 5.dp)
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    )
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
fun TinyDot(color: Color) {
    Canvas(modifier = Modifier.size(7.dp)) {
        drawCircle(color = color)
    }
}

@Composable
fun DividerLine() {
    Box(modifier = Modifier.height(1.dp).background(Border))
}

@Suppress("UNUSED_PARAMETER")
private fun offsetKeep(x: Float, y: Float) = Offset(x, y)
