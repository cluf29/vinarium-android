package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.export.CellarCsvNaming
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.testBottle
import ch.cluf.vinarium.testDetail
import ch.cluf.vinarium.testProducer
import ch.cluf.vinarium.testPurchase
import ch.cluf.vinarium.testSlot
import ch.cluf.vinarium.testVintage
import ch.cluf.vinarium.testWine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class CellarCsvTest {

    private val utc = ZoneOffset.UTC

    private fun dataLines(content: String): List<String> =
        content.removePrefix(CellarCsv.BOM.toString()).split("\n").drop(1).dropLastWhile { it.isEmpty() }

    private fun columns(line: String): List<String> = line.split(";")

    private fun detail(
        id: Long = 1L,
        producerName: String = "Domaine A",
        wineName: String = "Fendant",
        year: Int = 2022,
        slotId: Long? = null,
        status: BottleStatus = BottleStatus.IN_STORAGE,
        notes: String? = null,
    ): BottleDetail {
        val producer = testProducer(id = 1, name = producerName)
        val wine = testWine(id = 1, producerId = 1, name = wineName, color = WineColor.WHITE)
        val vintage = testVintage(id = 1, wineId = 1, year = year)
        val purchase = testPurchase(id = 1, vintageId = 1)
        val bottle = testBottle(id = id, purchaseId = 1, slotId = slotId, status = status).copy(notes = notes)
        val slot = slotId?.let { testSlot(id = it) }
        return testDetail(bottle = bottle, purchase = purchase, vintage = vintage, wine = wine, producer = producer, slot = slot)
    }

    @Test
    fun `header uses stable English labels and utf8 bom`() {
        val document = CellarCsv.build(emptyList(), zone = utc)

        assertEquals(
            listOf(
                "Producer", "Wine", "Color", "Vintage", "Grape Varieties",
                "Drink from", "Drink until", "Purchase date", "Vendor", "Price",
                "Currency", "Bottle size (ml)", "Status", "Rating", "Notes",
                "Appellation", "Country", "Region", "Location",
            ),
            CellarCsv.HEADERS,
        )
        assertEquals('\uFEFF', document.content.first())
        assertEquals(0, document.rowCount)
        val lines = document.content.removePrefix("\uFEFF").split("\n")
        assertEquals(CellarCsv.HEADERS.joinToString(";"), lines[0])
        assertEquals("", lines[1])
        val bytes = document.content.toByteArray(Charsets.UTF_8)
        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.copyOfRange(0, 3))
    }

    @Test
    fun `escapes separators quotes newlines and spreadsheet formulas`() {
        assertEquals("", CellarCsv.escape(null))
        assertEquals("", CellarCsv.escape(""))
        assertEquals("Riesling", CellarCsv.escape("Riesling"))
        assertEquals("'=SUM(A1:A2)", CellarCsv.escape("=SUM(A1:A2)"))
        assertEquals("'+1+1", CellarCsv.escape("+1+1"))
        assertEquals("'-1", CellarCsv.escape("-1"))
        assertEquals("'@SUM(A1)", CellarCsv.escape("@SUM(A1)"))
        assertEquals("'\tx", CellarCsv.escape("\tx"))
        assertEquals("\"'\rx\"", CellarCsv.escape("\rx"))
        assertEquals("\"'=A1;B1\"", CellarCsv.escape("=A1;B1"))
        assertEquals("\"'=A\"\"1\"", CellarCsv.escape("=A\"1"))
        assertEquals("\"a;b\"", CellarCsv.escape("a;b"))
        assertEquals("\"a\"\"b\"", CellarCsv.escape("a\"b"))
        assertEquals("\"a\nb\"", CellarCsv.escape("a\nb"))
        assertEquals("\"a\r\nb\"", CellarCsv.escape("a\r\nb"))
    }

    @Test
    fun `builds a full row with stable values and location`() {
        val producer = testProducer(id = 1, name = "Domaine A", country = "Suisse", region = "Valais")
        val wine = testWine(
            id = 10,
            producerId = 1,
            name = "Fendant",
            color = WineColor.WHITE,
            appellation = "AOC Valais",
        )
        val vintage = testVintage(
            id = 100,
            wineId = 10,
            year = 2022,
            grapeVarieties = "Chasselas",
            drinkFromYear = 2024,
            drinkUntilYear = 2030,
        )
        val purchase = testPurchase(
            id = 1000,
            vintageId = 100,
            purchasedAt = "2026-06-01T10:00:00+00:00",
            vendor = "Cave test",
            unitPrice = 18.5,
            currency = "CHF",
            bottleSizeMl = 750,
        )
        val bottle = testBottle(id = 2000, purchaseId = 1000, slotId = 50).copy(
            notes = "Note; avec \"guillemets\"\net saut",
        )
        val slot = testSlot(id = 50, compartmentId = 7, level = 1, row = SlotRow.BACK, column = 2)
        val item = testDetail(
            bottle = bottle,
            purchase = purchase,
            vintage = vintage,
            wine = wine,
            producer = producer,
            slot = slot,
        )

        val document = CellarCsv.build(
            bottles = listOf(item),
            maxRatingByBottleId = mapOf(2000L to 8.5),
            zone = utc,
        )

        assertEquals(1, document.rowCount)
        val expected = "Domaine A;Fendant;white;2022;Chasselas;2024;2030;2026-06-01;Cave test;18.5;CHF;750;" +
            "in_storage;8.5;\"Note; avec \"\"guillemets\"\"\net saut\";" +
            "AOC Valais;Suisse;Valais;Étagère 1 · Casier 1 · L2 back C3"
        assertEquals(
            "\uFEFF" + CellarCsv.HEADERS.joinToString(";") + "\n" + expected + "\n",
            document.content,
        )
    }

    @Test
    fun `missing optional values produce empty cells`() {
        val producer = testProducer(id = 1, name = "Prod", country = null, region = null)
        val wine = testWine(id = 1, producerId = 1, name = "Vin", color = WineColor.RED, appellation = null)
        val vintage = testVintage(
            id = 1,
            wineId = 1,
            year = 2020,
            grapeVarieties = null,
            drinkFromYear = null,
            drinkUntilYear = null,
        )
        val purchase = testPurchase(
            id = 1,
            vintageId = 1,
            purchasedAt = "",
            vendor = null,
            unitPrice = null,
            currency = null,
            bottleSizeMl = 750,
        )
        val bottle = testBottle(id = 1, purchaseId = 1).copy(notes = null)
        val item = testDetail(
            bottle = bottle,
            purchase = purchase,
            vintage = vintage,
            wine = wine,
            producer = producer,
        )

        val document = CellarCsv.build(listOf(item), zone = utc)

        assertEquals(1, document.rowCount)
        assertEquals(
            listOf(
                "Prod", "Vin", "red", "2020", "", "", "", "", "", "", "",
                "750", "in_storage", "", "", "", "", "", "",
            ).joinToString(";"),
            dataLines(document.content).single(),
        )
    }

    @Test
    fun `empty cellar exports header only`() {
        val document = CellarCsv.build(emptyList(), cellarSlotIds = setOf(1L, 2L), zone = utc)

        assertEquals(0, document.rowCount)
        assertEquals(
            "\uFEFF" + CellarCsv.HEADERS.joinToString(";") + "\n",
            document.content,
        )
    }

    @Test
    fun `active cellar scope excludes parked and other cellar bottles while all includes them`() {
        val bottles = listOf(
            detail(id = 1, slotId = 11, notes = "A1"),
            detail(id = 2, slotId = 12, notes = "A2"),
            detail(id = 3, slotId = 21, notes = "B1"),
            detail(id = 4, slotId = null, notes = "parked"),
            detail(id = 5, slotId = null, status = BottleStatus.CONSUMED, notes = "drunk"),
        )

        val cellarA = CellarCsv.build(bottles, cellarSlotIds = setOf(11L, 12L), zone = utc)
        assertEquals(2, cellarA.rowCount)
        assertEquals(listOf("A1", "A2"), dataLines(cellarA.content).map { columns(it)[14] })

        val cellarB = CellarCsv.build(bottles, cellarSlotIds = setOf(21L), zone = utc)
        assertEquals(1, cellarB.rowCount)
        assertEquals(listOf("B1"), dataLines(cellarB.content).map { columns(it)[14] })

        val noActiveCellar = CellarCsv.build(bottles, cellarSlotIds = emptySet(), zone = utc)
        assertEquals(0, noActiveCellar.rowCount)

        val all = CellarCsv.build(bottles, cellarSlotIds = null, zone = utc)
        assertEquals(5, all.rowCount)
        val notes = dataLines(all.content).map { columns(it)[14] }
        assertEquals(listOf("A1", "A2", "B1", "parked", "drunk"), notes)
        val statuses = dataLines(all.content).map { columns(it)[12] }
        assertEquals(
            listOf("in_storage", "in_storage", "in_storage", "in_storage", "consumed"),
            statuses,
        )
    }

    @Test
    fun `rows are sorted by producer wine and newest vintage first`() {
        fun item(id: Long, producer: String, wine: String, year: Int): BottleDetail {
            val p = testProducer(id = id, name = producer)
            val w = testWine(id = id, producerId = id, name = wine)
            val v = testVintage(id = id, wineId = id, year = year)
            val pu = testPurchase(id = id, vintageId = id)
            val b = testBottle(id = id, purchaseId = id)
            return testDetail(bottle = b, purchase = pu, vintage = v, wine = w, producer = p)
        }

        val document = CellarCsv.build(
            listOf(
                item(1, "Zoé Vins", "Merlot", 2019),
                item(2, "Zoé Vins", "Merlot", 2020),
                item(3, "Albert Cave", "Syrah", 2018),
                item(4, "Zoé Vins", "Chardonnay", 2021),
            ),
            zone = utc,
        )

        val rows = dataLines(document.content).map { columns(it) }
        assertEquals(
            listOf(
                "Albert Cave" to "2018",
                "Zoé Vins" to "2021",
                "Zoé Vins" to "2020",
                "Zoé Vins" to "2019",
            ),
            rows.map { it[0] to it[3] },
        )
        assertEquals(listOf("Syrah", "Chardonnay", "Merlot", "Merlot"), rows.map { it[1] })
    }

    @Test
    fun `purchase date is normalised to iso date`() {
        val item = detail(id = 1, slotId = 11).let { base ->
            base.copy(
                purchase = base.purchase.copy(purchasedAt = "2026-06-01T23:30:00+00:00"),
            )
        }
        val utcRow = dataLines(CellarCsv.build(listOf(item), zone = utc).content).single()
        assertEquals("2026-06-01", columns(utcRow)[7])

        val nextDayRow = dataLines(
            CellarCsv.build(listOf(item), zone = java.time.ZoneOffset.ofHours(2)).content,
        ).single()
        assertEquals("2026-06-02", columns(nextDayRow)[7])

        val dateOnly = item.copy(purchase = item.purchase.copy(purchasedAt = "2026-07-04"))
        val dateOnlyRow = dataLines(CellarCsv.build(listOf(dateOnly), zone = utc).content).single()
        assertEquals("2026-07-04", columns(dateOnlyRow)[7])
    }

    @Test
    fun `csv file names carry scope and timestamp`() {
        val at = LocalDateTime.of(2027, 1, 2, 9, 30)
        assertEquals("vinarium-cellar-20270102-0930.csv", CellarCsvNaming.fileName(allCellars = false, at = at))
        assertEquals(
            "vinarium-all-cellars-20270102-0930.csv",
            CellarCsvNaming.fileName(allCellars = true, at = at),
        )
    }
}
