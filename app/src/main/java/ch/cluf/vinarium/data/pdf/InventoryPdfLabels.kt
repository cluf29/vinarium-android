package ch.cluf.vinarium.data.pdf

/**
 * Localized labels used by the cellar inventory PDF. Resolved from Android
 * string resources by [InventoryPdfExporter] so the renderer stays testable
 * and locale-agnostic.
 */
data class InventoryPdfLabels(
    val documentTitle: String,
    val bottles: String,
    val wines: String,
    val producers: String,
    val knownValue: String,
    val colVintage: String,
    val colFormat: String,
    val colQty: String,
    val colValue: String,
    val total: String,
    val valueNote: String,
    val pagePattern: String,
    val footerPattern: String,
    val emptyTitle: String,
    val emptyBody: String,
)
