package com.tvaroh.terminal.work

import android.content.Context
import com.tvaroh.terminal.data.AppState
import com.tvaroh.terminal.data.DealView
import com.tvaroh.terminal.data.HistPoint
import com.tvaroh.terminal.data.KupiHistory
import com.tvaroh.terminal.data.Metrics
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Product
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.ScanProgress
import com.tvaroh.terminal.data.Settings
import com.tvaroh.terminal.data.WatchItem
import com.tvaroh.terminal.data.todayEpochDay
import com.tvaroh.terminal.kupi.KupiClient
import com.tvaroh.terminal.kupi.Matcher
import com.tvaroh.terminal.kupi.SearchPage
import com.tvaroh.terminal.widget.DealsWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What one scan found for one item, ready for the notifier. */
data class ItemAlerts(
    val item: WatchItem,
    val fresh: List<DealView>,
    val headsUp: List<DealView>,
    val starting: List<DealView>,
    val ending: List<DealView>,
)

/**
 * One scan = for every followed item: search kupi.cz (up to 2 result pages), keep the products
 * that really match, diff the deals against what was already seen, fetch missing nutrition and
 * price history, then alert. Shared by the background worker, the widget and the "Scan" button.
 */
object Scanner {
    private val lock = Mutex()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var job: Job? = null

    private const val DAY_MS = 86_400_000L

    fun launch(context: Context, manual: Boolean, notify: Boolean = true, onlyItemId: String? = null) {
        val app = context.applicationContext
        val running = job?.isActive == true
        if (running && onlyItemId == null) return
        val j = scope.launch { runCatching { scan(app, manual, notify, onlyItemId) } }
        if (onlyItemId == null) job = j
    }

    fun cancel() {
        job?.cancel()
        Repo.scan.value = Repo.scan.value.copy(running = false, finishedAt = System.currentTimeMillis(), error = "Cancelled")
    }

    suspend fun scan(context: Context, manual: Boolean, notify: Boolean, onlyItemId: String? = null): Int = lock.withLock {
        val app = context.applicationContext
        val settings = Prefs.current
        val items = Repo.state.value.items.filter { onlyItemId == null || it.id == onlyItemId }
        if (items.isEmpty()) return 0
        val full = onlyItemId == null
        if (full) Prefs.lastAttempt = System.currentTimeMillis()

        val client = KupiClient(settings.cityId, settings.cityLocId)
        val total = items.size + 1
        fun progress(step: Int, label: String) {
            Repo.scan.value = ScanProgress(running = true, manual = manual, step = step, total = total, label = label)
        }

        val results = LinkedHashMap<String, SearchPage>()
        val errors = ArrayList<String>()
        var newCount = 0
        try {
            items.forEachIndexed { i, item ->
                progress(i, item.title)
                try {
                    results[item.id] = client.searchAll(item.query)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors += "${item.title}: ${e.message ?: e.javaClass.simpleName}"
                }
            }

            val today = todayEpochDay()
            val now = System.currentTimeMillis()
            val newIds = HashMap<String, Set<String>>()
            val seenBefore = HashMap<String, Set<String>>()
            val wasSeeded = HashMap<String, Boolean>()
            val merged = Repo.update { s -> merge(s, results, today, now, newIds, seenBefore, wasSeeded) }

            progress(items.size, "nutrition & history")
            val enriched = enrich(client, merged, results.keys, now)

            // ---------- alerts ----------
            val alerts = ArrayList<ItemAlerts>()
            if (notify) {
                val hist = Repo.kupiHistory.value
                for (itemId in results.keys) {
                    val item = enriched.items.firstOrNull { it.id == itemId } ?: continue
                    if (!item.notify || wasSeeded[itemId] != true) continue
                    val a = alertsFor(item, enriched, hist, settings, today, newIds[itemId].orEmpty(), seenBefore[itemId].orEmpty())
                    if (a.fresh.isNotEmpty() || a.headsUp.isNotEmpty() || a.starting.isNotEmpty() || a.ending.isNotEmpty()) alerts += a
                }
            }
            newCount = alerts.sumOf { it.fresh.size + it.headsUp.size }
            if (alerts.isNotEmpty()) {
                Notifier.post(app, alerts)
                val started = alerts.flatMap { it.starting }.map { it.deal.id }
                val ended = alerts.flatMap { it.ending }.map { it.deal.id }
                if (started.isNotEmpty() || ended.isNotEmpty()) {
                    Repo.update { s ->
                        s.copy(
                            startNotified = (s.startNotified + started).distinct().takeLast(600),
                            endNotified = (s.endNotified + ended).distinct().takeLast(600),
                        )
                    }
                }
            }

            val err = errors.takeIf { it.isNotEmpty() }?.joinToString("\n")
            Repo.update { it.copy(lastScan = now, lastError = err) }
            if (full && errors.size < items.size) Prefs.lastSuccess = now
            Repo.scan.value = ScanProgress(
                running = false, manual = manual, step = total, total = total,
                finishedAt = System.currentTimeMillis(), newDeals = newCount, error = err,
            )
        } catch (e: CancellationException) {
            Repo.scan.value = ScanProgress(running = false, manual = manual, finishedAt = System.currentTimeMillis(), error = "Cancelled")
            throw e
        } catch (e: Exception) {
            Repo.scan.value = ScanProgress(running = false, manual = manual, finishedAt = System.currentTimeMillis(), error = e.message)
        } finally {
            runCatching { DealsWidget.refreshAll(app) }
        }
        newCount
    }

    private fun merge(
        s: AppState,
        results: Map<String, SearchPage>,
        today: Long,
        now: Long,
        newIds: MutableMap<String, Set<String>>,
        seenBefore: MutableMap<String, Set<String>>,
        wasSeeded: MutableMap<String, Boolean>,
    ): AppState {
        val settings = Prefs.current
        val products = s.products.toMutableMap()
        val deals = s.deals.toMutableMap()
        val matched = s.matched.toMutableMap()
        val seen = s.seen.toMutableMap()
        val history = s.history.toMutableMap()
        val shops = s.shops.toMutableMap()
        val items = s.items.toMutableList()

        for ((itemId, page) in results) {
            val idx = items.indexOfFirst { it.id == itemId }
            if (idx < 0) continue // deleted while scanning
            val item = items[idx]
            val hits = page.products.filter { Matcher.matches(item, it.name) }
            val hitIds = hits.map { it.id }.toSet()
            for (p in hits) {
                val old = products[p.id]
                products[p.id] = if (old == null) p else p.copy(
                    nutrition = old.nutrition,
                    nutritionFetchedAt = old.nutritionFetchedAt,
                    imageUrl = p.imageUrl ?: old.imageUrl,
                    regularPrice = p.regularPrice ?: old.regularPrice,
                    slug = p.slug.ifBlank { old.slug },
                )
            }
            val prev = s.deals[itemId].orEmpty().associateBy { it.id }
            val itemDeals = page.deals.filter { it.productId in hitIds }
                .map { d -> d.copy(firstSeen = prev[d.id]?.firstSeen ?: now) }
            itemDeals.forEach { d -> if (!shops.containsKey(d.shop)) shops[d.shop] = true }

            val before = s.seen[itemId].orEmpty().toSet()
            seenBefore[itemId] = before
            newIds[itemId] = itemDeals.map { it.id }.filter { it !in before }.toSet()
            wasSeeded[itemId] = item.seeded
            seen[itemId] = (s.seen[itemId].orEmpty() + itemDeals.map { it.id }).distinct().takeLast(800)
            deals[itemId] = itemDeals
            matched[itemId] = hits.map { it.id }

            // Own history: best live price per kg today.
            val liveBest = itemDeals
                .filter { !Metrics.isUpcoming(it, today) && !Metrics.isExpired(it, today) }
                .filter { shops[it.shop] != false && it.productId !in item.excludedProducts }
                .filter { !(settings.clubMode == com.tvaroh.terminal.data.ClubMode.HIDE && it.clubOnly) }
                .minWithOrNull(compareBy(nullsLast()) { it.perKg })
            if (liveBest != null) {
                val h = s.history[itemId].orEmpty().toMutableList()
                val i = h.indexOfFirst { it.day == today }
                val point = HistPoint(today, liveBest.perKg, liveBest.price, liveBest.shop)
                if (i >= 0) {
                    val cur = h[i]
                    if ((liveBest.perKg ?: Double.MAX_VALUE) < (cur.perKg ?: Double.MAX_VALUE)) h[i] = point
                } else h += point
                history[itemId] = h.filter { it.day > today - 400 }
            }
            if (!item.seeded) items[idx] = item.copy(seeded = true)
        }
        return s.copy(
            items = items, products = products, deals = deals, matched = matched,
            seen = seen, history = history, shops = shops,
        )
    }

    /** Fills in nutrition (once per product) and kupi price-history graphs (every few days). */
    private suspend fun enrich(client: KupiClient, s: AppState, itemIds: Collection<String>, now: Long): AppState {
        val items = s.items.filter { it.id in itemIds }
        val withDeals = items.flatMap { item ->
            s.deals[item.id].orEmpty().map { it.productId }.filterNot { it in item.excludedProducts }
        }.distinct()
        val allMatched = items.flatMap { item ->
            s.matched[item.id].orEmpty().filterNot { it in item.excludedProducts }
        }.distinct()

        // Nutrition: products with deals first.
        val needNutrition = (withDeals + allMatched).distinct().mapNotNull { s.products[it] }.filter { p ->
            p.nutritionFetchedAt == 0L ||
                (p.nutrition == null && now - p.nutritionFetchedAt > 14 * DAY_MS) ||
                now - p.nutritionFetchedAt > 60 * DAY_MS
        }.take(24)
        val fetched = HashMap<String, Product>()
        for (p in needNutrition) {
            try {
                val n = client.nutrition(p.slug)
                fetched[p.id] = p.copy(nutrition = n ?: p.nutrition, nutritionFetchedAt = now)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        val after = if (fetched.isEmpty()) s else Repo.update { st ->
            st.copy(products = st.products + fetched.mapValues { (id, p) ->
                val cur = st.products[id] ?: p
                cur.copy(nutrition = p.nutrition, nutritionFetchedAt = p.nutritionFetchedAt)
            })
        }

        // Price history graphs for products currently on deal.
        val cache = Repo.kupiHistory.value
        val needHist = withDeals.filter { id ->
            val h = cache[id]
            h == null || now - h.fetchedAt > 3 * DAY_MS
        }.take(14)
        fetchHistories(client, after, needHist)
        return after
    }

    suspend fun fetchHistories(client: KupiClient, s: AppState, productIds: List<String>) {
        val got = HashMap<String, KupiHistory>()
        for (id in productIds) {
            val p = s.products[id] ?: continue
            try {
                client.history(id, p.slug)?.let { got[id] = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        Repo.putHistory(got)
    }

    /** On-demand history for the item detail screen. */
    suspend fun ensureHistory(itemId: String) {
        val s = Repo.state.value
        val item = s.items.firstOrNull { it.id == itemId } ?: return
        val cache = Repo.kupiHistory.value
        val now = System.currentTimeMillis()
        val ids = s.matched[itemId].orEmpty()
            .filterNot { it in item.excludedProducts }
            .filter { id -> cache[id]?.let { now - it.fetchedAt > DAY_MS } ?: true }
            .take(16)
        if (ids.isEmpty()) return
        fetchHistories(KupiClient(Prefs.current.cityId, Prefs.current.cityLocId), s, ids)
    }

    suspend fun ensureProduct(productId: String) {
        val s = Repo.state.value
        val p = s.products[productId] ?: return
        val client = KupiClient(Prefs.current.cityId, Prefs.current.cityLocId)
        val now = System.currentTimeMillis()
        val h = Repo.kupiHistory.value[productId]
        if (h == null || now - h.fetchedAt > DAY_MS) fetchHistories(client, s, listOf(productId))
        if (p.nutritionFetchedAt == 0L) {
            val res = try {
                Result.success(client.nutrition(p.slug))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (res.isSuccess) {
                val n = res.getOrNull()
                Repo.update { st ->
                    val cur = st.products[productId] ?: return@update st
                    st.copy(products = st.products + (productId to cur.copy(nutrition = n ?: cur.nutrition, nutritionFetchedAt = now)))
                }
            }
        }
    }

    private fun alertsFor(
        item: WatchItem,
        s: AppState,
        hist: Map<String, KupiHistory>,
        settings: Settings,
        today: Long,
        newIds: Set<String>,
        seenBefore: Set<String>,
    ): ItemAlerts {
        val (live, upcoming) = Metrics.itemDeals(s, hist, item, settings, today)
        fun passes(v: DealView): Boolean =
            v.underCaps &&
                (!item.onlyLows || v.isLow) &&
                (settings.minDiscount <= 0 || (v.deal.discountPct ?: 0) >= settings.minDiscount)

        val freshLive = live.filter { it.deal.id in newIds && passes(it) }
        val freshUpcoming = upcoming.filter { it.deal.id in newIds && passes(it) }
        var fresh = if (settings.notifyUpcoming) freshLive else freshLive + freshUpcoming
        val headsUp = if (settings.notifyUpcoming) freshUpcoming else emptyList()
        if (!settings.notifyNew) fresh = emptyList()
        val starting = if (settings.remindStart) live.filter {
            it.deal.validFrom == today && it.deal.id in seenBefore && it.deal.id !in s.startNotified && passes(it)
        } else emptyList()
        val ending = if (settings.remindEnd) live.filter {
            it.deal.validTo == today + 1 && it.deal.id !in s.endNotified && it.deal.id !in newIds && passes(it)
        } else emptyList()
        return ItemAlerts(
            item,
            Metrics.sort(fresh, settings.sort),
            Metrics.sort(headsUp, settings.sort),
            starting,
            ending,
        )
    }
}
