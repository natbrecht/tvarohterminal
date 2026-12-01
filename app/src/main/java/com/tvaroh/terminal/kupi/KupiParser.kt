package com.tvaroh.terminal.kupi

import com.tvaroh.terminal.data.City
import com.tvaroh.terminal.data.DayPrice
import com.tvaroh.terminal.data.Deal
import com.tvaroh.terminal.data.KupiHistory
import com.tvaroh.terminal.data.Nutrition
import com.tvaroh.terminal.data.Product
import com.tvaroh.terminal.data.dayOfMillis
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.LocalDate
import java.util.Locale

const val KUPI = "https://www.kupi.cz"

data class SearchPage(
    val products: List<Product>,
    val deals: List<Deal>,
    val hasNext: Boolean,
)

/** Pure HTML/JSON → model parsing, kept free of networking so it can be unit-tested on saved pages. */
object KupiParser {
    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    fun clean(s: String?): String =
        (s ?: "").replace(' ', ' ').replace(' ', ' ').replace(Regex("\\s+"), " ").trim()

    /** "18,90 Kč" → 18.9, "1 299,00 Kč" → 1299.0 */
    fun parseNumber(s: String?): Double? {
        val t = clean(s)
        val m = Regex("(\\d{1,3}(?:[ .]\\d{3})+|\\d+)(?:,(\\d+))?").find(t) ?: return null
        val int = m.groupValues[1].replace(" ", "").replace(".", "")
        val frac = m.groupValues[2]
        return (if (frac.isEmpty()) int else "$int.$frac").toDoubleOrNull()
    }

    /** Factor converting a price per [unit] into a price per kg / l, or null for pieces. */
    fun factorToKg(unit: String): Double? {
        val u = clean(unit).lowercase(Locale.ROOT)
        val m = Regex("^(\\d+(?:[.,]\\d+)?)?\\s*(kg|g|ml|l)\\b").find(u) ?: return null
        val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 1.0
        if (n <= 0) return null
        return when (m.groupValues[2]) {
            "g", "ml" -> 1000.0 / n
            "kg", "l" -> 1.0 / n
            else -> null
        }
    }

    /** "250 g" → 0.25, "4 x 125 g" → 0.5, "0,5 l" → 0.5, "10 ks" → null */
    fun amountKg(amount: String): Double? {
        val a = clean(amount).lowercase(Locale.ROOT)
        val m = Regex("(?:(\\d+)\\s*[x×]\\s*)?(\\d+(?:[.,]\\d+)?)\\s*(kg|g|ml|l)\\b").find(a) ?: return null
        val count = m.groupValues[1].toDoubleOrNull() ?: 1.0
        val n = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
        val kg = when (m.groupValues[3]) {
            "g", "ml" -> n / 1000.0
            else -> n
        }
        return (kg * count).takeIf { it > 0 }
    }

    fun amountPieces(amount: String): Int? =
        Regex("(\\d+)\\s*ks\\b").find(clean(amount).lowercase(Locale.ROOT))?.groupValues?.get(1)?.toIntOrNull()

    private fun inferDate(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        if (year != null) return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        val candidates = listOf(today.year - 1, today.year, today.year + 1)
            .mapNotNull { y -> runCatching { LocalDate.of(y, month, day) }.getOrNull() }
        return candidates.minByOrNull { kotlin.math.abs(it.toEpochDay() - today.toEpochDay()) }
    }

    /** Returns (validFrom, validTo) as epoch days from texts like "st 18. 11. – út 24. 11." or "dnes končí". */
    fun parseValidity(text: String, today: LocalDate): Pair<Long?, Long?> {
        val t = clean(text).lowercase(Locale.ROOT)
        if (t.contains("dnes končí") || t.contains("dnes konci")) return null to today.toEpochDay()
        if (t.contains("zítra končí") || t.contains("zitra konci")) return null to today.plusDays(1).toEpochDay()
        val dates = Regex("(\\d{1,2})\\.\\s*(\\d{1,2})\\.(?:\\s*(\\d{4}))?").findAll(t).mapNotNull { m ->
            inferDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull(), today)
        }.toList()
        return when {
            dates.size >= 2 -> dates[0].toEpochDay() to dates[1].toEpochDay()
            dates.size == 1 && Regex("(^|\\s)od\\s").containsMatchIn(t) -> dates[0].toEpochDay() to null
            dates.size == 1 -> null to dates[0].toEpochDay()
            else -> null to null
        }
    }

    private fun abs(href: String?): String? {
        if (href.isNullOrBlank()) return null
        return if (href.startsWith("http")) href else KUPI + (if (href.startsWith("/")) href else "/$href")
    }

    // ---------- search results ----------

    fun parseSearch(doc: Document, today: LocalDate = LocalDate.now(com.tvaroh.terminal.data.PRAGUE), page: Int = 1): SearchPage {
        val products = LinkedHashMap<String, Product>()
        for (wrap in doc.select("div.product--wrap[data-product-id]")) {
            val id = wrap.attr("data-product-id").trim()
            if (id.isEmpty()) continue
            val link = wrap.selectFirst(".product_name h2 a[href]") ?: wrap.selectFirst("a.open_detail[href]")
            val slug = link?.attr("href")?.substringAfter("/sleva/", "")?.substringBefore('?')?.trim('/') ?: ""
            val name = clean(wrap.selectFirst(".product_name h2 a strong")?.text())
                .ifBlank { clean(link?.attr("title")) }
            if (name.isBlank()) continue
            val amount = clean(wrap.selectFirst(".product_name h2 .nowrap")?.text())
            val img = wrap.selectFirst(".product_image img")?.let { el ->
                el.attr("data-src").ifBlank { el.attr("src") }
            }?.takeIf { it.isNotBlank() && !it.contains("no_img") }?.let { abs(it) }
            val regular = parseNumber(wrap.selectFirst(".avg_price span")?.text())
            products[id] = Product(id = id, slug = slug, name = name, amount = amount, imageUrl = img, regularPrice = regular)
        }

        val deals = LinkedHashMap<String, Deal>()
        for (row in doc.select("div.discount_row[data-discount]")) {
            val id = row.attr("data-discount").trim()
            if (id.isEmpty() || deals.containsKey(id)) continue
            val productId = row.attr("data-product").trim()
            if (productId.isEmpty() || !products.containsKey(productId)) continue
            parseDealRow(row, id, productId, today)?.let { deals[id] = it }
        }

        val next = page + 1
        val hasNext = doc.select("a[href]").any { a ->
            val h = a.attr("href")
            h.startsWith("/hledej") && (h.contains("page=$next&") || h.endsWith("page=$next"))
        }
        return SearchPage(products.values.toList(), deals.values.toList(), hasNext)
    }

    fun parseDealRow(row: Element, id: String, productId: String, today: LocalDate): Deal? {
        val price = parseNumber(row.selectFirst(".discount_price_value")?.text()) ?: return null
        val shop = clean(row.selectFirst(".discounts_shop_name a span")?.text())
            .ifBlank { clean(row.selectFirst(".discounts_shop_name a")?.attr("title")) }
            .ifBlank { clean(row.selectFirst(".discounts_shop_name")?.text()) }
            .ifBlank { "?" }
        val amount = clean(row.selectFirst(".discount_amount")?.text()).removePrefix("/").trim()
        val pct = Regex("(\\d+)").find(clean(row.selectFirst(".discount_percentage")?.text()))
            ?.groupValues?.get(1)?.toIntOrNull()

        // "7,56 Kč / 100 g"
        val unitText = clean(row.selectFirst(".price_per_unit")?.text())
        var unitPrice: Double? = null
        var unitLabel: String? = null
        if (unitText.isNotBlank()) {
            unitPrice = parseNumber(unitText.substringBefore("/"))
            unitLabel = unitText.substringAfter("/", "").trim().ifBlank { null }
        }
        var perKg: Double? = null
        var perPiece: Double? = null
        if (unitPrice != null && unitLabel != null) {
            val f = factorToKg(unitLabel)
            if (f != null) perKg = unitPrice * f
            else if (unitLabel.contains("ks")) perPiece = unitPrice
        }
        if (perKg == null) amountKg(amount)?.let { perKg = price / it }
        if (perKg == null && perPiece == null) amountPieces(amount)?.takeIf { it > 0 }?.let { perPiece = price / it }

        val validityEl = row.selectFirst(".discounts_validity")
        val validityText = clean(validityEl?.text())
        val (from, to) = parseValidity(validityText, today)
        val future = row.selectFirst(".discounts_price")?.hasClass("price_future_discount") == true
        val club = clean(row.selectFirst(".discounts_club")?.text()).isNotBlank()
        val note = clean(row.selectFirst(".discount_note")?.text()).ifBlank { null }
        val leaflet = abs(row.selectFirst("a.btn_link_leaflet")?.attr("href"))
        val branches = clean(row.selectFirst(".discounts_markets a")?.text()).ifBlank { null }

        return Deal(
            id = id,
            productId = productId,
            shop = shop,
            shopId = row.attr("data-shop"),
            price = price,
            amount = amount,
            discountPct = pct,
            unitPrice = unitPrice,
            unitLabel = unitLabel,
            perKg = perKg,
            perPiece = perPiece,
            clubOnly = club,
            note = note,
            validFrom = from,
            validTo = to,
            validityText = validityText,
            upcoming = future || (from != null && from > today.toEpochDay()),
            leafletUrl = leaflet,
            branches = branches,
        )
    }

    // ---------- product detail: nutrition ----------

    fun parseNutrition(doc: Document): Nutrition? {
        for (table in doc.select("table.brandbank_list")) {
            val basis = clean(table.selectFirst("th.cell_2")?.text()).removePrefix("na").trim().ifBlank { "100 g" }
            var kcal: Double? = null
            var kj: Double? = null
            var protein: Double? = null
            var fat: Double? = null
            var sat: Double? = null
            var carbs: Double? = null
            var sugar: Double? = null
            var fiber: Double? = null
            var salt: Double? = null
            for (tr in table.select("tr")) {
                val label = clean(tr.selectFirst("td.cell_1")?.text()).lowercase(Locale.ROOT)
                val valueText = clean(tr.selectFirst("td.cell_2")?.text())
                if (label.isEmpty() || valueText.isEmpty()) continue
                val v = parseNumber(valueText) ?: continue
                when {
                    label.startsWith("energ") && valueText.contains("kcal", true) -> kcal = v
                    label.startsWith("energ") && valueText.contains("kj", true) -> kj = v
                    label.startsWith("bílkovin") || label.startsWith("bilkovin") -> protein = v
                    label.contains("nasycen") -> sat = v
                    label.startsWith("tuk") -> fat = v
                    label.contains("cukr") -> sugar = v
                    label.startsWith("sacharid") -> carbs = v
                    label.startsWith("vláknin") || label.startsWith("vlaknin") -> fiber = v
                    label.startsWith("sůl") || label.startsWith("sul") -> salt = v
                }
            }
            if (kcal == null && kj != null) kcal = kj / 4.184
            if (kcal != null || protein != null) {
                return Nutrition(kcal, protein, fat, sat, carbs, sugar, fiber, salt, basis)
            }
        }
        return null
    }

    fun parseProductId(doc: Document): String? = doc.selectFirst("#product_id")?.attr("value")?.trim()?.ifBlank { null }

    // ---------- price history graph (/graph) ----------

    private val pointRe = Regex("\\[\\s*(\\d{10,14})\\s*,\\s*(-?\\d+(?:\\.\\d+)?)")

    private fun parseSeries(raw: String?): List<DayPrice> {
        if (raw.isNullOrBlank()) return emptyList()
        return pointRe.findAll(raw).mapNotNull { m ->
            val ms = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val v = m.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
            if (v <= 0) null else DayPrice(dayOfMillis(ms), v)
        }.toList()
    }

    fun parseGraph(html: String, productId: String, now: Long = System.currentTimeMillis()): KupiHistory? {
        val start = html.indexOf("var graph_data")
        if (start < 0) return null
        val open = html.indexOf('{', start)
        if (open < 0) return null
        // graph_data is one JSON object whose values are strings; find its matching brace.
        var depth = 0
        var inStr = false
        var esc = false
        var end = -1
        for (i in open until html.length) {
            val c = html[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) { end = i; break } }
            }
        }
        if (end < 0) return null
        val obj: JsonObject = runCatching { lenientJson.parseToJsonElement(html.substring(open, end + 1)).jsonObject }
            .getOrNull() ?: return null
        fun str(k: String) = runCatching { obj[k]?.jsonPrimitive?.contentOrNull }.getOrNull()
        val unit = clean(str("unit")).ifBlank { "100 g" }
        return KupiHistory(
            productId = productId,
            fetchedAt = now,
            unit = unit,
            factor = factorToKg(unit),
            low = parseSeries(str("low")),
            avg = parseSeries(str("avg")),
            regular = parseSeries(str("bef")),
        )
    }

    // ---------- locality search (/get-mesto) ----------

    fun parseCities(body: String): List<City> {
        val arr = runCatching { lenientJson.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return emptyList()
        val out = LinkedHashMap<String, City>()
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            fun s(k: String) = runCatching { o[k]?.jsonPrimitive?.contentOrNull }.getOrNull()
            val ares = s("ares_id")?.trim().orEmpty()
            if (ares.isEmpty() || ares == "0") continue
            val name = s("first_row") ?: s("name") ?: continue
            val detail = s("second_row").orEmpty().removeSuffix(", Česko").trim()
            val locId = s("id")?.trim().orEmpty()
            val key = "$ares|$name"
            if (!out.containsKey(key)) out[key] = City(ares, locId, clean(name), clean(detail))
        }
        return out.values.toList()
    }
}
