package ch.cluf.vinarium

import ch.cluf.vinarium.core.Defaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * Checks the localized default cellar/shelf/compartment names against the
 * multilingual default-label detection: a label generated in any supported
 * language must be recognized as a default label.
 */
class DefaultLabelsTest {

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

    private fun format(template: String, value: Int): String =
        String.format(Locale.ROOT, template, value)

    @Test
    fun `default names are localized in every supported language`() {
        val expected = mapOf(
            "values" to Triple("Ma cave", "Étagère 1", "Casier 1"),
            "values-en" to Triple("My cellar", "Shelf 1", "Compartment 1"),
            "values-de" to Triple("Mein Weinkeller", "Regal 1", "Fach 1"),
            "values-it" to Triple("La mia cantina", "Scaffale 1", "Scomparto 1"),
            "values-es" to Triple("Mi bodega", "Estantería 1", "Compartimento 1"),
        )
        for ((localeDir, names) in expected) {
            val strings = strings(localeDir)
            val cellar = strings.getValue("default_cellar_name")
            val shelf = format(strings.getValue("default_shelf_name"), 1)
            val compartment = format(strings.getValue("default_compartment_label"), 1)
            assertEquals("cellar name for $localeDir", names.first, cellar)
            assertEquals("shelf name for $localeDir", names.second, shelf)
            assertEquals("compartment label for $localeDir", names.third, compartment)
        }
    }

    @Test
    fun `default unit names exist per kind and are localized in every language`() {
        val expected = mapOf(
            "values" to Triple("Frigo 1", "Étagère 1", "Unité 1"),
            "values-en" to Triple("Fridge 1", "Shelf 1", "Unit 1"),
            "values-de" to Triple("Kühlschrank 1", "Regal 1", "Einheit 1"),
            "values-it" to Triple("Frigorifero 1", "Scaffale 1", "Unità 1"),
            "values-es" to Triple("Frigorífico 1", "Estantería 1", "Unidad 1"),
        )
        for ((localeDir, names) in expected) {
            val strings = strings(localeDir)
            assertEquals(
                "fridge name for $localeDir",
                names.first,
                format(strings.getValue("default_fridge_name"), 1),
            )
            assertEquals(
                "shelf name for $localeDir",
                names.second,
                format(strings.getValue("default_shelf_name"), 1),
            )
            assertEquals(
                "other unit name for $localeDir",
                names.third,
                format(strings.getValue("default_other_shelf_name"), 1),
            )
            assertEquals("Frigo 2 for $localeDir", names.first.replace("1", "2"), format(strings.getValue("default_fridge_name"), 2))
        }
    }

    @Test
    fun `generated default compartment labels are detected in every language`() {
        for (localeDir in listOf("values", "values-en", "values-de", "values-it", "values-es")) {
            val template = strings(localeDir).getValue("default_compartment_label")
            for (index in listOf(1, 4, 20)) {
                val label = format(template, index)
                assertTrue("$label ($localeDir) not detected as default", Defaults.isDefaultCompartmentLabel(label))
                assertEquals("$label ($localeDir) number", index, Defaults.defaultCompartmentNumber(label))
            }
        }
    }
}
