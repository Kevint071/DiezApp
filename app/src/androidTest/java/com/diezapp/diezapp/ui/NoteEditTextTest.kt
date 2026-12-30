package com.diezapp.diezapp.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.diezapp.diezapp.domain.Delta
import com.diezapp.diezapp.domain.EMBED
import com.diezapp.diezapp.domain.NoteEditor
import com.diezapp.diezapp.ui.notes.NoteColors
import com.diezapp.diezapp.ui.notes.NoteEditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** El editor escrito como lo hace un teclado: por el `InputConnection`, componiendo palabras. */
@RunWith(AndroidJUnit4::class)
class NoteEditTextTest {

    private fun typing(block: (NoteEditText, NoteEditor, InputConnection) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val editor = NoteEditor(Delta().insert("\n"))
            val view = NoteEditText(instrumentation.targetContext, NoteColors(-1, -2, -3, -4, -5, -6, -7))
            // Suelta, sin padre: TextView necesita los parámetros al medirse de nuevo.
            view.layoutParams = ViewGroup.LayoutParams(1000, ViewGroup.LayoutParams.WRAP_CONTENT)
            view.open(editor)
            layOut(view)
            view.setSelection(0)
            block(view, editor, view.onCreateInputConnection(EditorInfo())!!)
        }
    }

    /** Mide y dibuja, para que los spans de margen y de tabla se ejecuten. */
    private fun layOut(view: View) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        view.draw(Canvas(Bitmap.createBitmap(1000, view.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)))
    }

    private fun assertSame(view: NoteEditText, editor: NoteEditor, text: String) {
        assertEquals(text, view.text.toString().replace(EMBED.toString(), "[T]"))
        assertEquals(editor.text, view.text.toString())
        assertEquals(editor.start, view.selectionStart)
    }

    private fun InputConnection.word(word: String) {
        for (length in 1..word.length) setComposingText(word.take(length), 1)
        finishComposingText()
    }

    @Test
    fun aCorrectionOfTheComposingWordKeepsItsFormat() = typing { view, editor, keyboard ->
        view.act { toggleInline("bold") }
        keyboard.setComposingText("h", 1)
        keyboard.setComposingText("hl", 1)
        keyboard.setComposingText("hla", 1)
        keyboard.commitText("hola ", 1)
        assertSame(view, editor, "hola \n")
        assertEquals("""[{"insert":"hola ","attributes":{"bold":true}},{"insert":"\n"}]""", editor.document.toJson().toString())
    }

    @Test
    fun aNumberedListFromTheKeyboard() = typing { view, editor, keyboard ->
        keyboard.word("1.")
        keyboard.commitText(" ", 1)
        assertSame(view, editor, "\n")
        assertEquals("ordered", editor.listKind())
        keyboard.word("pan")
        keyboard.commitText("\n", 1)
        keyboard.word("leche")
        keyboard.commitText("\n", 1)
        layOut(view)
        keyboard.commitText("\n", 1)
        assertSame(view, editor, "pan\nleche\n\n")
        assertEquals(null, editor.listKind())
    }

    @Test
    fun aTableThenDeletingAndUndoing() = typing { view, editor, keyboard ->
        keyboard.word("uno")
        view.act { insertTable() }
        layOut(view)
        assertSame(view, editor, "uno\n[T]\n\n")
        keyboard.word("dos")
        assertSame(view, editor, "uno\n[T]\ndos\n")
        // Detrás del último salto de línea no hay dónde escribir.
        view.setSelection(view.length())
        assertEquals(view.length() - 1, view.selectionStart)
        keyboard.deleteSurroundingText(3, 0)
        assertSame(view, editor, "uno\n[T]\n\n")
        // Junto a la tabla el cursor salta a la línea de abajo o de arriba.
        view.setSelection(4)
        assertSame(view, editor, "uno\n[T]\n\n")
        assertEquals(3, view.selectionStart)
        while (editor.canUndo) view.act { undo() }
        layOut(view)
        assertSame(view, editor, "\n")
    }

    @Test
    fun theHintShowsOnlyWhileTheBodyIsEmpty() = typing { view, _, keyboard ->
        assertEquals("Nota", view.hint)
        assertTrue(view.showsHint)
        view.act { toggleList("bullet") }
        layOut(view)
        assertTrue(view.showsHint)
        keyboard.word("a")
        assertFalse(view.showsHint)
        keyboard.deleteSurroundingText(1, 0)
        assertTrue(view.showsHint)
        view.act { insertTable() }
        assertFalse(view.showsHint)
    }

    @Test
    fun selectingAllAndTypingKeepsTheFinalLineBreak() = typing { view, editor, keyboard ->
        keyboard.word("uno")
        view.setSelection(0, view.length())
        keyboard.commitText("x", 1)
        assertSame(view, editor, "x\n")
    }
}
