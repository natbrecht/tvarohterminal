package com.tvaroh.terminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvaroh.terminal.data.DayPrice
import com.tvaroh.terminal.data.Fmt
import kotlin.math.abs
import kotlin.math.max

private fun runs(series: List<DayPrice>): List<List<DayPrice>> {
    val out = ArrayList<MutableList<DayPrice>>()
    for (p in series) {
        val last = out.lastOrNull()?.lastOrNull()
        if (last == null || p.day - last.day > 1) out += mutableListOf(p) else out.last() += p
    }
    return out
}

/**
 * Gold line chart of Kč/kg per day. Gaps = no deal that day. Dashed lines: regular price (dim)
 * and the user's cap (gold). Drag or tap to read a day.
 */
@Composable
fun PriceChart(
    series: List<DayPrice>,
    fromDay: Long,
    toDay: Long,
    unit: String = "kg",
    regular: List<DayPrice> = emptyList(),
    cap: Double? = null,
    height: Dp = 190.dp,
) {
    if (series.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(height * 0.6f), contentAlignment = Alignment.Center) {
            Text("No price history yet — it fills in with every scan", color = TextDim, fontSize = 12.sp)
        }
        return
    }
    val tm = rememberTextMeasurer()
    var selected by remember(series) { mutableStateOf<DayPrice?>(null) }

    val sLo = series.minOf { it.value }
    val sHi = series.maxOf { it.value }
    var lo = sLo
    var hi = sHi
    regular.forEach { if (it.value < sHi * 2.5) hi = max(hi, it.value) }
    if (cap != null && cap < sHi * 2.5 && cap > sLo * 0.4) { lo = minOf(lo, cap); hi = max(hi, cap) }
    val range = max(hi - lo, hi * 0.12).coerceAtLeast(0.5)
    lo = (lo - range * 0.18).coerceAtLeast(0.0)
    hi += range * 0.18
    val span = (toDay - fromDay).coerceAtLeast(1L).toFloat()
    val lowPoint = series.minBy { it.value }

    fun pick(xPx: Float, width: Float, left: Float, right: Float) {
        val frac = ((xPx - left) / (width - left - right)).coerceIn(0f, 1f)
        val day = fromDay + (frac * span).toLong()
        selected = series.minByOrNull { abs(it.day - day) }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(series) {
                detectTapGestures { o -> pick(o.x, size.width.toFloat(), 46.dp.toPx(), 10.dp.toPx()) }
            }
            .pointerInput(series) {
                detectDragGestures(
                    onDragEnd = { },
                    onDrag = { change, _ -> pick(change.position.x, size.width.toFloat(), 46.dp.toPx(), 10.dp.toPx()) }
                )
            }
    ) {
        val left = 46.dp.toPx()
        val right = 10.dp.toPx()
        val top = 14.dp.toPx()
        val bottom = 22.dp.toPx()
        val w = size.width
        val h = size.height
        fun x(day: Long) = left + ((day - fromDay) / span) * (w - left - right)
        fun y(v: Double) = (top + (1 - (v - lo) / (hi - lo)) * (h - top - bottom)).toFloat()
        val labelStyle = TextStyle(color = TextDim, fontSize = 10.sp)

        // grid + y labels
        for (i in 0..3) {
            val v = lo + (hi - lo) * i / 3.0
            val yy = y(v)
            drawLine(GoldDark.copy(alpha = 0.12f), Offset(left, yy), Offset(w - right, yy), 1f)
            label(tm, Fmt.num(v), Offset(2.dp.toPx(), yy - 7.dp.toPx()), labelStyle)
        }
        label(tm, Fmt.day(fromDay), Offset(left, h - 15.dp.toPx()), labelStyle)
        val endLabel = tm.measure(Fmt.day(toDay), labelStyle)
        drawText(endLabel, topLeft = Offset(w - right - endLabel.size.width, h - 15.dp.toPx()))

        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
        // regular price
        for (run in runs(regular)) {
            if (run.size < 2) continue
            val p = Path().apply {
                moveTo(x(run.first().day), y(run.first().value))
                run.drop(1).forEach { lineTo(x(it.day), y(it.value)) }
            }
            drawPath(p, TextDim.copy(alpha = 0.8f), style = Stroke(1.4.dp.toPx(), pathEffect = dash))
        }
        // cap
        if (cap != null && cap in lo..hi) {
            val yy = y(cap)
            drawLine(GoldDeep.copy(alpha = 0.7f), Offset(left, yy), Offset(w - right, yy), 1.3.dp.toPx(), pathEffect = dash)
            label(tm, "cap", Offset(w - right - 24.dp.toPx(), yy - 14.dp.toPx()), TextStyle(color = GoldDeep, fontSize = 10.sp, fontWeight = FontWeight.Bold))
        }

        // deal price runs
        val lineBrush = Brush.horizontalGradient(GoldColors)
        for (run in runs(series)) {
            if (run.size == 1) {
                drawCircle(lineBrush, radius = 3.dp.toPx(), center = Offset(x(run[0].day), y(run[0].value)))
                continue
            }
            val line = Path().apply {
                moveTo(x(run.first().day), y(run.first().value))
                run.drop(1).forEach { lineTo(x(it.day), y(it.value)) }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(x(run.last().day), h - bottom)
                lineTo(x(run.first().day), h - bottom)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(GoldMain.copy(alpha = 0.22f), Color.Transparent), startY = top, endY = h - bottom))
            drawPath(line, lineBrush, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // record low marker
        val lx = x(lowPoint.day)
        val ly = y(lowPoint.value)
        drawCircle(GoldLight, radius = 4.dp.toPx(), center = Offset(lx, ly))
        drawCircle(GoldMain.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = Offset(lx, ly))
        val lowText = tm.measure("LOW " + Fmt.num(lowPoint.value), TextStyle(color = GoldLight, fontSize = 10.sp, fontWeight = FontWeight.Bold))
        val lxLabel = (lx - lowText.size.width / 2f).coerceIn(left, w - right - lowText.size.width)
        drawText(lowText, topLeft = Offset(lxLabel, (ly + 8.dp.toPx()).coerceAtMost(h - bottom - lowText.size.height)))

        // selection
        selected?.let { sp ->
            val sx = x(sp.day)
            val sy = y(sp.value)
            drawLine(GoldMain.copy(alpha = 0.5f), Offset(sx, top), Offset(sx, h - bottom), 1.dp.toPx())
            drawCircle(GoldMain, radius = 5.dp.toPx(), center = Offset(sx, sy))
            val t = tm.measure(
                "${Fmt.day(sp.day)} · ${Fmt.perKg(sp.value, unit)}",
                TextStyle(color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            )
            val bw = t.size.width + 14.dp.toPx()
            val bh = t.size.height + 8.dp.toPx()
            val bx = (sx - bw / 2f).coerceIn(left, w - right - bw)
            val by = (sy - bh - 10.dp.toPx()).coerceAtLeast(0f)
            drawRoundRect(Brush.horizontalGradient(GoldColors), Offset(bx, by), Size(bw, bh), CornerRadius(8.dp.toPx()))
            drawText(t, topLeft = Offset(bx + 7.dp.toPx(), by + 4.dp.toPx()))
        }
    }
}

private fun DrawScope.label(tm: TextMeasurer, text: String, at: Offset, style: TextStyle) {
    drawText(tm.measure(text, style), topLeft = at)
}

/** Tiny trend line for watchlist cards. */
@Composable
fun Sparkline(series: List<DayPrice>, fromDay: Long, toDay: Long, width: Dp = 64.dp, height: Dp = 26.dp) {
    Canvas(modifier = Modifier.size(width, height)) {
        if (series.isEmpty()) {
            drawLine(GoldDark.copy(alpha = 0.25f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)))
            return@Canvas
        }
        val lo = series.minOf { it.value }
        val hi = series.maxOf { it.value }.let { if (it - lo < 0.01) lo + 1 else it }
        val span = (toDay - fromDay).coerceAtLeast(1L).toFloat()
        val pad = 3.dp.toPx()
        fun x(d: Long) = pad + ((d - fromDay) / span) * (size.width - 2 * pad)
        fun y(v: Double) = (pad + (1 - (v - lo) / (hi - lo)) * (size.height - 2 * pad)).toFloat()
        val brush = Brush.horizontalGradient(GoldColors)
        for (run in runs(series)) {
            if (run.size == 1) {
                drawCircle(brush, 1.6.dp.toPx(), Offset(x(run[0].day), y(run[0].value)))
                continue
            }
            val p = Path().apply {
                moveTo(x(run.first().day), y(run.first().value))
                run.drop(1).forEach { lineTo(x(it.day), y(it.value)) }
            }
            drawPath(p, brush, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val last = series.last()
        drawCircle(GoldLight, 2.4.dp.toPx(), Offset(x(last.day), y(last.value)))
    }
}
