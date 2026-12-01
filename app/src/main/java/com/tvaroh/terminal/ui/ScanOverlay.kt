package com.tvaroh.terminal.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvaroh.terminal.data.ScanProgress

/** Full-screen scan progress in the QuickPush transfer-screen style. Triple-tap cancels. */
@Composable
fun ScanOverlay(scan: ScanProgress, city: String, onCancel: () -> Unit) {
    val done = !scan.running
    val pct = when {
        done -> 100
        scan.total <= 0 -> 0
        else -> (scan.step * 100 / scan.total).coerceIn(0, 99)
    }
    val progress by animateFloatAsState(pct / 100f, tween(250), label = "scanProgress")
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .pointerInput(Unit) {
                var taps = 0
                var last = 0L
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val now = SystemClock.uptimeMillis()
                    taps = if (now - last <= 500L) taps + 1 else 1
                    last = now
                    if (taps >= 3) { taps = 0; onCancel() }
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CyclingLoader(Modifier.size(200.dp))
            Text(
                text = if (done) "DONE" else "$pct%",
                style = TextStyle(brush = Brush.linearGradient(GoldColors), fontSize = 64.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(top = 24.dp)
            )
            val primary = if (done) {
                when {
                    scan.error == "Cancelled" -> "CANCELLED"
                    scan.newDeals > 0 -> "${scan.newDeals} NEW DEAL" + (if (scan.newDeals > 1) "S" else "")
                    else -> "NO NEW DEALS"
                }
            } else "SCANNING   ·   ${city.uppercase()}   ·   ${minOf(scan.step + 1, scan.total)}/${scan.total}"
            Text(
                text = primary,
                style = TextStyle(brush = Brush.linearGradient(GoldColors), fontSize = 13.sp, fontWeight = FontWeight.Light, letterSpacing = 1.6.sp, textAlign = TextAlign.Center),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 18.dp)
            )
            Text(
                text = if (done) "kupi.cz" else scan.label,
                color = GoldLight.copy(alpha = 0.78f), fontSize = 12.sp, fontWeight = FontWeight.Light, letterSpacing = 0.8.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
            Box(
                modifier = Modifier
                    .padding(top = 14.dp)
                    .fillMaxWidth()
                    .height(24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF1A1505))
                    .border(1.dp, GoldDark.copy(alpha = 0.5f), RoundedCornerShape(50))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(GoldColors))
                )
            }
        }
        if (!done) {
            Text(
                "Triple-tap to cancel",
                color = TextDim, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp)
            )
        }
    }
}
