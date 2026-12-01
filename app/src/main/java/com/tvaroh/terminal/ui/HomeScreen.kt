package com.tvaroh.terminal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvaroh.terminal.data.AppState
import com.tvaroh.terminal.data.DealView
import com.tvaroh.terminal.data.Fmt
import com.tvaroh.terminal.data.KupiHistory
import com.tvaroh.terminal.data.Metrics
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.Settings
import com.tvaroh.terminal.data.WatchItem
import com.tvaroh.terminal.data.todayEpochDay
import com.tvaroh.terminal.kupi.Matcher
import com.tvaroh.terminal.work.Scanner
import com.tvaroh.terminal.work.Scheduler

enum class HomeTab { WATCH, DEALS, UPCOMING }

private enum class WatchOrder(val label: String) { ADDED("Added"), BEST("Best deal"), NAME("A–Z") }

val Presets = listOf(
    "Odtučněný tvaroh", "Polotučný tvaroh", "Skyr", "Šunka", "Párky", "Kuřecí prsa",
    "Cottage", "Řecký jogurt", "Vejce", "Tuňák", "Mozzarella light", "Protein pudink", "Krůtí šunka", "Eidam 30%",
)

data class ItemRow(
    val item: WatchItem,
    val live: List<DealView>,
    val upcoming: List<DealView>,
    val best: DealView?,
    val next: DealView?,
    val spark: List<com.tvaroh.terminal.data.DayPrice>,
)

fun buildItemRows(state: AppState, hist: Map<String, KupiHistory>, s: Settings): List<ItemRow> {
    val today = todayEpochDay()
    return state.items.map { item ->
        val (live, upcoming) = Metrics.itemDeals(state, hist, item, s, today)
        ItemRow(
            item = item,
            live = Metrics.sort(live, s.sort),
            upcoming = upcoming.sortedBy { it.deal.validFrom ?: Long.MAX_VALUE },
            best = Metrics.best(live),
            next = upcoming.minByOrNull { it.deal.validFrom ?: Long.MAX_VALUE },
            spark = Metrics.itemSeries(state, hist, item, 30, today),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    onOpenItem: (String) -> Unit,
    onAddItem: (String?) -> Unit,
    onOpenDeal: (DealView) -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val state by Repo.state.collectAsState()
    val hist by Repo.kupiHistory.collectAsState()
    val scan by Repo.scan.collectAsState()
    val settings by Prefs.settings.collectAsState()

    var tab by rememberSaveable { mutableStateOf(HomeTab.WATCH) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var itemFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var underCapsOnly by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(WatchOrder.ADDED) }

    val rows = remember(state, hist, settings) { buildItemRows(state, hist, settings) }
    val q = Matcher.normalize(search.trim())
    fun matchesSearch(text: String) = q.isEmpty() || Matcher.normalize(text).contains(q)

    val watchRows = remember(rows, order, q) {
        val r = rows.filter { matchesSearch(it.item.title + " " + it.item.query) }
        when (order) {
            WatchOrder.ADDED -> r.sortedBy { it.item.createdAt }
            WatchOrder.NAME -> r.sortedBy { Matcher.normalize(it.item.title) }
            WatchOrder.BEST -> r.sortedWith(compareBy<ItemRow> {
                when {
                    it.best?.let { b -> b.hasCaps && b.underCaps } == true -> 0
                    it.best != null -> 1
                    it.next != null -> 2
                    else -> 3
                }
            }.thenBy { it.best?.deal?.discountPct?.let { p -> -p } ?: 0 })
        }
    }

    fun dealFilter(v: DealView) =
        (itemFilter == null || v.item.id == itemFilter) &&
            (!underCapsOnly || (v.hasCaps && v.underCaps)) &&
            (matchesSearch(v.name) || matchesSearch(v.deal.shop) || matchesSearch(v.item.title))

    val liveAll = remember(rows, settings.sort, itemFilter, underCapsOnly, q) {
        Metrics.sort(rows.flatMap { it.live }.distinctBy { it.deal.id }.filter(::dealFilter), settings.sort)
    }
    val upcomingAll = remember(rows, settings.sort, itemFilter, underCapsOnly, q) {
        rows.flatMap { it.upcoming }.distinctBy { it.deal.id }.filter(::dealFilter)
            .sortedWith(compareBy<DealView> { it.deal.validFrom ?: Long.MAX_VALUE }.thenBy { it.deal.perKg ?: Double.MAX_VALUE })
    }
    val liveCount = rows.flatMap { it.live }.distinctBy { it.deal.id }.size
    val upcomingCount = rows.flatMap { it.upcoming }.distinctBy { it.deal.id }.size
    val underCount = rows.flatMap { it.live + it.upcoming }.distinctBy { it.deal.id }.count { it.hasCaps && it.underCaps }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AmbientGlow()

        Column(modifier = Modifier.fillMaxSize()) {
            // ---------- Header ----------
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).clickable(onClick = onSettings).padding(end = 6.dp)) {
                    GoldText("TVAROH TERMINAL", size = 20.sp, spacing = 2.sp)
                    StatusLine(state, scan, settings)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    TopButton(if (searchOpen) "Close" else "Search", active = searchOpen) {
                        searchOpen = !searchOpen
                        if (!searchOpen) search = ""
                    }
                    TopButton(if (scan.running) "…" else "Scan", active = scan.running) {
                        if (!scan.running && state.items.isNotEmpty()) Scanner.launch(context, manual = true)
                    }
                }
            }

            AnimatedVisibility(visible = searchOpen, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardSurface)
                        .border(1.dp, GoldDeep.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (search.isEmpty()) Text("Filter items, products or shops…", color = TextDim, fontSize = 14.sp)
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = TextStyle(color = TextCream, fontSize = 14.sp),
                        cursorBrush = SolidColor(GoldMain),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // ---------- Tabs ----------
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HubTab("Watchlist · ${state.items.size}", tab == HomeTab.WATCH) { tab = HomeTab.WATCH }
                HubTab("Deals · $liveCount", tab == HomeTab.DEALS) { tab = HomeTab.DEALS }
                HubTab("Upcoming · $upcomingCount", tab == HomeTab.UPCOMING) { tab = HomeTab.UPCOMING }
            }

            // ---------- Sort / filter row ----------
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tab == HomeTab.WATCH) {
                    Chip("⇅ ${order.label}") { order = WatchOrder.entries[(order.ordinal + 1) % WatchOrder.entries.size] }
                } else {
                    if (tab == HomeTab.DEALS) Chip("⇅ ${settings.sort.label}") { Prefs.update { it.copy(sort = it.sort.next()) } }
                    Chip("Under caps", active = underCapsOnly) { underCapsOnly = !underCapsOnly }
                    Chip("All items", active = itemFilter == null) { itemFilter = null }
                    state.items.forEach { item ->
                        Chip(item.title, active = itemFilter == item.id) { itemFilter = if (itemFilter == item.id) null else item.id }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    HomeTab.WATCH -> {
                        if (state.items.isEmpty()) {
                            EmptyWatchlist(onAddItem)
                        } else if (watchRows.isEmpty()) {
                            EmptyHint("No matches", "Nothing in your watchlist matches \"$search\"")
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 140.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(watchRows, key = { it.item.id }) { row ->
                                    WatchCard(row, state.lastScan > 0 && row.item.seeded) { onOpenItem(row.item.id) }
                                }
                            }
                        }
                    }
                    HomeTab.DEALS -> {
                        if (liveAll.isEmpty()) {
                            EmptyHint(
                                if (state.items.isEmpty()) "Nothing followed yet" else "No live deals",
                                if (state.items.isEmpty()) "Follow an item to start tracking prices" else "None of your items is on sale right now${if (underCapsOnly) " under your caps" else ""}"
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 140.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(liveAll, key = { it.deal.id + it.item.id }) { v -> DealCard(v, showItem = itemFilter == null) { onOpenDeal(v) } }
                            }
                        }
                    }
                    HomeTab.UPCOMING -> {
                        if (upcomingAll.isEmpty()) {
                            EmptyHint("No upcoming deals", "kupi.cz lists next week's leaflets as soon as they're published — usually a few days ahead")
                        } else {
                            val groups = upcomingAll.groupBy { it.deal.validFrom ?: 0L }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 140.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                groups.forEach { (day, list) ->
                                    item(key = "h$day") {
                                        Text(
                                            if (day > 0) "Starts " + Fmt.dayLong(day) else "Soon",
                                            color = GoldMain, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp)
                                        )
                                    }
                                    items(list, key = { it.deal.id + it.item.id }) { v -> DealCard(v, showItem = itemFilter == null) { onOpenDeal(v) } }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---------- Floating gold dock ----------
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, BgObsidian.copy(alpha = 0.92f), BgObsidian)))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(DockSurface)
                    .border(1.dp, GoldHorizontal, RoundedCornerShape(22.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        if (state.items.isEmpty()) "Watchlist empty" else "${state.items.size} followed  ·  $liveCount live",
                        color = TextCream, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        when {
                            underCount > 0 -> "$underCount under your caps"
                            upcomingCount > 0 -> "$upcomingCount upcoming in leaflets"
                            else -> "Scans ${settings.scanHours.joinToString(" & ") { "%02d:00".format(it) }}" + if (settings.everyOtherDay) " every 2nd day" else ""
                        },
                        color = GoldDeep, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                GoldButton("+ FOLLOW") { onAddItem(null) }
            }
        }
    }
}

@Composable
private fun StatusLine(state: AppState, scan: com.tvaroh.terminal.data.ScanProgress, s: Settings) {
    val (dot, text) = when {
        scan.running -> GoldMain to (if (scan.total > 0) "Scanning ${minOf(scan.step + 1, scan.total)}/${scan.total} · ${scan.label}" else "Scanning…")
        state.lastScan == 0L -> TextMuted to "${s.cityName} · not scanned yet"
        state.lastError != null -> TextDim to "${s.cityName} · ${Fmt.time(state.lastScan)} · some searches failed"
        else -> {
            val next = Scheduler.nextSlot(s)?.let { " · next ${Fmt.time(it).removePrefix("yesterday ")}" } ?: ""
            GoldDeep to "${s.cityName} · scanned ${Fmt.time(state.lastScan)}$next"
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 2.dp)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Text("$text  ⚙", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WatchCard(row: ItemRow, scanned: Boolean, onClick: () -> Unit) {
    val best = row.best
    val hot = best != null && best.hasCaps && best.underCaps
    val today = todayEpochDay()
    GoldCard(highlighted = hot, onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProductThumb((best ?: row.next)?.product?.imageUrl, 50.dp, highlighted = hot)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        row.item.title,
                        color = if (hot) GoldLight else TextCream,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!row.item.notify) Badge("MUTED", BadgeStyle.DIM)
                    if (best?.isLow == true) Badge("LOW", BadgeStyle.GOLD)
                }
                Spacer(Modifier.height(2.dp))
                when {
                    best != null -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GoldText(Fmt.kc(best.deal.price), size = 15.sp, weight = FontWeight.Bold)
                            Text(
                                "  ${best.deal.shop}" + (best.deal.discountPct?.let { "  −$it %" } ?: ""),
                                color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            Fmt.validity(best.deal, today) + if (row.live.size > 1) "  ·  ${row.live.size} deals" else "",
                            color = TextDim, fontSize = 11.sp, maxLines = 1
                        )
                    }
                    row.next != null -> {
                        Text(
                            "Next: ${row.next.deal.shop} ${Fmt.kc(row.next.deal.price)}",
                            color = GoldDeep, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(Fmt.validity(row.next.deal, today), color = TextDim, fontSize = 11.sp, maxLines = 1)
                    }
                    !scanned -> Text("Waiting for first scan…", color = TextDim, fontSize = 12.sp)
                    else -> Text("No deal right now", color = TextDim, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Sparkline(row.spark, today - 30, today)
                if (row.upcoming.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Badge("+${row.upcoming.size} SOON", BadgeStyle.OUTLINE)
                }
            }
        }
        if (best != null) MetricsRow(best, Modifier.padding(top = 9.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyWatchlist(onAddItem: (String?) -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .padding(top = 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(CardSurface)
                .border(1.dp, GoldBrush, RoundedCornerShape(24.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GoldText("Follow your first item", size = 21.sp, weight = FontWeight.Bold)
            Text(
                "Tvaroh Terminal checks kupi.cz leaflets around your city twice a day and pings you when something you follow goes on sale — with price per kg and protein value for every deal.",
                color = TextMuted, fontSize = 14.sp
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Presets.take(8).forEach { p -> Chip(p) { onAddItem(p) } }
            }
            GoldButton("FOLLOW AN ITEM", modifier = Modifier.fillMaxWidth()) { onAddItem(null) }
        }
    }
}

@Composable
fun EmptyHint(title: String, sub: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = TextMuted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
