package com.tvaroh.terminal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvaroh.terminal.data.DealView
import com.tvaroh.terminal.data.Fmt
import com.tvaroh.terminal.data.Metrics
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Product
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.todayEpochDay
import com.tvaroh.terminal.work.Scanner
import kotlinx.coroutines.launch

@Composable
fun ItemDetailScreen(
    itemId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenDeal: (DealView) -> Unit,
    onOpenProduct: (String, String) -> Unit,
) {
    val state by Repo.state.collectAsState()
    val hist by Repo.kupiHistory.collectAsState()
    val settings by Prefs.settings.collectAsState()
    val scan by Repo.scan.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val item = state.items.firstOrNull { it.id == itemId }
    var range by rememberSaveable { mutableIntStateOf(settings.historyDays) }
    var loadingHistory by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    LaunchedEffect(itemId, state.matched[itemId]?.size) {
        loadingHistory = true
        runCatching { Scanner.ensureHistory(itemId) }
        loadingHistory = false
    }

    if (item == null) {
        Box(Modifier.fillMaxSize().background(BgObsidian), contentAlignment = Alignment.Center) {
            Text("Item removed", color = TextMuted)
        }
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val today = todayEpochDay()
    val (liveRaw, upcoming) = remember(state, hist, settings) { Metrics.itemDeals(state, hist, item, settings, today) }
    val live = remember(liveRaw, settings.sort) { Metrics.sort(liveRaw, settings.sort) }
    val series = remember(state, hist, item, range) { Metrics.itemSeries(state, hist, item, range, today) }
    val seriesLong = remember(state, hist, item, settings.historyDays) { Metrics.itemSeries(state, hist, item, settings.historyDays, today) }
    val best = Metrics.best(liveRaw)
    val low = seriesLong.minByOrNull { it.value }
    val avg = if (seriesLong.isNotEmpty()) seriesLong.map { it.value }.average() else null
    val products: List<Product> = state.matched[item.id].orEmpty().mapNotNull { state.products[it] }
    val unit = best?.massUnit ?: "kg"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AmbientGlow(170.dp)
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(item.title.uppercase(), "kupi: \"${item.query}\" · ${if (item.matchMode.name == "SMART") "smart match" else "loose match"}", onBack) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    TopButton(if (item.notify) "Mute" else "Unmute", active = !item.notify) {
                        scope.launch { Repo.setItemNotify(item.id, !item.notify) }
                    }
                    TopButton("Edit", onClick = onEdit)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // ---------- stats ----------
                item(key = "stats") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        StatTile(
                            "Best now",
                            best?.let { Fmt.kc(it.deal.price) } ?: "—",
                            best?.deal?.perKg?.let { Fmt.perKg(it, unit) } ?: best?.deal?.shop ?: "no live deal",
                            Modifier.weight(1f), hot = best?.let { it.hasCaps && it.underCaps } == true
                        )
                        StatTile(
                            "${settings.historyDays}-day low",
                            low?.let { Fmt.perKg(it.value, unit) } ?: "—",
                            low?.let { Fmt.day(it.day) } ?: "no history",
                            Modifier.weight(1f)
                        )
                        StatTile(
                            "Your cap",
                            item.maxPerKg?.let { Fmt.perKg(it, unit) } ?: item.maxPrice?.let { Fmt.kcShort(it) }
                                ?: item.maxPerProtein?.let { Fmt.kcPerProteinShort(it) } ?: "any deal",
                            avg?.let { "avg deal " + Fmt.perKg(it, unit) } ?: "",
                            Modifier.weight(1f)
                        )
                    }
                }
                // ---------- protein value ----------
                if (best != null && (best.kcPerProtein != null || best.kcalPerProtein != null)) {
                    item(key = "macros") {
                        GoldCard(padding = 12.dp) {
                            Text("Protein value at best price", color = GoldMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                best.kcPerProtein?.let { BigMetric(String.format(java.util.Locale.US, "%.2f", it), "Kč / g protein") }
                                best.kcalPerProtein?.let { BigMetric(String.format(java.util.Locale.US, "%.1f", it), "kcal / 1 g protein") }
                                best.protein100?.let { BigMetric(Fmt.num(it), "g protein / 100 g") }
                            }
                            if (!best.macrosFromKupi) Hint("Using your fallback macros", Modifier.padding(top = 6.dp))
                        }
                    }
                }
                // ---------- chart ----------
                item(key = "chart") {
                    GoldCard(padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Lowest deal price · Kč/$unit", color = GoldMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("kupi.cz history + your scans", color = TextDim, fontSize = 11.sp)
                            }
                            if (loadingHistory) Spinner(16.dp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                            listOf(30, 90, 180).forEach { d -> Chip("${d}d", active = range == d) { range = d } }
                        }
                        PriceChart(series, today - range, today, unit, cap = item.maxPerKg)
                    }
                }
                // ---------- live deals ----------
                item(key = "liveH") {
                    SectionHeader("Live deals · ${live.size}", if (live.isNotEmpty()) "⇅ ${settings.sort.label}" else null) {
                        Prefs.update { it.copy(sort = it.sort.next()) }
                    }
                }
                if (live.isEmpty()) item(key = "liveE") {
                    if (!item.seeded && !scan.running && scan.finishedAt > item.createdAt) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                            Hint("First scan didn't finish (offline?).", Modifier.weight(1f))
                            Chip("Retry") { Scanner.launch(context, manual = false, notify = false, onlyItemId = item.id) }
                        }
                    } else if (!item.seeded) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                            Spinner(16.dp)
                            Spacer(Modifier.width(10.dp))
                            Hint("Scanning kupi.cz for the first time…")
                        }
                    } else {
                        Hint("Nothing on sale right now.", Modifier.padding(start = 4.dp))
                    }
                }
                items(live, key = { "l" + it.deal.id }) { v -> DealCard(v, showItem = false) { onOpenDeal(v) } }

                // ---------- upcoming ----------
                if (upcoming.isNotEmpty()) {
                    item(key = "upH") { SectionHeader("Upcoming · ${upcoming.size}", null) {} }
                    items(upcoming.sortedBy { it.deal.validFrom ?: Long.MAX_VALUE }, key = { "u" + it.deal.id }) { v ->
                        DealCard(v, showItem = false) { onOpenDeal(v) }
                    }
                }

                // ---------- products ----------
                item(key = "prodH") { SectionHeader("Tracked products · ${products.count { it.id !in item.excludedProducts }}/${products.size}", null) {} }
                items(products, key = { "p" + it.id }) { p ->
                    ProductRow(p, item.excludedProducts.contains(p.id), item, onClick = { onOpenProduct(item.id, p.id) }) {
                        scope.launch { Repo.toggleProductExcluded(item.id, p.id) }
                    }
                }
                if (products.isEmpty()) item(key = "prodE") { Hint("No matching products yet — run a scan.", Modifier.padding(start = 4.dp)) }
            }
        }
    }
}

@Composable
fun StatTile(title: String, value: String, sub: String, modifier: Modifier = Modifier, hot: Boolean = false) {
    GoldCard(modifier = modifier, highlighted = hot, padding = 10.dp, radius = 14.dp) {
        Text(title, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        GoldText(value, size = 15.sp, weight = FontWeight.Bold)
        Text(sub, color = TextDim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BigMetric(value: String, label: String) {
    Column {
        GoldText(value, size = 20.sp, weight = FontWeight.Bold)
        Text(label, color = TextMuted, fontSize = 10.sp)
    }
}

@Composable
fun SectionHeader(title: String, action: String?, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = GoldMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) Chip(action, onClick = onAction)
    }
}

@Composable
private fun ProductRow(
    p: Product,
    excluded: Boolean,
    item: com.tvaroh.terminal.data.WatchItem,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    val (kcal, protein, fromKupi) = Metrics.macros(p, item)
    GoldCard(padding = 10.dp, onClick = onClick, onLongClick = onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProductThumb(p.imageUrl, 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, color = if (excluded) TextDim else TextCream, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val macro = when {
                    protein != null && kcal != null ->
                        "${Fmt.num(kcal)} kcal · ${Fmt.num(protein)} g protein" + (Metrics.kcalPerProtein(kcal, protein)?.let { " · " + Fmt.kcalPerProteinShort(it) } ?: "") +
                            if (!fromKupi) " (yours)" else ""
                    p.nutritionFetchedAt > 0 -> "no nutrition on kupi.cz"
                    else -> "nutrition pending"
                }
                Text(listOf(p.amount, macro).filter { it.isNotBlank() }.joinToString("  ·  "), color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Chip(if (excluded) "Hidden" else "Tracked", active = !excluded, onClick = onToggle)
        }
    }
}
