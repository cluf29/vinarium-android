package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.testBottle
import ch.cluf.vinarium.testDetail
import ch.cluf.vinarium.testProducer
import ch.cluf.vinarium.testPurchase
import ch.cluf.vinarium.testSlot
import ch.cluf.vinarium.testTasting
import ch.cluf.vinarium.testTastingDetail
import ch.cluf.vinarium.testVintage
import ch.cluf.vinarium.testWine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class StatsTest {

    private val inStorageRed = testDetail(
        bottle = testBottle(id = 1, slotId = 10),
        vintage = testVintage(id = 1, drinkUntilYear = 2027),
        wine = testWine(id = 1, color = WineColor.RED),
        slot = testSlot(id = 10),
    )
    private val parkedWhite = testDetail(
        bottle = testBottle(id = 2, slotId = null),
        vintage = testVintage(id = 2, drinkUntilYear = 2024),
        wine = testWine(id = 2, color = WineColor.WHITE),
    )
    private val consumedRose = testDetail(
        bottle = testBottle(id = 3, status = BottleStatus.CONSUMED),
        vintage = testVintage(id = 3),
        wine = testWine(id = 3, color = WineColor.ROSE),
    )

    @Test
    fun `dashboard counts bottles by status and placement`() {
        val stats = Stats.dashboard(
            bottles = listOf(inStorageRed, parkedWhite, consumedRose),
            producers = listOf(testProducer()),
            wines = listOf(testWine(id = 1), testWine(id = 2), testWine(id = 3)),
            vintages = listOf(testVintage(id = 1), testVintage(id = 2), testVintage(id = 3)),
            purchases = listOf(testPurchase()),
            tastings = emptyList(),
            currentYear = 2026,
        )
        assertEquals(3, stats.totalBottles)
        assertEquals(2, stats.inStorageCount)
        assertEquals(1, stats.placedCount)
        assertEquals(1, stats.parkedCount)
        assertEquals(1, stats.consumedCount)
        assertEquals(0, stats.giftedCount)
        assertEquals(0, stats.lostCount)
        assertEquals(1, stats.producerCount)
        assertEquals(3, stats.wineCount)
        assertEquals(3, stats.vintageCount)
        assertEquals(1, stats.purchaseCount)
    }

    @Test
    fun `dashboard color distribution covers every color with zero fill`() {
        val stats = Stats.dashboard(
            bottles = listOf(inStorageRed, parkedWhite, consumedRose),
            producers = emptyList(),
            wines = emptyList(),
            vintages = emptyList(),
            purchases = emptyList(),
            tastings = emptyList(),
            currentYear = 2026,
        )
        assertEquals(WineColor.entries.size, stats.inStorageByColor.size)
        assertEquals(1, stats.inStorageByColor[WineColor.RED])
        assertEquals(1, stats.inStorageByColor[WineColor.WHITE])
        assertEquals(0, stats.inStorageByColor[WineColor.ROSE])
        assertEquals(0, stats.inStorageByColor[WineColor.SPARKLING])
    }

    @Test
    fun `dashboard drink window counters use in-storage bottles only`() {
        val stats = Stats.dashboard(
            bottles = listOf(inStorageRed, parkedWhite, consumedRose),
            producers = emptyList(),
            wines = emptyList(),
            vintages = emptyList(),
            purchases = emptyList(),
            tastings = emptyList(),
            currentYear = 2026,
        )
        assertEquals(2, stats.toDrinkSoonCount)
        assertEquals(1, stats.pastWindowCount)
    }

    @Test
    fun `dashboard averages tasting ratings`() {
        val stats = Stats.dashboard(
            bottles = emptyList(),
            producers = emptyList(),
            wines = emptyList(),
            vintages = emptyList(),
            purchases = emptyList(),
            tastings = listOf(
                testTasting(id = 1, rating = 7.0),
                testTasting(id = 2, rating = 9.0),
                testTasting(id = 3, rating = null),
            ),
            currentYear = 2026,
        )
        assertEquals(3, stats.tastingCount)
        assertEquals(8.0, stats.avgTastingRating!!, 1e-9)
    }

    @Test
    fun `tasting stats counts year month total average and photos`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        val items = listOf(
            testTastingDetail(testTasting(id = 1, tastedAt = "2026-12-01T10:00:00+00:00", rating = 8.0, photoFileIds = listOf(5))),
            testTastingDetail(testTasting(id = 2, tastedAt = "2026-03-15T10:00:00+00:00", rating = 9.0)),
            testTastingDetail(testTasting(id = 3, tastedAt = "2025-12-15T10:00:00+00:00", rating = null)),
        )
        val stats = Stats.tastingStats(items, now, ZoneOffset.UTC)
        assertEquals(2026, stats.year)
        assertEquals(12, stats.month)
        assertEquals(2, stats.countCurrentYear)
        assertEquals(1, stats.countCurrentMonth)
        assertEquals(3, stats.totalCount)
        assertEquals(8.5, stats.avgRating!!, 1e-9)
        assertEquals(1, stats.withPhotosCount)
    }

    @Test
    fun `tasting stats picks highest rating as best with deterministic tie break`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        val best = testTastingDetail(testTasting(id = 2, tastedAt = "2026-05-01T10:00:00+00:00", rating = 9.5))
        val items = listOf(
            testTastingDetail(testTasting(id = 1, tastedAt = "2026-06-01T10:00:00+00:00", rating = 9.5)),
            best,
        )
        val stats = Stats.tastingStats(items, now, ZoneOffset.UTC)
        assertEquals(2L, stats.best!!.tastingId)
    }

    @Test
    fun `tasting stats handles empty list`() {
        val stats = Stats.tastingStats(emptyList(), Instant.parse("2026-12-31T12:00:00Z"), ZoneOffset.UTC)
        assertEquals(0, stats.totalCount)
        assertEquals(0, stats.countCurrentYear)
        assertNull(stats.avgRating)
        assertNull(stats.best)
    }

    @Test
    fun `tasting stats uses provided time zone for month boundary`() {
        val now = Instant.parse("2027-01-01T00:30:00Z") // 2026-12-31 19:30 in New York
        val items = listOf(testTastingDetail(testTasting(tastedAt = "2026-12-31T23:00:00+00:00", rating = 8.0)))
        val utc = Stats.tastingStats(items, now, ZoneOffset.UTC)
        assertEquals(2027, utc.year)
        assertEquals(0, utc.countCurrentYear)
        val newYork = Stats.tastingStats(items, now, java.time.ZoneId.of("America/New_York"))
        assertEquals(2026, newYork.year)
        assertEquals(12, newYork.month)
        assertEquals(1, newYork.countCurrentYear)
        assertEquals(1, newYork.countCurrentMonth)
    }
}
