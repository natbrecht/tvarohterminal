package com.tvaroh.terminal.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tvaroh.terminal.data.Fmt
import com.tvaroh.terminal.data.Metrics
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.todayEpochDay
import com.tvaroh.terminal.kupi.KUPI
import com.tvaroh.terminal.work.Scanner
import kotlinx.coroutines.launch

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun ProductSheet(itemId: String, productId: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Repo.state.collectAsState()
    val hist by Repo.kupiHistory.collectAsState()
    val settings by Prefs.settings.collectAsState()
    val item = state.items.firstOrNull { it.id == itemId }
    val product = state.products[productId]

    LaunchedEffect(productId) { runCatching { Scanner.ensureProduct(productId) } }

    if (item == null || product == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val today = todayEpochDay()
    val (live, upcoming) = Metrics.itemDeals(state, hist, item, settings, today)
    val deals = (live + upcoming).filter { it.deal.productId == productId }
        .sortedWith(compareBy({ Metrics.isUpcoming(it.deal, today) }, { it.deal.price }))
    val best = deals.firstOrNull { !Metrics.isUpcoming(it.deal, today) } ?: deals.firstOrNull()
    val (kcal, protein, fromKupi) = Metrics.macros(product, item)
    val n = product.nutrition
    val (lowSeries, regSeries) = Metrics.productSeries(hist[productId], settings.historyDays, today)
    val unitLabel = hist[productId]?.let { h -> if (h.factor != null) (if (h.unit.contains("l")) "l" else "kg") else h.unit.removePrefix("1 ").trim() } ?: "kg"
    val excluded = productId in item.excludedProducts

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 24.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(CardSurface)
                .border(1.dp, GoldDark.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                .padding(18.dp)
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProductThumb(product.imageUrl, 64.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(product.name, color = TextCream, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(
                        product.amount.ifBlank { null },
                        product.regularPrice?.let { "regular ~${Fmt.kc(it)}" },
                    ).joinToString("  ·  ")
                    if (sub.isNotBlank()) Text(sub, color = TextMuted, fontSize = 12.sp)
                    Text(item.title, color = GoldDeep, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // ---------- deals ----------
            if (deals.isEmpty()) {
                Hint("No live or upcoming deal for this product.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    deals.forEach { v ->
                        val d = v.deal
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(BgObsidian)
                                .border(1.dp, if (v.hasCaps && v.underCaps) GoldDeep.copy(alpha = 0.7f) else GoldDark.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(d.shop, color = TextCream, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    if (d.clubOnly) Badge("CLUB", BadgeStyle.DIM)
                                    if (v.isLow) Badge("LOW", BadgeStyle.GOLD)
                                }
                                Text(
                                    listOfNotNull(d.amount.ifBlank { null }, d.perKg?.let { Fmt.perKg(it, v.massUnit) }, Fmt.validity(d, today)).joinToString("  ·  "),
                                    color = TextMuted, fontSize = 11.sp
                                )
                                d.note?.let { Text(it, color = TextDim, fontSize = 11.sp) }
                                d.branches?.let { Text(it, color = TextDim, fontSize = 11.sp) }
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GoldText(Fmt.kc(d.price), size = 16.sp, weight = FontWeight.Bold)
                                d.discountPct?.let { Badge("−$it %") }
                                d.leafletUrl?.let { url -> Chip("Leaflet ↗") { openUrl(context, url) } }
                            }
                        }
                    }
                }
            }

            // ---------- macros ----------
            SectionTitle("Nutrition per ${n?.basis ?: "100 g"}")
            if (n == null && protein == null) {
                Hint(
                    if (product.nutritionFetchedAt > 0) "kupi.cz has no nutrition table for this product. Add fallback macros on the item (Edit) to get protein indexes."
                    else "Loading nutrition…"
                )
            } else {
                if (n != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        NutriRow("Energy", n.kcal?.let { "${Fmt.num(it)} kcal" })
                        NutriRow("Protein", n.protein?.let { "${Fmt.num(it)} g" }, strong = true)
                        NutriRow("Fat", n.fat?.let { "${Fmt.num(it)} g" + (n.saturated?.let { s -> "  (sat. ${Fmt.num(s)} g)" } ?: "") })
                        NutriRow("Carbs", n.carbs?.let { "${Fmt.num(it)} g" + (n.sugar?.let { s -> "  (sugar ${Fmt.num(s)} g)" } ?: "") })
                        NutriRow("Fiber", n.fiber?.let { "${Fmt.num(it)} g" })
                        NutriRow("Salt", n.salt?.let { "${Fmt.num(it)} g" })
                    }
                } else {
                    Hint("Using your fallback macros: ${kcal?.let { Fmt.num(it) } ?: "?"} kcal · ${protein?.let { Fmt.num(it) } ?: "?"} g protein")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Metrics.kcalPerProtein(kcal, protein)?.let { BigMetric(String.format(java.util.Locale.US, "%.1f", it), "kcal / 1 g protein") }
                    Metrics.kcPerProtein(best?.deal?.perKg, protein)?.let { BigMetric(String.format(java.util.Locale.US, "%.2f", it), "Kč / g protein (deal)") }
                    product.regularPrice?.let { reg ->
                        val kg = com.tvaroh.terminal.kupi.KupiParser.amountKg(product.amount)
                        Metrics.kcPerProtein(kg?.let { reg / it }, protein)?.let { BigMetric(String.format(java.util.Locale.US, "%.2f", it), "Kč / g protein (regular)") }
                    }
                }
                if (!fromKupi && protein != null) Hint("Protein from your fallback macros")
            }

            // ---------- product history ----------
            SectionTitle("Price history · Kč/$unitLabel")
            PriceChart(lowSeries, today - settings.historyDays, today, unitLabel, regular = regSeries, height = 170.dp)
            if (regSeries.isNotEmpty()) Hint("Dashed: regular price")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GhostButton(if (excluded) "Track again" else "Hide from item", Modifier.weight(1f)) {
                    scope.launch { Repo.toggleProductExcluded(itemId, productId) }
                }
                GhostButton("kupi.cz ↗", Modifier.weight(1f)) { openUrl(context, "$KUPI/sleva/${product.slug}") }
            }
            GoldButton("CLOSE", Modifier.fillMaxWidth(), onClick = onDismiss)
        }
    }
}

@Composable
private fun NutriRow(label: String, value: String?, strong: Boolean = false) {
    value ?: return
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = if (strong) GoldLight else TextMuted, fontSize = 13.sp, modifier = Modifier.weight(1f), fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal)
        Text(value, color = if (strong) GoldMain else TextCream, fontSize = 13.sp, fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium)
    }
}
