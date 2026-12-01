package com.tvaroh.terminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Gold outlined price tag; the fallback product icon. */
@Composable
fun TagIcon(size: Dp = 26.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val brush = Brush.linearGradient(GoldColors, Offset.Zero, Offset(w, h))
        val stroke = Stroke(width = w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val tag = Path().apply {
            moveTo(w * 0.52f, h * 0.10f)
            lineTo(w * 0.88f, h * 0.10f)
            lineTo(w * 0.90f, h * 0.48f)
            lineTo(w * 0.48f, h * 0.90f)
            lineTo(w * 0.10f, h * 0.52f)
            close()
        }
        drawPath(tag, GoldMain.copy(alpha = 0.14f))
        drawPath(tag, brush, style = stroke)
        drawCircle(brush, radius = w * 0.07f, center = Offset(w * 0.70f, h * 0.30f))
    }
}

@Composable
fun BackChevron(size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.64f, h * 0.16f)
            lineTo(w * 0.30f, h * 0.50f)
            lineTo(w * 0.64f, h * 0.84f)
        }
        drawPath(p, Brush.linearGradient(GoldColors), style = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
