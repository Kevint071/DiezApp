package com.diezapp.diezapp.domain

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private val BOLD = JsonObject(mapOf("bold" to JsonPrimitive(true)))
private val BULLET = list("bullet")
private val ORDERED = list("ordered")
private val H1 = JsonObject(mapOf("header" to JsonPrimitive(1)))
private val TABLE = JsonObject(mapOf(LEDGER to JsonPrimitive("""{"date":"","rows":[]}""")))

private fun list(kind: String) = JsonObject(mapOf("list" to JsonPrimitive(kind)))

private fun doc(vararg pieces: Pair<Any, JsonObject>) = Delta().apply {
    for ((data, attributes) in pieces) {
        if (data is String) insert(data, attributes) else embed(data as JsonObject)
    }
}

private fun plain(text: String) = doc(text to NoAttributes)

class NoteEditorTest {
    private var clock = 0L

    private fun editor(delta: Delta, caret: Int = 0) =
        NoteEditor(delta) { clock.also { clock += 1_000 } }.also { it.select(caret) }

    /** Escribe en el cursor, como el teclado. */
    private fun NoteEditor.type(text: String) = text.forEach { replace(start, end - start, it.toString()) }

    private fun NoteEditor.backspace() = replace(start - 1, 1, "")

    @Test
    fun aTypedAddressBecomesALinkThatDoesNotGrowBehind() {
        val editor = editor(plain("\n"))
        editor.type("http://a.co x")
        val link = JsonObject(mapOf("link" to JsonPrimitive("http://a.co")))
        assertEquals(doc("http://a.co" to link, " x\n" to NoAttributes), editor.document)
    }

    @Test
    fun indentClearFormatHeadingAndFont() {
        val editor = editor(doc("uno\ndos\n" to NoAttributes), 1)
        editor.select(1, 6)
        editor.indent(true)
        editor.indent(true)
        editor.indent(false)
        val one = JsonObject(mapOf("indent" to JsonPrimitive(1)))
        assertEquals(doc("uno" to NoAttributes, "\n" to one, "dos" to NoAttributes, "\n" to one), editor.document)
        editor.indent(false)
        editor.toggleInline("bold")
        editor.setFont("Lora")
        assertEquals("Lora", editor.font())
        editor.clearInline()
        assertEquals(plain("uno\ndos\n"), editor.document)
        editor.setHeader(2)
        assertEquals(2, editor.headerLevel())
    }

    @Test
    fun enterContinuesAListAndLeavesItWhenEmpty() {
        val editor = editor(doc("uno" to NoAttributes, "\n" to ORDERED), 3)
        editor.type("\ndos")
        assertEquals(doc("uno" to NoAttributes, "\n" to ORDERED, "dos" to NoAttributes, "\n" to ORDERED), editor.document)
        editor.type("\n\n")
        assertEquals("uno\ndos\n\n", editor.text)
        assertEquals(null, editor.listKind())
        assertEquals(8, editor.start)
    }

    @Test
    fun enterAfterAHeadingStartsAPlainLine() {
        val editor = editor(doc("T" to NoAttributes, "\n" to H1), 1)
        editor.type("\na")
        assertEquals(doc("T" to NoAttributes, "\n" to H1, "a\n" to NoAttributes), editor.document)
    }

    @Test
    fun boldGoesToTheWordOrToWhatIsTypedNext() {
        val editor = editor(plain("hola mundo\n"), 2)
        editor.toggleInline("bold")
        assertEquals(doc("hola" to BOLD, " mundo\n" to NoAttributes), editor.document)

        editor.select(10)
        editor.toggleInline("bold")
        assertTrue(editor.hasInline("bold"))
        editor.type("x y")
        assertEquals(doc("hola" to BOLD, " mundo" to NoAttributes, "x y" to BOLD, "\n" to NoAttributes), editor.document)

        // Apagarla a mitad de una negrita también vale para lo siguiente.
        editor.toggleInline("bold")
        editor.type("z")
        assertFalse("bold" in editor.document.ops[3].attributes)
    }

    @Test
    fun autocorrectOnlyChangesWhatDiffers() {
        val editor = editor(doc("hla" to BOLD, "\n" to NoAttributes), 3)
        editor.replace(0, 3, "hola ")
        assertEquals(doc("hola " to BOLD, "\n" to NoAttributes), editor.document)
        assertEquals(5, editor.start)
    }

    @Test
    fun spaceShortcutsConvertTheLine() {
        for ((typed, expected) in listOf("-" to BULLET, "1." to ORDERED, "#" to H1)) {
            val editor = editor(plain("\n"))
            editor.type("$typed a")
            assertEquals(typed, doc("a" to NoAttributes, "\n" to expected), editor.document)
        }
        val editor = editor(plain("a -\n"), 3)
        editor.type(" ")
        assertEquals("a - \n", editor.text)
    }

    @Test
    fun aListReplacesAHeading() {
        val editor = editor(doc("a" to NoAttributes, "\n" to H1))
        editor.toggleList("ordered")
        assertEquals(doc("a" to NoAttributes, "\n" to ORDERED), editor.document)
        editor.toggleList("ordered")
        assertEquals(plain("a\n"), editor.document)
    }

    @Test
    fun checkBoxes() {
        val editor = editor(plain("a\nb\n"))
        editor.toggleCheckList()
        editor.toggleCheck(0)
        assertEquals(doc("a" to NoAttributes, "\n" to list("checked"), "b\n" to NoAttributes), editor.document)
        editor.toggleCheckList()
        assertEquals(plain("a\nb\n"), editor.document)
    }

    @Test
    fun backspaceAtTheStartOfAListItemKeepsTheFormatOfTheLineAbove() {
        val editor = editor(doc("a" to NoAttributes, "\n" to H1, "b" to NoAttributes, "\n" to BULLET), 2)
        editor.backspace()
        assertEquals(doc("ab" to NoAttributes, "\n" to H1), editor.document)
    }

    @Test
    fun theLastLineBreakStays() {
        val editor = editor(plain("abc\n"))
        editor.replace(0, 4, "")
        assertEquals("\n", editor.text)
        editor.replace(0, 1, "x")
        assertEquals("x\n", editor.text)
    }

    /** La forma de la nota, como en `note_editor_test.dart`. */
    private val NoteEditor.shape get() = text.replace(EMBED.toString(), "[T]")

    @Test
    fun aNewTableGetsItsOwnLine() {
        fun after(text: String, caret: Int) = editor(plain(text), caret).also { it.insertTable() }

        assertEquals("uno\n[T]\ndos\n", after("uno\n\ndos\n", 4).shape)
        assertEquals("uno \n[T]\ndos\n", after("uno dos\n", 4).shape)
        assertEquals("uno\n[T]\n\n", after("uno\n", 3).shape)
        assertEquals("[T]\n\n", after("\n", 0).shape)
        assertEquals(6, after("uno\n\ndos\n", 4).start)

        val undone = after("uno dos\n", 4)
        undone.undo()
        assertEquals("uno dos\n", undone.shape)
        undone.redo()
        assertEquals("uno \n[T]\ndos\n", undone.shape)

        val bullet = editor(doc("pan" to NoAttributes, "\n\n" to BULLET, "fin\n" to NoAttributes), 4)
        bullet.insertTable()
        assertEquals(
            doc("pan" to NoAttributes, "\n" to BULLET, TABLE to NoAttributes, "\nfin\n" to NoAttributes),
            bullet.document,
        )
    }

    private val tableNote get() = doc("a\n" to NoAttributes, TABLE to NoAttributes, "\nb\n" to NoAttributes)

    @Test
    fun editingAndDeletingATableCanBeUndone() {
        var time = 1_000L
        val editor = NoteEditor(tableNote) { time }
        val json = Ledger("15/11/2026", listOf(LedgerRow.Entry("Pan", "1.000"))).toJson()
        editor.setLedger(2, json)
        assertEquals(json, editor.ledgerAt(2))
        editor.undo()
        assertEquals(tableNote, editor.document)
        editor.redo()
        assertEquals(json, editor.ledgerAt(2))
        time += 500
        editor.deleteLedger(2)
        assertEquals("a\nb\n", editor.shape)
        editor.undo()
        assertEquals(json, editor.ledgerAt(2))
    }

    @Test
    fun aTableMovesMoreThanOnceAndUndoPutsItBack() {
        var time = 1_000L
        val editor = NoteEditor(tableNote) { time }
        editor.moveLedger(2, 0)
        assertEquals("[T]\na\nb\n", editor.shape)
        time += 500
        editor.moveLedger(0, editor.text.length)
        assertEquals("a\nb\n[T]\n\n", editor.shape)
        editor.undo()
        assertEquals("[T]\na\nb\n", editor.shape)
        editor.undo()
        assertEquals(tableNote, editor.document)
    }

    @Test
    fun aTableAtTheEndGetsALineToWriteOn() {
        val editor = editor(doc(TABLE to NoAttributes, "\n" to NoAttributes))
        editor.writeAtEnd()
        assertEquals("[T]\n\n", editor.shape)
        assertEquals(2, editor.start)
    }

    @Test
    fun aPastedTableGetsItsOwnLine() {
        val editor = editor(plain("uno dos\n"), 4)
        editor.paste(doc(TABLE to NoAttributes))
        assertEquals("uno \n[T]\ndos\n", editor.shape)
    }

    @Test
    fun tableTextIsCleanedAndFormattedLikeTheOldApp() {
        val draft = Ledger(" 1 ", listOf(LedgerRow.Entry(" ", ""), LedgerRow.Date(" "), LedgerRow.Entry("x ", "2")))
        assertEquals("""{"date":"1","rows":[{"description":"x","value":"2"}]}""", draft.compact().toJson())
        assertEquals("-1.234,56", formatTypedValue("-1234,567"))
        assertEquals("0,5", formatTypedValue(",5"))
        assertEquals("15/", formatTypedDate("1", "15"))
        assertEquals("15", formatTypedDate("15/", "15"))
        assertEquals("15/11/2026", formatTypedDate("15/11/202", "15/11/2026"))
    }

    @Test
    fun theCaretStaysOffTables() {
        val editor = editor(doc("a\n" to NoAttributes, TABLE to NoAttributes, "\nb\n" to NoAttributes))
        editor.select(2)
        assertEquals(4, editor.start)
        editor.select(3)
        assertEquals(1, editor.start)
    }

    @Test
    fun undoGroupsWhatIsTypedWithinAMoment() {
        var time = 1_000L
        val editor = NoteEditor(plain("\n")) { time }
        editor.type("ab")
        time += 500
        editor.type("c")
        editor.undo()
        assertEquals("ab\n", editor.text)
        assertEquals(2, editor.start)
        editor.undo()
        assertEquals("\n", editor.text)
        editor.redo()
        editor.redo()
        assertEquals("abc\n", editor.text)
    }

    private val randomAttributes = listOf(
        NoAttributes, NoAttributes, BOLD, BULLET, ORDERED, H1, JsonObject(mapOf("bold" to JsonNull)),
    )

    private fun Random.document() = Delta().apply {
        repeat(nextInt(1, 7)) {
            if (nextInt(6) == 0) {
                embed(TABLE)
            } else {
                insert(listOf("a", "bc ", "\n", "d\ne")[nextInt(4)], randomAttributes[nextInt(6)])
            }
        }
    }

    private fun Random.change(length: Int) = Delta().apply {
        var left = length
        while (left > 0) {
            val count = nextInt(1, left + 1)
            when (nextInt(4)) {
                0 -> insert("x\n".substring(nextInt(2)), randomAttributes[nextInt(6)])
                1 -> delete(count).also { left -= count }
                2 -> retain(count, randomAttributes[nextInt(randomAttributes.size)]).also { left -= count }
                else -> retain(count).also { left -= count }
            }
        }
    }

    @Test
    fun aChangeAndItsInverseCancelOut() {
        val random = Random(7)
        repeat(20_000) {
            val base = random.document()
            val first = random.change(base.length)
            val changed = base.compose(first)
            assertEquals("$base\n--\n$first", base, changed.compose(first.invert(base)))
            val second = random.change(changed.length)
            assertEquals(changed.compose(second), base.compose(first.compose(second)))
        }
    }

    @Test
    fun anyMixOfActionsKeepsTheNoteWellFormedAndUndoable() {
        val random = Random(11)
        repeat(3_000) { round ->
            val editor = editor(random.document())
            val original = editor.document
            val log = StringBuilder("ronda $round: $original")
            repeat(30) {
                val length = editor.text.length
                if (random.nextInt(3) == 0) editor.select(random.nextInt(length), random.nextInt(length))
                val action = random.nextInt(9)
                log.append("\n$action en ${editor.start}..${editor.end}")
                try {
                    when (action) {
                        0 -> editor.replace(
                            editor.start,
                            editor.end - editor.start,
                            listOf("a", " ", "\n", "- ", "#", "y\nz", "")[random.nextInt(7)],
                        )
                        1 -> editor.replace(random.nextInt(length), random.nextInt(5), "")
                        2 -> editor.toggleInline("bold")
                        3 -> editor.toggleList("ordered")
                        4 -> editor.toggleCheckList()
                        5 -> editor.toggleCheck(editor.start)
                        6 -> editor.insertTable()
                        7 -> editor.undo()
                        else -> editor.redo()
                    }
                    assertTrue(editor.text.endsWith("\n"))
                    assertTrue(editor.document.ops.all { it is Op.Insert })
                    assertTrue(editor.start in 0..editor.end && editor.end < editor.text.length)
                } catch (error: Throwable) {
                    throw AssertionError("falla en $log", error)
                }
            }
            while (editor.canUndo) editor.undo()
            val expected = if (original.text.endsWith("\n")) original else Delta().also {
                original.ops.forEach(it::push)
                it.insert("\n")
            }
            assertEquals(log.toString(), expected, editor.document)
        }
    }
}
