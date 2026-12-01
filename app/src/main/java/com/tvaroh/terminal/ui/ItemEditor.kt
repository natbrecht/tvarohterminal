package com.tvaroh.terminal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvaroh.terminal.data.Fmt
import com.tvaroh.terminal.data.MatchMode
import com.tvaroh.terminal.data.Metrics
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Product
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.WatchItem
import com.tvaroh.terminal.data.todayEpochDay
import com.tvaroh.terminal.kupi.KupiClient
import com.tvaroh.terminal.kupi.Matcher
import com.tvaroh.terminal.kupi.SearchPage
import com.tvaroh.terminal.work.Scanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun num(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
private fun numText(v: Double?): String =
    v?.let { java.math.BigDecimal(it).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() } ?: ""

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemEditorScreen(existingId: String?, preset: String?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Repo.state.collectAsState()
    val settings by Prefs.settings.collectAsState()
    val existing = remember(existingId) { existingId?.let { id -> Repo.state.value.items.firstOrNull { it.id == id } } }

    var query by rememberSaveable { mutableStateOf(existing?.query ?: preset ?: "") }
    var label by rememberSaveable { mutableStateOf(existing?.label ?: "") }
    var mode by rememberSaveable { mutableStateOf(existing?.matchMode ?: MatchMode.SMART) }
    var exclude by rememberSaveable { mutableStateOf(existing?.excludeWords?.joinToString(", ") ?: "") }
    var maxPrice by rememberSaveable { mutableStateOf(numText(existing?.maxPrice)) }
    var maxPerKg by rememberSaveable { mutableStateOf(numText(existing?.maxPerKg)) }
    var maxPerProtein by rememberSaveable { mutableStateOf(numText(existing?.maxPerProtein)) }
    var onlyLows by rememberSaveable { mutableStateOf(existing?.onlyLows ?: false) }
    var notify by rememberSaveable { mutableStateOf(existing?.notify ?: true) }
    var kcal by rememberSaveable { mutableStateOf(numText(existing?.manualKcal)) }
    var protein by rememberSaveable { mutableStateOf(numText(existing?.manualProtein)) }
    val excludedProducts = remember { mutableStateListOf<String>().apply { addAll(existing?.excludedProducts.orEmpty()) } }
    var confirmDelete by remember { mutableStateOf(false) }

    var preview by remember { mutableStateOf<SearchPage?>(null) }
    var previewFor by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var showHidden by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    LaunchedEffect(query, settings.cityId) {
        val q = query.trim()
        if (q.length < 3) {
            preview = null; previewError = null; loading = false
            return@LaunchedEffect
        }
        delay(650)
        loading = true
        previewError = null
        try {
            preview = KupiClient(settings.cityId, settings.cityLocId).searchAll(q, maxPages = 2)
            previewFor = q
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            previewError = "Couldn't reach kupi.cz (${e.message ?: "network error"})"
        } finally {
            loading = false
        }
    }

    val excludeWords = exclude.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val draft = WatchItem(
        id = existing?.id ?: "draft",
        query = query.trim(),
        label = label.trim(),
        matchMode = mode,
        excludeWords = excludeWords,
        excludedProducts = excludedProducts.toList(),
        maxPrice = num(maxPrice),
        maxPerKg = num(maxPerKg),
        maxPerProtein = num(maxPerProtein),
        onlyLows = onlyLows,
        notify = notify,
        manualKcal = num(kcal),
        manualProtein = num(protein),
        seeded = existing?.seeded ?: false,
        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
    )

    fun save() {
        if (draft.query.isBlank()) return
        val changedMatching = existing == null || existing.query != draft.query || existing.matchMode != draft.matchMode ||
            existing.excludeWords != draft.excludeWords
        val item = draft.copy(
            id = existing?.id ?: Repo.newId(),
            seeded = if (changedMatching) false else draft.seeded,
        )
        scope.launch {
            Repo.upsertItem(item)
            // Silent first scan: records what's on sale now so only *new* deals alert later.
            Scanner.launch(context, manual = false, notify = false, onlyItemId = item.id)
            onSaved(item.id)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        AmbientGlow(160.dp)
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenHeader(if (existing == null) "FOLLOW ITEM" else "EDIT ITEM", "kupi.cz · ${settings.cityName}", onBack)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Field("What to follow (searched on kupi.cz)", query, "e.g. odtučněný tvaroh, párky striptýzky", big = true) { query = it }
                if (query.isBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Presets.forEach { p -> Chip(p) { query = p } }
                    }
                }
                Field("Display name (optional)", label, query.ifBlank { "Same as search" }) { label = it }

                SectionTitle("Matching", Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Segment("Smart", "Every word must be in the name", mode == MatchMode.SMART, Modifier.weight(1f)) { mode = MatchMode.SMART }
                    Segment("Loose", "Trust kupi.cz results", mode == MatchMode.LOOSE, Modifier.weight(1f)) { mode = MatchMode.LOOSE }
                }
                Field("Exclude words (comma separated)", exclude, "e.g. dezert, tvarohový, bio") { exclude = it }

                // ---------- live preview ----------
                PreviewSection(
                    draft = draft,
                    preview = preview?.takeIf { previewFor == query.trim() },
                    loading = loading,
                    error = previewError,
                    showHidden = showHidden,
                    onToggleHidden = { showHidden = !showHidden },
                    excluded = excludedProducts,
                    knownProducts = state.products,
                )

                SectionTitle("Alert caps (optional)", Modifier.padding(top = 4.dp))
                Hint("You're alerted for every new deal that meets all caps you set. Leave empty for any deal.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Max Kč / pack", maxPrice, "—", Modifier.weight(1f), KeyboardType.Decimal) { maxPrice = it }
                    Field("Max Kč / kg", maxPerKg, "—", Modifier.weight(1f), KeyboardType.Decimal) { maxPerKg = it }
                    Field("Max Kč / g prot.", maxPerProtein, "—", Modifier.weight(1f), KeyboardType.Decimal) { maxPerProtein = it }
                }
                ToggleRow("Notify me about this item", notify) { notify = it }
                ToggleRow("Only alert on record lows", onlyLows, sub = "Deal must match the lowest price per kg in the last ${settings.historyDays} days") { onlyLows = it }

                SectionTitle("Macros fallback (per 100 g)", Modifier.padding(top = 4.dp))
                Hint("Used for kcal/1g protein and Kč/g protein when kupi.cz has no nutrition table for a product.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("kcal", kcal, "e.g. 67", Modifier.weight(1f), KeyboardType.Decimal) { kcal = it }
                    Field("Protein g", protein, "e.g. 12", Modifier.weight(1f), KeyboardType.Decimal) { protein = it }
                }
                val kpp = Metrics.kcalPerProtein(num(kcal), num(protein))
                if (kpp != null) Hint("→ ${Fmt.kcalPerProtein(kpp)}")
                Spacer(Modifier.height(130.dp))
            }
        }

        // ---------- dock ----------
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(draft.title.ifBlank { "New item" }, color = TextCream, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val caps = listOfNotNull(
                        draft.maxPrice?.let { "≤ ${Fmt.kcShort(it)}" },
                        draft.maxPerKg?.let { "≤ ${Fmt.num(it)} Kč/kg" },
                        draft.maxPerProtein?.let { "≤ ${it} Kč/g P" },
                    )
                    Text(
                        if (caps.isEmpty()) "Alerts on any new deal" else caps.joinToString("  ·  "),
                        color = GoldDeep, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (existing != null) {
                    LaunchedEffect(confirmDelete) { if (confirmDelete) { delay(4000); confirmDelete = false } }
                    GhostButton(if (confirmDelete) "Sure?" else "Delete", danger = confirmDelete) {
                        if (!confirmDelete) confirmDelete = true else scope.launch {
                            Repo.deleteItem(existing.id)
                            onSaved("")
                        }
                    }
                }
                GoldButton(if (existing == null) "FOLLOW" else "SAVE", enabled = query.trim().length >= 2) { save() }
            }
        }
    }
}

@Composable
fun ScreenHeader(title: String, sub: String?, onBack: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(PillSurface)
                .border(1.dp, GoldDark.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) { BackChevron() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            GoldText(title, size = 19.sp, spacing = 1.6.sp)
            if (sub != null) Text(sub, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
private fun Segment(title: String, sub: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xFF261E0A) else BgObsidian)
            .border(1.dp, if (selected) GoldMain else GoldDark.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(title, color = if (selected) GoldLight else TextMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = if (selected) TextMuted else TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun PreviewSection(
    draft: WatchItem,
    preview: SearchPage?,
    loading: Boolean,
    error: String?,
    showHidden: Boolean,
    onToggleHidden: () -> Unit,
    excluded: MutableList<String>,
    knownProducts: Map<String, Product>,
) {
    val today = todayEpochDay()
    GoldCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Live preview", color = GoldMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (loading) Spinner(18.dp)
        }
        when {
            draft.query.length < 3 -> Hint("Type at least 3 letters to see what kupi.cz has.", Modifier.padding(top = 6.dp))
            error != null -> Hint(error, Modifier.padding(top = 6.dp))
            preview == null -> Hint(if (loading) "Searching kupi.cz…" else "", Modifier.padding(top = 6.dp))
            else -> {
                val matched = preview.products.filter { Matcher.matches(draft, it.name) }
                val hidden = preview.products.filterNot { Matcher.matches(draft, it.name) }
                val dealsBy = preview.deals.groupBy { it.productId }
                val included = matched.count { it.id !in excluded }
                val live = matched.filter { it.id !in excluded }.sumOf { p ->
                    dealsBy[p.id].orEmpty().count { !Metrics.isUpcoming(it, today) && !Metrics.isExpired(it, today) }
                }
                Hint(
                    "$included products tracked · $live live deals" + if (hidden.isNotEmpty()) " · ${hidden.size} filtered out" else "",
                    Modifier.padding(top = 4.dp, bottom = 6.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    matched.forEach { p ->
                        PreviewRow(p, dealsBy[p.id].orEmpty(), included = p.id !in excluded, knownProducts[p.id]) {
                            if (p.id in excluded) excluded.remove(p.id) else excluded.add(p.id)
                        }
                    }
                    if (matched.isEmpty()) Hint("No product names match. Try fewer words, or Loose matching.")
                }
                if (hidden.isNotEmpty()) {
                    Text(
                        if (showHidden) "Hide filtered-out results" else "Show ${hidden.size} filtered-out results",
                        color = GoldDeep, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp).clickable(onClick = onToggleHidden)
                    )
                    if (showHidden) {
                        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            hidden.forEach { p ->
                                val why = Matcher.excludedBy(draft, p.name)?.let { "excluded by \"$it\"" } ?: "not all words match"
                                Text("✕  ${p.name}  ·  $why", color = TextDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewRow(
    p: Product,
    deals: List<com.tvaroh.terminal.data.Deal>,
    included: Boolean,
    known: Product?,
    onToggle: () -> Unit,
) {
    val today = todayEpochDay()
    val live = deals.filter { !Metrics.isUpcoming(it, today) && !Metrics.isExpired(it, today) }
    val best = live.minByOrNull { it.perKg ?: Double.MAX_VALUE }
    val n = known?.nutrition
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (included) Color(0xFF110D05) else Color(0xFF060502))
            .border(1.dp, if (included) GoldDark.copy(alpha = 0.3f) else GoldDark.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProductThumb(p.imageUrl, 38.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = if (included) TextCream else TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = buildList {
                if (p.amount.isNotBlank()) add(p.amount)
                if (best != null) add("${best.shop} ${Fmt.kc(best.price)}" + (best.perKg?.let { " · " + Fmt.perKg(it) } ?: ""))
                else if (deals.isNotEmpty()) add("upcoming deal")
                else add("no deal now")
                if (n?.protein != null) add("${Fmt.num(n.protein)} g protein")
            }.joinToString("  ·  ")
            Text(sub, color = if (included) TextMuted else TextDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (included) GoldHorizontal else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
                .border(1.5.dp, if (included) Color.Transparent else GoldDark.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (included) Text("✓", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}
