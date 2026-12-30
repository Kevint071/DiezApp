package com.diezapp.diezapp.domain

import java.text.Normalizer

private const val SPACE = ' '

/** Lo que no cuenta al buscar: comas, puntos, símbolos, tildes sueltas. */
private const val IGNORED = '\u0000'

private fun foldSlowly(char: Char): Char {
    // La letra sin su tilde: «á» se descompone en «a» y el acento.
    val base = if (char.isSurrogate()) char else Normalizer.normalize(char.toString(), Normalizer.Form.NFD)[0]
    return when {
        base.isLetterOrDigit() -> base.lowercaseChar()
        base.isWhitespace() -> SPACE
        else -> IGNORED
    }
}

/** Ya calculados: latín, griego y cirílico, con sus tildes. */
private val FOLDED = CharArray(0x2000) { foldSlowly(it.toChar()) }

private fun fold(char: Char): Char = if (char.code < FOLDED.size) FOLDED[char.code] else foldSlowly(char)

/**
 * Busca [query] sin distinguir mayúsculas ni tildes y sin que estorben los signos: «1500» encuentra
 * «1.500», y «hola mundo», «¡Hola,mundo!». Compara sobre el propio texto, sin hacer copias.
 */
class TextSearch(query: String) {
    private val literal = query.trim()
    private val wanted = literal.map(::fold).filter { it != IGNORED }.joinToString("")
        .trim().replace(Regex(" +"), " ")

    fun matches(text: String): Boolean {
        // Solo signos («%»): se buscan tal cual.
        if (wanted.isEmpty()) return literal in text
        val first = wanted[0]
        return text.indices.any { fold(text[it]) == first && matchesAt(text, it) }
    }

    private fun matchesAt(text: String, start: Int): Boolean {
        var at = start
        var separated = false
        for (char in wanted) {
            if (char == SPACE) {
                separated = true
                continue
            }
            val from = at
            var spaces = false
            while (at < text.length) {
                val found = fold(text[at])
                if (found != SPACE && found != IGNORED) break
                if (found == SPACE) spaces = true
                at++
            }
            // Un espacio pide algún separador; sin él, se saltan signos pero no espacios.
            if (if (separated) at == from else spaces) return false
            if (at == text.length || fold(text[at]) != char) return false
            at++
            separated = false
        }
        return true
    }
}
