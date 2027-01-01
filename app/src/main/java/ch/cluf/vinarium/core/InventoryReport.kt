package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.WineColor
import java.time.LocalDate
import java.util.Locale

/** A purchase value total for one currency. */
data class CurrencyAmount(
    val currency: String,
    val amount: Double,
)

/** One table line: a bottle format and purchase price for a given wine vintage. */
data class InventoryRow(
    val bottleSizeMl: Int,
    val quantity: Int,
    val unitPrice: Double?,
    val currency: String?,
) {
    /** Purchase value of the line (quantity × unit price), or null when the price is unknown. */
    val lineTotal: Double?
        get() = if (unitPrice == null) null else unitPrice * quantity
}

data class InventoryVintage(
    val year: Int,
    val rows: List<InventoryRow>,
)

data class InventoryWine(
    val name: String,
    val color: WineColor,
    val vintages: List<InventoryVintage>,
)

data class InventoryProducer(
    val name: String,
    val bottleCount: Int,
    val wines: List<InventoryWine>,
)

/**
 * Pure cellar inventory model used by the insurance PDF export. Only bottles
 * currently in storage are listed. Values come from the existing purchase
 * price (`Purchase.unitPrice`) and stay empty when it is not recorded.
 */
data class InventoryReport(
    val generatedOn: LocalDate,
    val producers: List<InventoryProducer>,
    val totalBottles: Int,
    val wineCount: Int,
    val producerCount: Int,
    val vintageCount: Int,
    val knownValueTotals: List<CurrencyAmount>,
) {
    val isEmpty: Boolean get() = totalBottles == 0
    val hasKnownValue: Boolean get() = knownValueTotals.isNotEmpty()

    companion object {
        /**
         * Builds the report for one cellar: only bottles whose slot belongs to
         * [cellarSlotIds] are considered (parked or other-cellar bottles are
         * excluded), then the usual in-storage rule applies.
         */
        fun buildForCellar(
            bottles: List<BottleDetail>,
            date: LocalDate = LocalDate.now(),
            cellarSlotIds: Set<Long>,
        ): InventoryReport = build(
            bottles.filter { detail -> detail.slot?.id?.let { it in cellarSlotIds } == true },
            date,
        )

        fun build(
            bottles: List<BottleDetail>,
            date: LocalDate = LocalDate.now(),
        ): InventoryReport {
            val inStorage = bottles.filter { it.bottle.status == BottleStatus.IN_STORAGE }
            if (inStorage.isEmpty()) {
                return InventoryReport(
                    generatedOn = date,
                    producers = emptyList(),
                    totalBottles = 0,
                    wineCount = 0,
                    producerCount = 0,
                    vintageCount = 0,
                    knownValueTotals = emptyList(),
                )
            }

            val producers = inStorage
                .groupBy { it.producer.id }
                .values
                .map { producerBottles -> buildProducer(producerBottles) }
                .sortedWith(
                    compareBy<InventoryProducer> { Search.normalize(it.name) }.thenBy { it.name },
                )

            val valueByCurrency = sortedMapOf<String, Double>()
            var bottleTotal = 0
            for (producer in producers) {
                bottleTotal += producer.bottleCount
                for (wine in producer.wines) {
                    for (vintage in wine.vintages) {
                        for (row in vintage.rows) {
                            val lineTotal = row.lineTotal ?: continue
                            val currency = row.currency ?: DEFAULT_CURRENCY
                            valueByCurrency[currency] = (valueByCurrency[currency] ?: 0.0) + lineTotal
                        }
                    }
                }
            }

            return InventoryReport(
                generatedOn = date,
                producers = producers,
                totalBottles = bottleTotal,
                wineCount = inStorage.map { it.wine.id }.toSet().size,
                producerCount = inStorage.map { it.producer.id }.toSet().size,
                vintageCount = inStorage.map { it.wine.id to it.vintage.year }.toSet().size,
                knownValueTotals = valueByCurrency.map { (currency, amount) ->
                    CurrencyAmount(currency, amount)
                },
            )
        }

        private const val DEFAULT_CURRENCY = "EUR"

        private data class RowKey(
            val bottleSizeMl: Int,
            val unitPrice: Double?,
            val currency: String?,
        )

        private val rowComparator = compareBy<InventoryRow> { it.bottleSizeMl }
            .thenBy { it.unitPrice ?: Double.POSITIVE_INFINITY }
            .thenBy { it.currency.orEmpty() }

        private fun buildProducer(bottles: List<BottleDetail>): InventoryProducer {
            val wines = bottles
                .groupBy { it.wine.id }
                .values
                .map { wineBottles ->
                    val wine = wineBottles.first().wine
                    val vintages = wineBottles
                        .groupBy { it.vintage.year }
                        .map { (year, vintageBottles) ->
                            val rows = vintageBottles
                                .groupBy { detail ->
                                    val price = detail.purchase.unitPrice
                                    RowKey(
                                        bottleSizeMl = detail.purchase.bottleSizeMl,
                                        unitPrice = price,
                                        currency = if (price == null) {
                                            null
                                        } else {
                                            normalizeCurrency(detail.purchase.currency)
                                        },
                                    )
                                }
                                .map { (key, rowBottles) ->
                                    InventoryRow(
                                        bottleSizeMl = key.bottleSizeMl,
                                        quantity = rowBottles.size,
                                        unitPrice = key.unitPrice,
                                        currency = key.currency,
                                    )
                                }
                                .sortedWith(rowComparator)
                            InventoryVintage(year = year, rows = rows)
                        }
                        .sortedByDescending { it.year }
                    InventoryWine(name = wine.name, color = wine.color, vintages = vintages)
                }
                .sortedWith(compareBy<InventoryWine> { Search.normalize(it.name) }.thenBy { it.name })

            return InventoryProducer(
                name = bottles.first().producer.name,
                bottleCount = bottles.size,
                wines = wines,
            )
        }

        private fun normalizeCurrency(value: String?): String =
            value?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: DEFAULT_CURRENCY
    }
}
