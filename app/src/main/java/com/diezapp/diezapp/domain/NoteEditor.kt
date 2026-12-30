package com.diezapp.diezapp.domain

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * El editor de notas sin la vista: el documento, la selección y el historial. Las reglas son las
 * de `flutter_quill` 11.6.0 (`rules/insert.dart`, `delete.dart`, `format.dart`, `history.dart`)
 * y las de las tablas, las de `note_editor.dart` de DiezApp.
 */

private val INLINE_KEYS = setOf(
    "bold", "italic", "underline", "strike", "font", "link", "color", "background", "size", "code",
    "small", "script",
)

/** Los formatos de línea que pasan a la línea nueva al pulsar Intro (todos menos el título). */
private val CONTINUING_KEYS = setOf("list", "blockquote", "code-block", "indent", "align", "direction")

/** Una línea solo puede tener uno de estos. */
private val EXCLUSIVE_KEYS = setOf("header", "list", "code-block", "blockquote")

private val SPACE_SHORTCUTS: Map<String, Pair<String, JsonElement>> = mapOf(
    "-" to ("list" to JsonPrimitive("bullet")),
    "1." to ("list" to JsonPrimitive("ordered")),
    "#" to ("header" to JsonPrimitive(1)),
    "##" to ("header" to JsonPrimitive(2)),
)

private const val EMPTY_LEDGER = """{"date":"","rows":[]}"""
private const val UNDO_GROUP_MS = 400L
private const val UNDO_LIMIT = 100

/** `urlInTextRegExp` de Quill. */
private val URL = Regex(
    """https?://[A-Za-z0-9_\-]+(\.[A-Za-z0-9_\-]+)*(:\d+)?([/?#]\S*)?""",
    RegexOption.IGNORE_CASE,
)

private val WORD_CHAR = Regex("""[\p{L}\p{N}_'’]""")

private fun attributes(vararg pairs: Pair<String, JsonElement>) = JsonObject(mapOf(*pairs))

class NoteEditor(initial: Delta, private val now: () -> Long = System::currentTimeMillis) {

    var document = initial.takeIf { it.text.endsWith("\n") } ?: Delta().also { copy ->
        initial.ops.forEach(copy::push)
        copy.insert("\n")
    }
        private set

    var text = document.text
        private set

    var start = 0
        private set
    var end = 0
        private set

    /** Formato elegido sin texto seleccionado: se aplica a lo siguiente que se escriba. */
    private var pending: JsonObject = NoAttributes

    private val undoStack = ArrayDeque<Delta>()
    private val redoStack = ArrayDeque<Delta>()
    private var lastRecorded = 0L
    private var lastCaret = 0

    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    // ── Consultas ─────────────────────────────────────────

    private fun attributesAt(index: Int): JsonObject {
        var position = 0
        for (op in document.ops) {
            position += op.length
            if (index < position) return op.attributes
        }
        return NoAttributes
    }

    private fun embedAt(index: Int): JsonObject? {
        var position = 0
        for (op in document.ops) {
            if (position == index) return (op as Op.Insert).data as? JsonObject
            position += op.length
            if (position > index) break
        }
        return null
    }

    private fun lineStart(index: Int) = if (index <= 0) 0 else text.lastIndexOf('\n', index - 1) + 1

    /** La posición del salto de línea que cierra la línea de [index]. */
    private fun lineEnd(index: Int) = text.indexOf('\n', index).let { if (it < 0) text.length - 1 else it }

    fun lineAttributes(index: Int = start): JsonObject = attributesAt(lineEnd(index))

    fun listKind(): String? = (lineAttributes()["list"] as? JsonPrimitive)?.content

    fun hasInline(key: String): Boolean {
        pending[key]?.let { return it != JsonNull }
        if (start != end) {
            return (start until end).filter { text[it] != '\n' }
                .let { chars -> chars.isNotEmpty() && chars.all { key in attributesAt(it) } }
        }
        val from = if (start > 0 && text[start - 1] != '\n') start - 1 else start
        return key in attributesAt(from)
    }

    // ── Selección ─────────────────────────────────────────

    private fun isTableLine(offset: Int): Boolean {
        val from = lineStart(offset)
        return lineEnd(offset) == from + 1 && embedAt(from)?.containsKey(LEDGER) == true
    }

    fun select(from: Int, to: Int = from) {
        val last = text.length - 1
        var newStart = minOf(from, to).coerceIn(0, last)
        var newEnd = maxOf(from, to).coerceIn(0, last)
        if (newStart == newEnd) {
            newStart = offTables(newStart)
            newEnd = newStart
        }
        if (newStart != start || newEnd != end) pending = NoAttributes
        start = newStart
        end = newEnd
    }

    /** Un cursor junto a una tabla mide lo que la tabla: va a la línea de abajo o a la de arriba. */
    private fun offTables(offset: Int): Int {
        if (!isTableLine(offset)) {
            lastCaret = offset
            return offset
        }
        val from = lineStart(offset)
        val below = from + 2
        val hasBelow = below < text.length
        val target = when {
            from > 0 && (offset < lastCaret || !hasBelow) -> from - 1
            hasBelow -> below
            else -> return offset
        }
        lastCaret = target
        return target
    }

    private fun caret(offset: Int) {
        // Deshacer, rehacer o mover una tabla pueden dejarlo junto a una.
        start = offTables(offset.coerceIn(0, text.length - 1))
        end = start
        pending = NoAttributes
    }

    // ── Historial ─────────────────────────────────────────

    private fun apply(change: Delta) {
        if (change.ops.isEmpty()) return
        redoStack.clear()
        var inverse = change.invert(document)
        val time = now()
        if (lastRecorded + UNDO_GROUP_MS > time && undoStack.isNotEmpty()) {
            inverse = inverse.compose(undoStack.removeLast())
        } else {
            lastRecorded = time
        }
        if (inverse.ops.isNotEmpty()) undoStack.addLast(inverse)
        if (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
        compose(change)
    }

    private fun compose(change: Delta) {
        document = document.compose(change)
        text = document.text
    }

    fun undo() = replay(undoStack, redoStack)

    fun redo() = replay(redoStack, undoStack)

    private fun replay(source: ArrayDeque<Delta>, destination: ArrayDeque<Delta>) {
        val change = source.removeLastOrNull() ?: return
        destination.addLast(change.invert(document))
        lastRecorded = 0
        compose(change)
        caret(change.ops.filter { it !is Op.Delete }.sumOf { it.length })
    }

    // ── Escritura ─────────────────────────────────────────

    /** Lo que hizo el teclado: [count] caracteres desde [from] pasan a ser [inserted]. */
    fun replace(from: Int, count: Int, inserted: String) {
        var at = from.coerceIn(0, text.length - 1)
        var removed = count.coerceIn(0, text.length - at)
        var data = inserted
        // El último salto de línea no se puede borrar.
        if (at + removed == text.length) {
            removed--
            data = data.removeSuffix("\n")
        }
        // Al autocorregir, el teclado reescribe la palabra entera: solo cuenta lo que cambia.
        val old = text.substring(at, at + removed)
        val prefix = old.commonPrefixWith(data).length
        val suffix = old.substring(prefix).commonSuffixWith(data.substring(prefix)).length
        at += prefix
        removed -= prefix + suffix
        // Un incrustado no se puede escribir ni pegar como texto.
        data = data.substring(prefix, data.length - suffix).replace(EMBED.toString(), "")
        if (removed == 0 && data.isEmpty()) return
        if (removed == 0 && data == " " && applyShortcut(at)) return

        var change = Delta()
        var after = document
        if (data.isNotEmpty()) {
            change = insertion(at, removed, data)
            after = after.compose(change)
        }
        if (removed > 0) change = change.compose(deletion(after, at, removed))
        val exitedBlock = data == "\n" && removed == 0 && change.ops.none { it is Op.Insert }
        apply(change)
        if (data.isNotEmpty() && '\n' !in data) linkify(at, data.length)
        caret(if (exitedBlock) at else at + data.length)
    }

    /** Como Quill: una dirección web escrita o pegada se vuelve enlace. */
    private fun linkify(at: Int, length: Int) {
        var from = at
        while (from > 0 && text[from - 1] != ' ' && text[from - 1] != '\n') from--
        var to = at + length
        while (to < text.length && text[to] != ' ' && text[to] != '\n') to++
        val words = text.substring(from, to)
        val links = URL.findAll(words).toList()
        if (links.isEmpty()) return
        val change = Delta().retain(from)
        var done = 0
        for (link in links) {
            change.retain(link.range.first - done, attributes("link" to JsonNull))
            change.retain(link.value.length, attributes("link" to JsonPrimitive(link.value)))
            done = link.range.last + 1
        }
        apply(change.retain(words.length - done, attributes("link" to JsonNull)))
    }

    /** "- ", "1. ", "# " y "## " convierten la línea; el espacio no llega a escribirse. */
    private fun applyShortcut(at: Int): Boolean {
        val from = lineStart(at)
        val (key, value) = SPACE_SHORTCUTS[text.substring(from, at)] ?: return false
        val removal = Delta().retain(from).delete(at - from)
        val newline = lineEnd(at) - (at - from)
        apply(removal.compose(lineFormat(document.compose(removal), newline, 0, key, value)))
        caret(from)
        return true
    }

    private fun insertion(at: Int, replaced: Int, data: String): Delta {
        val change = Delta().retain(at + replaced)
        if ('\n' !in data) return change.insert(data, inlineFor(at, replaced))

        val newline = lineEnd(at)
        val line = attributesAt(newline)
        val atLineEnd = text[at] == '\n'
        val atLineStart = at == 0 || text[at - 1] == '\n'

        // Intro en un elemento vacío al final de una lista: sale de la lista.
        if (data == "\n" && atLineEnd && atLineStart) {
            val block = attributesAt(at).entries.firstOrNull { it.key in CONTINUING_KEYS }
            val next = text.indexOf('\n', at + 1)
            if (block != null && (next < 0 || attributesAt(next)[block.key] != block.value)) {
                return change.retain(1, attributes(block.key to JsonNull))
            }
        }

        val continuing = JsonObject(line.filterKeys { it in CONTINUING_KEYS })
        if (continuing.isNotEmpty()) {
            val parts = data.split('\n')
            parts.forEachIndexed { index, part ->
                change.insert(part)
                if (index == 0) {
                    change.insert("\n", line)
                } else if (index < parts.lastIndex) {
                    change.insert("\n", continuing)
                }
            }
            // El título se queda en la primera mitad.
            if ("header" in line && newline >= at + replaced) {
                change.retain(newline - at - replaced).retain(1, attributes("header" to JsonNull))
            }
            return change
        }

        if (data != "\n") return change.insert(data)
        return when {
            atLineEnd -> {
                change.insert("\n", line)
                if ("header" in line) change.retain(1, attributes("header" to JsonNull))
                change
            }
            !atLineStart -> change.insert("\n", line)
            else -> change.insert("\n")
        }
    }

    /** El formato de carácter que hereda lo que se escribe en [at]. */
    private fun inlineFor(at: Int, replaced: Int): JsonObject {
        val inherited = when {
            replaced > 0 -> attributesAt(at)
            at > 0 && text[at - 1] != '\n' ->
                attributesAt(if (text[at - 1] == EMBED && embedAt(at - 1) != null) at else at - 1)
            text[at] != '\n' || at == 0 -> attributesAt(at)
            else -> {
                // Línea vacía: se salta hacia atrás lo que solo sean espacios y saltos.
                val previous = attributesAt(at - 1)
                var from = at - 1
                while (from > 0 && attributesAt(from - 1) == previous) from--
                if (from > 0 && text.substring(from, at).isBlank()) attributesAt(from - 1) else previous
            }
        }
        val result = LinkedHashMap<String, JsonElement>(inherited.filterKeys { it in INLINE_KEYS })
        // Un enlace solo crece al escribir dentro de él, no detrás.
        val link = result["link"]
        val inside = at > 0 && at + replaced < text.length && attributesAt(at - 1)["link"] == link &&
            attributesAt(at + replaced)["link"] == link
        if (!inside) result.remove("link")
        result.putAll(pending)
        result.values.removeAll { it == JsonNull }
        return JsonObject(result)
    }

    private fun deletion(base: Delta, at: Int, count: Int): Delta {
        val content = base.text
        val length = count.coerceAtMost(content.length - 1 - at)
        if (length <= 0) return Delta()
        val change = Delta().retain(at).delete(length)
        if (content[at] != '\n') return change

        // Al unir dos líneas, la que queda toma el formato del salto borrado...
        val emptyBefore = at == 0 || content[at - 1] == '\n'
        if (emptyBefore) {
            // ...salvo al borrar una línea vacía encima de otra con formato propio (igual que Quill).
            for (op in base.slice(at + 1).ops) {
                val piece = (op as Op.Insert).text.orEmpty()
                if ('\n' in piece) break
                if (piece.isNotBlank()) return change
            }
        }
        val survivor = content.indexOf('\n', at + length)
        var position = 0
        var deleted = NoAttributes
        var kept = NoAttributes
        for (op in base.ops) {
            if (at >= position && at < position + op.length) deleted = op.attributes
            if (survivor >= position && survivor < position + op.length) kept = op.attributes
            position += op.length
        }
        val merged = LinkedHashMap<String, JsonElement>()
        kept.keys.forEach { merged[it] = JsonNull }
        merged.putAll(deleted)
        return change.retain(survivor - at - length).retain(1, JsonObject(merged))
    }

    // ── Formato ───────────────────────────────────────────

    private fun wordAtCaret(): IntRange? {
        fun isWord(i: Int) = i in text.indices && WORD_CHAR.matches(text[i].toString())
        if (start != end || !isWord(start - 1) || !isWord(start)) return null
        var from = start
        while (isWord(from - 1)) from--
        var to = start
        while (isWord(to)) to++
        return from until to
    }

    /** A la selección; si no hay, a la palabra bajo el cursor; si no, a lo siguiente que se escriba. */
    fun toggleInline(key: String) =
        formatInline(key, if (hasInline(key)) JsonNull else JsonPrimitive(true))

    /** `null` es la letra normal. */
    fun setFont(family: String?) = formatInline("font", family?.let(::JsonPrimitive) ?: JsonNull)

    fun clearInline() =
        listOf("bold", "italic", "underline", "strike", "font").forEach { formatInline(it, JsonNull) }

    private fun formatInline(key: String, value: JsonElement) {
        val range = if (start != end) start until end else wordAtCaret()
        if (range == null) {
            pending = JsonObject(pending + (key to value))
            return
        }
        val change = Delta().retain(range.first)
        for (index in range) {
            change.retain(1, if (text[index] == '\n') NoAttributes else attributes(key to value))
        }
        apply(change)
    }

    /** El cambio que da formato a las líneas que toca el rango, en el documento [base]. */
    private fun lineFormat(base: Delta, from: Int, count: Int, key: String, value: JsonElement): Delta {
        val content = base.text
        val change = Delta()
        var done = 0
        var newline = content.indexOf('\n', from)
        while (newline >= 0) {
            val new = linkedMapOf(key to value)
            if (value != JsonNull && key in EXCLUSIVE_KEYS) {
                val old = base.slice(newline, newline + 1).ops.single().attributes
                old.keys.filter { it in EXCLUSIVE_KEYS && it != key }.forEach { new[it] = JsonNull }
            }
            change.retain(newline - done).retain(1, JsonObject(new))
            done = newline + 1
            if (newline >= from + count) break
            newline = content.indexOf('\n', newline + 1)
        }
        return change
    }

    private fun formatLines(from: Int, count: Int, key: String, value: JsonElement) =
        apply(lineFormat(document, from, count, key, value))

    fun headerLevel(): Int? = (lineAttributes()["header"] as? JsonPrimitive)?.content?.toIntOrNull()

    fun font(): String? {
        val value = pending["font"] ?: attributesAt(if (start > 0 && text[start - 1] != '\n' && start == end) start - 1 else start)["font"]
        return (value as? JsonPrimitive)?.takeIf { it != JsonNull }?.content
    }

    fun setHeader(level: Int?) =
        formatLines(start, end - start, "header", level?.let(::JsonPrimitive) ?: JsonNull)

    /** Un nivel más o menos de sangría en cada línea de la selección, entre 0 y 5. */
    fun indent(increase: Boolean) {
        val change = Delta()
        var done = 0
        var newline = lineEnd(start)
        while (true) {
            val level = (attributesAt(newline)["indent"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            val next = (level + if (increase) 1 else -1).coerceIn(0, 5)
            if (next != level) {
                val value = if (next == 0) JsonNull else JsonPrimitive(next)
                change.retain(newline - done).retain(1, attributes("indent" to value))
                done = newline + 1
            }
            if (newline >= end) break
            newline = text.indexOf('\n', newline + 1)
            if (newline < 0) break
        }
        apply(change)
    }

    fun toggleList(kind: String) {
        val value = if (listKind() == kind) JsonNull else JsonPrimitive(kind)
        formatLines(start, end - start, "list", value)
    }

    fun toggleCheckList() {
        val isCheck = listKind() == "checked" || listKind() == "unchecked"
        formatLines(start, end - start, "list", if (isCheck) JsonNull else JsonPrimitive("unchecked"))
    }

    /** Marca o desmarca la casilla de la línea de [index], sin mover el cursor. */
    fun toggleCheck(index: Int) {
        val value = when ((lineAttributes(index)["list"] as? JsonPrimitive)?.content) {
            "checked" -> "unchecked"
            "unchecked" -> "checked"
            else -> return
        }
        formatLines(index, 0, "list", JsonPrimitive(value))
    }

    // ── Tabla con fecha ───────────────────────────────────

    /** Una tabla nueva, sola en su línea, donde está el cursor. */
    fun insertTable(): Int {
        if (start != end) replace(start, end - start, "")
        val index = start
        val line = lineAttributes(index)
        val splitBefore = index > 0 && text[index - 1] != '\n'
        val atLineEnd = text[index] == '\n'
        val lastLine = index == text.length - 1
        val change = Delta().retain(index)
        if (splitBefore) change.insert("\n", line)
        change.embed(attributes(LEDGER to JsonPrimitive(EMPTY_LEDGER)))
        if (!atLineEnd || lastLine) {
            change.insert("\n")
        } else if (line.isNotEmpty()) {
            // Se reutiliza un elemento de lista o un título vacío: pierde su formato.
            change.retain(1, JsonObject(line.mapValues { JsonNull }))
        }
        apply(change)
        val table = if (splitBefore) index + 1 else index
        caret(table + 2)
        return table
    }

    /** El JSON de la tabla que está en [offset], si sigue ahí. */
    fun ledgerAt(offset: Int): String? = (embedAt(offset)?.get(LEDGER) as? JsonPrimitive)?.content

    /** Guarda lo editado en la tabla de [offset]; el cursor no se mueve. */
    fun setLedger(offset: Int, json: String) {
        val stored = ledgerAt(offset) ?: return
        if (stored == json) return
        apply(Delta().retain(offset).delete(1).embed(attributes(LEDGER to JsonPrimitive(json))))
    }

    fun deleteLedger(offset: Int) {
        if (ledgerAt(offset) == null) return
        // Con su salto de línea, salvo que sea el último del documento.
        apply(Delta().retain(offset).delete(if (offset + 1 < text.length - 1) 2 else 1))
        caret(offset)
    }

    /** Mueve la tabla de [from] al salto de línea [to], en un solo paso del historial. */
    fun moveLedger(from: Int, to: Int) {
        val stored = ledgerAt(from) ?: return
        val length = text.length
        val count = if (from + 2 < length) 2 else 1
        val remaining = length - count
        var at = if (to > from) to - count else to
        val lastAttributes = if (count == 2) attributesAt(length - 1) else NoAttributes
        val lastIsEmpty = count == 1 || length == 1 || text[length - 2] == '\n'
        val embed = attributes(LEDGER to JsonPrimitive(stored))
        val insert = Delta()
        val table: Int
        if (at >= remaining && !lastIsEmpty) {
            // Debajo de la última línea: se cierra, y van la tabla y una línea para seguir.
            insert.retain(remaining - 1).insert("\n", lastAttributes).embed(embed).insert("\n")
            if (lastAttributes.isNotEmpty()) {
                insert.retain(1, JsonObject(lastAttributes.mapValues { JsonNull }))
            }
            table = remaining
        } else {
            // Al principio de una línea; al final del todo, encima de la última vacía.
            if (at >= remaining) at = remaining - 1
            insert.retain(at).embed(embed).insert("\n")
            table = at
        }
        apply(Delta().retain(from).delete(count).compose(insert))
        caret(table + 2)
    }

    /** El cursor al final; si la nota acaba en una tabla, abre una línea debajo. */
    fun writeAtEnd() {
        val last = text.length - 1
        if (isTableLine(last)) {
            apply(Delta().retain(last).insert("\n"))
            caret(last + 1)
        } else {
            caret(last)
        }
    }

    /** Pega un trozo copiado de una nota, dejando cada tabla sola en su línea. */
    fun paste(content: Delta) {
        val from = start
        val to = minOf(end, text.length - 1)
        val piece = tablesOnOwnLines(
            content,
            atLineStart = from == 0 || text[from - 1] == '\n',
            // El último salto de línea del documento se queda debajo.
            atLineEnd = text[to] == '\n' && to < text.length - 1,
            line = lineAttributes(from),
        )
        val change = Delta().retain(from).delete(to - from)
        piece.ops.forEach(change::push)
        apply(change)
        caret(from + piece.ops.filterIsInstance<Op.Insert>().sumOf { it.length })
    }

    private fun tablesOnOwnLines(content: Delta, atLineStart: Boolean, atLineEnd: Boolean, line: JsonObject): Delta {
        val out = Delta()
        var lineIsEmpty = atLineStart
        var afterTable = false
        var firstBreak = true
        for (op in content.ops.filterIsInstance<Op.Insert>()) {
            val data = op.text
            if ((op.data as? JsonObject)?.containsKey(LEDGER) == true) {
                if (!lineIsEmpty) {
                    // El primer salto cierra la línea que se parte, que conserva su formato.
                    out.insert("\n", if (firstBreak) line else NoAttributes)
                    firstBreak = false
                }
                out.push(op)
                lineIsEmpty = false
                afterTable = true
                continue
            }
            if (afterTable && data?.startsWith("\n") != true) out.insert("\n")
            afterTable = false
            out.push(op)
            if (data != null && '\n' in data) firstBreak = false
            lineIsEmpty = data?.endsWith("\n") == true
        }
        if (afterTable) {
            if (!atLineEnd) {
                out.insert("\n")
            } else if (line.isNotEmpty()) {
                // Se reutiliza un elemento de lista o un título vacío: pierde su formato.
                out.retain(1, JsonObject(line.mapValues { JsonNull }))
            }
        }
        return out
    }
}
