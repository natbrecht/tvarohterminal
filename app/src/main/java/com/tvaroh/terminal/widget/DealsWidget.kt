package com.tvaroh.terminal.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.tvaroh.terminal.MainActivity
import com.tvaroh.terminal.R
import com.tvaroh.terminal.data.AppState
import com.tvaroh.terminal.data.DealView
import com.tvaroh.terminal.data.Fmt
import com.tvaroh.terminal.data.KupiHistory
import com.tvaroh.terminal.data.Metrics
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.ScanProgress
import com.tvaroh.terminal.data.Settings
import com.tvaroh.terminal.data.WatchItem
import com.tvaroh.terminal.data.todayEpochDay
import com.tvaroh.terminal.work.Scheduler

private fun c(color: Long): ColorProvider = ColorProvider(day = Color(color), night = Color(color))

private val WGold = c(0xFFFFD700)
private val WGoldLight = c(0xFFFFF3B0)
private val WGoldDeep = c(0xFFE6B422)
private val WCream = c(0xFFFFF9E6)
private val WMuted = c(0xFFA69363)
private val WDim = c(0xFF6B5D3B)
private val WInk = c(0xFF0A0700)

/** One widget row: an item with its best live deal (or next upcoming one). */
private data class WRow(
    val item: WatchItem,
    val best: DealView?,
    val next: DealView?,
    val liveCount: Int,
)

private fun buildRows(state: AppState, hist: Map<String, KupiHistory>, s: Settings): List<WRow> {
    val today = todayEpochDay()
    return state.items.map { item ->
        val (live, upcoming) = Metrics.itemDeals(state, hist, item, s, today)
        WRow(item, Metrics.best(live), upcoming.minByOrNull { it.deal.validFrom ?: Long.MAX_VALUE }, live.size)
    }.sortedWith(
        compareBy<WRow> {
            when {
                it.best != null && it.best.hasCaps && it.best.underCaps -> 0
                it.best != null -> 1
                it.next != null -> 2
                else -> 3
            }
        }.thenBy { it.item.createdAt }
    )
}

class DealsWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Repo.init(context)
        Prefs.init(context)
        provideContent {
            val state by Repo.state.collectAsState()
            val hist by Repo.kupiHistory.collectAsState()
            val scan by Repo.scan.collectAsState()
            val settings by Prefs.settings.collectAsState()
            Body(state, hist, scan, settings)
        }
    }

    companion object {
        suspend fun refreshAll(context: Context) {
            DealsWidget().updateAll(context)
        }
    }
}

class DealsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DealsWidget()
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.scan.value = ScanProgress(running = true, manual = false, label = "queued")
        Scheduler.scanSoon(context)
    }
}

private fun openIntent(context: Context, itemId: String?): Intent =
    Intent(context, MainActivity::class.java)
        .setData(Uri.parse("tvaroh://widget/" + (itemId ?: "home")))
        .apply { if (itemId != null) putExtra(MainActivity.EXTRA_ITEM, itemId) }
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

@Composable
private fun Body(state: AppState, hist: Map<String, KupiHistory>, scan: ScanProgress, settings: Settings) {
    val context = LocalContext.current
    val size = LocalSize.current
    val compact = size.height < 150.dp
    val narrow = size.width < 230.dp
    val rows = buildRows(state, hist, settings)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        // ---------- header ----------
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(openIntent(context, null)))
            ) {
                Text(
                    text = if (narrow) "TVAROH" else "TVAROH TERMINAL",
                    style = TextStyle(color = WGold, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                val status = when {
                    scan.running -> "Scanning…"
                    state.lastScan > 0 -> "${settings.cityName} · ${Fmt.time(state.lastScan)}"
                    else -> settings.cityName
                }
                Text(text = status, style = TextStyle(color = WMuted, fontSize = 10.sp), maxLines = 1)
            }
            Box(
                modifier = GlanceModifier
                    .background(ImageProvider(R.drawable.widget_pill))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .clickable(actionRunCallback<RefreshAction>()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (scan.running) "…" else "↻",
                    style = TextStyle(color = WGoldLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
        Spacer(GlanceModifier.height(8.dp))

        if (rows.isEmpty()) {
            Box(
                modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity(openIntent(context, null))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tap to follow your first item",
                    style = TextStyle(color = WMuted, fontSize = 12.sp)
                )
            }
            return@Column
        }

        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            items(rows, itemId = { it.item.id.hashCode().toLong() }) { row ->
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    WidgetRow(row, compact, narrow)
                    Spacer(GlanceModifier.height(5.dp))
                }
            }
        }
    }
}

@Composable
private fun WidgetRow(row: WRow, compact: Boolean, narrow: Boolean) {
    val context = LocalContext.current
    val best = row.best
    val hot = best != null && best.hasCaps && best.underCaps
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(ImageProvider(if (hot) R.drawable.widget_row_hot else R.drawable.widget_row))
            .padding(horizontal = 10.dp, vertical = if (compact) 6.dp else 8.dp)
            .clickable(actionStartActivity(openIntent(context, row.item.id))),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = row.item.title,
                style = TextStyle(color = if (hot) WGoldLight else WCream, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            if (!compact) {
                val sub = when {
                    best != null -> buildList {
                        add(best.deal.shop)
                        best.deal.perKg?.let { add(Fmt.perKg(it, best.massUnit)) }
                        if (!narrow) best.kcPerProtein?.let { add(Fmt.kcPerProteinShort(it)) }
                        add(Fmt.validity(best.deal))
                    }.joinToString(" · ")
                    row.next != null -> "next: ${row.next.deal.shop} ${Fmt.validity(row.next.deal)}"
                    else -> "no deal right now"
                }
                Text(
                    text = sub,
                    style = TextStyle(color = if (best != null) WMuted else WDim, fontSize = 10.sp),
                    maxLines = 1
                )
            }
        }
        Spacer(GlanceModifier.width(8.dp))
        if (best != null) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = Fmt.kc(best.deal.price),
                    style = TextStyle(color = WGold, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                if (!compact) {
                    val tag = when {
                        best.isLow -> "LOW"
                        best.deal.discountPct != null -> "−${best.deal.discountPct} %"
                        row.liveCount > 1 -> "${row.liveCount} deals"
                        else -> ""
                    }
                    if (tag.isNotEmpty()) {
                        if (best.isLow) {
                            Box(
                                modifier = GlanceModifier
                                    .background(ImageProvider(R.drawable.widget_gold_pill))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(text = tag, style = TextStyle(color = WInk, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                            }
                        } else {
                            Text(text = tag, style = TextStyle(color = WGoldDeep, fontSize = 10.sp, fontWeight = FontWeight.Medium))
                        }
                    }
                }
            }
        } else if (row.next != null) {
            Text(
                text = "SOON",
                style = TextStyle(color = WGoldDeep, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}
