package com.diezapp.diezapp.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * El cuerpo enriquecido de una nota es un Delta de Quill. `content` guarda el texto plano
 * (búsqueda, vista previa, conflictos) y `format` el Delta en JSON; las notas planas llevan
 * format = null. Versiones antiguas guardaban una lista con un estilo por línea.
 */

private val LEGACY_FONTS = mapOf(
    "rounded" to "Nunito",
    "serif" to "Lora",
    "mono" to "JetBrains Mono",
    "hand" to "Caveat",
)
private val LEGACY_BLOCKS: Map<String, Pair<String, JsonPrimitive>> = mapOf(
    "h1" to ("header" to JsonPrimitive(1)),
    "h2" to ("header" to JsonPrimitive(2)),
    "bullet" to ("list" to JsonPrimitive("bullet")),
    "number" to ("list" to JsonPrimitive("ordered")),
)
private val BLOCK_KEYS = setOf("header", "list", "blockquote", "code-block", "indent", "align")

private val JsonElement?.stringOrNull: String?
    get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun textOp(text: String, attributes: JsonObject = JsonObject(emptyMap())) = buildJsonObject {
    put("insert", text)
    if (attributes.isNotEmpty()) put("attributes", attributes)
}

private fun plainDelta(content: String) = JsonArray(listOf(textOp("$content\n")))

private fun legacyDelta(content: String, styles: JsonArray) = buildJsonArray {
    content.split("\n").forEachIndexed { index, text ->
        val style = styles.getOrNull(index) as? JsonObject ?: JsonObject(emptyMap())
        val inline = buildJsonObject {
            if (style["b"].isTruthy()) put("bold", true)
            if (style["i"].isTruthy()) put("italic", true)
            if (style["u"].isTruthy()) put("underline", true)
            LEGACY_FONTS[style["f"].stringOrNull]?.let { put("font", it) }
        }
        if (text.isNotEmpty()) add(textOp(text, inline))
        val kind = style["k"].stringOrNull
        val block = buildJsonObject {
            if (kind == "check") {
                put("list", if (style["c"].isTruthy()) "checked" else "unchecked")
            } else {
                LEGACY_BLOCKS[kind]?.let { (key, value) -> put(key, value) }
            }
        }
        add(textOp("\n", block))
    }
}

/** El Delta de una nota guardada, la haya escrito la versión que la haya escrito. */
fun toDelta(content: String?, format: String?): JsonArray {
    val text = content.orEmpty()
    if (format.isNullOrEmpty()) return plainDelta(text)
    return when (val decoded = parseJsonOrNull(format)) {
        is JsonObject -> decoded["delta"] as? JsonArray ?: plainDelta(text)
        is JsonArray -> legacyDelta(text, decoded)
        else -> plainDelta(text)
    }
}

/** El texto de un insert; las tablas se convierten en sus líneas y lo demás desaparece. */
private fun insertText(insert: JsonElement?): String = when {
    insert.stringOrNull != null -> insert.stringOrNull!!
    insert is JsonObject && LEDGER in insert -> parseLedger(insert[LEDGER]).textLines().joinToString("\n")
    else -> ""
}

fun plainText(delta: JsonArray): String =
    delta.joinToString("") { insertText((it as? JsonObject)?.get("insert")) }.removeSuffix("\n")

/** `(content, format)` para guardar; format es null solo si es texto plano. */
fun serializeDelta(delta: JsonArray): Pair<String, String?> {
    val content = plainText(delta)
    val plain = delta.all { op ->
        op is JsonObject && !op["attributes"].isTruthy() && op["insert"].stringOrNull != null
    }
    if (plain) return content to null
    val stored = buildJsonObject {
        put("v", 2)
        put("delta", delta)
    }
    return content to pythonJson(stored)
}

/**
 * Igual que `json.dumps(x, separators=(",", ":"))`: sin espacios y con \uXXXX para lo no ASCII.
 * `format` se compara como texto al buscar conflictos, así que tiene que salir byte a byte igual.
 */
internal fun pythonJson(element: JsonElement): String = buildString { appendJson(element) }

private fun StringBuilder.appendJson(element: JsonElement) {
    when (element) {
        is JsonObject -> {
            append('{')
            element.entries.forEachIndexed { index, (key, value) ->
                if (index > 0) append(',')
                appendQuoted(key)
                append(':')
                appendJson(value)
            }
            append('}')
        }
        is JsonArray -> {
            append('[')
            element.forEachIndexed { index, value ->
                if (index > 0) append(',')
                appendJson(value)
            }
            append(']')
        }
        is JsonPrimitive -> if (element.isString) appendQuoted(element.content) else append(element.content)
    }
}

private fun StringBuilder.appendQuoted(text: String) {
    append('"')
    for (char in text) {
        when (char) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            in ' '..'~' -> append(char)
            else -> append("\\u").append(char.code.toString(16).padStart(4, '0'))
        }
    }
    append('"')
}

/** Parte un Delta en `(texto, atributos de bloque)` por línea. */
fun deltaLines(delta: JsonArray): List<Pair<String, JsonObject>> = buildList {
    var current = ""
    for (op in delta.filterIsInstance<JsonObject>()) {
        val raw = op["insert"].stringOrNull
        val insert = raw ?: insertText(op["insert"]).ifEmpty { null } ?: continue
        val attributes = if (raw == null) null else op["attributes"] as? JsonObject
        val block = JsonObject(attributes.orEmpty().filterKeys { it in BLOCK_KEYS })
        val parts = insert.split("\n")
        for (part in parts.subList(0, parts.size - 1)) {
            add(current + part to block)
            current = ""
        }
        current += parts.last()
    }
    if (current.isNotEmpty()) add(current to JsonObject(emptyMap()))
}

/** Texto para la tarjeta de la lista, con viñetas, números y casillas. */
fun deltaPreview(delta: JsonArray): String {
    var number = 0
    return deltaLines(delta).joinToString("\n") { (text, block) ->
        val kind = block["list"].stringOrNull
        number = if (kind == "ordered") number + 1 else 0
        when (kind) {
            "bullet" -> "• $text"
            "ordered" -> "$number. $text"
            "checked" -> "☑ $text"
            "unchecked" -> "☐ $text"
            else -> text
        }
    }
}

private const val PREVIEW_LIMIT = 100

/** El texto de la tarjeta: como mucho 100 caracteres, cortando en una palabra. */
internal fun truncatePreview(text: String): String {
    val trimmed = text.trim()
    if (trimmed.codePointCount(0, trimmed.length) <= PREVIEW_LIMIT) return trimmed
    var cut = trimmed.substring(0, trimmed.offsetByCodePoints(0, PREVIEW_LIMIT)).trimEnd()
    val space = cut.lastIndexOf(' ')
    if (space > 0) cut = cut.substring(0, space)
    return cut.trimEnd() + "…"
}

/** Lo que se ve de una nota en la lista. Un formato que no se puede leer enseña el texto plano. */
fun notePreview(content: String, format: String?): String {
    val text = runCatching { deltaPreview(toDelta(content, format)) }.getOrDefault(content)
    // Flutter no pone "…" si el corte cae en un salto de línea; Compose sí, así que
    // solo se le pasan las dos líneas que se ven.
    return truncatePreview(text).lineSequence().take(2).joinToString("\n")
}
