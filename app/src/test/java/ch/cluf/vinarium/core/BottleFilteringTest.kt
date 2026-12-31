package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.testBottle
import ch.cluf.vinarium.testDetail
import ch.cluf.vinarium.testProducer
import ch.cluf.vinarium.testPurchase
import ch.cluf.vinarium.testSlot
import ch.cluf.vinarium.testVintage
import ch.cluf.vinarium.testWine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BottleFilteringTest {

    private val red2020 = testDetail(
        bottle = testBottle(id = 1, slotId = 10),
        purchase = testPurchase(id = 1, purchasedAt = "2024-01-10T10:00:00+00:00"),
        vintage = testVintage(id = 10, year = 2020, sweetness = Sweetness.DRY, drinkUntilYear = 2028),
        wine = testWine(id = 10, producerId = 1, name = "Merlot", color = WineColor.RED),
        producer = testProducer(id = 1, name = "Domaine A"),
        slot = testSlot(id = 10),
        avgRating = 7.5,
    )
    private val white2022 = testDetail(
        bottle = testBottle(id = 2, slotId = null),
        purchase = testPurchase(id = 2, purchasedAt = "2026-05-01T10:00:00+00:00"),
        vintage = testVintage(id = 11, year = 2022, sweetness = Sweetness.OFF_DRY, drinkUntilYear = 2035),
        wine = testWine(id = 11, producerId = 2, name = "Fendant", color = WineColor.WHITE),
        producer = testProducer(id = 2, name = "Cave B"),
        avgRating = 9.0,
    )
    private val consumed = testDetail(
        bottle = testBottle(id = 3, slotId = null, status = BottleStatus.CONSUMED),
        purchase = testPurchase(id = 3),
        vintage = testVintage(id = 12, year = 2018),
        wine = testWine(id = 12, producerId = 1, name = "Syrah", color = WineColor.RED),
        producer = testProducer(id = 1, name = "Domaine A"),
    )
    private val all = listOf(red2020, white2022, consumed)

    @Test
    fun `filter by status`() {
        val result = BottleFiltering.apply(all, BottleFilter(status = BottleStatus.IN_STORAGE))
        assertEquals(listOf(1L, 2L), result.map { it.bottleId })
    }

    @Test
    fun `filter by color year producer sweetness`() {
        assertEquals(listOf(1L), BottleFiltering.apply(all, BottleFilter(color = WineColor.RED, status = BottleStatus.IN_STORAGE)).map { it.bottleId })
        assertEquals(listOf(2L), BottleFiltering.apply(all, BottleFilter(year = 2022)).map { it.bottleId })
        assertEquals(listOf(1L, 3L), BottleFiltering.apply(all, BottleFilter(producerId = 1)).map { it.bottleId })
        assertEquals(listOf(2L), BottleFiltering.apply(all, BottleFilter(sweetness = Sweetness.OFF_DRY)).map { it.bottleId })
    }

    @Test
    fun `filter drink before year uses drinkUntilYear inclusively`() {
        assertEquals(listOf(1L), BottleFiltering.apply(all, BottleFilter(drinkBeforeYear = 2028)).map { it.bottleId })
        assertEquals(emptyList<Long>(), BottleFiltering.apply(all, BottleFilter(drinkBeforeYear = 2027)).map { it.bottleId })
    }

    @Test
    fun `parkedOnly keeps only in-storage bottles without slot`() {
        val result = BottleFiltering.apply(all, BottleFilter(parkedOnly = true))
        assertEquals(listOf(2L), result.map { it.bottleId })
        assertTrue(result.single().isParked)
    }

    @Test
    fun `text query combines with other filters`() {
        val result = BottleFiltering.apply(all, BottleFilter(status = BottleStatus.IN_STORAGE, query = "fendant"))
        assertEquals(listOf(2L), result.map { it.bottleId })
    }

    @Test
    fun `sort by name producer year and purchase date`() {
        assertEquals(listOf(2L, 1L, 3L), BottleFiltering.sort(all, BottleSort.NAME).map { it.bottleId })
        assertEquals(listOf(2L, 1L, 3L), BottleFiltering.sort(all, BottleSort.PRODUCER).map { it.bottleId })
        assertEquals(listOf(2L, 1L, 3L), BottleFiltering.sort(all, BottleSort.YEAR_DESC).map { it.bottleId })
        assertEquals(listOf(3L, 1L, 2L), BottleFiltering.sort(all, BottleSort.YEAR_ASC).map { it.bottleId })
        assertEquals(listOf(3L, 2L, 1L), BottleFiltering.sort(all, BottleSort.RECENT_PURCHASE).map { it.bottleId })
    }

    @Test
    fun `sort by rating puts unrated last`() {
        assertEquals(listOf(2L, 1L, 3L), BottleFiltering.sort(all, BottleSort.RATING_DESC).map { it.bottleId })
    }

    @Test
    fun `sort by drink until puts unknown last`() {
        val result = BottleFiltering.sort(all, BottleSort.DRINK_UNTIL_ASC)
        assertEquals(listOf(1L, 2L), result.take(2).map { it.bottleId })
        assertEquals(3L, result.last().bottleId)
    }
}
