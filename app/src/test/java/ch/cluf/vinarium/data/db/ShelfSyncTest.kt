package ch.cluf.vinarium.data.db

import ch.cluf.vinarium.data.model.ShelfKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfSyncTest {

    @Test
    fun `server shelf payload reads a known kind`() {
        assertEquals(ShelfKind.FRIDGE, ShelfSync.kindFromServer(JSONObject().put("kind", "fridge")))
        assertEquals(ShelfKind.SHELF, ShelfSync.kindFromServer(JSONObject().put("kind", "shelf")))
        assertEquals(ShelfKind.OTHER, ShelfSync.kindFromServer(JSONObject().put("kind", "other")))
    }

    @Test
    fun `legacy server shelf payload without kind falls back to shelf`() {
        assertEquals(ShelfKind.SHELF, ShelfSync.kindFromServer(JSONObject().put("name", "Étagère 1")))
        assertEquals(ShelfKind.SHELF, ShelfSync.kindFromServer(JSONObject().put("kind", JSONObject.NULL)))
        assertEquals(ShelfKind.SHELF, ShelfSync.kindFromServer(JSONObject().put("kind", "")))
    }

    @Test
    fun `unknown or malformed kind falls back to shelf`() {
        assertEquals(ShelfKind.SHELF, ShelfSync.kindFromServer(JSONObject().put("kind", "cabinet")))
        assertEquals(ShelfKind.SHELF, ShelfSync.kindFromServer(JSONObject().put("kind", "FRIDGE")))
        assertEquals(ShelfKind.SHELF, ShelfKind.fromWireOrShelf(null))
        assertEquals(ShelfKind.DEFAULT, ShelfKind.SHELF)
    }
}
