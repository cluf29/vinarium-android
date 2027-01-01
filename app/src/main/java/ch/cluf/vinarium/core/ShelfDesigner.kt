package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.ShelfKind
import ch.cluf.vinarium.data.model.ShelfTree

/** Aggregated dimensions of a storage unit, formatted/labelled by the UI. */
data class ShelfDimensions(
    val levels: Int,
    val bottlesPerLevel: Int,
    val places: Int,
)

/**
 * Pure logic of the cellar designer (type cards → levels × bottles per level
 * → optional double depth → optional advanced per-level overrides).
 */
object ShelfDesigner {
    const val MIN_LEVELS = 1
    const val MAX_LEVELS = Defaults.MAX_LEVELS
    const val MIN_BOTTLES_PER_LEVEL = 1
    const val MAX_BOTTLES_PER_LEVEL = Defaults.MAX_COLUMNS
    const val DEFAULT_LEVELS = 6
    const val DEFAULT_BOTTLES_PER_LEVEL = 6

    /** Uniform level layout for the simple designer controls. */
    fun uniformLevels(
        levelCount: Int,
        bottlesPerLevel: Int,
        doubleDepth: Boolean,
    ): List<LevelConfig> {
        val levels = levelCount.coerceIn(MIN_LEVELS, MAX_LEVELS)
        val bottles = bottlesPerLevel.coerceIn(MIN_BOTTLES_PER_LEVEL, MAX_BOTTLES_PER_LEVEL)
        return List(levels) {
            LevelConfig(
                columnsFront = bottles,
                columnsBack = if (doubleDepth) bottles else null,
            )
        }
    }

    /** Resizes [levels] while keeping the last level (or the uniform default) as template. */
    fun withLevelCount(levels: List<LevelConfig>, levelCount: Int): List<LevelConfig> {
        val target = levelCount.coerceIn(MIN_LEVELS, MAX_LEVELS)
        if (levels.isEmpty()) return uniformLevels(target, DEFAULT_BOTTLES_PER_LEVEL, doubleDepth = false)
        if (target <= levels.size) return levels.take(target)
        val template = levels.last()
        return levels + List(target - levels.size) { template }
    }

    /** Applies [bottlesPerLevel] to every level (keeps double depth when enabled). */
    fun withBottlesPerLevel(
        levels: List<LevelConfig>,
        bottlesPerLevel: Int,
        doubleDepth: Boolean,
    ): List<LevelConfig> {
        val bottles = bottlesPerLevel.coerceIn(MIN_BOTTLES_PER_LEVEL, MAX_BOTTLES_PER_LEVEL)
        val count = levels.size.coerceAtLeast(MIN_LEVELS)
        return uniformLevels(count, bottles, doubleDepth)
    }

    /** Enables or disables double depth on every level (`columnsBack = columnsFront`). */
    fun withDoubleDepth(levels: List<LevelConfig>, doubleDepth: Boolean): List<LevelConfig> =
        levels.map { level ->
            level.copy(columnsBack = if (doubleDepth) level.columnsFront else null)
        }

    /** True when every level has a back row mirroring its front row. */
    fun isDoubleDepth(levels: List<LevelConfig>): Boolean =
        levels.isNotEmpty() && levels.all { level -> level.columnsBack == level.columnsFront }

    /** First front column count (simple control display value). */
    fun bottlesPerLevel(levels: List<LevelConfig>): Int =
        levels.firstOrNull()?.columnsFront ?: DEFAULT_BOTTLES_PER_LEVEL

    /** Next default name number for [kind], numbered per kind within the cellar. */
    fun nextUnitNumber(existingKinds: List<ShelfKind>, kind: ShelfKind): Int =
        existingKinds.count { it == kind } + 1

    /** Unit dimensions shown in shelf headers (`6 × 6`, `36 places`). */
    fun dimensions(shelf: ShelfTree): ShelfDimensions {
        val levels = shelf.compartments.maxOfOrNull { it.levels.size } ?: 0
        val places = shelf.slotCount
        val bottlesPerLevel = if (levels > 0) places / levels else 0
        return ShelfDimensions(levels = levels, bottlesPerLevel = bottlesPerLevel, places = places)
    }
}
