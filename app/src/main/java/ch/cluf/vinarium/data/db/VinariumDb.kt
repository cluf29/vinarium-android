package ch.cluf.vinarium.data.db

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * SQLite schema for the local Vinarium mirror. Every entity table carries the
 * sync metadata columns `id`, `uuid`, `server_id`, `version`; `outbox` and
 * `settings` support sync and local preferences.
 */
class VinariumDb(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        SCHEMA_STATEMENTS.forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        for (statement in upgradeStatements(oldVersion, newVersion)) {
            db.execSQL(statement)
        }
    }

    /** Runs [block] in a transaction (nested transactions are supported by SQLiteDatabase). */
    fun <T> transaction(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val result = block(db)
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        const val DB_NAME = "vinarium.db"
        const val DB_VERSION = 3

        const val MIGRATION_1_2_ADD_CURRENCY_SQL =
            "ALTER TABLE cellar ADD COLUMN currency TEXT NOT NULL DEFAULT 'EUR'"
        const val MIGRATION_1_2_ADD_LOCATION_SQL =
            "ALTER TABLE cellar ADD COLUMN location TEXT"
        const val MIGRATION_2_3_ADD_SHELF_KIND_SQL =
            "ALTER TABLE shelf ADD COLUMN kind TEXT NOT NULL DEFAULT 'shelf'"

        /** Idempotent list of SQL statements to migrate [oldVersion] to [newVersion]. */
        fun upgradeStatements(oldVersion: Int, newVersion: Int = DB_VERSION): List<String> =
            buildList {
                if (oldVersion < 2 && newVersion >= 2) {
                    add(MIGRATION_1_2_ADD_CURRENCY_SQL)
                    add(MIGRATION_1_2_ADD_LOCATION_SQL)
                }
                if (oldVersion < 3 && newVersion >= 3) {
                    add(MIGRATION_2_3_ADD_SHELF_KIND_SQL)
                }
            }

        const val TABLE_CELLAR = "cellar"
        const val TABLE_SHELF = "shelf"
        const val TABLE_COMPARTMENT = "compartment"
        const val TABLE_LEVEL = "level"
        const val TABLE_SLOT = "slot"
        const val TABLE_PRODUCER = "producer"
        const val TABLE_WINE = "wine"
        const val TABLE_VINTAGE = "vintage"
        const val TABLE_PURCHASE = "purchase"
        const val TABLE_BOTTLE = "bottle"
        const val TABLE_TASTING = "tasting"
        const val TABLE_OUTBOX = "outbox"
        const val TABLE_SETTINGS = "settings"

        /** Entity tables in parent-before-child order (for sync upserts). */
        val ENTITY_TABLES: List<String> = listOf(
            TABLE_CELLAR, TABLE_SHELF, TABLE_COMPARTMENT, TABLE_LEVEL, TABLE_SLOT,
            TABLE_PRODUCER, TABLE_WINE, TABLE_VINTAGE, TABLE_PURCHASE, TABLE_BOTTLE, TABLE_TASTING,
        )

        /** All entity tables in child-before-parent order (for deletes / clearing). */
        val CLEAR_ORDER: List<String> = listOf(
            TABLE_TASTING, TABLE_BOTTLE, TABLE_PURCHASE, TABLE_VINTAGE, TABLE_WINE,
            TABLE_PRODUCER, TABLE_SLOT, TABLE_LEVEL, TABLE_COMPARTMENT, TABLE_SHELF, TABLE_CELLAR,
        )

        val ALL_TABLES: Set<String> = (ENTITY_TABLES + TABLE_OUTBOX + TABLE_SETTINGS).toSet()

        /** Column names accepted for dynamic sync queries (whitelist, no SQL injection). */
        val TABLE_COLUMNS: Map<String, Set<String>> = buildMap {
            put(TABLE_CELLAR, setOf("id", "uuid", "server_id", "version", "name", "currency", "location", "created_at"))
            put(TABLE_SHELF, setOf("id", "uuid", "server_id", "version", "cellar_id", "name", "kind", "sort_order"))
            put(TABLE_COMPARTMENT, setOf("id", "uuid", "server_id", "version", "shelf_id", "label", "sort_order"))
            put(TABLE_LEVEL, setOf(
                "id", "uuid", "server_id", "version", "compartment_id", "level_number",
                "columns_front", "columns_back", "sort_order",
            ))
            put(TABLE_SLOT, setOf("id", "uuid", "server_id", "version", "compartment_id", "level", "row", "column"))
            put(TABLE_PRODUCER, setOf("id", "uuid", "server_id", "version", "name", "country", "region", "website", "notes"))
            put(TABLE_WINE, setOf(
                "id", "uuid", "server_id", "version", "producer_id", "name", "color",
                "appellation", "notes", "barcode",
            ))
            put(TABLE_VINTAGE, setOf(
                "id", "uuid", "server_id", "version", "wine_id", "year", "sweetness",
                "photo_front_file_id", "photo_back_file_id", "drink_from_year", "drink_until_year",
                "alcohol_percent", "grape_varieties", "external_rating", "external_rating_source",
                "description", "reference_url",
            ))
            put(TABLE_PURCHASE, setOf(
                "id", "uuid", "server_id", "version", "vintage_id", "purchased_at", "vendor",
                "unit_price", "currency", "quantity", "bottle_size_ml", "notes",
            ))
            put(TABLE_BOTTLE, setOf(
                "id", "uuid", "server_id", "version", "purchase_id", "slot_id", "status",
                "event_date", "event_recipient", "event_note", "notes",
            ))
            put(TABLE_TASTING, setOf(
                "id", "uuid", "server_id", "version", "bottle_id", "tasted_at", "rating",
                "notes", "occasion", "companions", "would_rebuy", "photo_file_ids",
            ))
            put(TABLE_OUTBOX, setOf("id", "op", "entity_uuid", "payload_json", "created_at"))
            put(TABLE_SETTINGS, setOf("key", "value"))
        }

        private const val META = """
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            uuid TEXT NOT NULL UNIQUE,
            server_id INTEGER,
            version INTEGER NOT NULL DEFAULT 0
        """

        val SCHEMA_STATEMENTS: List<String> = listOf(
            """CREATE TABLE $TABLE_CELLAR ($META, name TEXT NOT NULL,
                currency TEXT NOT NULL DEFAULT 'EUR', location TEXT, created_at TEXT NOT NULL)""",
            """CREATE TABLE $TABLE_SHELF ($META,
                cellar_id INTEGER NOT NULL REFERENCES $TABLE_CELLAR(id) ON DELETE CASCADE,
                name TEXT NOT NULL, kind TEXT NOT NULL DEFAULT 'shelf',
                sort_order INTEGER NOT NULL DEFAULT 0)""",
            """CREATE TABLE $TABLE_COMPARTMENT ($META,
                shelf_id INTEGER NOT NULL REFERENCES $TABLE_SHELF(id) ON DELETE CASCADE,
                label TEXT NOT NULL, sort_order INTEGER NOT NULL DEFAULT 0)""",
            """CREATE TABLE $TABLE_LEVEL ($META,
                compartment_id INTEGER NOT NULL REFERENCES $TABLE_COMPARTMENT(id) ON DELETE CASCADE,
                level_number INTEGER NOT NULL, columns_front INTEGER NOT NULL,
                columns_back INTEGER, sort_order INTEGER NOT NULL DEFAULT 0)""",
            """CREATE TABLE $TABLE_SLOT ($META,
                compartment_id INTEGER NOT NULL REFERENCES $TABLE_COMPARTMENT(id) ON DELETE CASCADE,
                level INTEGER NOT NULL, row TEXT NOT NULL, column INTEGER NOT NULL,
                UNIQUE(compartment_id, level, row, column))""",
            """CREATE TABLE $TABLE_PRODUCER ($META,
                name TEXT NOT NULL, country TEXT, region TEXT, website TEXT, notes TEXT)""",
            """CREATE TABLE $TABLE_WINE ($META,
                producer_id INTEGER NOT NULL REFERENCES $TABLE_PRODUCER(id) ON DELETE CASCADE,
                name TEXT NOT NULL, color TEXT NOT NULL, appellation TEXT, notes TEXT, barcode TEXT)""",
            """CREATE TABLE $TABLE_VINTAGE ($META,
                wine_id INTEGER NOT NULL REFERENCES $TABLE_WINE(id) ON DELETE CASCADE,
                year INTEGER NOT NULL, sweetness TEXT, photo_front_file_id INTEGER,
                photo_back_file_id INTEGER, drink_from_year INTEGER, drink_until_year INTEGER,
                alcohol_percent REAL, grape_varieties TEXT, external_rating REAL,
                external_rating_source TEXT, description TEXT, reference_url TEXT)""",
            """CREATE TABLE $TABLE_PURCHASE ($META,
                vintage_id INTEGER NOT NULL REFERENCES $TABLE_VINTAGE(id) ON DELETE CASCADE,
                purchased_at TEXT NOT NULL, vendor TEXT, unit_price REAL, currency TEXT,
                quantity INTEGER NOT NULL DEFAULT 1, bottle_size_ml INTEGER NOT NULL DEFAULT 750,
                notes TEXT)""",
            """CREATE TABLE $TABLE_BOTTLE ($META,
                purchase_id INTEGER NOT NULL REFERENCES $TABLE_PURCHASE(id) ON DELETE CASCADE,
                slot_id INTEGER REFERENCES $TABLE_SLOT(id) ON DELETE SET NULL,
                status TEXT NOT NULL DEFAULT 'in_storage',
                event_date TEXT, event_recipient TEXT, event_note TEXT, notes TEXT)""",
            """CREATE TABLE $TABLE_TASTING ($META,
                bottle_id INTEGER NOT NULL REFERENCES $TABLE_BOTTLE(id) ON DELETE CASCADE,
                tasted_at TEXT NOT NULL, rating REAL, notes TEXT, occasion TEXT,
                companions TEXT, would_rebuy INTEGER, photo_file_ids TEXT)""",
            """CREATE TABLE $TABLE_OUTBOX (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                op TEXT NOT NULL,
                entity_uuid TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                created_at TEXT NOT NULL)""",
            """CREATE TABLE $TABLE_SETTINGS (
                key TEXT PRIMARY KEY,
                value TEXT)""",
            "CREATE INDEX idx_shelf_cellar ON $TABLE_SHELF(cellar_id)",
            "CREATE INDEX idx_compartment_shelf ON $TABLE_COMPARTMENT(shelf_id)",
            "CREATE INDEX idx_level_compartment ON $TABLE_LEVEL(compartment_id)",
            "CREATE INDEX idx_slot_compartment ON $TABLE_SLOT(compartment_id)",
            "CREATE INDEX idx_wine_producer ON $TABLE_WINE(producer_id)",
            "CREATE INDEX idx_wine_barcode ON $TABLE_WINE(barcode)",
            "CREATE INDEX idx_vintage_wine ON $TABLE_VINTAGE(wine_id)",
            "CREATE INDEX idx_purchase_vintage ON $TABLE_PURCHASE(vintage_id)",
            "CREATE INDEX idx_bottle_purchase ON $TABLE_BOTTLE(purchase_id)",
            "CREATE INDEX idx_bottle_slot ON $TABLE_BOTTLE(slot_id)",
            "CREATE INDEX idx_bottle_status ON $TABLE_BOTTLE(status)",
            "CREATE INDEX idx_tasting_bottle ON $TABLE_TASTING(bottle_id)",
            "CREATE INDEX idx_outbox_entity ON $TABLE_OUTBOX(entity_uuid)",
        )
    }
}

/** Small Cursor helpers shared by repository and SyncDao. */
internal inline fun <T> Cursor.useRow(block: (Cursor) -> T): T = use(block)

internal fun Cursor.longOrNull(column: String): Long? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getLong(index)
}

internal fun Cursor.stringOrNull(column: String): String? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getString(index)
}

internal fun Cursor.doubleOrNull(column: String): Double? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getDouble(index)
}

internal fun Cursor.intOrNull(column: String): Int? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getInt(index)
}

internal fun Cursor.boolOrNull(column: String): Boolean? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getInt(index) != 0
}

internal fun ContentValues.putNullable(key: String, value: String?): ContentValues {
    if (value == null) putNull(key) else put(key, value)
    return this
}

internal fun ContentValues.putNullable(key: String, value: Long?): ContentValues {
    if (value == null) putNull(key) else put(key, value)
    return this
}

internal fun ContentValues.putNullable(key: String, value: Int?): ContentValues {
    if (value == null) putNull(key) else put(key, value)
    return this
}

internal fun ContentValues.putNullable(key: String, value: Double?): ContentValues {
    if (value == null) putNull(key) else put(key, value)
    return this
}

internal fun ContentValues.putNullable(key: String, value: Boolean?): ContentValues {
    if (value == null) putNull(key) else put(key, if (value) 1 else 0)
    return this
}
