package com.tvaroh.terminal

import com.tvaroh.terminal.data.MatchMode
import com.tvaroh.terminal.data.Metrics
import com.tvaroh.terminal.data.WatchItem
import com.tvaroh.terminal.kupi.KupiClient
import com.tvaroh.terminal.kupi.KupiParser
import com.tvaroh.terminal.kupi.Matcher
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class KupiParserTest {
    private val today = LocalDate.of(2026, 11, 17)

    private fun file(name: String) = File(javaClass.classLoader!!.getResource("kupi/$name")!!.toURI())
    private fun doc(name: String) = Jsoup.parse(file(name), "UTF-8", "https://www.kupi.cz/")

    @Test
    fun parsesSearchPage() {
        val page = KupiParser.parseSearch(doc("search_tvaroh.html"), today)
        println("tvaroh: ${page.products.size} products, ${page.deals.size} deals, hasNext=${page.hasNext}")
        assertTrue(page.products.size >= 10)
        assertTrue(page.deals.size >= 20)
        val first = page.products.first()
        assertEquals("47989", first.id)
        assertEquals("tvaroh-polotucny-jihocesky-madeta", first.slug)
        assertEquals("Tvaroh polotučný Jihočeský Madeta", first.name)
        assertEquals("250 g", first.amount)
        assertTrue(first.imageUrl!!.startsWith("https://img.kupi.cz/"))
        assertEquals(29.36, first.regularPrice!!, 0.001)

        val tesco = page.deals.first { it.id == "11467074" }
        assertEquals("Tesco", tesco.shop)
        assertEquals(18.90, tesco.price, 0.001)
        assertEquals(36, tesco.discountPct)
        assertEquals(75.6, tesco.perKg!!, 0.01)
        assertTrue(tesco.clubOnly)
        assertEquals(LocalDate.of(2026, 11, 18).toEpochDay(), tesco.validFrom)
        assertEquals(LocalDate.of(2026, 11, 24).toEpochDay(), tesco.validTo)
        assertTrue(tesco.upcoming)
        assertTrue(tesco.leafletUrl!!.startsWith("https://www.kupi.cz/letak/"))

        page.deals.forEach { d ->
            assertTrue("price for ${d.id}", d.price > 0)
            assertTrue("shop for ${d.id}", d.shop.isNotBlank() && d.shop != "?")
        }
        page.deals.take(8).forEach { d ->
            val p = page.products.first { it.id == d.productId }
            println("  ${p.name} | ${d.shop} ${d.price} Kč ${d.amount} | ${d.perKg?.let { "%.1f Kč/kg".format(it) }} | ${d.validityText} | club=${d.clubOnly} up=${d.upcoming}")
        }
    }

    @Test
    fun parsesOtherSearches() {
        for (name in listOf("search_parky.html", "search_odtucneny.html")) {
            val page = KupiParser.parseSearch(doc(name), today)
            println("$name: ${page.products.size} products, ${page.deals.size} deals, hasNext=${page.hasNext}")
            assertTrue(page.products.isNotEmpty())
            assertTrue(page.deals.isNotEmpty())
            assertTrue(page.deals.all { it.price > 0 })
            val withKg = page.deals.count { it.perKg != null || it.perPiece != null }
            println("  unit price known for $withKg/${page.deals.size}")
            assertTrue(withKg >= page.deals.size * 0.8)
        }
    }

    @Test
    fun validityTexts() {
        fun v(t: String) = KupiParser.parseValidity(t, today)
        assertEquals(LocalDate.of(2026, 11, 18).toEpochDay() to LocalDate.of(2026, 11, 24).toEpochDay(), v("st 18. 11.  – út 24. 11."))
        assertEquals(null to today.toEpochDay(), v("dnes končí"))
        assertEquals(null to today.plusDays(1).toEpochDay(), v("zítra končí"))
        assertEquals(null to LocalDate.of(2026, 11, 21).toEpochDay(), v("platí do soboty 21. 11."))
        assertEquals(null to null, v("aktuální"))
        // Year rollover: a January date seen in November is next year.
        assertEquals(LocalDate.of(2027, 1, 2).toEpochDay(), v("platí do soboty 2. 1.").second)
    }

    @Test
    fun unitsAndAmounts() {
        assertEquals(10.0, KupiParser.factorToKg("100 g")!!, 1e-9)
        assertEquals(1.0, KupiParser.factorToKg("1 kg")!!, 1e-9)
        assertEquals(10.0, KupiParser.factorToKg("100 ml")!!, 1e-9)
        assertEquals(1.0, KupiParser.factorToKg("1 l")!!, 1e-9)
        assertNull(KupiParser.factorToKg("1 ks"))
        assertEquals(0.25, KupiParser.amountKg("250 g")!!, 1e-9)
        assertEquals(0.5, KupiParser.amountKg("4 x 125 g")!!, 1e-9)
        assertEquals(0.5, KupiParser.amountKg("0,5 l")!!, 1e-9)
        assertNull(KupiParser.amountKg("10 ks"))
        assertEquals(1299.0, KupiParser.parseNumber("1 299,00 Kč")!!, 1e-9)
        assertEquals(18.9, KupiParser.parseNumber("18,90 Kč")!!, 1e-9)
    }

    @Test
    fun nutritionTable() {
        val n = KupiParser.parseNutrition(doc("detail_with_nutrition.html"))
        assertNotNull(n)
        assertEquals(67.0, n!!.kcal!!, 0.01)
        assertEquals(12.0, n.protein!!, 0.01)
        assertEquals(0.3, n.fat!!, 0.01)
        assertEquals(4.0, n.carbs!!, 0.01)
        assertEquals(3.5, n.sugar!!, 0.01)
        assertEquals("100 g", n.basis)
        assertNull(KupiParser.parseNutrition(doc("detail_no_nutrition.html")))
        // The user's formats: kcal per 1 g protein, Kč per g protein (at 7.56 Kč / 100 g)
        val kpp = Metrics.kcalPerProtein(n.kcal, n.protein)!!
        val czk = Metrics.kcPerProtein(75.6, n.protein)!!
        println("kcal/1g protein = %.1f, Kč/g protein = %.2f".format(kpp, czk))
        assertEquals(5.58, kpp, 0.01)
        assertEquals(0.63, czk, 0.01)
    }

    @Test
    fun priceHistoryGraph() {
        val h = KupiParser.parseGraph(file("graph.html").readText(), "170488")
        assertNotNull(h)
        assertEquals("100 g", h!!.unit)
        assertEquals(10.0, h.factor!!, 1e-9)
        assertTrue(h.low.isNotEmpty())
        assertTrue(h.low.all { it.value > 0 })
        println("graph: ${h.low.size} days with a deal, min ${h.low.minOf { it.value }} Kč/100 g")
    }

    @Test
    fun cityLookup() {
        val cities = KupiParser.parseCities(file("cities_brno.json").readText())
        assertTrue(cities.isNotEmpty())
        val brno = cities.first()
        assertEquals("Brno", brno.name)
        assertEquals("9415260", brno.aresId)
        assertEquals("3408690", brno.locId)
        println("cities: " + cities.take(4).joinToString { "${it.name} (${it.detail})" })
    }

    @Test
    fun smartMatching() {
        val tvaroh = WatchItem(id = "t", query = "odtučněný tvaroh")
        assertTrue(Matcher.matches(tvaroh, "Tvaroh měkký odtučněný z Poděbrad Milko"))
        assertTrue(Matcher.matches(tvaroh, "Odtučněný tvaroh Albert"))
        assertFalse(Matcher.matches(tvaroh, "Tvaroh polotučný Jihočeský Madeta"))
        assertFalse(Matcher.matches(tvaroh, "Tvarohový dezert odtučněný"))

        val plain = WatchItem(id = "p", query = "tvaroh")
        assertTrue(Matcher.matches(plain, "Tvaroh jemný"))
        assertFalse(Matcher.matches(plain, "Olomoucké tvarůžky"))
        assertFalse(Matcher.matches(plain, "Tvarohový krém"))
        assertFalse(Matcher.matches(plain, "Tvaroháček Milko"))

        val prsa = WatchItem(id = "k", query = "kuřecí prsa")
        assertTrue(Matcher.matches(prsa, "Kuřecí prsní řízky"))
        assertTrue(Matcher.matches(prsa, "Kuřecí prsa chlazená"))

        val parky = WatchItem(id = "s", query = "párky striptýzky")
        assertTrue(Matcher.matches(parky, "Párky Striptýzky Kostelecké uzeniny"))
        assertFalse(Matcher.matches(parky, "Párky jemné"))

        val excl = WatchItem(id = "e", query = "tvaroh", excludeWords = listOf("bio"))
        assertFalse(Matcher.matches(excl, "Tvaroh odtučněný bio Billa"))
        assertTrue(Matcher.matches(WatchItem(id = "l", query = "tvaroh", matchMode = MatchMode.LOOSE), "Tvarohový krém"))

        // On a real result page
        val page = KupiParser.parseSearch(doc("search_odtucneny.html"), today)
        val hits = page.products.filter { Matcher.matches(tvaroh, it.name) }
        val misses = page.products.filterNot { Matcher.matches(tvaroh, it.name) }
        println("odtučněný tvaroh -> matched ${hits.size}: " + hits.joinToString { it.name })
        println("  filtered out ${misses.size}: " + misses.joinToString { it.name })
        assertTrue(hits.isNotEmpty())
    }

    /** Hits kupi.cz for real. Run with KUPI_LIVE=1 ./gradlew testDebugUnitTest */
    @Test
    fun liveSearch() = runBlocking {
        assumeTrue(System.getenv("KUPI_LIVE") == "1")
        val client = KupiClient("582786", "360")
        for (q in listOf("odtučněný tvaroh", "párky striptýzky", "šunka", "skyr")) {
            val r = client.searchAll(q, maxPages = 2)
            val item = WatchItem(id = q, query = q)
            val hits = r.products.filter { Matcher.matches(item, it.name) }
            val deals = r.deals.filter { d -> hits.any { it.id == d.productId } }
            println("LIVE \"$q\": ${r.products.size} products, ${r.deals.size} deals -> matched ${hits.size} products, ${deals.size} deals")
            deals.sortedBy { it.perKg ?: Double.MAX_VALUE }.take(3).forEach { d ->
                val p = hits.first { it.id == d.productId }
                println("   ${p.name} · ${d.shop} ${d.price} Kč · ${d.perKg?.let { "%.1f Kč/kg".format(it) }} · ${d.validityText}")
            }
            assertTrue(r.products.isNotEmpty())
        }
        val p = client.search("odtučněný tvaroh").products.first { it.slug.isNotBlank() }
        val n = client.nutrition(p.slug)
        println("LIVE nutrition ${p.name}: $n")
        val h = client.history(p.id, p.slug)
        println("LIVE history ${p.name}: unit=${h?.unit} days=${h?.low?.size}")
        val cities = KupiClient.cities("Olomouc")
        println("LIVE cities: $cities")
        assertTrue(cities.isNotEmpty())
    }
}
