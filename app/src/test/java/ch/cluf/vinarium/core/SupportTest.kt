package ch.cluf.vinarium.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportTest {

    @Test
    fun `support url is the expected Revolut link`() {
        assertEquals("https://revolut.me/lucasp1e", Support.SUPPORT_URL)
        assertEquals("lucasp1e", Support.REVOLUT_TAG)
        assertTrue(Support.SUPPORT_URL.endsWith("/${Support.REVOLUT_TAG}"))
    }

    @Test
    fun `support url is https without tracking parameters`() {
        assertTrue(Support.SUPPORT_URL.startsWith("https://"))
        assertFalse(Support.SUPPORT_URL.contains("?"))
        assertFalse(Support.SUPPORT_URL.contains("utm_", ignoreCase = true))
    }
}
