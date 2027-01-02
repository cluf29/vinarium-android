package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.testBottle
import ch.cluf.vinarium.testDetail
import ch.cluf.vinarium.testProducer
import ch.cluf.vinarium.testPurchase
import ch.cluf.vinarium.testSlot
import ch.cluf.vinarium.testTasting
import ch.cluf.vinarium.testTastingDetail
import ch.cluf.vinarium.testVintage
import ch.cluf.vinarium.testWine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

class ShareTextTest {

    private val labels = ShareLabels(
        wine = "Wine",
        producer = "Producer",
        vintage = "Vintage",
        color = "Colour",
        appellation = "Appellation",
        grapes = "Grapes",
        drinkWindow = "Drink window",
        reference = "Reference",
        bottleSize = "Size",
        date = "Date",
        rating = "Rating",
        occasion = "Occasion",
        tastingNotes = "Tasting notes",
        drinkWindowFromUntil = "%1\$d – %2\$d",
        drinkWindowFrom = "from %1\$d",
        drinkWindowUntil = "until %1\$d",
        ratingValueFormat = "%1\$s / 10",
        bottleSizeFormat = "%1\$d ml",
    )

    @Test
    fun `wine sheet includes every public field in order`() {
        val text = ShareText.wineSheet(
            content = WineShareContent(
                wineName = "Fendant",
                producerName = "Domaine de la Vigne",
                colorLabel = "White",
                vintageYear = 2022,
                appellation = "AOC Valais",
                grapeVarieties = "Chasselas",
                drinkFromYear = 2024,
                drinkUntilYear = 2030,
                referenceUrl = "https://example.ch/fendant",
                bottleSizeMl = 750,
            ),
            labels = labels,
            locale = Locale.US,
        )

        assertEquals(
            listOf(
                "Wine: Fendant",
                "Producer: Domaine de la Vigne",
                "Vintage: 2022",
                "Colour: White",
                "Appellation: AOC Valais",
                "Grapes: Chasselas",
                "Drink window: 2024 – 2030",
                "Size: 750 ml",
                "Reference: https://example.ch/fendant",
            ),
            text.lines(),
        )
    }

    @Test
    fun `wine sheet skips blank optional fields`() {
        val text = ShareText.wineSheet(
            content = WineShareContent(
                wineName = "  Fendant  ",
                producerName = "Domaine A",
                colorLabel = "White",
                appellation = "   ",
                grapeVarieties = "",
            ),
            labels = labels,
            locale = Locale.US,
        )

        assertEquals(
            listOf(
                "Wine: Fendant",
                "Producer: Domaine A",
                "Colour: White",
            ),
            text.lines(),
        )
    }

    @Test
    fun `wine sheet returns empty text when nothing is filled`() {
        val text = ShareText.wineSheet(
            content = WineShareContent(
                wineName = " ",
                producerName = "",
                colorLabel = "",
                bottleSizeMl = 0,
            ),
            labels = labels,
            locale = Locale.US,
        )

        assertEquals("", text)
    }

    @Test
    fun `wine sheet formats open ended drink windows`() {
        val fromOnly = ShareText.wineSheet(
            content = WineShareContent(
                wineName = "Fendant",
                producerName = "Domaine A",
                colorLabel = "White",
                drinkFromYear = 2024,
            ),
            labels = labels,
            locale = Locale.US,
        )
        assertTrue(fromOnly.lines().contains("Drink window: from 2024"))

        val untilOnly = ShareText.wineSheet(
            content = WineShareContent(
                wineName = "Fendant",
                producerName = "Domaine A",
                colorLabel = "White",
                drinkUntilYear = 2030,
            ),
            labels = labels,
            locale = Locale.US,
        )
        assertTrue(untilOnly.lines().contains("Drink window: until 2030"))
    }

    @Test
    fun `wine sheet uses localized field labels`() {
        val french = labels.copy(wine = "Vin", color = "Couleur", drinkWindow = "Fenêtre de boire")
        val text = ShareText.wineSheet(
            content = WineShareContent(
                wineName = "Fendant",
                producerName = "Domaine A",
                colorLabel = "Blanc",
                drinkFromYear = 2024,
                drinkUntilYear = 2030,
            ),
            labels = french,
            locale = Locale.FRANCE,
        )

        assertTrue(text.lines().contains("Vin: Fendant"))
        assertTrue(text.lines().contains("Couleur: Blanc"))
        assertTrue(text.lines().contains("Fenêtre de boire: 2024 – 2030"))
    }

    @Test
    fun `bottle share includes format and never private data`() {
        val producer = testProducer(notes = "secret producer note")
        val wine = testWine(
            color = WineColor.WHITE,
            notes = "personal wine note",
            barcode = "7610000000000",
        )
        val vintage = testVintage(
            year = 2022,
            grapeVarieties = "Chasselas",
            drinkFromYear = 2024,
            drinkUntilYear = 2030,
        ).copy(referenceUrl = "https://example.ch/ref", description = "long description")
        val purchase = testPurchase(bottleSizeMl = 750).copy(
            vendor = "Cave perso",
            unitPrice = 99.0,
            notes = "private purchase note",
        )
        val bottle = testBottle(slotId = 1L).copy(
            notes = "private bottle note",
            eventRecipient = "Alice",
            eventNote = "private event note",
        )
        val detail = testDetail(
            bottle = bottle,
            purchase = purchase,
            vintage = vintage,
            wine = wine,
            producer = producer,
            slot = testSlot(id = 1L),
        )

        val text = ShareText.wineSheet(detail, colorLabel = "White", labels = labels, locale = Locale.US)

        assertTrue(text.contains("Wine: Fendant"))
        assertTrue(text.contains("Producer: Domaine de la Vigne"))
        assertTrue(text.contains("Vintage: 2022"))
        assertTrue(text.contains("Colour: White"))
        assertTrue(text.contains("Grapes: Chasselas"))
        assertTrue(text.contains("Drink window: 2024 – 2030"))
        assertTrue(text.contains("Size: 750 ml"))
        assertTrue(text.contains("Reference: https://example.ch/ref"))
        for (private in listOf(
            "secret producer note",
            "personal wine note",
            "private bottle note",
            "private purchase note",
            "private event note",
            "Cave perso",
            "Étagère 1",
            "Casier 1",
            "Alice",
            "7610000000000",
            "long description",
            "99.0",
        )) {
            assertFalse("private value leaked: $private", text.contains(private))
        }
    }

    @Test
    fun `wine sheet without vintage still shares wine level fields`() {
        val text = ShareText.wineSheet(
            wine = testWine(name = "Fendant", appellation = "AOC Valais", notes = "private"),
            producer = testProducer(name = "Domaine A", notes = "private"),
            vintage = null,
            colorLabel = "White",
            labels = labels,
            locale = Locale.US,
        )

        assertEquals(
            listOf(
                "Wine: Fendant",
                "Producer: Domaine A",
                "Colour: White",
                "Appellation: AOC Valais",
            ),
            text.lines(),
        )
        assertFalse(text.contains("Vintage"))
        assertFalse(text.contains("private"))
    }

    @Test
    fun `tasting share includes date rating occasion and notes`() {
        val tasting = testTasting(
            tastedAt = "2026-12-01T18:30:00+00:00",
            rating = 8.0,
            notes = "Belle minéralité",
            occasion = "Anniversaire",
            companions = "Alice et Bob",
            wouldRebuy = true,
            photoFileIds = listOf(42L),
        )
        val detail = testTastingDetail(tasting = tasting)

        val text = ShareText.tasting(
            detail = detail,
            labels = labels,
            locale = Locale.US,
            zone = ZoneOffset.UTC,
        )
        val lines = text.lines()

        assertEquals("Wine: Fendant", lines[0])
        assertEquals("Producer: Domaine de la Vigne", lines[1])
        assertEquals("Vintage: 2022", lines[2])
        assertTrue(lines[3].startsWith("Date: "))
        assertTrue(lines[3].contains("2026"))
        assertTrue(lines.contains("Rating: 8.0 / 10"))
        assertTrue(lines.contains("Occasion: Anniversaire"))
        assertTrue(lines.contains("Tasting notes: Belle minéralité"))
        assertFalse(text.contains("Alice"))
        assertFalse(text.contains("Bob"))
        assertFalse(text.contains("42"))
        assertFalse(text.contains("Rebuy", ignoreCase = true))
    }

    @Test
    fun `tasting share omits missing rating occasion and notes`() {
        val text = ShareText.tasting(
            content = TastingShareContent(
                wineName = "Fendant",
                producerName = "Domaine A",
                vintageYear = 2022,
                tastedAt = "2026-12-01",
            ),
            labels = labels,
            locale = Locale.US,
            zone = ZoneOffset.UTC,
        )

        assertEquals(
            listOf(
                "Wine: Fendant",
                "Producer: Domaine A",
                "Vintage: 2022",
                "Date: Dec 1, 2026",
            ),
            text.lines(),
        )
    }

    @Test
    fun `tasting rating follows the share locale`() {
        val text = ShareText.tasting(
            content = TastingShareContent(
                wineName = "Fendant",
                producerName = "Domaine A",
                vintageYear = 2022,
                tastedAt = "2026-12-01",
                rating = 8.5,
            ),
            labels = labels.copy(rating = "Note"),
            locale = Locale.FRANCE,
            zone = ZoneOffset.UTC,
        )

        assertTrue(text.lines().contains("Note: 8,5 / 10"))
    }
}
