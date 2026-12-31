package ch.cluf.vinarium.data.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncChangesParserTest {

    @Test
    fun `parses a page with create update and delete changes`() {
        val body = """
            {
              "cursor": 123,
              "hasMore": true,
              "changes": [
                {"seq": 120, "entity": "producer", "action": "create", "id": 5,
                 "data": {"id": 5, "uuid": "p-5", "name": "Domaine"}},
                {"seq": 121, "entity": "wine", "action": "update", "id": 6,
                 "data": {"id": 6, "uuid": "w-6", "name": "Fendant"}},
                {"seq": 122, "entity": "bottle", "action": "delete", "id": 9, "data": null}
              ]
            }
        """.trimIndent()
        val page = SyncChangesParser.parse(body)
        assertEquals(123L, page.cursor)
        assertTrue(page.hasMore)
        assertEquals(3, page.changes.size)

        val create = page.changes[0]
        assertEquals(120L, create.seq)
        assertEquals("producer", create.entity)
        assertEquals("create", create.action)
        assertEquals(5L, create.id)
        assertEquals("p-5", create.data!!.getString("uuid"))

        val delete = page.changes[2]
        assertEquals("delete", delete.action)
        assertNull(delete.data)
        assertEquals(9L, delete.id)
    }

    @Test
    fun `parses an empty page`() {
        val page = SyncChangesParser.parse("""{"cursor":42,"hasMore":false,"changes":[]}""")
        assertEquals(42L, page.cursor)
        assertFalse(page.hasMore)
        assertTrue(page.changes.isEmpty())
    }

    @Test
    fun `missing data attribute is treated as null`() {
        val page = SyncChangesParser.parse(
            JSONObject()
                .put("cursor", 1)
                .put("hasMore", false)
                .put(
                    "changes",
                    org.json.JSONArray().put(
                        JSONObject()
                            .put("seq", 1)
                            .put("entity", "slot")
                            .put("action", "delete")
                            .put("id", 3),
                    ),
                ),
        )
        assertNull(page.changes.single().data)
    }

    @Test
    fun `cursor advances to the last applied change of a full page`() {
        val page = page(
            cursor = 122,
            changes = listOf(change(120), change(121), change(122)),
        )
        assertEquals(122L, SyncCursorLogic.nextCursor(since = 119, page = page, appliedChanges = 3))
    }

    @Test
    fun `cursor stops at last applied change when a page fails midway`() {
        val page = page(
            cursor = 122,
            changes = listOf(change(120), change(121), change(122)),
        )
        assertEquals(120L, SyncCursorLogic.nextCursor(since = 119, page = page, appliedChanges = 1))
        assertEquals(121L, SyncCursorLogic.nextCursor(since = 119, page = page, appliedChanges = 2))
    }

    @Test
    fun `cursor stays put when the first change fails`() {
        val page = page(cursor = 122, changes = listOf(change(120), change(121)))
        assertEquals(119L, SyncCursorLogic.nextCursor(since = 119, page = page, appliedChanges = 0))
    }

    @Test
    fun `cursor can use page cursor for empty pages`() {
        val page = SyncChangesPage(cursor = 50, hasMore = false, changes = emptyList())
        assertEquals(50L, SyncCursorLogic.nextCursor(since = 40, page = page, appliedChanges = 0))
        assertEquals(60L, SyncCursorLogic.nextCursor(since = 60, page = page, appliedChanges = 0))
    }

    @Test
    fun `pagination loop accumulates pages in order until hasMore is false`() {
        val first = page(cursor = 2, hasMore = true, changes = listOf(change(1), change(2)))
        val second = page(cursor = 4, hasMore = false, changes = listOf(change(3), change(4)))
        val pages = listOf(first, second)
        var since = 0L
        val seen = mutableListOf<Long>()
        for (p in pages) {
            for (c in p.changes) seen.add(c.seq)
            since = SyncCursorLogic.nextCursor(since, p, p.changes.size)
            if (!p.hasMore) break
        }
        assertEquals(listOf(1L, 2L, 3L, 4L), seen)
        assertEquals(4L, since)
    }

    @Test
    fun `conflict uuid comes from data for create and update`() {
        val update = ServerChange(
            seq = 10,
            entity = "producer",
            action = "update",
            id = 5,
            data = JSONObject().put("uuid", "p-5"),
        )
        val uuid = SyncConflictRules.entityUuidForChange(update) { _, _ -> error("lookup not expected") }
        assertEquals("p-5", uuid)
    }

    @Test
    fun `conflict uuid for a delete is resolved from the server id`() {
        val delete = ServerChange(
            seq = 11,
            entity = "bottle",
            action = "delete",
            id = 99,
            data = null,
        )
        var lookedUpEntity: String? = null
        var lookedUpId: Long? = null
        val uuid = SyncConflictRules.entityUuidForChange(delete) { entity, serverId ->
            lookedUpEntity = entity
            lookedUpId = serverId
            "b-99"
        }
        assertEquals("bottle", lookedUpEntity)
        assertEquals(99L, lookedUpId)
        assertEquals("b-99", uuid)
    }

    @Test
    fun `delete of an unknown server entity yields no conflict uuid`() {
        val delete = ServerChange(seq = 12, entity = "tasting", action = "delete", id = 7, data = null)
        assertNull(SyncConflictRules.entityUuidForChange(delete) { _, _ -> null })
    }

    @Test
    fun `non-delete change with null data is treated as a delete`() {
        val change = ServerChange(seq = 13, entity = "slot", action = "update", id = 4, data = null)
        assertEquals("slot-uuid-4", SyncConflictRules.entityUuidForChange(change) { entity, id ->
            if (entity == "slot" && id == 4L) "slot-uuid-4" else null
        })
    }

    private fun change(seq: Long) = ServerChange(
        seq = seq,
        entity = "producer",
        action = "create",
        id = seq,
        data = JSONObject().put("uuid", "p-$seq"),
    )

    private fun page(
        cursor: Long,
        changes: List<ServerChange>,
        hasMore: Boolean = false,
    ) = SyncChangesPage(cursor = cursor, hasMore = hasMore, changes = changes)
}
