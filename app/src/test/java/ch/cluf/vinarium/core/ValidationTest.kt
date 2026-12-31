package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.ProducerInput
import ch.cluf.vinarium.data.model.PurchaseInput
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.TastingInput
import ch.cluf.vinarium.data.model.VintageInput
import ch.cluf.vinarium.data.model.WineColor
import ch.cluf.vinarium.data.model.WineInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ValidationTest {

    @Test
    fun `requireName trims and rejects blank`() {
        assertEquals("Château", Validation.requireName("  Château  "))
        try {
            Validation.requireName("   ")
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `producer validation checks lengths and URL`() {
        val clean = Validation.cleanProducer(
            ProducerInput(
                name = "  Domaine ",
                country = " Suisse ",
                region = "",
                website = "https://domaine.ch",
                notes = null,
            ),
        )
        assertEquals("Domaine", clean.name)
        assertEquals("Suisse", clean.country)
        assertNull(clean.region)

        try {
            Validation.cleanProducer(ProducerInput(name = "x".repeat(Validation.NAME_MAX + 1)))
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `optional URL requires http or https`() {
        Validation.checkOptionalUrl("http://example.ch", "website")
        Validation.checkOptionalUrl("HTTPS://example.ch/path", "website")
        try {
            Validation.checkOptionalUrl("ftp://example.ch", "website")
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `wine validation rejects oversized barcode`() {
        val clean = Validation.cleanWine(WineInput("Fendant", WineColor.WHITE, barcode = " 7612345678901 "))
        assertEquals("7612345678901", clean.barcode)
        try {
            Validation.cleanWine(WineInput("Fendant", WineColor.WHITE, barcode = "1".repeat(33)))
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `lookupable barcode accepts numeric EAN UPC and ITF-14 lengths`() {
        listOf(
            "12345678",
            "123456789012",
            "7612345678901",
            "12345678901234",
            " 7612345678901 ",
        ).forEach { assertTrue(it, Validation.isLookupableBarcode(it)) }
        listOf(
            null,
            "",
            "1234567",
            "123456789",
            "123456789012345",
            "761234567890A",
            "7612 3456 78901",
        ).forEach { assertFalse(it.orEmpty(), Validation.isLookupableBarcode(it)) }
    }

    @Test
    fun `rating accepts 0_5 steps within bounds`() {
        Validation.checkRating(0.5)
        Validation.checkRating(9.5)
        Validation.checkRating(10.0)
        Validation.checkRating(null)
    }

    @Test
    fun `rating rejects out of range and non half steps`() {
        for (bad in listOf(0.0, 0.4, 10.5, 7.3)) {
            try {
                Validation.checkRating(bad)
                throw AssertionError("expected ValidationException for $bad")
            } catch (_: ValidationException) {
                // expected
            }
        }
    }

    @Test
    fun `vintage year bounds follow current year plus two`() {
        Validation.checkVintageYear(1900, 2026)
        Validation.checkVintageYear(2028, 2026)
        for (bad in listOf(1899, 2029)) {
            try {
                Validation.checkVintageYear(bad, 2026)
                throw AssertionError("expected ValidationException for $bad")
            } catch (_: ValidationException) {
                // expected
            }
        }
    }

    @Test
    fun `drink window rejects from greater than until`() {
        Validation.checkDrinkWindow(2025, 2030)
        Validation.checkDrinkWindow(null, 2030)
        try {
            Validation.checkDrinkWindow(2031, 2030)
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `vintage validation accepts complete valid input`() {
        val clean = Validation.cleanVintage(
            VintageInput(
                year = 2024,
                sweetness = Sweetness.DRY,
                alcoholPercent = 12.5,
                grapeVarieties = "Chasselas",
                drinkFromYear = 2026,
                drinkUntilYear = 2030,
                externalRating = 91.0,
                externalRatingSource = "Revue du vin",
                description = "Minéral",
                referenceUrl = "https://example.ch/vin",
            ),
            currentYear = 2026,
        )
        assertEquals(2024, clean.year)
        assertEquals(Sweetness.DRY, clean.sweetness)
        assertEquals(2030, clean.drinkUntilYear)
    }

    @Test
    fun `purchase validation checks quantity size currency and date`() {
        val clean = Validation.cleanPurchase(
            PurchaseInput(purchasedAt = "2026-12-31", quantity = 3, bottleSizeMl = 1500, currency = "CHF"),
        ) { Dates.normalizeTimestampOrDate(it) }
        assertEquals("2026-12-31T00:00:00+00:00", clean.purchasedAt)
        assertEquals(3, clean.quantity)
        assertEquals(1500, clean.bottleSizeMl)

        try {
            Validation.cleanPurchase(PurchaseInput(quantity = 0)) { null }
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
        try {
            Validation.cleanPurchase(PurchaseInput(bottleSizeMl = 700)) { null }
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
        try {
            Validation.cleanPurchase(PurchaseInput(currency = "EURO")) { null }
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `tasting date cannot be in the future beyond tomorrow UTC`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        val ok = Validation.cleanTasting(
            TastingInput(tastedAt = "2026-12-31T18:00:00+01:00", rating = 8.5),
            { Dates.normalizeTimestampOrDate(it) },
            now,
        )
        assertEquals("2026-12-31T17:00:00+00:00", ok.tastedAt)
        try {
            Validation.cleanTasting(
                TastingInput(tastedAt = "2027-01-02T00:00:00+00:00"),
                { Dates.normalizeTimestampOrDate(it) },
                now,
            )
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }

    @Test
    fun `tasting validation trims optional fields and checks lengths`() {
        val clean = Validation.cleanTasting(
            TastingInput(
                tastedAt = null,
                rating = 10.0,
                notes = "Très bon",
                occasion = "  Anniversaire ",
                companions = " ",
                wouldRebuy = true,
            ),
            { Dates.normalizeTimestampOrDate(it) },
            Instant.parse("2026-12-31T12:00:00Z"),
        )
        assertNull(clean.tastedAt)
        assertEquals("Anniversaire", clean.occasion)
        assertNull(clean.companions)
        assertEquals(true, clean.wouldRebuy)
        try {
            Validation.cleanTasting(
                TastingInput(companions = "x".repeat(501)),
                { Dates.normalizeTimestampOrDate(it) },
                Instant.parse("2026-12-31T12:00:00Z"),
            )
            throw AssertionError("expected ValidationException")
        } catch (_: ValidationException) {
            // expected
        }
    }
}
