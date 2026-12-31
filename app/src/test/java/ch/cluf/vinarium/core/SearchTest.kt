package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.WineWithProducer
import ch.cluf.vinarium.testBottle
import ch.cluf.vinarium.testDetail
import ch.cluf.vinarium.testProducer
import ch.cluf.vinarium.testVintage
import ch.cluf.vinarium.testWine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {

    @Test
    fun `normalize lowercases strips accents and collapses spaces`() {
        assertEquals("domaine de la cote", Search.normalize("  Domaine   de la Côte "))
    }

    @Test
    fun `matchesText uses AND semantics across tokens`() {
        val haystacks = listOf("Domaine de la Côte", "Chasselas", "2022")
        assertTrue(Search.matchesText(haystacks, "cote chasselas"))
        assertFalse(Search.matchesText(haystacks, "cote merlot"))
    }

    @Test
    fun `bottle search matches producer wine year and barcode`() {
        val detail = testDetail(
            bottle = testBottle(),
            producer = testProducer(name = "Domaine de la Côte"),
            wine = testWine(name = "Fendant Réserve", barcode = "7612345678901"),
            vintage = testVintage(year = 2022, grapeVarieties = "Chasselas"),
        )
        assertTrue(Search.matchesBottle(detail, "cote"))
        assertTrue(Search.matchesBottle(detail, "fendant 2022"))
        assertTrue(Search.matchesBottle(detail, "7612345678901"))
        assertFalse(Search.matchesBottle(detail, "merlot"))
    }

    @Test
    fun `barcode matching is exact but tolerant of surrounding spaces`() {
        assertTrue(Search.matchesBarcode("7612345678901", " 7612345678901 "))
        assertFalse(Search.matchesBarcode("7612345678901", "761234567890"))
        assertFalse(Search.matchesBarcode(null, "7612345678901"))
    }

    @Test
    fun `wine search uses producer name and appellation`() {
        val item = WineWithProducer(
            wine = testWine(name = "Dôle Blanche", appellation = "Valais"),
            producerName = "Cave du Rhône",
        )
        assertTrue(Search.matchesWine(item, "rhone"))
        assertTrue(Search.matchesWine(item, "dole valais"))
        assertFalse(Search.matchesWine(item, "bordeaux"))
    }

    @Test
    fun `producer search matches country and region`() {
        val producer = testProducer(country = "Suisse", region = "Valais")
        assertTrue(Search.matchesProducer(producer, "suisse"))
        assertTrue(Search.matchesProducer(producer, "valais"))
        assertFalse(Search.matchesProducer(producer, "italie"))
    }
}
