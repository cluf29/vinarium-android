package ch.cluf.vinarium.data.db

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CellarSyncTest {

    @Test
    fun `server cellar payload reads currency and location`() {
        val fields = CellarSync.fromServer(
            JSONObject()
                .put("uuid", "c-1")
                .put("name", "Venthône")
                .put("currency", "chf")
                .put("location", "  Valais  ")
                .put("createdAt", "2027-01-01T10:00:00+00:00"),
            now = "2027-01-02T00:00:00+00:00",
        )
        assertEquals("Venthône", fields.name)
        assertEquals("CHF", fields.currency)
        assertEquals("Valais", fields.location)
        assertEquals("2027-01-01T10:00:00+00:00", fields.createdAt)
    }

    @Test
    fun `legacy server payload without currency or location falls back safely`() {
        val fields = CellarSync.fromServer(
            JSONObject().put("uuid", "c-1").put("name", "Ma cave"),
            now = "2027-01-02T00:00:00+00:00",
        )
        assertEquals("Ma cave", fields.name)
        assertEquals("EUR", fields.currency)
        assertNull(fields.location)
        assertEquals("2027-01-02T00:00:00+00:00", fields.createdAt)
    }

    @Test
    fun `blank location becomes null and invalid currency falls back to EUR`() {
        val fields = CellarSync.fromServer(
            JSONObject()
                .put("name", "Cave")
                .put("currency", "EURO")
                .put("location", "   "),
            now = "now",
        )
        assertEquals("EUR", fields.currency)
        assertNull(fields.location)
    }
}
