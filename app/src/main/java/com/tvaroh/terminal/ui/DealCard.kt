package com.tvaroh.terminal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvaroh.terminal.data.DealView
import com.tvaroh.terminal.data.Fmt
import com.tvaroh.terminal.data.todayEpochDay

/** The metric pills: price per kg, Kč per gram of protein, kcal per gram of protein. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetricsRow(v: DealView, modifier: Modifier = Modifier) {
    val d = v.deal
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when {
            d.perKg != null -> Metric(Fmt.perKg(d.perKg, v.massUnit), strong = true)
            d.perPiece != null -> Metric(Fmt.kc(d.perPiece) + "/ks", strong = true)
        }
        v.kcPerProtein?.let { Metric(Fmt.kcPerProtein(it)) }
        v.kcalPerProtein?.let { Metric(Fmt.kcalPerProtein(it)) }
        if (v.protein100 != null && !v.macrosFromKupi) Metric("your macros")
        if (d.clubOnly) Badge("CLUB", BadgeStyle.DIM)
        if (d.note?.contains("vybran", true) == true) Badge("SELECTED STORES", BadgeStyle.DIM)
    }
}

@Composable
fun DealCard(v: DealView, showItem: Boolean, onClick: () -> Unit) {
    val d = v.deal
    val today = todayEpochDay()
    val hot = v.hasCaps && v.underCaps
    GoldCard(highlighted = hot, onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.Top) {
            ProductThumb(v.product?.imageUrl, 54.dp, highlighted = hot)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    v.name,
                    color = if (hot) GoldLight else TextCream,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (showItem) {
                    Text(v.item.title, color = GoldDeep, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    listOf(d.shop, d.amount).filter { it.isNotBlank() }.joinToString("  ·  "),
                    color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val soon = d.validTo != null && d.validTo - today <= 1
                Text(
                    Fmt.validity(d, today),
                    color = if (soon || (d.validFrom ?: 0) > today) GoldDeep else TextDim,
                    fontSize = 11.sp,
                    fontWeight = if (soon) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GoldText(Fmt.kc(d.price), size = 17.sp, weight = FontWeight.Bold)
                d.discountPct?.let { Badge("−$it %", BadgeStyle.OUTLINE) }
                if (v.isLow) Badge("LOW", BadgeStyle.GOLD)
            }
        }
        MetricsRow(v, Modifier.padding(top = 9.dp))
    }
}
