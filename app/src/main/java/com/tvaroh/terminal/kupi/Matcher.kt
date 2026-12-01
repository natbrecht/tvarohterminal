package com.tvaroh.terminal.kupi

import com.tvaroh.terminal.data.MatchMode
import com.tvaroh.terminal.data.WatchItem
import java.text.Normalizer
import java.util.Locale

/**
 * Decides whether a kupi.cz product belongs to a followed item.
 *
 * kupi's search is generous ("tvaroh" also returns "tvarohový dezert" and "tvarůžky"), so the
 * default SMART mode requires every query word to appear in the product name, tolerating Czech
 * endings (tvaroh/tvarohu, prsa/prsní, odtučněný/odtučněné) but not derived words
 * (tvarohový, tvarůžky). LOOSE trusts kupi's own ranking. Exclude-words always apply.
 */
object Matcher {
    private val marks = Regex("\\p{Mn}+")
    private val splitter = Regex("[^a-z0-9]+")

    fun normalize(s: String): String =
        marks.replace(Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD), "")

    fun words(s: String): List<String> = normalize(s).split(splitter).filter { it.isNotBlank() }

    fun queryWords(query: String): List<String> = words(query).filter { it.length >= 2 }

    fun wordMatches(q: String, p: String): Boolean {
        if (p == q) return true
        if (q.all { it.isDigit() }) return false
        val stem = if (q.length >= 4) q.dropLast(1) else q
        return p.startsWith(stem) && p.length <= q.length + 2
    }

    fun excludedBy(item: WatchItem, productName: String): String? {
        if (item.excludeWords.isEmpty()) return null
        val pw = words(productName)
        for (raw in item.excludeWords) {
            val ex = words(raw)
            if (ex.isEmpty()) continue
            if (ex.all { e -> pw.any { it.startsWith(e) } }) return raw
        }
        return null
    }

    fun matches(item: WatchItem, productName: String): Boolean {
        if (excludedBy(item, productName) != null) return false
        if (item.matchMode == MatchMode.LOOSE) return true
        val qw = queryWords(item.query)
        if (qw.isEmpty()) return true
        val pw = words(productName)
        return qw.all { q -> pw.any { p -> wordMatches(q, p) } }
    }
}
