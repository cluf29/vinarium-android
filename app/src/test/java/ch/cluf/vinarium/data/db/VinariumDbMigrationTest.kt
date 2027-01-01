package ch.cluf.vinarium.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM checks of the v1 → v2 schema upgrade: the migration only adds the
 * nullable/optional columns with ADD COLUMN (existing rows are preserved),
 * and the fresh-install schema already carries both columns.
 */
class VinariumDbMigrationTest {

    @Test
    fun `schema version is 2`() {
        assertEquals(2, VinariumDb.DB_VERSION)
    }

    @Test
    fun `upgrade from v1 adds currency and location without touching data`() {
        val statements = VinariumDb.upgradeStatements(oldVersion = 1, newVersion = 2)
        assertEquals(
            listOf(
                "ALTER TABLE cellar ADD COLUMN currency TEXT NOT NULL DEFAULT 'EUR'",
                "ALTER TABLE cellar ADD COLUMN location TEXT",
            ),
            statements,
        )
        assertTrue(statements.all { it.startsWith("ALTER TABLE cellar ADD COLUMN") })
        assertFalse(statements.any { it.contains("DROP", ignoreCase = true) })
        assertFalse(statements.any { it.contains("DELETE", ignoreCase = true) })
        assertTrue(VinariumDb.upgradeStatements(oldVersion = 2, newVersion = 2).isEmpty())
    }

    @Test
    fun `fresh schema and column whitelist carry currency and location`() {
        val cellarSchema = VinariumDb.SCHEMA_STATEMENTS.first { it.contains("CREATE TABLE ${VinariumDb.TABLE_CELLAR}") }
        assertTrue(cellarSchema.contains("currency TEXT NOT NULL DEFAULT 'EUR'"))
        assertTrue(cellarSchema.contains("location TEXT"))
        val columns = VinariumDb.TABLE_COLUMNS.getValue(VinariumDb.TABLE_CELLAR)
        assertTrue(columns.contains("currency"))
        assertTrue(columns.contains("location"))
    }
}
