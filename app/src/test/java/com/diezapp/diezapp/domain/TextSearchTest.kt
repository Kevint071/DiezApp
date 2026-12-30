package com.diezapp.diezapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer
import kotlin.random.Random

class TextSearchTest {
    private fun finds(query: String, text: String) = assertTrue("$query en $text", TextSearch(query).matches(text))

    private fun misses(query: String, text: String) = assertFalse("$query en $text", TextSearch(query).matches(text))

    @Test
    fun accentsAndCaseDoNotMatter() {
        finds("cancion", "Mi CANCIÓN")
        finds("CANCIÓN", "mi cancion")
        finds("pinguino manana", "Pingüino, mañana")
        // La tilde aparte, como la guardan otros sistemas.
        finds("canción", Normalizer.normalize("la canción", Normalizer.Form.NFD))
        finds(Normalizer.normalize("canción", Normalizer.Form.NFD), "la canción")
        misses("cancion", "cancio")
    }

    @Test
    fun punctuationDoesNotStopIt() {
        finds("hola mundo", "¡Hola, mundo!")
        finds("hola mundo", "hola,mundo")
        finds("hola mundo", "hola -\n\n mundo")
        finds("hola, mundo.", "hola mundo")
        finds("1500", "Total: $1.500")
        finds("1.500", "1500")
        finds("  leche  ", "• leche")
        // Los espacios sí separan palabras.
        misses("sal", "las alturas")
        misses("la sal", "lasal")
    }

    @Test
    fun onlySymbolsAreSearchedAsTheyAre() {
        finds("%", "100%")
        finds("🙏", "gracias 🙏")
        misses("%", "100")
        misses("🙏", "gracias 🎉")
        finds("gracias 🎉", "gracias")
    }

    /** Lo mismo que quitar las tildes a los dos textos y buscar con una expresión regular. */
    @Test
    fun matchesTheSimpleVersion() {
        val random = Random(7)
        val letters = "aáÁbñn1  \n,.-🙏"
        fun text(max: Int) = List(random.nextInt(max)) { letters.random(random) }.joinToString("")
        fun bare(text: String) =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "").lowercase()
        fun plain(text: String) =
            bare(text).replace(Regex("[^a-z0-9\\s]"), "").replace(Regex("\\s+"), " ").trim()
        var found = 0
        repeat(100_000) {
            val query = text(5)
            val text = text(20)
            val wanted = plain(query)
            if (wanted.isEmpty()) return@repeat
            // Con un espacio pedido, un signo también vale de separador.
            val expected = wanted.split(" ").joinToString("[^a-z0-9]+") { word ->
                word.toList().joinToString("[^a-z0-9\\s]*")
            }.toRegex().containsMatchIn(bare(text))
            if (expected) found++
            assertEquals("«$query» en «$text»", expected, TextSearch(query).matches(text))
        }
        assertTrue(found > 1000)
    }
}
