package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.testBottle
import ch.cluf.vinarium.testDetail
import ch.cluf.vinarium.testProducer
import ch.cluf.vinarium.testPurchase
import ch.cluf.vinarium.testSlot
import ch.cluf.vinarium.testVintage
import ch.cluf.vinarium.testWine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InventoryReportTest {

    private val date = LocalDate.of(2027, 1, 1)

    private fun detail(
        bottleId: Long,
        producerId: Long,
        producerName: String,
        wineId: Long,
        wineName: String,
        year: Int,
        price: Double? = 10.0,
        currency: String? = "EUR",
        sizeMl: Int = 750,
        status: BottleStatus = BottleStatus.IN_STORAGE,
        color: WineColor = WineColor.RED,
        vintageId: Long = wineId * 1000 + year,
    ): BottleDetail {
        val producer = testProducer(id = producerId, name = producerName)
        val wine = testWine(id = wineId, producerId = producerId, name = wineName, color = color)
        val vintage = testVintage(id = vintageId, wineId = wineId, year = year)
        val purchase = testPurchase(
            id = bottleId,
            vintageId = vintage.id,
            unitPrice = price,
            currency = currency,
            bottleSizeMl = sizeMl,
        )
        val bottle = testBottle(id = bottleId, purchaseId = purchase.id, status = status)
        return testDetail(bottle = bottle, purchase = purchase, vintage = vintage, wine = wine, producer = producer)
    }

    @Test
    fun `groups by producer then wine then vintage with sorted order`() {
        val bottles = listOf(
            detail(1, 1, "Zoé Vins", 10, "Merlot", 2019, price = 20.0),
            detail(2, 1, "Zoé Vins", 10, "Merlot", 2020, price = 25.0),
            detail(3, 1, "Zoé Vins", 10, "Merlot", 2020, price = 25.0),
            detail(4, 1, "Zoé Vins", 11, "Chardonnay", 2021, price = 30.0),
            detail(5, 2, "Albert Cave", 20, "Syrah", 2018, price = 15.0),
        )

        val report = InventoryReport.build(bottles, date)

        assertEquals(date, report.generatedOn)
        assertEquals(5, report.totalBottles)
        assertEquals(2, report.producerCount)
        assertEquals(3, report.wineCount)
        assertEquals(4, report.vintageCount)
        assertEquals(listOf("Albert Cave", "Zoé Vins"), report.producers.map { it.name })

        val zoe = report.producers[1]
        assertEquals(4, zoe.bottleCount)
        assertEquals(listOf("Chardonnay", "Merlot"), zoe.wines.map { it.name })
        assertEquals(WineColor.RED, zoe.wines[1].color)
        val merlot = zoe.wines[1]
        assertEquals(listOf(2020, 2019), merlot.vintages.map { it.year })
        assertEquals(2, merlot.vintages[0].rows.single().quantity)
        assertEquals(1, merlot.vintages[1].rows.single().quantity)
    }

    @Test
    fun `missing price leaves line value empty and is excluded from totals`() {
        val bottles = listOf(
            detail(1, 1, "Domaine", 10, "Rouge", 2020, price = 12.0, currency = "EUR"),
            detail(2, 1, "Domaine", 10, "Rouge", 2020, price = 12.0, currency = "EUR"),
            detail(3, 1, "Domaine", 10, "Rouge", 2020, price = null, currency = "EUR"),
        )

        val report = InventoryReport.build(bottles, date)
        val rows = report.producers.single().wines.single().vintages.single().rows

        assertEquals(2, rows.size)
        val priced = rows.single { it.unitPrice != null }
        assertEquals(2, priced.quantity)
        assertEquals(12.0, priced.unitPrice!!, 0.0)
        assertEquals("EUR", priced.currency)
        assertEquals(24.0, priced.lineTotal!!, 0.0)
        val unpriced = rows.single { it.unitPrice == null }
        assertEquals(1, unpriced.quantity)
        assertNull(unpriced.currency)
        assertNull(unpriced.lineTotal)
        assertEquals(listOf(CurrencyAmount("EUR", 24.0)), report.knownValueTotals)
        assertEquals(3, report.totalBottles)
        assertTrue(report.hasKnownValue)
    }

    @Test
    fun `no purchase price yields no known value total`() {
        val bottles = listOf(
            detail(1, 1, "Domaine", 10, "Blanc", 2022, price = null),
            detail(2, 1, "Domaine", 10, "Blanc", 2022, price = null, sizeMl = 500),
        )

        val report = InventoryReport.build(bottles, date)

        assertFalse(report.isEmpty)
        assertFalse(report.hasKnownValue)
        assertTrue(report.knownValueTotals.isEmpty())
        val rows = report.producers.single().wines.single().vintages.single().rows
        assertEquals(listOf(500, 750), rows.map { it.bottleSizeMl })
        assertTrue(rows.all { it.lineTotal == null && it.currency == null })
    }

    @Test
    fun `same vintage with different formats or prices yields separate sorted rows`() {
        val bottles = listOf(
            detail(1, 1, "Domaine", 10, "Rouge", 2020, price = 12.0, sizeMl = 750),
            detail(2, 1, "Domaine", 10, "Rouge", 2020, price = 12.0, sizeMl = 750),
            detail(3, 1, "Domaine", 10, "Rouge", 2020, price = 14.0, sizeMl = 750),
            detail(4, 1, "Domaine", 10, "Rouge", 2020, price = 8.0, sizeMl = 500),
        )

        val report = InventoryReport.build(bottles, date)
        val rows = report.producers.single().wines.single().vintages.single().rows

        assertEquals(3, rows.size)
        assertEquals(500, rows[0].bottleSizeMl)
        assertEquals(8.0, rows[0].lineTotal!!, 0.0)
        assertEquals(750, rows[1].bottleSizeMl)
        assertEquals(12.0, rows[1].unitPrice!!, 0.0)
        assertEquals(2, rows[1].quantity)
        assertEquals(24.0, rows[1].lineTotal!!, 0.0)
        assertEquals(750, rows[2].bottleSizeMl)
        assertEquals(14.0, rows[2].lineTotal!!, 0.0)
        assertEquals(listOf(CurrencyAmount("EUR", 8.0 + 24.0 + 14.0)), report.knownValueTotals)
    }

    @Test
    fun `totals are grouped by currency and missing currency defaults to EUR`() {
        val bottles = listOf(
            detail(1, 1, "Domaine", 10, "Rouge", 2020, price = 10.0, currency = null),
            detail(2, 1, "Domaine", 10, "Rouge", 2020, price = 5.0, currency = " chf "),
            detail(3, 1, "Domaine", 10, "Rouge", 2020, price = 20.0, currency = "eur"),
        )

        val report = InventoryReport.build(bottles, date)

        val rows = report.producers.single().wines.single().vintages.single().rows
        assertEquals(listOf("CHF", "EUR", "EUR"), rows.map { it.currency })
        assertEquals(
            listOf(CurrencyAmount("CHF", 5.0), CurrencyAmount("EUR", 30.0)),
            report.knownValueTotals,
        )
    }

    @Test
    fun `only bottles in storage are included`() {
        val bottles = listOf(
            detail(1, 1, "Domaine", 10, "Rouge", 2020),
            detail(2, 1, "Domaine", 10, "Rouge", 2020, status = BottleStatus.CONSUMED),
            detail(3, 1, "Domaine", 10, "Rouge", 2020, status = BottleStatus.GIFTED),
            detail(4, 1, "Domaine", 10, "Rouge", 2020, status = BottleStatus.LOST),
        )

        val report = InventoryReport.build(bottles, date)

        assertEquals(1, report.totalBottles)
        assertEquals(1, report.producerCount)
        assertEquals(1, report.wineCount)
        assertEquals(1, report.vintageCount)
        assertEquals(1, report.producers.single().wines.single().vintages.single().rows.single().quantity)
    }

    @Test
    fun `empty input produces an empty report`() {
        val report = InventoryReport.build(emptyList(), date)

        assertTrue(report.isEmpty)
        assertEquals(0, report.totalBottles)
        assertEquals(0, report.producerCount)
        assertEquals(0, report.wineCount)
        assertEquals(0, report.vintageCount)
        assertTrue(report.producers.isEmpty())
        assertTrue(report.knownValueTotals.isEmpty())
        assertFalse(report.hasKnownValue)
    }

    @Test
    fun `only non-storage bottles produce an empty report`() {
        val bottles = listOf(
            detail(1, 1, "Domaine", 10, "Rouge", 2020, status = BottleStatus.CONSUMED),
            detail(2, 1, "Domaine", 10, "Rouge", 2020, status = BottleStatus.LOST),
        )

        val report = InventoryReport.build(bottles, date)

        assertTrue(report.isEmpty)
        assertEquals(0, report.totalBottles)
    }

    @Test
    fun `cellar scoped report only counts bottles placed in that cellar slots`() {
        fun placed(bottleId: Long, slotId: Long?, producerId: Long, wineId: Long): BottleDetail {
            val producer = testProducer(id = producerId, name = "Domaine $producerId")
            val wine = testWine(id = wineId, producerId = producerId, name = "Vin $wineId")
            val vintage = testVintage(id = wineId * 100, wineId = wineId, year = 2020)
            val purchase = testPurchase(id = bottleId, vintageId = vintage.id, unitPrice = 10.0)
            val bottle = testBottle(id = bottleId, purchaseId = purchase.id, slotId = slotId)
            val slot = slotId?.let { testSlot(id = it) }
            return testDetail(bottle = bottle, purchase = purchase, vintage = vintage, wine = wine, producer = producer, slot = slot)
        }

        val bottles = listOf(
            placed(1, 11, 1, 10),
            placed(2, 12, 1, 10),
            placed(3, 21, 2, 20),
            placed(4, null, 3, 30),
            placed(5, 11, 1, 10).copy(bottle = testBottle(id = 5, purchaseId = 5, slotId = null, status = BottleStatus.CONSUMED)),
        )

        val cellarA = InventoryReport.buildForCellar(bottles, date, setOf(11L, 12L))
        assertEquals(2, cellarA.totalBottles)
        assertEquals(1, cellarA.producerCount)
        assertEquals(listOf("Domaine 1"), cellarA.producers.map { it.name })

        val cellarB = InventoryReport.buildForCellar(bottles, date, setOf(21L))
        assertEquals(1, cellarB.totalBottles)
        assertEquals(listOf("Domaine 2"), cellarB.producers.map { it.name })

        val empty = InventoryReport.buildForCellar(bottles, date, emptySet())
        assertTrue(empty.isEmpty)
    }

    @Test
    fun `duplicate vintages of the same year in one wine are merged`() {
        val bottles = listOf(
            detail(1, 1, "Domaine", 10, "Rouge", 2020, vintageId = 501),
            detail(2, 1, "Domaine", 10, "Rouge", 2020, vintageId = 502),
        )

        val report = InventoryReport.build(bottles, date)
        val vintages = report.producers.single().wines.single().vintages

        assertEquals(1, vintages.size)
        assertEquals(2, vintages.single().rows.single().quantity)
        assertEquals(1, report.vintageCount)
    }
}
