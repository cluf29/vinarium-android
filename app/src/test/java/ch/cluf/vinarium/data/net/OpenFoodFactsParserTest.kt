package ch.cluf.vinarium.data.net

import ch.cluf.vinarium.core.Validation
import ch.cluf.vinarium.data.model.WineColor
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenFoodFactsParserTest {

    @Test
    fun `found product maps name first brand color and https image`() {
        val body = """
            {
              "code": "7612345678901",
              "status": 1,
              "status_verbose": "product found",
              "product": {
                "product_name": "  Château Rouge  ",
                "brands": " Maison A, Maison B ",
                "categories": "Red wines, Wines",
                "categories_tags": ["en:red-wines", "en:wines"],
                "quantity": "750 ml",
                "image_front_url": "https://images.openfoodfacts.org/images/products/x/front.jpg",
                "code": "7612345678901"
              }
            }
        """.trimIndent()
        val result = OpenFoodFactsParser.parseResponse(200, body)
        assertTrue(result is OpenFoodFactsResult.Found)
        val product = (result as OpenFoodFactsResult.Found).product
        assertEquals("Château Rouge", product.name)
        assertEquals("Maison A", product.producer)
        assertEquals(WineColor.RED, product.color)
        assertEquals("https://images.openfoodfacts.org/images/products/x/front.jpg", product.imageUrl)
    }

    @Test
    fun `status 0 and http 404 are not found`() {
        assertEquals(
            OpenFoodFactsResult.NotFound,
            OpenFoodFactsParser.parseResponse(200, """{"status":0,"status_verbose":"no code or invalid code"}"""),
        )
        assertEquals(
            OpenFoodFactsResult.NotFound,
            OpenFoodFactsParser.parseResponse(404, """{"code":"7612345678901","status":0}"""),
        )
        assertEquals(OpenFoodFactsResult.NotFound, OpenFoodFactsParser.parseResponse(404, null))
    }

    @Test
    fun `missing product fields map to nulls without inventing values`() {
        val result = OpenFoodFactsParser.parseResponse(
            200,
            """{"status":1,"product":{"product_name":"   ","brands":" , ","image_front_url":""}}""",
        )
        val product = (result as OpenFoodFactsResult.Found).product
        assertNull(product.name)
        assertNull(product.producer)
        assertNull(product.color)
        assertNull(product.imageUrl)

        val empty = OpenFoodFactsParser.parseResponse(200, """{"status":1,"product":{}}""")
        val emptyProduct = (empty as OpenFoodFactsResult.Found).product
        assertNull(emptyProduct.name)
        assertNull(emptyProduct.producer)
        assertNull(emptyProduct.color)
        assertNull(emptyProduct.imageUrl)
    }

    @Test
    fun `non https image urls are ignored`() {
        fun imageFor(url: String): String? {
            val result = OpenFoodFactsParser.parseResponse(
                200,
                JSONObject()
                    .put("status", 1)
                    .put("product", JSONObject().put("image_front_url", url))
                    .toString(),
            )
            return (result as OpenFoodFactsResult.Found).product.imageUrl
        }
        assertNull(imageFor("http://images.openfoodfacts.org/front.jpg"))
        assertNull(imageFor("//images.openfoodfacts.org/front.jpg"))
        assertNull(imageFor("ftp://images.openfoodfacts.org/front.jpg"))
        assertNull(imageFor("https://"))
        assertEquals("https://images.openfoodfacts.org/front.jpg", imageFor("https://images.openfoodfacts.org/front.jpg"))
    }

    @Test
    fun `colours are suggested from wine categories only`() {
        fun colorFor(vararg tags: String): WineColor? =
            OpenFoodFactsParser.mapProduct(
                JSONObject().put("categories_tags", org.json.JSONArray(tags.toList())),
            ).color
        assertEquals(WineColor.RED, colorFor("en:red-wines"))
        assertEquals(WineColor.WHITE, colorFor("en:white-wines"))
        assertEquals(WineColor.ROSE, colorFor("fr:vins-rosés"))
        assertEquals(WineColor.SPARKLING, colorFor("en:champagnes", "en:sparkling-wines"))
        assertEquals(WineColor.DESSERT, colorFor("en:dessert-wines"))
        assertEquals(WineColor.FORTIFIED, colorFor("en:fortified-wines", "en:port-wines"))
        assertNull(colorFor("en:desserts", "en:spreads"))
        assertNull(colorFor())
    }

    @Test
    fun `long product name is capped to the name limit`() {
        val result = OpenFoodFactsParser.parseResponse(
            200,
            JSONObject()
                .put("status", 1)
                .put("product", JSONObject().put("product_name", "x".repeat(Validation.NAME_MAX + 20)))
                .toString(),
        )
        val product = (result as OpenFoodFactsResult.Found).product
        assertEquals(Validation.NAME_MAX, product.name!!.length)
    }

    @Test
    fun `server errors and malformed responses fail cleanly`() {
        assertEquals(OpenFoodFactsResult.Failed, OpenFoodFactsParser.parseResponse(500, "oops"))
        assertEquals(OpenFoodFactsResult.Failed, OpenFoodFactsParser.parseResponse(429, null))
        assertEquals(OpenFoodFactsResult.Failed, OpenFoodFactsParser.parseResponse(200, "not json"))
        assertEquals(OpenFoodFactsResult.Failed, OpenFoodFactsParser.parseResponse(200, """{"status":1}"""))
    }

    @Test
    fun `product url targets https open food facts with limited fields`() {
        val url = OpenFoodFactsClient.productUrl("7612345678901")
        assertTrue(url.startsWith("https://world.openfoodfacts.org/api/v2/product/7612345678901.json"))
        assertTrue(url.contains("fields=product_name,brands,categories,categories_tags,quantity,image_front_url,code"))
        assertTrue(OpenFoodFactsClient.defaultUserAgent("0.1.0").startsWith("Vinarium/0.1.0 (Android;"))
    }
}
