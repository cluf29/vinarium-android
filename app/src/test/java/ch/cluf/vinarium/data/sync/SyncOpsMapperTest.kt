package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.outbox.OutboxOps
import ch.cluf.vinarium.data.outbox.OutboxPayloads
import ch.cluf.vinarium.testProducer
import ch.cluf.vinarium.testPurchase
import ch.cluf.vinarium.testTasting
import ch.cluf.vinarium.testVintage
import ch.cluf.vinarium.testWine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncOpsMapperTest {

    private fun lookup(vararg pairs: Pair<String, Long>): ServerIdLookup {
        val map = pairs.toMap()
        return ServerIdLookup { entity, uuid -> map["$entity:$uuid"] }
    }

    private fun mapped(op: String, payload: JSONObject, ids: ServerIdLookup = lookup()): MappedOutboxOp {
        val result = SyncOpsMapper.map(op, payload, ids)
        assertTrue("expected Ok but got $result", result is MapResult.Ok)
        return (result as MapResult.Ok).mapped
    }

    private fun rejected(op: String, payload: JSONObject, ids: ServerIdLookup = lookup()): MapResult.Rejected {
        val result = SyncOpsMapper.map(op, payload, ids)
        assertTrue("expected Rejected but got $result", result is MapResult.Rejected)
        return result as MapResult.Rejected
    }

    private fun json(mapped: MappedOutboxOp): OutboxCall.Json = mapped.call as OutboxCall.Json

    @Test
    fun `producer_create sends flat body and parses server id`() {
        val payload = OutboxPayloads.producerCreate(testProducer(id = 1))
        val mapped = mapped(OutboxOps.PRODUCER_CREATE, payload)
        val call = json(mapped)
        assertEquals("POST", call.method)
        assertEquals("/producers", call.path)
        assertEquals("producer-1", call.body!!.getString("uuid"))
        assertEquals("Domaine de la Vigne", call.body!!.getString("name"))
        assertTrue(call.body!!.has("country"))
        assertEquals(PostAction.EntityServerId("producer", "producer-1"), mapped.postAction)

        val updates = SyncOpsMapper.parseResponse(
            mapped.postAction,
            JSONObject().put("id", 12).put("uuid", "producer-1"),
        )
        val update = updates.serverIds.single()
        assertEquals("producer", update.entity)
        assertEquals("producer-1", update.uuid)
        assertEquals(12L, update.serverId)
    }

    @Test
    fun `producer_update wraps fields in data and resolves server id`() {
        val payload = OutboxPayloads.producerUpdate(testProducer(id = 1, notes = "bio"))
        val mapped = mapped(OutboxOps.PRODUCER_UPDATE, payload, lookup("producer:producer-1" to 12L))
        val call = json(mapped)
        assertEquals("PATCH", call.method)
        assertEquals("/producers/12", call.path)
        val body = call.body!!
        assertFalse(body.has("uuid"))
        val data = body.getJSONObject("data")
        assertEquals("Domaine de la Vigne", data.getString("name"))
        assertEquals("bio", data.getString("notes"))
        assertTrue(data.has("country"))
    }

    @Test
    fun `producer_update without server id is rejected with a clear reason`() {
        val payload = OutboxPayloads.producerUpdate(testProducer(id = 1))
        val result = rejected(OutboxOps.PRODUCER_UPDATE, payload)
        assertTrue(result.reason.contains("producer-1"))
    }

    @Test
    fun `producer_delete targets the server id`() {
        val payload = OutboxPayloads.producerDelete("producer-1")
        val call = json(mapped(OutboxOps.PRODUCER_DELETE, payload, lookup("producer:producer-1" to 12L)))
        assertEquals("DELETE", call.method)
        assertEquals("/producers/12", call.path)
    }

    @Test
    fun `wine_create nests optional fields and resolves producer`() {
        val payload = OutboxPayloads.wineCreate(testWine(id = 2, barcode = "761234"), "producer-1")
        val mapped = mapped(OutboxOps.WINE_CREATE, payload, lookup("producer:producer-1" to 12L))
        val call = json(mapped)
        assertEquals("POST", call.method)
        assertEquals("/wines", call.path)
        val body = call.body!!
        assertEquals("wine-2", body.getString("uuid"))
        assertEquals(12L, body.getLong("producerId"))
        assertEquals("white", body.getString("color"))
        val data = body.getJSONObject("data")
        assertEquals("AOC Valais", data.getString("appellation"))
        assertEquals("761234", data.getString("barcode"))
        assertTrue(data.has("notes"))
        assertEquals(PostAction.EntityServerId("wine", "wine-2"), mapped.postAction)
    }

    @Test
    fun `wine_create rejects when producer has no server id`() {
        val payload = OutboxPayloads.wineCreate(testWine(id = 2), "producer-1")
        assertTrue(rejected(OutboxOps.WINE_CREATE, payload).reason.contains("producer"))
    }

    @Test
    fun `wine_update and delete use nested data and no uuid`() {
        val ids = lookup("wine:wine-2" to 20L)
        val update = json(mapped(OutboxOps.WINE_UPDATE, OutboxPayloads.wineUpdate(testWine(id = 2)), ids))
        assertEquals("PATCH", update.method)
        assertEquals("/wines/20", update.path)
        assertFalse(update.body!!.has("uuid"))
        val data = update.body!!.getJSONObject("data")
        assertEquals("Fendant", data.getString("name"))
        assertEquals("white", data.getString("color"))
        assertTrue(data.has("appellation"))
        assertTrue(data.has("notes"))
        assertTrue(data.has("barcode"))

        val delete = json(mapped(OutboxOps.WINE_DELETE, OutboxPayloads.wineDelete("wine-2"), ids))
        assertEquals("DELETE", delete.method)
        assertEquals("/wines/20", delete.path)
    }

    @Test
    fun `vintage_create sends year and nested data with nullable fields`() {
        val payload = OutboxPayloads.vintageCreate(
            testVintage(id = 3, year = 2024, sweetness = null, drinkFromYear = 2026),
            wineUuid = "wine-2",
        )
        val mapped = mapped(OutboxOps.VINTAGE_CREATE, payload, lookup("wine:wine-2" to 20L))
        val call = json(mapped)
        assertEquals("POST", call.method)
        assertEquals("/vintages", call.path)
        val body = call.body!!
        assertEquals("vintage-3", body.getString("uuid"))
        assertEquals(20L, body.getLong("wineId"))
        assertEquals(2024, body.getInt("year"))
        val data = body.getJSONObject("data")
        assertTrue(data.has("sweetness"))
        assertTrue(data.isNull("sweetness"))
        assertEquals(2026, data.getInt("drinkFromYear"))
        assertEquals(12.5, data.getDouble("alcoholPercent"), 1e-9)
        assertEquals(PostAction.EntityServerId("vintage", "vintage-3"), mapped.postAction)
    }

    @Test
    fun `vintage_update nests year and mutable fields without wine or photos`() {
        val payload = OutboxPayloads.vintageUpdate(testVintage(id = 3, year = 2025))
        val call = json(mapped(OutboxOps.VINTAGE_UPDATE, payload, lookup("vintage:vintage-3" to 30L)))
        assertEquals("PATCH", call.method)
        assertEquals("/vintages/30", call.path)
        assertFalse(call.body!!.has("uuid"))
        val data = call.body!!.getJSONObject("data")
        assertEquals(2025, data.getInt("year"))
        assertFalse(data.has("wineUuid"))
        assertFalse(data.has("photoFrontFileId"))
        assertFalse(data.has("photoBackFileId"))
    }

    @Test
    fun `purchase_create sends bottle uuids and parses purchase and bottles`() {
        val payload = OutboxPayloads.purchaseCreate(
            testPurchase(id = 4, quantity = 2, bottleSizeMl = 1500),
            vintageUuid = "vintage-3",
            bottleUuids = listOf("bottle-10", "bottle-11"),
        )
        val mapped = mapped(OutboxOps.PURCHASE_CREATE, payload, lookup("vintage:vintage-3" to 30L))
        val call = json(mapped)
        assertEquals("POST", call.method)
        assertEquals("/purchases", call.path)
        val body = call.body!!
        assertEquals("purchase-4", body.getString("uuid"))
        assertEquals(30L, body.getLong("vintageId"))
        assertEquals(2, body.getJSONArray("bottleUuids").length())
        assertEquals("bottle-11", body.getJSONArray("bottleUuids").getString(1))
        assertEquals(1500, body.getJSONObject("data").getInt("bottleSizeMl"))
        assertEquals(2, body.getJSONObject("data").getInt("quantity"))

        val response = JSONObject()
            .put("purchase", JSONObject().put("id", 40).put("uuid", "purchase-4"))
            .put(
                "bottles",
                org.json.JSONArray()
                    .put(JSONObject().put("id", 101).put("uuid", "bottle-10"))
                    .put(JSONObject().put("id", 102).put("uuid", "bottle-11")),
            )
        val updates = SyncOpsMapper.parseResponse(mapped.postAction, response)
        val byKey = updates.serverIds.associate { "${it.entity}:${it.uuid}" to it.serverId }
        assertEquals(40L, byKey["purchase:purchase-4"])
        assertEquals(101L, byKey["bottle:bottle-10"])
        assertEquals(102L, byKey["bottle:bottle-11"])
    }

    @Test
    fun `purchase bottle mapping falls back to payload order when uuid is absent`() {
        val payload = OutboxPayloads.purchaseCreate(
            testPurchase(id = 4, quantity = 2),
            vintageUuid = "vintage-3",
            bottleUuids = listOf("bottle-10", "bottle-11"),
        )
        val mapped = mapped(OutboxOps.PURCHASE_CREATE, payload, lookup("vintage:vintage-3" to 30L))
        val response = JSONObject()
            .put("purchase", JSONObject().put("id", 40))
            .put(
                "bottles",
                org.json.JSONArray()
                    .put(JSONObject().put("id", 101))
                    .put(JSONObject().put("id", 102)),
            )
        val updates = SyncOpsMapper.parseResponse(mapped.postAction, response)
        val byUuid = updates.serverIds.filter { it.entity == "bottle" }.associate { it.uuid to it.serverId }
        assertEquals(101L, byUuid["bottle-10"])
        assertEquals(102L, byUuid["bottle-11"])
    }

    @Test
    fun `purchase_update sends data object only`() {
        val payload = OutboxPayloads.purchaseUpdate(testPurchase(id = 4))
        val call = json(mapped(OutboxOps.PURCHASE_UPDATE, payload, lookup("purchase:purchase-4" to 40L)))
        assertEquals("PATCH", call.method)
        assertEquals("/purchases/40", call.path)
        assertFalse(call.body!!.has("uuid"))
        val data = call.body!!.getJSONObject("data")
        assertEquals("2026-06-01T10:00:00+00:00", data.getString("purchasedAt"))
        assertEquals("CHF", data.getString("currency"))
    }

    @Test
    fun `bottle_move parks with null slotId and resolves placed slots`() {
        val ids = lookup("bottle:bottle-1" to 50L, "slot:slot-9" to 99L)
        val parked = json(mapped(OutboxOps.BOTTLE_MOVE, OutboxPayloads.bottleMove("bottle-1", null), ids))
        assertEquals("PATCH", parked.method)
        assertEquals("/bottles/50/move", parked.path)
        assertTrue(parked.body!!.isNull("slotId"))

        val placed = json(mapped(OutboxOps.BOTTLE_MOVE, OutboxPayloads.bottleMove("bottle-1", "slot-9"), ids))
        assertEquals(99L, placed.body!!.getLong("slotId"))
    }

    @Test
    fun `bottle_move rejects missing bottle or slot`() {
        val missingSlot = rejected(
            OutboxOps.BOTTLE_MOVE,
            OutboxPayloads.bottleMove("bottle-1", "slot-9"),
            lookup("bottle:bottle-1" to 50L),
        )
        assertTrue(missingSlot.reason.contains("slot"))
        val missingBottle = rejected(OutboxOps.BOTTLE_MOVE, OutboxPayloads.bottleMove("bottle-1", null))
        assertTrue(missingBottle.reason.contains("bottle"))
    }

    @Test
    fun `bottle_swap restore gift and lose map to the right endpoints`() {
        val ids = lookup("bottle:bottle-1" to 50L, "bottle:bottle-2" to 51L)
        val swap = json(mapped(OutboxOps.BOTTLE_SWAP, OutboxPayloads.bottleSwap("bottle-1", "bottle-2"), ids))
        assertEquals("PATCH", swap.method)
        assertEquals("/bottles/50/swap", swap.path)
        assertEquals(51L, swap.body!!.getLong("targetBottleId"))

        val restore = json(mapped(OutboxOps.BOTTLE_RESTORE, OutboxPayloads.bottleRestore("bottle-1"), ids))
        assertEquals("/bottles/50/restore", restore.path)
        assertEquals(0, restore.body!!.length())

        val gift = json(mapped(
            OutboxOps.BOTTLE_GIFT,
            OutboxPayloads.bottleGift("bottle-1", "Alice", "2026-12-31", null),
            ids,
        ))
        assertEquals("/bottles/50/gift", gift.path)
        assertEquals("Alice", gift.body!!.getString("recipient"))
        assertEquals("2026-12-31", gift.body!!.getString("date"))
        assertTrue(gift.body!!.isNull("occasion"))

        val lose = json(mapped(
            OutboxOps.BOTTLE_LOSE,
            OutboxPayloads.bottleLose("bottle-1", "2026-12-31", "cassée"),
            ids,
        ))
        assertEquals("/bottles/50/lose", lose.path)
        assertEquals("2026-12-31", lose.body!!.getString("date"))
        assertEquals("cassée", lose.body!!.getString("reason"))
        assertFalse(lose.body!!.has("note"))
    }

    @Test
    fun `bottle_consume sends tasting uuid and parses bottle and tasting ids`() {
        val tasting = testTasting(id = 7, rating = 8.5, wouldRebuy = true).copy(uuid = "tasting-uuid-7")
        val payload = OutboxPayloads.bottleConsume("bottle-1", tasting.uuid, tasting)
        val mapped = mapped(OutboxOps.BOTTLE_CONSUME, payload, lookup("bottle:bottle-1" to 50L))
        val call = json(mapped)
        assertEquals("POST", call.method)
        assertEquals("/bottles/50/consume", call.path)
        assertEquals("tasting-uuid-7", call.body!!.getString("uuid"))
        assertEquals(50L, call.body!!.getLong("bottleId"))
        assertEquals(8.5, call.body!!.getJSONObject("data").getDouble("rating"), 1e-9)
        assertEquals(PostAction.Consumed("bottle-1", "tasting-uuid-7"), mapped.postAction)

        val response = JSONObject()
            .put("bottle", JSONObject().put("id", 50).put("uuid", "bottle-1"))
            .put("tasting", JSONObject().put("id", 70).put("uuid", "tasting-uuid-7"))
        val updates = SyncOpsMapper.parseResponse(mapped.postAction, response)
        val byKey = updates.serverIds.associate { "${it.entity}:${it.uuid}" to it.serverId }
        assertEquals(50L, byKey["bottle:bottle-1"])
        assertEquals(70L, byKey["tasting:tasting-uuid-7"])
    }

    @Test
    fun `bottle_delete targets the bottle endpoint`() {
        val call = json(mapped(
            OutboxOps.BOTTLE_DELETE,
            OutboxPayloads.bottleDelete("bottle-1"),
            lookup("bottle:bottle-1" to 50L),
        ))
        assertEquals("DELETE", call.method)
        assertEquals("/bottles/50", call.path)
    }

    @Test
    fun `tasting_create posts to bottle tastings and parses direct tasting`() {
        val tasting = testTasting(id = 8).copy(uuid = "tasting-uuid-8")
        val payload = OutboxPayloads.tastingCreate(tasting, "bottle-2")
        val mapped = mapped(OutboxOps.TASTING_CREATE, payload, lookup("bottle:bottle-2" to 51L))
        val call = json(mapped)
        assertEquals("POST", call.method)
        assertEquals("/bottles/51/tastings", call.path)
        assertEquals("tasting-uuid-8", call.body!!.getString("uuid"))
        assertEquals(51L, call.body!!.getLong("bottleId"))
        assertEquals("2026-12-01T18:30:00+00:00", call.body!!.getJSONObject("data").getString("tastedAt"))
        val updates = SyncOpsMapper.parseResponse(
            mapped.postAction,
            JSONObject().put("id", 71).put("uuid", "tasting-uuid-8"),
        )
        assertEquals("tasting", updates.serverIds.single().entity)
        assertEquals(71L, updates.serverIds.single().serverId)
    }

    @Test
    fun `tasting_update uses nested data body because the controller expects data`() {
        val tasting = testTasting(id = 8).copy(uuid = "tasting-uuid-8")
        val payload = OutboxPayloads.tastingUpdate(tasting)
        val mapped = mapped(OutboxOps.TASTING_UPDATE, payload, lookup("tasting:tasting-uuid-8" to 71L))
        val call = json(mapped)
        assertEquals("PATCH", call.method)
        assertEquals("/tastings/71", call.path)
        val body = call.body!!
        assertFalse(body.has("rating"))
        assertFalse(body.has("tastedAt"))
        val data = body.getJSONObject("data")
        assertEquals(8.0, data.getDouble("rating"), 1e-9)
        assertEquals("2026-12-01T18:30:00+00:00", data.getString("tastedAt"))
    }

    @Test
    fun `tasting_delete targets the tasting endpoint`() {
        val call = json(mapped(
            OutboxOps.TASTING_DELETE,
            OutboxPayloads.tastingDelete("tasting-uuid-8"),
            lookup("tasting:tasting-uuid-8" to 71L),
        ))
        assertEquals("DELETE", call.method)
        assertEquals("/tastings/71", call.path)
    }

    @Test
    fun `vintage photo upload builds multipart call and parses fileId`() {
        val payload = OutboxPayloads.vintagePhotoUpload(
            "vintage-1",
            PhotoSide.BACK,
            "vintages/vintage-1_back.jpg",
        )
        val mapped = mapped(
            OutboxOps.VINTAGE_PHOTO_UPLOAD,
            payload,
            lookup("vintage:vintage-1" to 30L),
        )
        val call = mapped.call as OutboxCall.PhotoUpload
        assertEquals("/vintages/30/photo/back", call.path)
        assertEquals("vintages/vintage-1_back.jpg", call.localPath)
        assertEquals(PostAction.VintagePhotoUploaded("vintage-1", "back"), mapped.postAction)

        val updates = SyncOpsMapper.parseResponse(
            mapped.postAction,
            JSONObject().put("fileId", 444).put("side", "back"),
        )
        val photo = updates.vintagePhoto!!
        assertEquals("vintage-1", photo.vintageUuid)
        assertEquals("back", photo.side)
        assertEquals(444L, photo.fileId)
    }

    @Test
    fun `vintage photo delete and invalid side`() {
        val payload = OutboxPayloads.vintagePhotoDelete("vintage-1", PhotoSide.FRONT)
        val call = json(mapped(
            OutboxOps.VINTAGE_PHOTO_DELETE,
            payload,
            lookup("vintage:vintage-1" to 30L),
        ))
        assertEquals("DELETE", call.method)
        assertEquals("/vintages/30/photo/front", call.path)

        val bad = JSONObject()
            .put("vintageUuid", "vintage-1")
            .put("side", "left")
        assertTrue(
            rejected(OutboxOps.VINTAGE_PHOTO_UPLOAD, bad, lookup("vintage:vintage-1" to 30L))
                .reason.contains("side"),
        )
    }

    @Test
    fun `tasting photo upload and delete map responses`() {
        val uploadPayload = OutboxPayloads.tastingPhotoUpload("tasting-1", "tastings/tasting-1/123.jpg")
        val upload = mapped(
            OutboxOps.TASTING_PHOTO_UPLOAD,
            uploadPayload,
            lookup("tasting:tasting-1" to 71L),
        )
        val uploadCall = upload.call as OutboxCall.PhotoUpload
        assertEquals("/tastings/71/photo", uploadCall.path)
        assertEquals("tastings/tasting-1/123.jpg", uploadCall.localPath)
        assertEquals(PostAction.TastingPhotosChanged("tasting-1", "tastings/tasting-1/123.jpg"), upload.postAction)

        val uploadUpdates = SyncOpsMapper.parseResponse(
            upload.postAction,
            JSONObject().put("photo_file_ids", org.json.JSONArray().put(7).put(8)),
        )
        val photoUpdate = uploadUpdates.tastingPhotos!!
        assertEquals("tasting-1", photoUpdate.tastingUuid)
        assertEquals(listOf(7L, 8L), photoUpdate.fileIds)
        assertEquals("tastings/tasting-1/123.jpg", photoUpdate.localPath)

        val deletePayload = OutboxPayloads.tastingPhotoDelete("tasting-1", 42L)
        val delete = mapped(
            OutboxOps.TASTING_PHOTO_DELETE,
            deletePayload,
            lookup("tasting:tasting-1" to 71L),
        )
        val deleteCall = json(delete)
        assertEquals("DELETE", deleteCall.method)
        assertEquals("/tastings/71/photo/42", deleteCall.path)
        val deleteUpdates = SyncOpsMapper.parseResponse(
            delete.postAction,
            JSONObject().put("photo_file_ids", org.json.JSONArray()),
        )
        assertEquals(emptyList<Long>(), deleteUpdates.tastingPhotos!!.fileIds)
    }

    @Test
    fun `unknown op and missing uuid are rejected`() {
        assertEquals(
            "opération inconnue: bogus",
            rejected("bogus", JSONObject()).reason,
        )
        val noUuid = rejected(OutboxOps.PRODUCER_CREATE, JSONObject().put("name", "X"))
        assertTrue(noUuid.reason.contains("uuid"))
    }
}
