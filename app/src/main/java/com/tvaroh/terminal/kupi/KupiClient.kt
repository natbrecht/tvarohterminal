package com.tvaroh.terminal.kupi

import com.tvaroh.terminal.data.City
import com.tvaroh.terminal.data.KupiHistory
import com.tvaroh.terminal.data.Nutrition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jsoup.Connection
import org.jsoup.HttpStatusException
import org.jsoup.Jsoup
import java.net.URLEncoder

/**
 * Talks to kupi.cz. The location is a pair of cookies exactly as kupi's own "set location" popup
 * writes them: `user_locality` (ares/RÚIAN code, Brno = 582786) and `user_slocality` (kupi's own
 * locality id, Brno = 360), so every request is scoped to the user's city. Requests are spaced
 * out a little so a scan never hammers the site.
 */
class KupiClient(private val localityId: String, private val slocalityId: String) {

    private var lastRequest = 0L

    private suspend fun pace() {
        val wait = lastRequest + GAP_MS - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        lastRequest = System.currentTimeMillis()
    }

    private fun connect(url: String): Connection = Jsoup.connect(url)
        .userAgent(UA)
        .timeout(25_000)
        .maxBodySize(0)
        .followRedirects(true)
        .header("Accept-Language", "cs-CZ,cs;q=0.9,en;q=0.6")
        .cookie("user_locality", localityId)
        .apply { if (slocalityId.isNotBlank()) cookie("user_slocality", slocalityId) }

    private fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8")

    suspend fun search(query: String, page: Int = 1): SearchPage = withContext(Dispatchers.IO) {
        pace()
        val url = "$KUPI/hledej?f=${enc(query)}" + if (page > 1) "&page=$page" else ""
        val doc = connect(url).get()
        KupiParser.parseSearch(doc, page = page)
    }

    /** Up to [maxPages] result pages, merged (deals de-duplicated by discount id). */
    suspend fun searchAll(query: String, maxPages: Int = 2): SearchPage {
        val products = LinkedHashMap<String, com.tvaroh.terminal.data.Product>()
        val deals = LinkedHashMap<String, com.tvaroh.terminal.data.Deal>()
        var page = 1
        var hasNext: Boolean
        do {
            val r = search(query, page)
            r.products.forEach { products.putIfAbsent(it.id, it) }
            r.deals.forEach { deals.putIfAbsent(it.id, it) }
            hasNext = r.hasNext
            page++
        } while (hasNext && page <= maxPages)
        return SearchPage(products.values.toList(), deals.values.toList(), hasNext)
    }

    /** Nutrition table from the product page, or null if kupi.cz has none (or the page is gone). */
    suspend fun nutrition(slug: String): Nutrition? = withContext(Dispatchers.IO) {
        if (slug.isBlank()) return@withContext null
        pace()
        try {
            KupiParser.parseNutrition(connect("$KUPI/sleva/$slug").get())
        } catch (e: HttpStatusException) {
            if (e.statusCode == 404) null else throw e
        }
    }

    suspend fun history(productId: String, slug: String): KupiHistory? = withContext(Dispatchers.IO) {
        pace()
        val body = connect("$KUPI/graph")
            .method(Connection.Method.POST)
            .referrer("$KUPI/sleva/$slug")
            .header("X-Requested-With", "XMLHttpRequest")
            .data("graph[product]", productId)
            .ignoreContentType(true)
            .execute()
            .body()
        KupiParser.parseGraph(body, productId)
    }

    companion object {
        private const val GAP_MS = 450L
        private const val UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"

        /** City autocomplete; kupi only answers when the request looks like it came from its own page. */
        suspend fun cities(query: String): List<City> = withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val body = Jsoup.connect("$KUPI/get-mesto?mesto=${URLEncoder.encode(query.trim(), "UTF-8")}&sgm=1")
                .userAgent(UA)
                .timeout(15_000)
                .referrer("$KUPI/")
                .header("X-Requested-With", "XMLHttpRequest")
                .ignoreContentType(true)
                .execute()
                .body()
            KupiParser.parseCities(body)
        }
    }
}
