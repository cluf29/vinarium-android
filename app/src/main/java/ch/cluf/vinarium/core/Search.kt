package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.WineWithProducer
import java.text.Normalizer
import java.util.Locale

/**
 * Accent- and case-insensitive full-text matching for producer, wine, vintage
 * year and barcode, plus exact barcode matching. Every whitespace-separated
 * query token must match somewhere in the haystack (AND semantics).
 */
object Search {
    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val WHITESPACE = Regex("\\s+")

    fun normalize(text: String): String {
        val lowered = text.trim().lowercase(Locale.ROOT)
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        return decomposed.replace(COMBINING_MARKS, "").replace(WHITESPACE, " ").trim()
    }

    fun tokens(query: String): List<String> =
        normalize(query).split(' ').filter { it.isNotEmpty() }

    fun matchesText(haystacks: List<String?>, query: String): Boolean {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return true
        val haystack = haystacks.filterNotNull().joinToString(" ") { normalize(it) }
        return tokens.all { haystack.contains(it) }
    }

    fun matchesBarcode(barcode: String?, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        val b = barcode?.trim() ?: return false
        return b.equals(q, ignoreCase = true)
    }

    fun matchesBottle(item: BottleDetail, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (matchesBarcode(item.wine.barcode, q)) return true
        return matchesText(
            listOf(
                item.producer.name,
                item.wine.name,
                item.wine.appellation,
                item.wine.barcode,
                item.vintage.year.toString(),
                item.vintage.grapeVarieties,
            ),
            q,
        )
    }

    fun matchesWine(item: WineWithProducer, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (matchesBarcode(item.wine.barcode, q)) return true
        return matchesText(
            listOf(item.producerName, item.wine.name, item.wine.appellation, item.wine.barcode),
            q,
        )
    }

    fun matchesProducer(producer: Producer, query: String): Boolean =
        matchesText(listOf(producer.name, producer.country, producer.region), query)
}
