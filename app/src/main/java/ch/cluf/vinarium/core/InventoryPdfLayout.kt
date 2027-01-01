package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.WineColor

/**
 * Geometry of the A4 cellar inventory PDF, in points (1/72 inch; the
 * PdfDocument canvas is 595 × 842 for A4). Shared by the pure layout/pagination
 * and the Android canvas renderer so page-break math always matches drawing.
 */
object InventoryPdfMetrics {
    const val PAGE_WIDTH = 595f
    const val PAGE_HEIGHT = 842f
    /** 18 mm printing margin. */
    const val MARGIN = 51f
    const val CONTENT_LEFT = MARGIN
    const val CONTENT_RIGHT = PAGE_WIDTH - MARGIN
    const val CONTENT_WIDTH = CONTENT_RIGHT - CONTENT_LEFT
    const val TABLE_BOTTOM = 786f

    // Page 1 brand header card
    const val HEADER_TOP = 51f
    const val HEADER_HEIGHT = 112f
    const val HEADER_BOTTOM = HEADER_TOP + HEADER_HEIGHT
    const val HEADER_PADDING = 24f
    const val HEADER_TITLE_BASELINE = HEADER_TOP + 52f
    const val HEADER_RULE_Y = HEADER_TOP + 70f
    const val HEADER_SUBTITLE_BASELINE = HEADER_TOP + 96f

    // Page 1 summary cards
    const val CARDS_TOP = 177f
    const val CARD_HEIGHT = 62f
    const val CARD_GAP = 10f
    const val CARD_COUNT_WIDTH = 96f
    const val CARD_VALUE_WIDTH = 175f
    const val CARD_RADIUS = 5f

    // Table header bars and content start
    const val TABLE_HEADER_HEIGHT = 20f
    const val FIRST_TABLE_HEADER_TOP = 253f
    const val FIRST_TABLE_TOP = FIRST_TABLE_HEADER_TOP + TABLE_HEADER_HEIGHT
    const val FIRST_TABLE_HEIGHT = TABLE_BOTTOM - FIRST_TABLE_TOP
    const val NEXT_HEADER_BASELINE = 66f
    const val NEXT_RULE_Y = 74f
    const val NEXT_TABLE_HEADER_TOP = 84f
    const val NEXT_TABLE_TOP = NEXT_TABLE_HEADER_TOP + TABLE_HEADER_HEIGHT
    const val NEXT_TABLE_HEIGHT = TABLE_BOTTOM - NEXT_TABLE_TOP

    // Columns (points from the left page edge)
    const val COL_PRODUCER_X = 61f
    const val WINE_DOT_X = 63f
    const val WINE_NAME_X = 72f
    const val COL_VINTAGE_X = 78f
    const val COL_FORMAT_X = 140f
    const val COL_QTY_RIGHT = 272f
    const val COL_VALUE_RIGHT = 536f
    const val VALUE_COLUMN_WIDTH = COL_VALUE_RIGHT - 282f

    // Flow block heights
    const val PRODUCER_HEADER_HEIGHT = 20f
    const val WINE_HEADER_HEIGHT = 15f
    const val DATA_ROW_HEIGHT = 16f
    const val TOTAL_ROW_HEIGHT = 22f
    const val NOTE_HEIGHT = 14f
    const val TOTAL_BLOCK_HEIGHT = TOTAL_ROW_HEIGHT + NOTE_HEIGHT

    // Empty state box
    const val EMPTY_BOX_TOP = FIRST_TABLE_TOP
    const val EMPTY_BOX_HEIGHT = 120f

    // Footer
    const val FOOTER_RULE_Y = 798f
    const val FOOTER_BASELINE = 811f
}

/** A drawable block of the inventory table. */
sealed interface InventoryTableItem {
    data class ProducerHeader(val name: String, val bottleCount: Int) : InventoryTableItem
    data class WineHeader(val name: String, val color: WineColor) : InventoryTableItem
    data class DataRow(
        /** Shown on the first row of a vintage, null on the following rows. */
        val year: Int?,
        val row: InventoryRow,
        val zebra: Boolean,
    ) : InventoryTableItem
    data class Total(
        val totalBottles: Int,
        val knownValueTotals: List<CurrencyAmount>,
    ) : InventoryTableItem
}

/** Flattens an [InventoryReport] into paginated table blocks. Pure Kotlin. */
object InventoryPdfLayout {
    fun flatten(report: InventoryReport): List<FlowBlock<InventoryTableItem>> {
        if (report.isEmpty) return emptyList()
        val blocks = ArrayList<FlowBlock<InventoryTableItem>>()
        var rowIndex = 0
        var lastRowBlock = -1
        for (producer in report.producers) {
            blocks += FlowBlock(
                value = InventoryTableItem.ProducerHeader(producer.name, producer.bottleCount),
                height = InventoryPdfMetrics.PRODUCER_HEADER_HEIGHT,
                keepWithNext = true,
            )
            for (wine in producer.wines) {
                blocks += FlowBlock(
                    value = InventoryTableItem.WineHeader(wine.name, wine.color),
                    height = InventoryPdfMetrics.WINE_HEADER_HEIGHT,
                    keepWithNext = true,
                )
                for (vintage in wine.vintages) {
                    vintage.rows.forEachIndexed { index, row ->
                        blocks += FlowBlock(
                            value = InventoryTableItem.DataRow(
                                year = if (index == 0) vintage.year else null,
                                row = row,
                                zebra = rowIndex % 2 == 1,
                            ),
                            height = InventoryPdfMetrics.DATA_ROW_HEIGHT,
                        )
                        lastRowBlock = blocks.lastIndex
                        rowIndex++
                    }
                }
            }
        }
        if (lastRowBlock >= 0) {
            // Keep the last line with the total block so the total is never alone at the top of a page.
            blocks[lastRowBlock] = blocks[lastRowBlock].copy(keepWithNext = true)
        }
        blocks += FlowBlock(
            value = InventoryTableItem.Total(report.totalBottles, report.knownValueTotals),
            height = InventoryPdfMetrics.TOTAL_BLOCK_HEIGHT,
        )
        return blocks
    }

    fun paginate(report: InventoryReport): List<List<FlowBlock<InventoryTableItem>>> =
        PdfPagination.paginate(
            blocks = flatten(report),
            firstPageHeight = InventoryPdfMetrics.FIRST_TABLE_HEIGHT,
            nextPageHeight = InventoryPdfMetrics.NEXT_TABLE_HEIGHT,
        )
}
