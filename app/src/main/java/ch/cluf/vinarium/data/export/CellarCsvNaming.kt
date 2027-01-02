package ch.cluf.vinarium.data.export

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** CSV export file naming: `vinarium-cellar-YYYYMMDD-HHmm.csv` or `vinarium-all-cellars-...`. */
object CellarCsvNaming {
    private val FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")

    fun fileName(allCellars: Boolean, at: LocalDateTime = LocalDateTime.now()): String {
        val scope = if (allCellars) "all-cellars" else "cellar"
        return "vinarium-$scope-${FORMATTER.format(at)}.csv"
    }
}
