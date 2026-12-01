package com.tvaroh.terminal.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

val PRAGUE: ZoneId = ZoneId.of("Europe/Prague")

fun todayEpochDay(): Long = LocalDate.now(PRAGUE).toEpochDay()
fun dayOfMillis(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(PRAGUE).toLocalDate().toEpochDay()

/** A deal with everything the UI and the notifier need already worked out. */
data class DealView(
    val deal: Deal,
    val item: WatchItem,
    val product: Product?,
    val kcal100: Double?,
    val protein100: Double?,
    val macrosFromKupi: Boolean,
    /** kcal per 1 g of protein, e.g. 5.6 */
    val kcalPerProtein: Double?,
    /** Kč per 1 g of protein, e.g. 0.43 */
    val kcPerProtein: Double?,
    val isLow: Boolean,
    val hasCaps: Boolean,
    val underCaps: Boolean,
) {
    val name: String get() = product?.name ?: item.title
    val massUnit: String get() = massUnitOf(deal)
}

fun massUnitOf(d: Deal): String {
    val u = (d.unitLabel ?: "").lowercase(Locale.ROOT)
    if (u.endsWith("ml") || u.endsWith(" l") || u == "l" || u.endsWith("1 l")) return "l"
    if (Regex("\\d\\s*(ml|l)\\b").containsMatchIn(d.amount.lowercase(Locale.ROOT))) return "l"
    return "kg"
}

object Metrics {

    fun macros(product: Product?, item: WatchItem): Triple<Double?, Double?, Boolean> {
        val n = product?.nutrition
        if (n?.protein != null && n.protein > 0) return Triple(n.kcal, n.protein, true)
        if (item.manualProtein != null && item.manualProtein > 0) return Triple(item.manualKcal, item.manualProtein, false)
        if (n?.kcal != null) return Triple(n.kcal, n.protein, true)
        return Triple(item.manualKcal, item.manualProtein, false)
    }

    fun kcalPerProtein(kcal: Double?, protein: Double?): Double? =
        if (kcal != null && protein != null && protein > 0.05) kcal / protein else null

    /** Price per 100 g divided by protein per 100 g = Kč per gram of protein. */
    fun kcPerProtein(perKg: Double?, protein: Double?): Double? =
        if (perKg != null && protein != null && protein > 0.05) (perKg / 10.0) / protein else null

    fun view(deal: Deal, item: WatchItem, product: Product?, lowPerKg: Double?): DealView {
        val (kcal, protein, fromKupi) = macros(product, item)
        val kpp = kcPerProtein(deal.perKg, protein)
        val hasCaps = item.maxPrice != null || item.maxPerKg != null || item.maxPerProtein != null
        val under = (item.maxPrice == null || deal.price <= item.maxPrice + 1e-6) &&
            (item.maxPerKg == null || deal.perKg == null || deal.perKg <= item.maxPerKg + 1e-6) &&
            (item.maxPerProtein == null || kpp == null || kpp <= item.maxPerProtein + 1e-6)
        val isLow = lowPerKg != null && deal.perKg != null && deal.perKg <= lowPerKg * 1.0005
        return DealView(
            deal = deal, item = item, product = product,
            kcal100 = kcal, protein100 = protein, macrosFromKupi = fromKupi,
            kcalPerProtein = kcalPerProtein(kcal, protein), kcPerProtein = kpp,
            isLow = isLow, hasCaps = hasCaps, underCaps = under,
        )
    }

    fun isUpcoming(d: Deal, today: Long): Boolean = d.validFrom?.let { it > today } ?: false
    fun isExpired(d: Deal, today: Long): Boolean = d.validTo?.let { it < today } ?: false

    /** Shop / club-card / product filters that hide a deal everywhere (lists, widget, alerts). */
    fun isVisible(d: Deal, item: WatchItem, state: AppState, s: Settings): Boolean {
        if (state.shops[d.shop] == false) return false
        if (s.clubMode == ClubMode.HIDE && d.clubOnly) return false
        if (s.hideSelectedStores && d.note?.contains("vybran", ignoreCase = true) == true) return false
        if (d.productId in item.excludedProducts) return false
        return true
    }

    fun itemDeals(
        state: AppState,
        hist: Map<String, KupiHistory>,
        item: WatchItem,
        s: Settings,
        today: Long = todayEpochDay(),
    ): Pair<List<DealView>, List<DealView>> {
        val low = lowestPerKg(itemSeries(state, hist, item, s.historyDays, today))
        val all = state.deals[item.id].orEmpty()
            .filter { !isExpired(it, today) && isVisible(it, item, state, s) }
            .map { view(it, item, state.products[it.productId], low) }
        val (upcoming, live) = all.partition { isUpcoming(it.deal, today) }
        return live to upcoming
    }

    fun sort(list: List<DealView>, sort: DealSort): List<DealView> = when (sort) {
        DealSort.PER_KG -> list.sortedWith(compareBy(nullsLast()) { it.deal.perKg ?: it.deal.perPiece })
        DealSort.PRICE -> list.sortedBy { it.deal.price }
        DealSort.PER_PROTEIN -> list.sortedWith(compareBy(nullsLast()) { it.kcPerProtein })
        DealSort.KCAL_PROTEIN -> list.sortedWith(compareBy(nullsLast()) { it.kcalPerProtein })
        DealSort.DISCOUNT -> list.sortedByDescending { it.deal.discountPct ?: 0 }
        DealSort.ENDING -> list.sortedWith(compareBy(nullsLast()) { it.deal.validTo })
    }

    fun best(list: List<DealView>): DealView? =
        list.minWithOrNull(compareBy<DealView, Double?>(nullsLast()) { it.deal.perKg }.thenBy { it.deal.price })

    /**
     * Price history for an item in Kč/kg: for each day the lowest deal price across its products,
     * merged from kupi.cz's own graphs and the app's scans.
     */
    fun itemSeries(
        state: AppState,
        hist: Map<String, KupiHistory>,
        item: WatchItem,
        days: Int,
        today: Long = todayEpochDay(),
    ): List<DayPrice> {
        val from = today - days
        val byDay = HashMap<Long, Double>()
        fun put(day: Long, v: Double) {
            if (day < from || day > today || v <= 0) return
            val cur = byDay[day]
            if (cur == null || v < cur) byDay[day] = v
        }
        val products = state.matched[item.id].orEmpty().filterNot { it in item.excludedProducts }
        for (pid in products) {
            val h = hist[pid] ?: continue
            val f = h.factor ?: continue
            h.low.forEach { put(it.day, it.value * f) }
        }
        state.history[item.id].orEmpty().forEach { p -> p.perKg?.let { put(p.day, it) } }
        return byDay.entries.sortedBy { it.key }.map { DayPrice(it.key, it.value) }
    }

    fun productSeries(hist: KupiHistory?, days: Int, today: Long = todayEpochDay()): Pair<List<DayPrice>, List<DayPrice>> {
        hist ?: return emptyList<DayPrice>() to emptyList()
        val f = hist.factor ?: 1.0
        val from = today - days
        val low = hist.low.filter { it.day in from..today && it.value > 0 }.map { DayPrice(it.day, it.value * f) }
        val reg = hist.regular.filter { it.day in from..today && it.value > 0 }.map { DayPrice(it.day, it.value * f) }
        return low to reg
    }

    /** The "record low" reference; needs enough history to mean something. */
    fun lowestPerKg(series: List<DayPrice>): Double? =
        if (series.size >= 10) series.minOf { it.value } else null
}

// ---------- formatting (English UI, dot decimals, Kč) ----------

object Fmt {
    private val en = Locale.US

    fun kc(v: Double): String = String.format(en, "%.2f Kč", v)

    fun kcShort(v: Double): String =
        if (abs(v - Math.rint(v)) < 0.005) String.format(en, "%.0f Kč", v) else String.format(en, "%.2f Kč", v)

    fun perKg(v: Double, unit: String = "kg"): String =
        if (v >= 100) String.format(en, "%.0f Kč/%s", v, unit) else String.format(en, "%.1f Kč/%s", v, unit)

    fun kcalPerProtein(v: Double): String = String.format(en, "%.1f kcal/1g protein", v)
    fun kcPerProtein(v: Double): String = String.format(en, "%.2f Kč/g protein", v)
    fun kcalPerProteinShort(v: Double): String = String.format(en, "%.1f kcal/gP", v)
    fun kcPerProteinShort(v: Double): String = String.format(en, "%.2f Kč/gP", v)

    fun num(v: Double): String =
        if (abs(v - Math.rint(v)) < 0.05) String.format(en, "%.0f", v) else String.format(en, "%.1f", v)

    fun day(epochDay: Long): String {
        val d = LocalDate.ofEpochDay(epochDay)
        return "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, en)} ${d.dayOfMonth}. ${d.monthValue}."
    }

    fun dayLong(epochDay: Long, today: Long = todayEpochDay()): String {
        val d = LocalDate.ofEpochDay(epochDay)
        val rel = when (epochDay - today) {
            0L -> "Today · "
            1L -> "Tomorrow · "
            else -> ""
        }
        return rel + "${d.dayOfWeek.getDisplayName(TextStyle.FULL, en)} ${d.dayOfMonth}. ${d.monthValue}."
    }

    fun weekday(epochDay: Long): String =
        LocalDate.ofEpochDay(epochDay).dayOfWeek.getDisplayName(TextStyle.SHORT, en)

    fun validity(d: Deal, today: Long = todayEpochDay()): String {
        val from = d.validFrom
        val to = d.validTo
        if (from != null && from > today) {
            val start = if (from == today + 1) "from tomorrow" else "from ${day(from)}"
            return if (to != null) "$start – ${day(to)}" else start
        }
        return when {
            to == null -> d.validityText.ifBlank { "valid now" }
            to == today -> "ends today"
            to == today + 1 -> "ends tomorrow"
            to - today < 7 -> "until ${weekday(to)} ${LocalDate.ofEpochDay(to).dayOfMonth}. ${LocalDate.ofEpochDay(to).monthValue}."
            else -> "until ${day(to)}"
        }
    }

    fun time(ms: Long): String {
        if (ms <= 0) return "never"
        val z = Instant.ofEpochMilli(ms).atZone(PRAGUE)
        val today = LocalDate.now(PRAGUE)
        val hm = String.format(en, "%02d:%02d", z.hour, z.minute)
        return when (z.toLocalDate()) {
            today -> hm
            today.minusDays(1) -> "yesterday $hm"
            else -> "${z.dayOfMonth}. ${z.monthValue}. $hm"
        }
    }
}
