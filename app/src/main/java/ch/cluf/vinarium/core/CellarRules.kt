package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.Cellar

data class CleanCellar(
    val name: String,
    val currency: String,
    val location: String?,
)

data class CleanCellarUpdate(
    val name: String?,
    val currency: String?,
    val location: String?,
    /** Whether [location] was explicitly provided (to distinguish "clear" from "unchanged"). */
    val updateLocation: Boolean,
)

/** Pure selection/validation rules for the multiple-cellars feature. */
object CellarRules {
    /**
     * Active cellar: the cellar whose uuid matches [activeUuid], otherwise the
     * oldest one (first in [cellars]). Returns null when there is no cellar.
     */
    fun <T> activeCellar(cellars: List<T>, activeUuid: String?, uuidOf: (T) -> String): T? =
        cellars.firstOrNull { uuidOf(it) == activeUuid } ?: cellars.firstOrNull()

    fun cleanNewCellar(name: String, currency: String?, location: String?): CleanCellar =
        CleanCellar(
            name = Validation.requireName(name, "name"),
            currency = Currencies.resolveOrDefault(currency),
            location = cleanLocation(location),
        )

    fun cleanUpdateCellar(
        name: String?,
        currency: String?,
        location: String?,
        updateLocation: Boolean = location != null,
    ): CleanCellarUpdate {
        val cleanName = name?.let { Validation.requireName(it, "name") }
        val cleanCurrency = currency?.let { Currencies.requireValid(it) }
        val cleanLocation = if (updateLocation) cleanLocation(location) else null
        if (cleanName == null && cleanCurrency == null && !updateLocation) {
            throw ValidationException("Nothing to update")
        }
        return CleanCellarUpdate(
            name = cleanName,
            currency = cleanCurrency,
            location = cleanLocation,
            updateLocation = updateLocation,
        )
    }

    fun cleanLocation(location: String?): String? {
        val cleaned = Validation.trimmedOrNull(location)
        Validation.checkLength(cleaned, "location", Validation.NAME_MAX)
        return cleaned
    }

    fun requireDeletable(cellarCount: Int) {
        if (cellarCount <= 1) throw ValidationException("Cannot delete the last cellar")
    }

    fun requireDeletable(cellars: List<Cellar>, uuid: String): Cellar {
        val target = cellars.firstOrNull { it.uuid == uuid }
            ?: throw NotFoundException("Cellar $uuid not found")
        requireDeletable(cellars.size)
        return target
    }
}
