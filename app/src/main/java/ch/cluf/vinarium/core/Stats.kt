package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Producer
import ch.cluf.vinarium.data.model.Purchase
import ch.cluf.vinarium.data.model.Tasting
import ch.cluf.vinarium.data.model.TastingDetail
import ch.cluf.vinarium.data.model.Vintage
import ch.cluf.vinarium.data.model.Wine
import ch.cluf.vinarium.data.model.WineColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class DashboardStats(
    val totalBottles: Int,
    val inStorageCount: Int,
    val placedCount: Int,
    val parkedCount: Int,
    val consumedCount: Int,
    val giftedCount: Int,
    val lostCount: Int,
    /** In-storage bottle counts for every color (all keys present, zero-filled). */
    val inStorageByColor: Map<WineColor, Int>,
    /** In-storage bottles whose drink window ends this year or next year. */
    val toDrinkSoonCount: Int,
    /** In-storage bottles past their drink-until year. */
    val pastWindowCount: Int,
    val producerCount: Int,
    val wineCount: Int,
    val vintageCount: Int,
    val purchaseCount: Int,
    val tastingCount: Int,
    val avgTastingRating: Double?,
)

data class TastingStats(
    val year: Int,
    val month: Int,
    val countCurrentYear: Int,
    val countCurrentMonth: Int,
    val totalCount: Int,
    val avgRating: Double?,
    val best: TastingDetail?,
    val withPhotosCount: Int,
)

/** Pure dashboard and tasting statistics. */
object Stats {
    fun dashboard(
        bottles: List<BottleDetail>,
        producers: List<Producer>,
        wines: List<Wine>,
        vintages: List<Vintage>,
        purchases: List<Purchase>,
        tastings: List<Tasting>,
        currentYear: Int,
    ): DashboardStats {
        val inStorage = bottles.filter { it.bottle.status == BottleStatus.IN_STORAGE }
        val byColor = WineColor.ALL.associateWith { color ->
            inStorage.count { it.wine.color == color }
        }
        val ratings = tastings.mapNotNull { it.rating }
        return DashboardStats(
            totalBottles = bottles.size,
            inStorageCount = inStorage.size,
            placedCount = inStorage.count { it.bottle.slotId != null },
            parkedCount = inStorage.count { it.bottle.slotId == null },
            consumedCount = bottles.count { it.bottle.status == BottleStatus.CONSUMED },
            giftedCount = bottles.count { it.bottle.status == BottleStatus.GIFTED },
            lostCount = bottles.count { it.bottle.status == BottleStatus.LOST },
            inStorageByColor = byColor,
            toDrinkSoonCount = inStorage.count { DrinkWindow.needsAttention(it.vintage, currentYear) },
            pastWindowCount = inStorage.count { DrinkWindow.isPastWindow(it.vintage, currentYear) },
            producerCount = producers.size,
            wineCount = wines.size,
            vintageCount = vintages.size,
            purchaseCount = purchases.size,
            tastingCount = tastings.size,
            avgTastingRating = ratings.takeIf { it.isNotEmpty() }?.average(),
        )
    }

    fun tastingStats(
        tastings: List<TastingDetail>,
        now: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): TastingStats {
        val localDate = now.atZone(zone).toLocalDate()
        val year = localDate.year
        val month = localDate.monthValue
        var countYear = 0
        var countMonth = 0
        val ratings = mutableListOf<Double>()
        for (item in tastings) {
            item.tasting.rating?.let { ratings += it }
            val instant = Dates.parseTimestamp(item.tasting.tastedAt) ?: continue
            val d = instant.atZone(zone).toLocalDate()
            if (d.year == year) {
                countYear++
                if (d.monthValue == month) countMonth++
            }
        }
        val best = tastings
            .filter { it.tasting.rating != null }
            .sortedWith(
                compareByDescending<TastingDetail> { it.tasting.rating }
                    .thenBy { Dates.parseTimestamp(it.tasting.tastedAt) ?: Instant.MAX }
                    .thenBy { it.tasting.id },
            )
            .firstOrNull()
        return TastingStats(
            year = year,
            month = month,
            countCurrentYear = countYear,
            countCurrentMonth = countMonth,
            totalCount = tastings.size,
            avgRating = ratings.takeIf { it.isNotEmpty() }?.average(),
            best = best,
            withPhotosCount = tastings.count { it.tasting.photoFileIds.isNotEmpty() },
        )
    }

    /** Convenience: current year in UTC minus offset; kept for callers without a zone. */
    fun utcYear(now: Instant): Int = now.atZone(ZoneOffset.UTC).toLocalDate().year
}
