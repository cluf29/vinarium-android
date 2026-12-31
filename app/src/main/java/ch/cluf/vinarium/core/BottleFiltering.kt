package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.WineColor
import java.time.Instant

/**
 * Filter criteria for the bottle list. A null field means "no constraint".
 * [parkedOnly] restricts to in-storage bottles without a slot.
 */
data class BottleFilter(
    val status: BottleStatus? = null,
    val color: WineColor? = null,
    val year: Int? = null,
    val producerId: Long? = null,
    val sweetness: Sweetness? = null,
    /** Keep vintages whose drinkUntilYear is known and <= this year. */
    val drinkBeforeYear: Int? = null,
    val query: String? = null,
    val parkedOnly: Boolean = false,
)

enum class BottleSort {
    NAME,
    PRODUCER,
    YEAR_DESC,
    YEAR_ASC,
    RECENT_PURCHASE,
    DRINK_UNTIL_ASC,
    RATING_DESC,
}

/** Pure filtering and sorting over denormalized bottle details. */
object BottleFiltering {
    fun matches(item: BottleDetail, filter: BottleFilter): Boolean {
        if (filter.status != null && item.bottle.status != filter.status) return false
        if (filter.color != null && item.wine.color != filter.color) return false
        if (filter.year != null && item.vintage.year != filter.year) return false
        if (filter.producerId != null && item.producer.id != filter.producerId) return false
        if (filter.sweetness != null && item.vintage.sweetness != filter.sweetness) return false
        if (filter.drinkBeforeYear != null &&
            !DrinkWindow.isToDrinkBefore(item.vintage, filter.drinkBeforeYear)
        ) return false
        if (filter.parkedOnly && !item.isParked) return false
        val query = filter.query
        if (!query.isNullOrBlank() && !Search.matchesBottle(item, query)) return false
        return true
    }

    fun apply(items: List<BottleDetail>, filter: BottleFilter): List<BottleDetail> =
        items.filter { matches(it, filter) }

    fun sort(items: List<BottleDetail>, sort: BottleSort): List<BottleDetail> {
        val comparator: Comparator<BottleDetail> = when (sort) {
            BottleSort.NAME -> compareBy<BottleDetail> { Search.normalize(it.wine.name) }
                .thenByDescending { it.vintage.year }
                .thenBy { it.bottleId }

            BottleSort.PRODUCER -> compareBy<BottleDetail> { Search.normalize(it.producer.name) }
                .thenBy { Search.normalize(it.wine.name) }
                .thenByDescending { it.vintage.year }
                .thenBy { it.bottleId }

            BottleSort.YEAR_DESC -> compareByDescending<BottleDetail> { it.vintage.year }
                .thenBy { Search.normalize(it.wine.name) }
                .thenBy { it.bottleId }

            BottleSort.YEAR_ASC -> compareBy<BottleDetail> { it.vintage.year }
                .thenBy { Search.normalize(it.wine.name) }
                .thenBy { it.bottleId }

            BottleSort.RECENT_PURCHASE -> compareByDescending<BottleDetail> { purchaseEpoch(it) }
                .thenBy { it.bottleId }

            BottleSort.DRINK_UNTIL_ASC -> Comparator<BottleDetail> { a, b ->
                val ua = a.vintage.drinkUntilYear
                val ub = b.vintage.drinkUntilYear
                when {
                    ua == null && ub == null -> 0
                    ua == null -> 1
                    ub == null -> -1
                    else -> ua.compareTo(ub)
                }
            }.thenBy { it.bottleId }

            BottleSort.RATING_DESC -> Comparator<BottleDetail> { a, b ->
                val ra = a.avgRating
                val rb = b.avgRating
                when {
                    ra == null && rb == null -> 0
                    ra == null -> 1
                    rb == null -> -1
                    else -> rb.compareTo(ra)
                }
            }.thenBy { it.bottleId }
        }
        return items.sortedWith(comparator)
    }

    fun filterAndSort(
        items: List<BottleDetail>,
        filter: BottleFilter = BottleFilter(),
        sort: BottleSort = BottleSort.RECENT_PURCHASE,
    ): List<BottleDetail> = sort(apply(items, filter), sort)

    private fun purchaseEpoch(item: BottleDetail): Long =
        Dates.parseTimestamp(item.purchase.purchasedAt)?.toEpochMilli() ?: Long.MIN_VALUE
}
