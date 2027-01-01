package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.WineColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PdfPaginationTest {

    @Test
    fun `empty blocks yield no pages`() {
        val pages = PdfPagination.paginate(emptyList<FlowBlock<Int>>(), 100f, 100f)
        assertTrue(pages.isEmpty())
    }

    @Test
    fun `blocks fitting on the first page stay on one page`() {
        val blocks = listOf(FlowBlock("a", 20f), FlowBlock("b", 30f), FlowBlock("c", 10f))
        val pages = PdfPagination.paginate(blocks, firstPageHeight = 60f, nextPageHeight = 100f)
        assertEquals(1, pages.size)
        assertEquals(listOf("a", "b", "c"), pages.single().map { it.value })
    }

    @Test
    fun `splits blocks across pages without exceeding page heights`() {
        val blocks = (1..10).map { FlowBlock(it, 20f) }
        val pages = PdfPagination.paginate(blocks, firstPageHeight = 60f, nextPageHeight = 80f)

        assertEquals(3, pages.size)
        assertEquals(listOf(3, 4, 3), pages.map { it.size })
        assertEquals((1..10).toList(), pages.flatten().map { it.value })
        assertEquals(60f, pages[0].sumOf { it.height.toDouble() }.toFloat(), 0.001f)
        assertEquals(80f, pages[1].sumOf { it.height.toDouble() }.toFloat(), 0.001f)
        assertEquals(60f, pages[2].sumOf { it.height.toDouble() }.toFloat(), 0.001f)
    }

    @Test
    fun `uses next page height after the first break`() {
        val blocks = (1..6).map { FlowBlock(it, 25f) }
        val pages = PdfPagination.paginate(blocks, firstPageHeight = 60f, nextPageHeight = 150f)
        // first page: 2 blocks (50), second page: everything else (100)
        assertEquals(2, pages.size)
        assertEquals(listOf(2, 4), pages.map { it.size })
    }

    @Test
    fun `keepWithNext chain moves to next page instead of being orphaned`() {
        val blocks = listOf(
            FlowBlock("row1", 30f),
            FlowBlock("row2", 30f),
            FlowBlock("row3", 30f),
            FlowBlock("header", 20f, keepWithNext = true),
            FlowBlock("row4", 16f),
        )
        val pages = PdfPagination.paginate(blocks, firstPageHeight = 100f, nextPageHeight = 100f)

        assertEquals(2, pages.size)
        assertEquals(listOf("row1", "row2", "row3"), pages[0].map { it.value })
        assertEquals(listOf("header", "row4"), pages[1].map { it.value })
    }

    @Test
    fun `keepWithNext with chained headers keeps them with the following row`() {
        val blocks = listOf(
            FlowBlock("row1", 60f),
            FlowBlock("producer", 20f, keepWithNext = true),
            FlowBlock("wine", 15f, keepWithNext = true),
            FlowBlock("row2", 16f),
        )
        val pages = PdfPagination.paginate(blocks, firstPageHeight = 100f, nextPageHeight = 100f)

        assertEquals(2, pages.size)
        assertEquals(listOf("producer", "wine", "row2"), pages[1].map { it.value })
    }

    @Test
    fun `chain fitting exactly at the bottom stays on the same page`() {
        val blocks = listOf(
            FlowBlock("row1", 70f),
            FlowBlock("header", 14f, keepWithNext = true),
            FlowBlock("row2", 16f),
        )
        val pages = PdfPagination.paginate(blocks, firstPageHeight = 100f, nextPageHeight = 100f)

        assertEquals(1, pages.size)
        assertEquals(listOf("row1", "header", "row2"), pages.single().map { it.value })
    }

    @Test
    fun `block taller than a page is still placed without looping`() {
        val blocks = listOf(
            FlowBlock("small", 10f),
            FlowBlock("big", 150f),
            FlowBlock("after", 10f),
        )
        val pages = PdfPagination.paginate(blocks, firstPageHeight = 100f, nextPageHeight = 100f)

        assertEquals(3, pages.size)
        assertEquals(listOf("small"), pages[0].map { it.value })
        assertEquals(listOf("big"), pages[1].map { it.value })
        assertEquals(listOf("after"), pages[2].map { it.value })
    }

    private fun reportWithVintages(count: Int): InventoryReport = InventoryReport(
        generatedOn = LocalDate.of(2027, 1, 1),
        producers = listOf(
            InventoryProducer(
                name = "Domaine",
                bottleCount = count,
                wines = listOf(
                    InventoryWine(
                        name = "Rouge",
                        color = WineColor.RED,
                        vintages = (0 until count).map { index ->
                            InventoryVintage(
                                year = 2020 - index,
                                rows = listOf(InventoryRow(750, 1, 10.0, "EUR")),
                            )
                        },
                    ),
                ),
            ),
        ),
        totalBottles = count,
        wineCount = 1,
        producerCount = 1,
        vintageCount = count,
        knownValueTotals = listOf(CurrencyAmount("EUR", count * 10.0)),
    )

    @Test
    fun `layout keeps headers with rows and paginates long cellars`() {
        val report = reportWithVintages(70)
        val blocks = InventoryPdfLayout.flatten(report)
        val pages = InventoryPdfLayout.paginate(report)

        assertTrue("expected several pages", pages.size > 1)

        // Flattened structure: producer header, wine header, data rows, total.
        assertEquals(InventoryTableItem.ProducerHeader("Domaine", 70), blocks.first().value)
        assertTrue(blocks.first().keepWithNext)
        assertEquals(InventoryTableItem.WineHeader("Rouge", WineColor.RED), blocks[1].value)
        assertTrue(blocks[1].keepWithNext)
        val dataBlocks = blocks.filter { it.value is InventoryTableItem.DataRow }
        assertEquals(70, dataBlocks.size)
        assertTrue(dataBlocks.last().keepWithNext)
        assertEquals(InventoryTableItem.Total(70, listOf(CurrencyAmount("EUR", 700.0))), blocks.last().value)

        // Only the first row of each vintage carries the year; zebra rows alternate.
        assertEquals(2020, (blocks[2].value as InventoryTableItem.DataRow).year)
        assertEquals(70, blocks.count { (it.value as? InventoryTableItem.DataRow)?.year != null })
        val zebraFlags = dataBlocks.map { (it.value as InventoryTableItem.DataRow).zebra }
        assertEquals(false, zebraFlags.first())
        for (i in 1 until zebraFlags.size) {
            assertEquals(zebraFlags[i - 1], !zebraFlags[i])
        }

        // Every page respects its height budget, and no data row is lost or duplicated.
        pages.forEachIndexed { index, page ->
            val budget = if (index == 0) {
                InventoryPdfMetrics.FIRST_TABLE_HEIGHT
            } else {
                InventoryPdfMetrics.NEXT_TABLE_HEIGHT
            }
            val used = page.sumOf { it.height.toDouble() }.toFloat()
            assertTrue("page ${index + 1} overflows: $used > $budget", used <= budget + 0.01f)
        }
        val pagedRows = pages.flatten().filter { it.value is InventoryTableItem.DataRow }
        assertEquals(70, pagedRows.size)
        val totalBlocks = pages.flatten().filter { it.value is InventoryTableItem.Total }
        assertEquals(1, totalBlocks.size)
        assertTrue(pages.last().last().value is InventoryTableItem.Total)

        // The last row and the total block share a page.
        val lastPage = pages.last()
        assertTrue(lastPage.size >= 2)
        assertTrue(lastPage[lastPage.lastIndex - 1].value is InventoryTableItem.DataRow)
    }

    @Test
    fun `each producer header stays on the same page as its first wine and row`() {
        val producers = (1..20).map { index ->
            InventoryProducer(
                name = "Producteur $index",
                bottleCount = 1,
                wines = listOf(
                    InventoryWine(
                        name = "Vin $index",
                        color = WineColor.WHITE,
                        vintages = listOf(
                            InventoryVintage(2020, listOf(InventoryRow(750, 1, null, null))),
                        ),
                    ),
                ),
            )
        }
        val report = InventoryReport(
            generatedOn = LocalDate.of(2027, 1, 1),
            producers = producers,
            totalBottles = 20,
            wineCount = 20,
            producerCount = 20,
            vintageCount = 20,
            knownValueTotals = emptyList(),
        )
        val pages = InventoryPdfLayout.paginate(report)
        assertTrue(pages.size > 1)

        for (page in pages) {
            var index = 0
            while (index < page.size) {
                val item = page[index].value
                if (item is InventoryTableItem.ProducerHeader) {
                    assertTrue(
                        "producer header ${item.name} orphaned at page bottom",
                        index + 2 < page.size,
                    )
                    assertTrue(page[index + 1].value is InventoryTableItem.WineHeader)
                    assertTrue(page[index + 2].value is InventoryTableItem.DataRow)
                }
                index++
            }
        }
        val allRows = pages.flatten().count { it.value is InventoryTableItem.DataRow }
        assertEquals(20, allRows)
        assertEquals(20, pages.flatten().count { it.value is InventoryTableItem.ProducerHeader })
    }

    @Test
    fun `empty report flattens to no blocks and paginates to no pages`() {
        val report = InventoryReport.build(emptyList(), LocalDate.of(2027, 1, 1))
        assertTrue(InventoryPdfLayout.flatten(report).isEmpty())
        assertTrue(InventoryPdfLayout.paginate(report).isEmpty())
    }
}
