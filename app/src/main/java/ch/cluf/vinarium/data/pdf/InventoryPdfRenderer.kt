package ch.cluf.vinarium.data.pdf

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import ch.cluf.vinarium.core.CurrencyAmount
import ch.cluf.vinarium.core.FlowBlock
import ch.cluf.vinarium.core.InventoryPdfLayout
import ch.cluf.vinarium.core.InventoryPdfMetrics
import ch.cluf.vinarium.core.InventoryReport
import ch.cluf.vinarium.core.InventoryTableItem
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.ui.format.Formatters
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Renders an [InventoryReport] as a branded A4 PDF using only the platform
 * [PdfDocument] and [Canvas] (no third-party dependency, no network).
 *
 * Pages are planned by [InventoryPdfLayout] before drawing so "Page X / Y"
 * is exact; all coordinates come from [InventoryPdfMetrics].
 */
object InventoryPdfRenderer {
    private const val BRAND = "Vinarium"

    // Wine palette (readable in grayscale too: dark bordeaux ink on light cream).
    private val BORDEAUX = Color.rgb(107, 31, 42)
    private val GOLD = Color.rgb(201, 162, 39)
    private val CREAM_BG = Color.rgb(251, 246, 236)
    private val ROSE_TINT = Color.rgb(246, 233, 234)
    private val INK = Color.rgb(42, 31, 34)
    private val MUTED = Color.rgb(111, 97, 100)
    private val RULE = Color.rgb(227, 213, 188)
    private val CARD_BORDER = Color.rgb(230, 216, 191)
    private val CREAM_TEXT = Color.rgb(251, 244, 230)
    private val HEADER_MUTED = Color.rgb(240, 229, 210)

    fun write(
        report: InventoryReport,
        labels: InventoryPdfLabels,
        locale: Locale,
        output: File,
    ) {
        val plannedPages = if (report.isEmpty) emptyList() else InventoryPdfLayout.paginate(report)
        val pages = plannedPages.ifEmpty { listOf(emptyList()) }
        val painter = Painter(report, labels, locale)
        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, blocks ->
                val pageInfo = PdfDocument.PageInfo.Builder(
                    InventoryPdfMetrics.PAGE_WIDTH.toInt(),
                    InventoryPdfMetrics.PAGE_HEIGHT.toInt(),
                    index + 1,
                ).create()
                val page = document.startPage(pageInfo)
                painter.drawPage(page.canvas, index, pages.size, blocks)
                document.finishPage(page)
            }
            output.parentFile?.let { parent -> if (!parent.exists()) parent.mkdirs() }
            FileOutputStream(output).use { out -> document.writeTo(out) }
        } finally {
            document.close()
        }
    }

    private fun wineColor(color: WineColor): Int = when (color) {
        WineColor.RED -> Color.rgb(142, 27, 47)
        WineColor.WHITE -> Color.rgb(201, 169, 78)
        WineColor.ROSE -> Color.rgb(217, 122, 138)
        WineColor.SPARKLING -> Color.rgb(212, 178, 60)
        WineColor.DESSERT -> Color.rgb(184, 116, 42)
        WineColor.FORTIFIED -> Color.rgb(107, 62, 46)
    }

    private class Painter(
        private val report: InventoryReport,
        private val labels: InventoryPdfLabels,
        private val locale: Locale,
    ) {
        private val dateText = Formatters.formatLocalDate(report.generatedOn, locale)

        private val serifBold = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        private val sans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        private val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        private val sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

        fun drawPage(
            canvas: Canvas,
            pageIndex: Int,
            pageCount: Int,
            blocks: List<FlowBlock<InventoryTableItem>>,
        ) {
            if (pageIndex == 0) {
                drawBrandHeader(canvas)
                drawSummaryCards(canvas)
                if (report.isEmpty) {
                    drawEmptyState(canvas)
                } else {
                    drawTableHeader(canvas, InventoryPdfMetrics.FIRST_TABLE_HEADER_TOP)
                    drawBlocks(canvas, blocks, InventoryPdfMetrics.FIRST_TABLE_TOP)
                }
            } else {
                drawContinuationHeader(canvas)
                drawTableHeader(canvas, InventoryPdfMetrics.NEXT_TABLE_HEADER_TOP)
                drawBlocks(canvas, blocks, InventoryPdfMetrics.NEXT_TABLE_TOP)
            }
            drawFooter(canvas, pageIndex, pageCount)
        }

        private fun drawBrandHeader(canvas: Canvas) {
            val m = InventoryPdfMetrics
            val card = RectF(m.CONTENT_LEFT, m.HEADER_TOP, m.CONTENT_RIGHT, m.HEADER_BOTTOM)
            canvas.drawRoundRect(card, 10f, 10f, fill(BORDEAUX))

            val titlePaint = textPaint(31f, CREAM_TEXT, serifBold).apply { letterSpacing = 0.01f }
            canvas.drawText(BRAND, m.CONTENT_LEFT + m.HEADER_PADDING, m.HEADER_TITLE_BASELINE, titlePaint)

            val datePaint = textPaint(10f, HEADER_MUTED, sans, Paint.Align.RIGHT)
            canvas.drawText(
                dateText,
                m.CONTENT_RIGHT - m.HEADER_PADDING,
                m.HEADER_TITLE_BASELINE - 1f,
                datePaint,
            )

            val rulePaint = strokePaint(1.2f, GOLD)
            canvas.drawLine(
                m.CONTENT_LEFT + m.HEADER_PADDING,
                m.HEADER_RULE_Y,
                m.CONTENT_RIGHT - m.HEADER_PADDING,
                m.HEADER_RULE_Y,
                rulePaint,
            )

            val subtitlePaint = textPaint(13f, CREAM_TEXT, sansMedium).apply { letterSpacing = 0.03f }
            drawEllipsized(
                canvas,
                labels.documentTitle,
                m.CONTENT_LEFT + m.HEADER_PADDING,
                m.HEADER_SUBTITLE_BASELINE,
                subtitlePaint,
                m.CONTENT_WIDTH - 2f * m.HEADER_PADDING,
                Paint.Align.LEFT,
            )
        }

        private fun drawSummaryCards(canvas: Canvas) {
            val m = InventoryPdfMetrics
            val cards = listOf(
                Triple(labels.bottles, report.totalBottles.toString(), m.CARD_COUNT_WIDTH),
                Triple(labels.wines, report.wineCount.toString(), m.CARD_COUNT_WIDTH),
                Triple(labels.producers, report.producerCount.toString(), m.CARD_COUNT_WIDTH),
                Triple(labels.knownValue, knownValueText(), m.CARD_VALUE_WIDTH),
            )
            val top = m.CARDS_TOP
            val bottom = top + m.CARD_HEIGHT
            var x = m.CONTENT_LEFT
            for ((label, value, width) in cards) {
                val rect = RectF(x, top, x + width, bottom)
                canvas.drawRoundRect(rect, m.CARD_RADIUS, m.CARD_RADIUS, fill(CREAM_BG))
                canvas.drawRoundRect(rect, m.CARD_RADIUS, m.CARD_RADIUS, strokePaint(0.6f, CARD_BORDER))
                canvas.drawRoundRect(
                    RectF(x + 10f, top + 9f, x + 22f, top + 10.6f),
                    0.8f,
                    0.8f,
                    fill(GOLD),
                )
                val maxWidth = width - 20f
                val labelPaint = textPaint(6.6f, MUTED, sansBold).apply { letterSpacing = 0.08f }
                drawEllipsized(
                    canvas,
                    label.uppercase(locale),
                    x + 10f,
                    top + 26f,
                    labelPaint,
                    maxWidth,
                    Paint.Align.LEFT,
                )
                val valuePaint = textPaint(18f, BORDEAUX, sansBold)
                drawFittedText(
                    canvas,
                    value,
                    x + 10f,
                    top + 49f,
                    valuePaint,
                    maxWidth,
                    minSize = 9f,
                    align = Paint.Align.LEFT,
                )
                x += width + m.CARD_GAP
            }
        }

        private fun drawContinuationHeader(canvas: Canvas) {
            val m = InventoryPdfMetrics
            val brandPaint = textPaint(14f, BORDEAUX, serifBold)
            canvas.drawText(BRAND, m.CONTENT_LEFT, m.NEXT_HEADER_BASELINE, brandPaint)
            val brandWidth = brandPaint.measureText(BRAND)
            val titleX = m.CONTENT_LEFT + brandWidth + 10f
            val titlePaint = textPaint(8.5f, MUTED, sansMedium).apply { letterSpacing = 0.04f }
            drawEllipsized(
                canvas,
                labels.documentTitle.uppercase(locale),
                titleX,
                m.NEXT_HEADER_BASELINE - 1f,
                titlePaint,
                m.CONTENT_RIGHT - 90f - titleX,
                Paint.Align.LEFT,
            )
            val datePaint = textPaint(8.5f, MUTED, sans, Paint.Align.RIGHT)
            canvas.drawText(dateText, m.CONTENT_RIGHT, m.NEXT_HEADER_BASELINE, datePaint)
            canvas.drawLine(
                m.CONTENT_LEFT,
                m.NEXT_RULE_Y,
                m.CONTENT_RIGHT,
                m.NEXT_RULE_Y,
                strokePaint(0.8f, GOLD),
            )
        }

        private fun drawTableHeader(canvas: Canvas, top: Float) {
            val m = InventoryPdfMetrics
            val rect = RectF(m.CONTENT_LEFT, top, m.CONTENT_RIGHT, top + m.TABLE_HEADER_HEIGHT)
            canvas.drawRoundRect(rect, 3f, 3f, fill(BORDEAUX))
            val headerPaint = textPaint(7.4f, CREAM_TEXT, sansBold).apply { letterSpacing = 0.07f }
            val baseline = top + 13f
            drawEllipsized(
                canvas,
                labels.colVintage.uppercase(locale),
                m.COL_VINTAGE_X,
                baseline,
                headerPaint,
                m.COL_FORMAT_X - m.COL_VINTAGE_X - 4f,
                Paint.Align.LEFT,
            )
            drawEllipsized(
                canvas,
                labels.colFormat.uppercase(locale),
                m.COL_FORMAT_X,
                baseline,
                headerPaint,
                m.COL_QTY_RIGHT - m.COL_FORMAT_X - 52f,
                Paint.Align.LEFT,
            )
            drawEllipsized(
                canvas,
                labels.colQty.uppercase(locale),
                m.COL_QTY_RIGHT,
                baseline,
                headerPaint,
                52f,
                Paint.Align.RIGHT,
            )
            drawEllipsized(
                canvas,
                labels.colValue.uppercase(locale),
                m.COL_VALUE_RIGHT,
                baseline,
                headerPaint,
                m.VALUE_COLUMN_WIDTH,
                Paint.Align.RIGHT,
            )
        }

        private fun drawBlocks(
            canvas: Canvas,
            blocks: List<FlowBlock<InventoryTableItem>>,
            startY: Float,
        ) {
            var y = startY
            for (block in blocks) {
                when (val item = block.value) {
                    is InventoryTableItem.ProducerHeader -> drawProducerHeader(canvas, item, y)
                    is InventoryTableItem.WineHeader -> drawWineHeader(canvas, item, y)
                    is InventoryTableItem.DataRow -> drawDataRow(canvas, item, y)
                    is InventoryTableItem.Total -> drawTotal(canvas, item, y)
                }
                y += block.height
            }
        }

        private fun drawProducerHeader(canvas: Canvas, item: InventoryTableItem.ProducerHeader, y: Float) {
            val m = InventoryPdfMetrics
            val height = m.PRODUCER_HEADER_HEIGHT
            canvas.drawRect(m.CONTENT_LEFT, y, m.CONTENT_RIGHT, y + height, fill(ROSE_TINT))
            canvas.drawRect(m.CONTENT_LEFT, y, m.CONTENT_LEFT + 2.5f, y + height, fill(GOLD))
            val baseline = y + 13.6f
            val namePaint = textPaint(9.8f, BORDEAUX, sansBold)
            drawEllipsized(
                canvas,
                item.name,
                m.COL_PRODUCER_X,
                baseline,
                namePaint,
                m.COL_QTY_RIGHT - 26f - m.COL_PRODUCER_X,
                Paint.Align.LEFT,
            )
            val countPaint = textPaint(9f, BORDEAUX, sansBold, Paint.Align.RIGHT)
            canvas.drawText(item.bottleCount.toString(), m.COL_QTY_RIGHT, baseline, countPaint)
        }

        private fun drawWineHeader(canvas: Canvas, item: InventoryTableItem.WineHeader, y: Float) {
            val m = InventoryPdfMetrics
            val height = m.WINE_HEADER_HEIGHT
            canvas.drawCircle(m.WINE_DOT_X, y + height / 2f, 2.4f, fill(wineColor(item.color)))
            val namePaint = textPaint(9.5f, INK, sansBold)
            drawEllipsized(
                canvas,
                item.name,
                m.WINE_NAME_X,
                y + 10.7f,
                namePaint,
                m.CONTENT_RIGHT - 8f - m.WINE_NAME_X,
                Paint.Align.LEFT,
            )
        }

        private fun drawDataRow(canvas: Canvas, item: InventoryTableItem.DataRow, y: Float) {
            val m = InventoryPdfMetrics
            val height = m.DATA_ROW_HEIGHT
            if (item.zebra) {
                canvas.drawRect(m.CONTENT_LEFT, y, m.CONTENT_RIGHT, y + height, fill(CREAM_BG))
            }
            val baseline = y + 11.2f
            val row = item.row
            item.year?.let { year ->
                canvas.drawText(
                    year.toString(),
                    m.COL_VINTAGE_X,
                    baseline,
                    textPaint(9f, INK, sansBold),
                )
            }
            canvas.drawText(
                Formatters.formatBottleSizeCl(row.bottleSizeMl),
                m.COL_FORMAT_X,
                baseline,
                textPaint(9f, MUTED, sans),
            )
            canvas.drawText(
                row.quantity.toString(),
                m.COL_QTY_RIGHT,
                baseline,
                textPaint(9f, INK, sans, Paint.Align.RIGHT),
            )
            val lineTotal = row.lineTotal
            if (lineTotal != null) {
                val valueText = Formatters.formatPrice(lineTotal, row.currency)
                if (valueText != null) {
                    drawEllipsized(
                        canvas,
                        valueText,
                        m.COL_VALUE_RIGHT,
                        baseline,
                        textPaint(9f, INK, sans, Paint.Align.RIGHT),
                        m.VALUE_COLUMN_WIDTH,
                        Paint.Align.RIGHT,
                    )
                }
            }
        }

        private fun drawTotal(canvas: Canvas, item: InventoryTableItem.Total, y: Float) {
            val m = InventoryPdfMetrics
            canvas.drawRect(m.CONTENT_LEFT, y, m.CONTENT_RIGHT, y + m.TOTAL_ROW_HEIGHT, fill(CREAM_BG))
            canvas.drawLine(
                m.CONTENT_LEFT,
                y + 0.6f,
                m.CONTENT_RIGHT,
                y + 0.6f,
                strokePaint(1.2f, BORDEAUX),
            )
            val baseline = y + 15f
            val totalPaint = textPaint(9.5f, BORDEAUX, sansBold)
            canvas.drawText(labels.total, m.COL_VINTAGE_X, baseline, totalPaint)
            canvas.drawText(
                item.totalBottles.toString(),
                m.COL_QTY_RIGHT,
                baseline,
                textPaint(9.5f, BORDEAUX, sansBold, Paint.Align.RIGHT),
            )
            val valueText = if (item.knownValueTotals.isEmpty()) {
                Formatters.NO_VALUE
            } else {
                formatAmounts(item.knownValueTotals)
            }
            drawFittedText(
                canvas,
                valueText,
                m.COL_VALUE_RIGHT,
                baseline,
                textPaint(9.5f, BORDEAUX, sansBold, Paint.Align.RIGHT),
                m.VALUE_COLUMN_WIDTH,
                minSize = 7.5f,
                align = Paint.Align.RIGHT,
            )
            canvas.drawLine(
                m.CONTENT_LEFT,
                y + m.TOTAL_ROW_HEIGHT,
                m.CONTENT_RIGHT,
                y + m.TOTAL_ROW_HEIGHT,
                strokePaint(0.6f, GOLD),
            )
            drawEllipsized(
                canvas,
                labels.valueNote,
                m.COL_VINTAGE_X,
                y + m.TOTAL_ROW_HEIGHT + 10.5f,
                textPaint(7.8f, MUTED, sans),
                m.COL_VALUE_RIGHT - m.COL_VINTAGE_X,
                Paint.Align.LEFT,
            )
        }

        private fun drawEmptyState(canvas: Canvas) {
            val m = InventoryPdfMetrics
            val top = m.EMPTY_BOX_TOP
            val rect = RectF(m.CONTENT_LEFT, top, m.CONTENT_RIGHT, top + m.EMPTY_BOX_HEIGHT)
            canvas.drawRoundRect(rect, 8f, 8f, fill(CREAM_BG))
            canvas.drawRoundRect(rect, 8f, 8f, strokePaint(0.6f, CARD_BORDER))
            val centerX = m.CONTENT_LEFT + m.CONTENT_WIDTH / 2f
            canvas.drawLine(centerX - 14f, top + 28f, centerX + 14f, top + 28f, strokePaint(1.2f, GOLD))
            canvas.drawText(
                labels.emptyTitle,
                centerX,
                top + 56f,
                textPaint(12f, BORDEAUX, sansBold, Paint.Align.CENTER),
            )
            drawEllipsized(
                canvas,
                labels.emptyBody,
                centerX,
                top + 78f,
                textPaint(9f, MUTED, sans, Paint.Align.CENTER),
                m.CONTENT_WIDTH - 48f,
                Paint.Align.CENTER,
            )
        }

        private fun drawFooter(canvas: Canvas, pageIndex: Int, pageCount: Int) {
            val m = InventoryPdfMetrics
            canvas.drawLine(
                m.CONTENT_LEFT,
                m.FOOTER_RULE_Y,
                m.CONTENT_RIGHT,
                m.FOOTER_RULE_Y,
                strokePaint(0.5f, RULE),
            )
            val footerText = String.format(locale, labels.footerPattern, dateText)
            drawEllipsized(
                canvas,
                footerText,
                m.CONTENT_LEFT,
                m.FOOTER_BASELINE,
                textPaint(7.5f, MUTED, sans),
                m.CONTENT_WIDTH - 64f,
                Paint.Align.LEFT,
            )
            val pageText = String.format(locale, labels.pagePattern, pageIndex + 1, pageCount)
            canvas.drawText(
                pageText,
                m.CONTENT_RIGHT,
                m.FOOTER_BASELINE,
                textPaint(7.5f, MUTED, sans, Paint.Align.RIGHT),
            )
        }

        private fun knownValueText(): String =
            if (report.knownValueTotals.isEmpty()) {
                Formatters.NO_VALUE
            } else {
                formatAmounts(report.knownValueTotals)
            }

        private fun formatAmounts(totals: List<CurrencyAmount>): String =
            totals.joinToString(" · ") { total ->
                Formatters.formatPrice(total.amount, total.currency) ?: Formatters.NO_VALUE
            }

        private fun fill(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }

        private fun strokePaint(width: Float, color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width
            this.color = color
        }

        private fun textPaint(
            size: Float,
            color: Int,
            typeface: Typeface,
            align: Paint.Align = Paint.Align.LEFT,
        ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            this.typeface = typeface
            textAlign = align
        }

        private fun drawEllipsized(
            canvas: Canvas,
            text: String,
            x: Float,
            baseline: Float,
            paint: Paint,
            maxWidth: Float,
            align: Paint.Align,
        ) {
            if (text.isEmpty() || maxWidth <= 0f) return
            val fitted = ellipsize(text, paint, maxWidth)
            paint.textAlign = align
            canvas.drawText(fitted, x, baseline, paint)
        }

        private fun drawFittedText(
            canvas: Canvas,
            text: String,
            x: Float,
            baseline: Float,
            paint: Paint,
            maxWidth: Float,
            minSize: Float,
            align: Paint.Align,
        ) {
            if (text.isEmpty() || maxWidth <= 0f) return
            val startSize = paint.textSize
            var size = startSize
            while (size > minSize && paint.measureText(text) > maxWidth) {
                size = maxOf(minSize, size - 0.5f)
                paint.textSize = size
            }
            val fitted = ellipsize(text, paint, maxWidth)
            paint.textAlign = align
            canvas.drawText(fitted, x, baseline, paint)
            paint.textSize = startSize
        }

        private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
            if (maxWidth <= 0f) return ""
            if (paint.measureText(text) <= maxWidth) return text
            val ellipsis = "…"
            val ellipsisWidth = paint.measureText(ellipsis)
            if (ellipsisWidth > maxWidth) return ""
            var low = 0
            var high = text.length
            while (low < high) {
                val mid = (low + high + 1) / 2
                val width = paint.measureText(text, 0, mid) + ellipsisWidth
                if (width <= maxWidth) low = mid else high = mid - 1
            }
            return text.substring(0, low).trimEnd() + ellipsis
        }
    }
}
