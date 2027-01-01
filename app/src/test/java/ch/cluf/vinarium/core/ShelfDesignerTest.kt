package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.Compartment
import ch.cluf.vinarium.data.model.CompartmentTree
import ch.cluf.vinarium.data.model.Level
import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.LevelTree
import ch.cluf.vinarium.data.model.Shelf
import ch.cluf.vinarium.data.model.ShelfKind
import ch.cluf.vinarium.data.model.ShelfTree
import ch.cluf.vinarium.data.model.Slot
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.SlotWithOccupant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfDesignerTest {

    @Test
    fun `uniform levels build the designer grid`() {
        val levels = ShelfDesigner.uniformLevels(6, 6, doubleDepth = false)
        assertEquals(6, levels.size)
        assertTrue(levels.all { it.columnsFront == 6 && it.columnsBack == null })
        assertEquals(36, Defaults.slotsPerCompartment(levels))

        val double = ShelfDesigner.uniformLevels(6, 6, doubleDepth = true)
        assertTrue(double.all { it.columnsFront == 6 && it.columnsBack == 6 })
        assertEquals(72, Defaults.slotsPerCompartment(double))
    }

    @Test
    fun `defaults and bounds follow the designer contract`() {
        assertEquals(6, ShelfDesigner.DEFAULT_LEVELS)
        assertEquals(6, ShelfDesigner.DEFAULT_BOTTLES_PER_LEVEL)
        assertEquals(1, ShelfDesigner.MIN_LEVELS)
        assertEquals(Defaults.MAX_LEVELS, ShelfDesigner.MAX_LEVELS)
        assertEquals(1, ShelfDesigner.MIN_BOTTLES_PER_LEVEL)
        assertEquals(Defaults.MAX_COLUMNS, ShelfDesigner.MAX_BOTTLES_PER_LEVEL)
        assertEquals(Defaults.MAX_LEVELS, ShelfDesigner.uniformLevels(99, 6, false).size)
        assertEquals(1, ShelfDesigner.uniformLevels(0, 0, false).size)
        assertEquals(
            Defaults.MAX_COLUMNS,
            ShelfDesigner.uniformLevels(1, 99, false).single().columnsFront,
        )
    }

    @Test
    fun `double depth toggle mirrors front columns into back`() {
        val single = ShelfDesigner.uniformLevels(3, 4, doubleDepth = false)
        assertFalse(ShelfDesigner.isDoubleDepth(single))
        val enabled = ShelfDesigner.withDoubleDepth(single, true)
        assertTrue(ShelfDesigner.isDoubleDepth(enabled))
        assertTrue(enabled.all { it.columnsFront == 4 && it.columnsBack == 4 })
        val disabled = ShelfDesigner.withDoubleDepth(enabled, false)
        assertFalse(ShelfDesigner.isDoubleDepth(disabled))
        assertTrue(disabled.all { it.columnsBack == null })
    }

    @Test
    fun `per-level overrides survive until the simple controls change them`() {
        val overridden = listOf(
            LevelConfig(columnsFront = 5, columnsBack = 5),
            LevelConfig(columnsFront = 8, columnsBack = null),
        )
        assertFalse(ShelfDesigner.isDoubleDepth(overridden))
        assertTrue(ShelfDesigner.isDoubleDepth(listOf(LevelConfig(5, 5), LevelConfig(8, 8))))
        assertEquals(5, ShelfDesigner.bottlesPerLevel(overridden))

        val uniform = ShelfDesigner.withBottlesPerLevel(overridden, 7, doubleDepth = true)
        assertEquals(2, uniform.size)
        assertTrue(uniform.all { it.columnsFront == 7 && it.columnsBack == 7 })
        assertEquals(ShelfDesigner.DEFAULT_BOTTLES_PER_LEVEL, ShelfDesigner.bottlesPerLevel(emptyList()))
    }

    @Test
    fun `level count stepper grows with the last template and shrinks the list`() {
        val start = ShelfDesigner.uniformLevels(3, 5, doubleDepth = true)
        val grown = ShelfDesigner.withLevelCount(start, 5)
        assertEquals(5, grown.size)
        assertTrue(grown.all { it.columnsFront == 5 && it.columnsBack == 5 })
        val shrunk = ShelfDesigner.withLevelCount(grown, 2)
        assertEquals(2, shrunk.size)
        assertEquals(1, ShelfDesigner.withLevelCount(grown, 0).size)
        assertEquals(Defaults.MAX_LEVELS, ShelfDesigner.withLevelCount(grown, 99).size)
    }

    @Test
    fun `default names are numbered per kind in the cellar`() {
        val existing = listOf(ShelfKind.SHELF, ShelfKind.FRIDGE, ShelfKind.SHELF)
        assertEquals(2, ShelfDesigner.nextUnitNumber(existing, ShelfKind.FRIDGE))
        assertEquals(3, ShelfDesigner.nextUnitNumber(existing, ShelfKind.SHELF))
        assertEquals(1, ShelfDesigner.nextUnitNumber(existing, ShelfKind.OTHER))
        assertEquals(1, ShelfDesigner.nextUnitNumber(emptyList(), ShelfKind.FRIDGE))
        assertNull(ShelfKind.fromWire("cabinet"))
    }

    @Test
    fun `shelf header dimensions aggregate levels, bottles per level and places`() {
        val single = ShelfDesigner.dimensions(shelfTree(levels = 6, front = 6, back = null))
        assertEquals(ShelfDimensions(levels = 6, bottlesPerLevel = 6, places = 36), single)

        val double = ShelfDesigner.dimensions(shelfTree(levels = 6, front = 6, back = 6))
        assertEquals(ShelfDimensions(levels = 6, bottlesPerLevel = 12, places = 72), double)

        val empty = ShelfDesigner.dimensions(shelfTree(levels = 0, front = 0, back = null))
        assertEquals(ShelfDimensions(levels = 0, bottlesPerLevel = 0, places = 0), empty)
    }

    private fun shelfTree(levels: Int, front: Int, back: Int?): ShelfTree {
        val shelf = Shelf(
            id = 1,
            uuid = "shelf-1",
            serverId = null,
            version = 0,
            cellarId = 1,
            name = "Frigo 1",
            kind = ShelfKind.FRIDGE,
            sortOrder = 0,
        )
        val compartment = Compartment(
            id = 1,
            uuid = "compartment-1",
            serverId = null,
            version = 0,
            shelfId = 1,
            label = "Casier 1",
            sortOrder = 0,
        )
        var slotId = 0L
        val levelTrees = List(levels) { levelNumber ->
            val slots = buildList {
                repeat(front) { column ->
                    add(SlotWithOccupant(testSlot(++slotId, levelNumber, SlotRow.FRONT, column), null))
                }
                repeat(back ?: 0) { column ->
                    add(SlotWithOccupant(testSlot(++slotId, levelNumber, SlotRow.BACK, column), null))
                }
            }
            LevelTree(
                level = Level(
                    id = levelNumber + 1L,
                    uuid = "level-$levelNumber",
                    serverId = null,
                    version = 0,
                    compartmentId = 1,
                    levelNumber = levelNumber,
                    columnsFront = front,
                    columnsBack = back,
                    sortOrder = levelNumber,
                ),
                slots = slots,
            )
        }
        return ShelfTree(
            shelf = shelf,
            compartments = listOf(CompartmentTree(compartment = compartment, levels = levelTrees)),
        )
    }

    private fun testSlot(id: Long, level: Int, row: SlotRow, column: Int): Slot = Slot(
        id = id,
        uuid = "slot-$id",
        serverId = null,
        version = 0,
        compartmentId = 1,
        level = level,
        row = row,
        column = column,
    )
}
