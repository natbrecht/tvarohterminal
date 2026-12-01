package com.tvaroh.terminal.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

// ---------- Palette (identical to QuickPush) ----------
val GoldLight = Color(0xFFFFF3B0)
val GoldMain = Color(0xFFFFD700)
val GoldDeep = Color(0xFFE6B422)
val GoldDark = Color(0xFFB8860B)
val GoldColors = listOf(GoldLight, GoldMain, GoldDeep, GoldDark)

val BgObsidian = Color(0xFF000000)
val CardSurface = Color(0xFF0C0A05)
val CardSelected = Color(0xFF1E1707)
val PillSurface = Color(0xFF141007)
val ActiveSurface = Color(0xFF2B2109)
val DockSurface = Color(0xFF120E05)
val TextCream = Color(0xFFFFF9E6)
val TextMuted = Color(0xFFA69363)
val TextDim = Color(0xFF6B5D3B)
val Ink = Color(0xFF0A0700)

val GoldBrush: Brush get() = Brush.linearGradient(GoldColors)
val GoldHorizontal: Brush get() = Brush.horizontalGradient(GoldColors)

@Composable
fun GoldText(
    text: String,
    size: TextUnit = 22.sp,
    weight: FontWeight = FontWeight.ExtraBold,
    spacing: TextUnit = 0.sp,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    align: TextAlign? = null,
) {
    Text(
        text = text,
        style = TextStyle(brush = GoldBrush, fontSize = size, fontWeight = weight, letterSpacing = spacing, textAlign = align ?: TextAlign.Unspecified),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        softWrap = maxLines > 1,
        modifier = modifier
    )
}

/** Subtle radial gold glow behind the header. */
@Composable
fun AmbientGlow(height: Dp = 220.dp) {
    Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(GoldDark.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(size.width * 0.5f, 0f),
                radius = size.width * 0.85f
            ),
            radius = size.width * 0.85f,
            center = Offset(size.width * 0.5f, 0f)
        )
    }
}

@Composable
fun TopButton(text: String, active: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) ActiveSurface else PillSurface, tween(150), label = "topBtnBg")
    val borderColor by animateColorAsState(if (active) GoldMain else GoldDark.copy(alpha = 0.45f), tween(150), label = "topBtnBorder")
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(if (active) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) GoldLight else TextCream,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun Chip(text: String, active: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) ActiveSurface else PillSurface, tween(150), label = "chipBg")
    val borderColor by animateColorAsState(if (active) GoldMain else GoldDark.copy(alpha = 0.35f), tween(150), label = "chipBorder")
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) GoldLight else TextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Big tab pill (QuickPush "quick jump hub" style). */
@Composable
fun HubTab(text: String, active: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) Color(0xFF261D07) else Color(0xFF0E0B05), tween(150), label = "hubBg")
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                width = 1.dp,
                brush = if (active) GoldHorizontal else SolidColor(GoldDark.copy(alpha = 0.25f)),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            color = if (active) GoldLight else TextMuted,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun GoldButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) GoldHorizontal else SolidColor(Color(0xFF2A2310)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) Ink else TextDim,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (danger) ActiveSurface else Color(0xFF1F190B))
            .border(1.dp, if (danger) GoldMain else GoldDark.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (danger) GoldLight else TextMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GoldCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    radius: Dp = 16.dp,
    padding: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    var m = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(if (highlighted) CardSelected else CardSurface)
        .border(
            width = if (highlighted) 1.5.dp else 1.dp,
            brush = if (highlighted) GoldHorizontal else SolidColor(GoldDark.copy(alpha = 0.22f)),
            shape = shape
        )
    if (onClick != null || onLongClick != null) {
        m = m.combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)
    }
    Column(modifier = m.padding(padding), content = content)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = GoldMain, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, color = TextMuted, fontSize = 12.sp, modifier = modifier)
}

@Composable
fun ToggleRow(label: String, checked: Boolean, sub: String? = null, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (checked) Color(0xFF1B1507) else Color(0xFF060502))
            .border(1.dp, if (checked) GoldDeep.copy(alpha = 0.55f) else GoldDark.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
            .clickable { onToggle(!checked) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = if (checked) TextCream else TextMuted, fontSize = 13.sp)
            if (sub != null) Text(sub, color = TextDim, fontSize = 11.sp)
        }
        Text(
            text = if (checked) "ON" else "OFF",
            color = if (checked) GoldMain else TextDim,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
fun Field(
    label: String?,
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    big: Boolean = false,
    onChange: (String) -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label != null) Text(label, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BgObsidian)
                .border(1.dp, GoldDeep.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = if (big) 14.dp else 12.dp)
        ) {
            val fs = if (big) 17.sp else 14.sp
            if (value.isEmpty()) Text(hint, color = TextDim, fontSize = fs, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = TextCream, fontSize = fs),
                cursorBrush = SolidColor(GoldMain),
                keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

enum class BadgeStyle { GOLD, OUTLINE, DIM }

@Composable
fun Badge(text: String, style: BadgeStyle = BadgeStyle.OUTLINE) {
    val shape = RoundedCornerShape(6.dp)
    val m = when (style) {
        BadgeStyle.GOLD -> Modifier.clip(shape).background(GoldHorizontal)
        BadgeStyle.OUTLINE -> Modifier.clip(shape).background(Color(0xFF1A1407)).border(1.dp, GoldDeep.copy(alpha = 0.7f), shape)
        BadgeStyle.DIM -> Modifier.clip(shape).background(Color(0xFF0E0B05)).border(1.dp, GoldDark.copy(alpha = 0.3f), shape)
    }
    Box(modifier = m.padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(
            text = text,
            color = when (style) {
                BadgeStyle.GOLD -> Ink
                BadgeStyle.OUTLINE -> GoldLight
                BadgeStyle.DIM -> TextMuted
            },
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Small metric pill like "51.6 Kč/kg" or "0.43 Kč/g protein". */
@Composable
fun Metric(text: String, strong: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (strong) Color(0xFF221A08) else PillSurface)
            .border(1.dp, if (strong) GoldDeep.copy(alpha = 0.6f) else GoldDark.copy(alpha = 0.25f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text,
            color = if (strong) GoldLight else TextMuted,
            fontSize = 11.sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** QuickPush's dual-arc gold spinner. */
@Composable
fun Spinner(size: Dp = 28.dp) {
    val inf = rememberInfiniteTransition(label = "spin")
    val phase by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    Canvas(modifier = Modifier.size(size)) {
        val sw = size.toPx() * 0.1f
        val brush = Brush.linearGradient(GoldColors)
        drawCircle(color = GoldDark.copy(alpha = 0.2f), style = Stroke(width = sw))
        val sweep = 95f + 45f * sin(phase * 2f * PI.toFloat())
        drawArc(brush = brush, startAngle = phase * 360f, sweepAngle = sweep, useCenter = false, style = Stroke(width = sw, cap = StrokeCap.Round))
        drawArc(
            brush = brush, startAngle = phase * 360f + 180f, sweepAngle = sweep * 0.75f, useCenter = false,
            alpha = 0.75f, style = Stroke(width = sw * 0.85f, cap = StrokeCap.Round)
        )
    }
}

/** Horizontal row helper with standard spacing. */
@Composable
fun SpacedRow(
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically, content = content)
}
