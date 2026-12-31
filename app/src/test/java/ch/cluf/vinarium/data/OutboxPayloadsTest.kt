package ch.cluf.vinarium.data

import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.data.outbox.OutboxPayloads
import ch.cluf.vinarium.testBottle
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

class OutboxPayloadsTest {

    @Test
    fun `producer_create includes uuid and every field`() {
        val payload = OutboxPayloads.producerCreate(testProducer(id = 1))
        assertEquals("producer-1", payload.getString("uuid"))
        assertEquals("Domaine de la Vigne", payload.getString("name"))
        assertEquals("Suisse", payload.getString("country"))
        assertTrue(payload.has("notes"))
        assertTrue(payload.isNull("notes"))
    }

    @Test
    fun `wine_create carries producerUuid and wire color`() {
        val payload = OutboxPayloads.wineCreate(
            testWine(id = 2, name = "Dôle", color = WineColor.ROSE, barcode = "7612345678901"),
            producerUuid = "producer-1",
        )
        assertEquals("wine-2", payload.getString("uuid"))
        assertEquals("producer-1", payload.getString("producerUuid"))
        assertEquals("rose", payload.getString("color"))
        assertEquals("7612345678901", payload.getString("barcode"))
    }

    @Test
    fun `vintage_create links wine and serializes nested fields`() {
        val payload = OutboxPayloads.vintageCreate(
            testVintage(
                id = 3,
                year = 2024,
                sweetness = Sweetness.OFF_DRY,
                drinkFromYear = 2026,
                drinkUntilYear = 2030,
            ),
            wineUuid = "wine-2",
        )
        assertEquals("vintage-3", payload.getString("uuid"))
        assertEquals("wine-2", payload.getString("wineUuid"))
        assertEquals(2024, payload.getInt("year"))
        assertEquals("off_dry", payload.getString("sweetness"))
        assertEquals(2026, payload.getInt("drinkFromYear"))
        assertEquals(2030, payload.getInt("drinkUntilYear"))
    }

    @Test
    fun `vintage_update omits photo ids`() {
        val payload = OutboxPayloads.vintageUpdate(testVintage(photoFrontFileId = 10, photoBackFileId = 11))
        assertFalse(payload.has("photoFrontFileId"))
        assertFalse(payload.has("photoBackFileId"))
        assertFalse(payload.has("wineUuid"))
        assertTrue(payload.has("sweetness"))
    }

    @Test
    fun `purchase_create embeds bottle uuids and nested data`() {
        val payload = OutboxPayloads.purchaseCreate(
            testPurchase(id = 4, quantity = 2, bottleSizeMl = 1500),
            vintageUuid = "vintage-3",
            bottleUuids = listOf("b-1", "b-2"),
        )
        assertEquals("purchase-4", payload.getString("uuid"))
        assertEquals("vintage-3", payload.getString("vintageUuid"))
        assertEquals(2, payload.getJSONArray("bottleUuids").length())
        assertEquals("b-2", payload.getJSONArray("bottleUuids").getString(1))
        val data = payload.getJSONObject("data")
        assertEquals("2026-06-01T10:00:00+00:00", data.getString("purchasedAt"))
        assertEquals(1500, data.getInt("bottleSizeMl"))
        assertEquals("CHF", data.getString("currency"))
    }

    @Test
    fun `bottle_move supports parking with null slotUuid`() {
        val placed = OutboxPayloads.bottleMove("b-1", "slot-9")
        assertEquals("b-1", placed.getString("bottleUuid"))
        assertEquals("slot-9", placed.getString("slotUuid"))
        val parked = OutboxPayloads.bottleMove("b-1", null)
        assertTrue(parked.has("slotUuid"))
        assertTrue(parked.isNull("slotUuid"))
    }

    @Test
    fun `bottle_consume embeds tasting uuid and data`() {
        val tasting = testTasting(id = 7, rating = 8.5, wouldRebuy = true).copy(uuid = "tasting-uuid-7")
        val payload = OutboxPayloads.bottleConsume("bottle-1", tasting.uuid, tasting)
        assertEquals("bottle-1", payload.getString("bottleUuid"))
        assertEquals("tasting-uuid-7", payload.getString("tastingUuid"))
        val data = payload.getJSONObject("data")
        assertEquals(8.5, data.getDouble("rating"), 1e-9)
        assertEquals(true, data.getBoolean("wouldRebuy"))
        assertTrue(data.has("occasion"))
    }

    @Test
    fun `bottle gift and lose payload shapes`() {
        val gift = OutboxPayloads.bottleGift("b-1", "Alice", "2026-12-31", null)
        assertEquals("Alice", gift.getString("recipient"))
        assertEquals("2026-12-31", gift.getString("date"))
        assertTrue(gift.isNull("occasion"))
        val lose = OutboxPayloads.bottleLose("b-1", "2026-12-31", "cassée")
        assertEquals("cassée", lose.getString("note"))
    }

    @Test
    fun `tasting_create and update payload shapes`() {
        val tasting = testTasting(id = 8, rating = 9.0).copy(uuid = "tasting-uuid-8")
        val create = OutboxPayloads.tastingCreate(tasting, "bottle-2")
        assertEquals("tasting-uuid-8", create.getString("uuid"))
        assertEquals("bottle-2", create.getString("bottleUuid"))
        assertEquals("2026-12-01T18:30:00+00:00", create.getJSONObject("data").getString("tastedAt"))
        val update = OutboxPayloads.tastingUpdate(tasting)
        assertEquals("tasting-uuid-8", update.getString("uuid"))
        assertFalse(update.has("bottleUuid"))
        assertTrue(update.has("data"))
    }

    @Test
    fun `photo payload shapes`() {
        val upload = OutboxPayloads.vintagePhotoUpload("v-1", PhotoSide.BACK, "vintages/v-1_back.jpg")
        assertEquals("v-1", upload.getString("vintageUuid"))
        assertEquals("back", upload.getString("side"))
        assertEquals("vintages/v-1_back.jpg", upload.getString("localPath"))
        val delete = OutboxPayloads.vintagePhotoDelete("v-1", PhotoSide.FRONT)
        assertEquals("front", delete.getString("side"))
        assertFalse(delete.has("localPath"))
        val tastingUpload = OutboxPayloads.tastingPhotoUpload("t-1", "tastings/t-1/123.jpg")
        assertEquals("t-1", tastingUpload.getString("tastingUuid"))
        val tastingDelete = OutboxPayloads.tastingPhotoDelete("t-1", 42L)
        assertEquals(42L, tastingDelete.getLong("fileId"))
    }

    @Test
    fun `delete payloads only carry identifiers`() {
        val producer = OutboxPayloads.producerDelete("p-1")
        assertEquals(1, producer.length())
        assertEquals("p-1", producer.getString("uuid"))
        val wine = OutboxPayloads.wineDelete("w-1")
        assertEquals(1, wine.length())
        assertEquals("w-1", wine.getString("uuid"))
        val vintage = OutboxPayloads.vintageDelete("v-1")
        assertEquals(1, vintage.length())
        assertEquals("v-1", vintage.getString("uuid"))
        val purchase = OutboxPayloads.purchaseDelete("pu-1")
        assertEquals(1, purchase.length())
        assertEquals("pu-1", purchase.getString("uuid"))
        val bottle = OutboxPayloads.bottleDelete("b-1")
        assertEquals(1, bottle.length())
        assertEquals("b-1", bottle.getString("bottleUuid"))
        val tasting = OutboxPayloads.tastingDelete("t-1")
        assertEquals(1, tasting.length())
        assertEquals("t-1", tasting.getString("uuid"))
        val swap = OutboxPayloads.bottleSwap("b-1", "b-2")
        assertEquals(JSONObject().put("bottleUuid", "b-1").put("targetBottleUuid", "b-2").toString(), swap.toString())
        assertEquals("b-1", OutboxPayloads.bottleRestore("b-1").getString("bottleUuid"))
    }
}
