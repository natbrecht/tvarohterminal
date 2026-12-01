package com.tvaroh.terminal.data

import kotlinx.serialization.Serializable

/** How strictly kupi.cz search results are matched against the followed query. */
@Serializable
enum class MatchMode { SMART, LOOSE }

/** Something the user follows, e.g. "odtučněný tvaroh". */
@Serializable
data class WatchItem(
    val id: String,
    val query: String,
    val label: String = "",
    val matchMode: MatchMode = MatchMode.SMART,
    val excludeWords: List<String> = emptyList(),
    /** kupi product ids the user hid from this item. */
    val excludedProducts: List<String> = emptyList(),
    /** Alert caps; a deal must satisfy every cap that is set. */
    val maxPrice: Double? = null,
    val maxPerKg: Double? = null,
    val maxPerProtein: Double? = null,
    /** Only alert when a deal is at (or under) the lowest price seen in the history window. */
    val onlyLows: Boolean = false,
    val notify: Boolean = true,
    /** Fallback macros per 100 g, used when kupi.cz has no nutrition table for a product. */
    val manualKcal: Double? = null,
    val manualProtein: Double? = null,
    /** False until the first scan; that scan only records what exists instead of alerting. */
    val seeded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val title: String get() = label.ifBlank { query }
}

/** One discount row on kupi.cz (one shop, one product, one validity window). */
@Serializable
data class Deal(
    val id: String,
    val productId: String,
    val shop: String,
    val shopId: String = "",
    val price: Double,
    val amount: String = "",
    val discountPct: Int? = null,
    val unitPrice: Double? = null,
    val unitLabel: String? = null,
    /** Normalised price per kg (or per litre). */
    val perKg: Double? = null,
    val perPiece: Double? = null,
    val clubOnly: Boolean = false,
    val note: String? = null,
    /** Epoch days (Europe/Prague). */
    val validFrom: Long? = null,
    val validTo: Long? = null,
    val validityText: String = "",
    val upcoming: Boolean = false,
    val leafletUrl: String? = null,
    val branches: String? = null,
    val firstSeen: Long = 0L,
)

@Serializable
data class Nutrition(
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val saturated: Double? = null,
    val carbs: Double? = null,
    val sugar: Double? = null,
    val fiber: Double? = null,
    val salt: Double? = null,
    val basis: String = "100 g",
)

@Serializable
data class Product(
    val id: String,
    val slug: String,
    val name: String,
    val amount: String = "",
    val imageUrl: String? = null,
    val regularPrice: Double? = null,
    val nutrition: Nutrition? = null,
    val nutritionFetchedAt: Long = 0L,
)

/** The app's own record: best live price per kg for an item on a given day. */
@Serializable
data class HistPoint(val day: Long, val perKg: Double? = null, val price: Double, val shop: String)

@Serializable
data class DayPrice(val day: Long, val value: Double)

/** kupi.cz's own price-history graph for one product, normalised to per-kg where possible. */
@Serializable
data class KupiHistory(
    val productId: String,
    val fetchedAt: Long,
    val unit: String,
    /** Multiply the raw kupi value by this to get Kč per kg / l; null for per-piece units. */
    val factor: Double? = null,
    val low: List<DayPrice> = emptyList(),
    val avg: List<DayPrice> = emptyList(),
    val regular: List<DayPrice> = emptyList(),
)

@Serializable
data class AppState(
    val items: List<WatchItem> = emptyList(),
    /** itemId -> deals of matched products from the last scan. */
    val deals: Map<String, List<Deal>> = emptyMap(),
    /** itemId -> matched product ids (including ones without a deal right now). */
    val matched: Map<String, List<String>> = emptyMap(),
    val products: Map<String, Product> = emptyMap(),
    /** itemId -> discount ids already seen (so only new ones alert). */
    val seen: Map<String, List<String>> = emptyMap(),
    val history: Map<String, List<HistPoint>> = emptyMap(),
    /** Shop name -> enabled. Shops appear here as they are discovered. */
    val shops: Map<String, Boolean> = emptyMap(),
    val startNotified: List<String> = emptyList(),
    val endNotified: List<String> = emptyList(),
    val lastScan: Long = 0L,
    val lastError: String? = null,
)

@Serializable
data class City(
    val aresId: String,
    val locId: String = "",
    val name: String,
    val detail: String = "",
)

data class ScanProgress(
    val running: Boolean = false,
    val manual: Boolean = false,
    val step: Int = 0,
    val total: Int = 0,
    val label: String = "",
    val finishedAt: Long = 0L,
    val newDeals: Int = 0,
    val error: String? = null,
)
