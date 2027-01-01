package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.ShelfKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellarApiTest {

    @Test
    fun `paths target the multi-cellar API`() {
        assertEquals("/cellars", CellarApi.CELLARS_PATH)
        assertEquals("/cellars/7", CellarApi.cellarPath(7))
        assertEquals("/cellars/7/shelves", CellarApi.shelvesPath(7))
    }

    @Test
    fun `create body carries name, currency, location and optional uuid`() {
        val body = CellarApi.createBody("Venthône", "CHF", uuid = "c-1", location = "Valais")
        assertEquals("c-1", body.getString("uuid"))
        assertEquals("Venthône", body.getString("name"))
        assertEquals("CHF", body.getString("currency"))
        assertEquals("Valais", body.getString("location"))

        val minimal = CellarApi.createBody("Vespella de Gaia", "EUR")
        assertFalse(minimal.has("uuid"))
        assertFalse(minimal.has("location"))
        assertEquals("EUR", minimal.getString("currency"))
    }

    @Test
    fun `update body sends only provided fields and can clear location`() {
        val both = CellarApi.updateBody(name = "Venthône", currency = "CHF", location = "Valais")
        assertEquals("Venthône", both.getString("name"))
        assertEquals("CHF", both.getString("currency"))
        assertEquals("Valais", both.getString("location"))

        val currencyOnly = CellarApi.updateBody(currency = "USD")
        assertFalse(currencyOnly.has("name"))
        assertFalse(currencyOnly.has("location"))
        assertEquals("USD", currencyOnly.getString("currency"))

        val clearLocation = CellarApi.updateBody(location = null, updateLocation = true)
        assertTrue(clearLocation.has("location"))
        assertTrue(clearLocation.isNull("location"))
    }

    @Test
    fun `shelf create body carries kind, compartments and levels config`() {
        val body = CellarApi.shelfCreateBody(
            name = "Frigo 1",
            compartmentCount = 2,
            levelsConfig = listOf(
                LevelConfig(columnsFront = 6, columnsBack = 6),
                LevelConfig(columnsFront = 4, columnsBack = null),
            ),
            kind = ShelfKind.FRIDGE,
        )
        assertEquals("Frigo 1", body.getString("name"))
        assertEquals(2, body.getInt("compartmentCount"))
        assertEquals("fridge", body.getString("kind"))
        val levels = body.getJSONArray("levelsConfig")
        assertEquals(2, levels.length())
        assertEquals(6, levels.getJSONObject(0).getInt("columnsFront"))
        assertEquals(6, levels.getJSONObject(0).getInt("columnsBack"))
        assertEquals(4, levels.getJSONObject(1).getInt("columnsFront"))
        assertTrue(levels.getJSONObject(1).isNull("columnsBack"))

        val defaultKind = CellarApi.shelfCreateBody("Étagère 1", 1, listOf(LevelConfig(6)))
        assertEquals("shelf", defaultKind.getString("kind"))
    }

    @Test
    fun `shelf kind parser tolerates pre-011 server payloads`() {
        assertEquals(ShelfKind.FRIDGE, CellarApi.shelfKind(JSONObject().put("kind", "fridge")))
        assertEquals(ShelfKind.SHELF, CellarApi.shelfKind(JSONObject().put("name", "Shelf 1")))
        assertEquals(ShelfKind.SHELF, CellarApi.shelfKind(JSONObject().put("kind", "invalid")))
    }

    @Test
    fun `parse reads cellar payload with currency and location`() {
        val cellar = CellarApi.parse(
            JSONObject()
                .put("id", 4)
                .put("uuid", "c-4")
                .put("name", "Vespella de Gaia")
                .put("currency", "eur")
                .put("location", " Espagne ")
                .put("createdAt", "2027-01-01T00:00:00+00:00"),
        )
        assertEquals(4L, cellar.id)
        assertEquals("c-4", cellar.uuid)
        assertEquals("Vespella de Gaia", cellar.name)
        assertEquals("EUR", cellar.currency)
        assertEquals("Espagne", cellar.location)
        assertEquals("2027-01-01T00:00:00+00:00", cellar.createdAt)
    }

    @Test
    fun `parse tolerates legacy payload without currency or location`() {
        val cellar = CellarApi.parse(JSONObject().put("id", 4).put("uuid", "c-4").put("name", "Ma cave"))
        assertEquals("EUR", cellar.currency)
        assertNull(cellar.location)
        assertNull(cellar.createdAt)
    }

    @Test
    fun `parseList extracts every cellar with an id`() {
        val json = JSONObject().put(
            "cellars",
            JSONArray()
                .put(JSONObject().put("id", 1).put("uuid", "a").put("name", "A").put("currency", "CHF"))
                .put(JSONObject().put("uuid", "missing-id"))
                .put(JSONObject().put("id", 2).put("uuid", "b").put("name", "B")),
        )
        val cellars = CellarApi.parseList(json)
        assertEquals(listOf("a", "b"), cellars.map { it.uuid })
        assertEquals(listOf("CHF", "EUR"), cellars.map { it.currency })
    }

    @Test
    fun `toServerJson keeps currency and location for the local mirror`() {
        val withLocation = CellarApi.toServerJson(
            RemoteCellar(
                id = 3,
                uuid = "c-3",
                name = "Venthône",
                currency = "CHF",
                location = "Valais",
                createdAt = "2027-01-01T00:00:00+00:00",
            ),
        )
        assertEquals(3L, withLocation.getLong("id"))
        assertEquals("c-3", withLocation.getString("uuid"))
        assertEquals("CHF", withLocation.getString("currency"))
        assertEquals("Valais", withLocation.getString("location"))

        val withoutLocation = CellarApi.toServerJson(
            RemoteCellar(id = 3, uuid = "c-3", name = "Cave", currency = "EUR", location = null, createdAt = null),
        )
        assertTrue(withoutLocation.has("location"))
        assertTrue(withoutLocation.isNull("location"))
    }
}
