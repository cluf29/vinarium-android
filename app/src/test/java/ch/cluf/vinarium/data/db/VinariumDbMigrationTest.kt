package ch.cluf.vinarium.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM checks of the v1 → v2 → v3 schema upgrades: migrations only add
 * columns with ADD COLUMN (existing rows are preserved), and the fresh-install
 * schema already carries the new columns.
 */
class VinariumDbMigrationTest {

    @Test
    fun `schema version is 3`() {
        assertEquals(3, VinariumDb.DB_VERSION)
    }

    @Test
    fun `upgrade from v1 adds currency, location and shelf kind`() {
        val statements = VinariumDb.upgradeStatements(oldVersion = 1, newVersion = 3)
        assertEquals(
            listOf(
                "ALTER TABLE cellar ADD COLUMN currency TEXT NOT NULL DEFAULT 'EUR'",
                "ALTER TABLE cellar ADD COLUMN location TEXT",
                "ALTER TABLE shelf ADD COLUMN kind TEXT NOT NULL DEFAULT 'shelf'",
            ),
            statements,
        )
        assertTrue(statements.all { it.startsWith("ALTER TABLE ") && it.contains(" ADD COLUMN ") })
        assertFalse(statements.any { it.contains("DROP", ignoreCase = true) })
        assertFalse(statements.any { it.contains("DELETE", ignoreCase = true) })
        assertTrue(VinariumDb.upgradeStatements(oldVersion = 3, newVersion = 3).isEmpty())
    }

    @Test
    fun `upgrade from v2 only adds the shelf kind column`() {
        val statements = VinariumDb.upgradeStatements(oldVersion = 2, newVersion = 3)
        assertEquals(
            listOf("ALTER TABLE shelf ADD COLUMN kind TEXT NOT NULL DEFAULT 'shelf'"),
            statements,
        )
        assertEquals(VinariumDb.MIGRATION_2_3_ADD_SHELF_KIND_SQL, statements.single())
        assertTrue(VinariumDb.upgradeStatements(oldVersion = 1, newVersion = 2).none { it.contains("shelf") })
    }

    @Test
    fun `fresh schema and column whitelist carry currency, location and shelf kind`() {
        val cellarSchema = VinariumDb.SCHEMA_STATEMENTS.first { it.contains("CREATE TABLE ${VinariumDb.TABLE_CELLAR}") }
        assertTrue(cellarSchema.contains("currency TEXT NOT NULL DEFAULT 'EUR'"))
        assertTrue(cellarSchema.contains("location TEXT"))
        val cellarColumns = VinariumDb.TABLE_COLUMNS.getValue(VinariumDb.TABLE_CELLAR)
        assertTrue(cellarColumns.contains("currency"))
        assertTrue(cellarColumns.contains("location"))

        val shelfSchema = VinariumDb.SCHEMA_STATEMENTS.first { it.contains("CREATE TABLE ${VinariumDb.TABLE_SHELF}") }
        assertTrue(shelfSchema.contains("kind TEXT NOT NULL DEFAULT 'shelf'"))
        val shelfColumns = VinariumDb.TABLE_COLUMNS.getValue(VinariumDb.TABLE_SHELF)
        assertTrue(shelfColumns.contains("kind"))
    }
}
