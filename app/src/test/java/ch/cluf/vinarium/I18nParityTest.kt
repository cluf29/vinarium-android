package ch.cluf.vinarium

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * Guards the translation files: every locale must carry the same string keys
 * and the same format placeholders as the French reference
 * (`res/values/strings.xml`). Runs on the JVM by reading the resource XML
 * files directly (no Android framework needed).
 */
class I18nParityTest {

    private val locales = listOf("en", "de", "it", "es")

    private fun resDir(): File {
        val candidates = listOf(File("src/main/res"), File("app/src/main/res"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("res directory not found from ${File(".").absolutePath}")
    }

    private fun strings(localeDir: String): Map<String, String> {
        val file = File(resDir(), "$localeDir/strings.xml")
        assertTrue("missing ${file.path}", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val out = linkedMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            out[el.getAttribute("name")] = el.textContent
        }
        return out
    }

    // Java format placeholders (%s, %1$s, %d, %1$d, %.1f, %1$.1f). A literal
    // percent sign such as "Alcool (%)" must not match.
    private val placeholder = Regex("""%(\d+\$)?[-#+0,(]*\d*(\.\d+)?[sd]""")

    private fun placeholders(value: String): List<String> =
        placeholder.findAll(value).map { it.value }.sorted().toList()

    @Test
    fun `every locale has the same keys as the French reference`() {
        val ref = strings("values")
        assertTrue("reference has too few strings: ${ref.size}", ref.size > 300)
        for (locale in locales) {
            val other = strings("values-$locale")
            assertEquals("key set differs for $locale", ref.keys, other.keys)
        }
    }

    @Test
    fun `every locale keeps the placeholders of the French reference`() {
        val ref = strings("values")
        for (locale in locales) {
            val other = strings("values-$locale")
            for ((key, value) in ref) {
                assertEquals(
                    "placeholders differ for $locale/$key",
                    placeholders(value),
                    placeholders(other.getValue(key)),
                )
            }
        }
    }

    @Test
    fun `every locale file is non-empty`() {
        for (locale in locales) {
            val other = strings("values-$locale")
            for ((key, value) in other) {
                assertTrue("blank translation for $locale/$key", value.isNotBlank())
            }
        }
    }
}
