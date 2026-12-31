package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.LevelConfig

/**
 * Default standalone cellar layout, mirroring the Nextcloud Vinarium defaults:
 * one shelf, 4 compartments, 3 levels, 6 front columns and 7 back columns.
 */
object Defaults {
    const val CELLAR_NAME = "Ma cave"
    const val FIRST_SHELF_NAME = "Étagère 1"
    const val COMPARTMENT_LABEL_PREFIX = "Casier"

    const val DEFAULT_COMPARTMENTS = 4
    const val DEFAULT_LEVELS = 3
    const val DEFAULT_COLUMNS_FRONT = 6
    const val DEFAULT_COLUMNS_BACK = 7

    const val MAX_COMPARTMENTS = 20
    const val MAX_LEVELS = 10
    const val MAX_COLUMNS = 30
    const val MAX_SLOTS_PER_COMPARTMENT = 400
    const val MAX_SLOTS_PER_SHELF_CALL = 2000
    const val MAX_COMPARTMENTS_PER_SHELF = 50
    const val MAX_SHELVES_PER_CELLAR = 100

    val DEFAULT_LEVELS_CONFIG: List<LevelConfig> =
        List(DEFAULT_LEVELS) { LevelConfig(DEFAULT_COLUMNS_FRONT, DEFAULT_COLUMNS_BACK) }

    private val DEFAULT_LABEL_REGEX = Regex("^Casier \\d+$")

    fun defaultCompartmentLabel(indexOneBased: Int): String =
        "$COMPARTMENT_LABEL_PREFIX $indexOneBased"

    fun isDefaultCompartmentLabel(label: String): Boolean =
        DEFAULT_LABEL_REGEX.matches(label)

    /** Validates a level layout and returns a normalized copy. */
    fun validateLevelsConfig(levelsConfig: List<LevelConfig>): List<LevelConfig> {
        if (levelsConfig.isEmpty()) throw ValidationException("levelsConfig must not be empty")
        if (levelsConfig.size > MAX_LEVELS) {
            throw ValidationException("levelsConfig must contain at most $MAX_LEVELS levels")
        }
        var totalSlots = 0
        val normalized = levelsConfig.map { level ->
            if (level.columnsFront < 0 || level.columnsFront > MAX_COLUMNS) {
                throw ValidationException("columnsFront must be between 0 and $MAX_COLUMNS")
            }
            val back = level.columnsBack
            if (back != null && (back < 0 || back > MAX_COLUMNS)) {
                throw ValidationException("columnsBack must be between 0 and $MAX_COLUMNS")
            }
            totalSlots += level.columnsFront + (back ?: 0)
            if (totalSlots > MAX_SLOTS_PER_COMPARTMENT) {
                throw ValidationException("A compartment may contain at most $MAX_SLOTS_PER_COMPARTMENT slots")
            }
            level
        }
        return normalized
    }

    fun slotsPerCompartment(levelsConfig: List<LevelConfig>): Int =
        levelsConfig.sumOf { it.columnsFront + (it.columnsBack ?: 0) }
}
