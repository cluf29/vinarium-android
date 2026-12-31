package ch.cluf.vinarium.ui

import ch.cluf.vinarium.data.net.OpenFoodFactsProduct

enum class MainTab {
    INVENTORY,
    CELLAR,
    TASTINGS,
    SETTINGS,
}

sealed interface Dest {
    data class BottleDetail(val bottleId: Long) : Dest
    data class AddWizard(
        val barcode: String? = null,
        val vintageId: Long? = null,
        val wineId: Long? = null,
        val lookup: OpenFoodFactsProduct? = null,
    ) : Dest
    data object Scan : Dest
    data class SlotPicker(val bottleId: Long) : Dest
    data class SwapPicker(val bottleId: Long) : Dest
    data object Catalog : Dest
    data class WineDetail(val wineId: Long) : Dest
    data class EditProducer(val producerId: Long?) : Dest
    data class EditWine(val wineId: Long) : Dest
    data class EditVintage(val vintageId: Long) : Dest
    data class TastingDetail(val tastingId: Long) : Dest
    data class TastingEdit(val tastingId: Long?, val bottleId: Long?) : Dest
}

class AppNav(
    val push: (Dest) -> Unit,
    val pop: () -> Unit,
    val replaceTop: (Dest) -> Unit,
    val backToInventory: () -> Unit,
    val switchTab: (MainTab) -> Unit,
    val showMessage: (String) -> Unit,
)
