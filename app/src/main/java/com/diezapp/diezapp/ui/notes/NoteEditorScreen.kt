package com.diezapp.diezapp.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.diezapp.diezapp.data.NoteRepository
import com.diezapp.diezapp.domain.Delta
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.NoteEditor
import com.diezapp.diezapp.domain.serializeDelta
import com.diezapp.diezapp.domain.toDelta
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.nav.LeaveGuardEffect
import com.diezapp.diezapp.ui.nav.Routes

/** La nota abierta: se guarda en cada cambio y no existe hasta que tiene algo escrito. */
internal class NoteSession(private val notes: NoteRepository, initial: Note?, val readOnly: Boolean) {
    var note by mutableStateOf(initial)
        private set
    var title by mutableStateOf(initial?.title.orEmpty())
        private set
    val editor = NoteEditor(open(initial))

    /** Lo último guardado, para no tocar `updated_at` sin cambios. */
    private var saved = snapshot()

    val isBlank get() = title.isBlank() && serializeDelta(editor.document.toJson()).first.isBlank()

    /** Un formato que no se puede leer se abre como el texto plano, que es lo que no se puede perder. */
    private fun open(note: Note?): Delta {
        val content = note?.content.orEmpty()
        return runCatching { Delta.fromJson(toDelta(content, note?.format)) }
            .getOrElse { Delta.fromJson(toDelta(content, null)) }
    }

    private fun snapshot() = serializeDelta(editor.document.toJson()).let { Triple(title, it.first, it.second) }

    fun rename(value: String) {
        title = value
        save()
    }

    fun save() {
        if (readOnly) return
        val now = snapshot()
        val (name, content, format) = now
        val current = note
        if (current == null) {
            if (name.isBlank() && content.isBlank()) return
            note = notes.add(content, name, format)
        } else if (now != saved) {
            note = notes.update(current.id) { it.copy(title = name, content = content, format = format) }
        }
        saved = now
    }

    /** Devuelve si había una nota vacía que descartar. */
    fun discardIfEmpty(): Boolean {
        val current = note ?: return false
        if (readOnly || !isBlank) return false
        delete(current)
        return true
    }

    fun delete(current: Note) {
        notes.delete(setOf(current.id))
        note = null
    }
}

@Composable
fun NoteEditorScreen(route: String) {
    val app = LocalApp.current
    val isNew = route == Routes.NOTES_NEW
    val session = remember {
        NoteSession(
            app.container.notes,
            if (isNew) null else app.noteId?.let { app.container.notes.get(it) },
            readOnly = app.container.noteConflicts.count() > 0,
        )
    }
    // La nota que se iba a abrir ya no está: a la lista.
    val missing = remember { !isNew && session.note == null }
    if (missing) {
        LaunchedEffect(Unit) { app.go(Routes.NOTES) }
        AppScreen(route) {}
        return
    }
    LeaveGuardEffect(app.guard, onBack = { app.go(Routes.NOTES) }) { proceed ->
        if (session.discardIfEmpty()) app.showToast("Nota vacía descartada")
        proceed()
    }
    var confirming by remember { mutableStateOf(false) }
    AppScreen(
        route,
        actions = {
            if (session.note != null) {
                DiezIconButton(
                    Icons.Rounded.DeleteOutline,
                    "Eliminar nota",
                    {
                        if (app.container.noteConflicts.count() > 0) {
                            app.showToast("Resuelve los conflictos antes de eliminar", ToastKind.Warning)
                        } else {
                            confirming = true
                        }
                    },
                    tint = Diez.colors.error,
                    iconSize = 22.dp,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        },
    ) { EditorBody(session, autofocus = isNew) }
    val note = session.note
    if (confirming && note != null) {
        DiezDialog(
            "Eliminar nota",
            { confirming = false },
            modal = true,
            actions = {
                DialogCancelButton("Cancelar") { confirming = false }
                DialogPrimaryButton(
                    "Eliminar",
                    {
                        confirming = false
                        session.delete(note)
                        app.go(Routes.NOTES)
                    },
                    destructive = true,
                )
            },
        ) { DialogBodyText("¿Estás seguro de que deseas eliminar esta nota?") }
    }
}

@Composable
private fun EditorBody(session: NoteSession, autofocus: Boolean) {
    val colors = Diez.colors
    var bar by remember { mutableStateOf(BarState()) }
    var view by remember { mutableStateOf<NoteEditText?>(null) }
    // Dónde está la tabla que se está editando.
    var table by remember { mutableStateOf<Int?>(null) }
    val scroll = rememberScrollState()
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current.density
    val titleFocus = remember { FocusRequester() }
    val noteColors = NoteColors(
        text = colors.onSurface.toArgb(),
        muted = colors.onSurfaceVariant.toArgb(),
        accent = colors.primary.toArgb(),
        accentContainer = colors.navigationIndicator.toArgb(),
        divider = colors.headerDivider.toArgb(),
        bar = colors.cardBg.toArgb(),
        error = colors.error.toArgb(),
    )
    LaunchedEffect(Unit) { if (autofocus && !session.readOnly) titleFocus.requestFocus() }

    Column(Modifier.fillMaxSize()) {
        // Se desplaza la página entera (título y cuerpo), no solo el texto.
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .onGloballyPositioned { viewport = it.boundsInWindow() }
                .verticalScroll(scroll)
                .padding(start = 24.dp, end = 24.dp, top = 4.dp),
        ) {
            if (session.readOnly) ConflictWarning()
            Spacer(Modifier.height(8.dp))
            val titleStyle = TextStyle(
                color = colors.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.W700,
                lineHeight = 1.5.em,
                letterSpacing = 0.5.sp,
            )
            BasicTextField(
                session.title,
                { value ->
                    if ('\n' in value) view?.focus()
                    val clean = value.replace("\n", "")
                    if (clean != session.title) session.rename(clean)
                },
                Modifier.fillMaxWidth().focusRequester(titleFocus),
                readOnly = session.readOnly,
                textStyle = titleStyle,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                cursorBrush = SolidColor(colors.primary),
                decorationBox = { field ->
                    if (session.title.isEmpty()) {
                        Text("Título", style = titleStyle.copy(color = colors.onSurfaceVariant))
                    }
                    field()
                },
            )
            Spacer(Modifier.height(12.dp))
            AndroidView(
                factory = { context ->
                    NoteEditText(context, noteColors).also {
                        it.readOnly = session.readOnly
                        it.onState = { state -> bar = state }
                        it.onChange = session::save
                        it.onOpenTable = { offset -> table = offset }
                        it.scrollPage = { y ->
                            // A menos de 72 del borde, hasta 16 por fotograma.
                            val edge = 72 * density
                            val push = when {
                                y < viewport.top + edge -> -((viewport.top + edge - y) / edge)
                                y > viewport.bottom - edge -> (y - viewport.bottom + edge) / edge
                                else -> 0f
                            }
                            scroll.dispatchRawDelta(16 * density * push.coerceIn(-1f, 1f))
                        }
                        it.open(session.editor)
                        view = it
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            // Tocar el hueco de abajo sigue escribiendo al final.
            Spacer(
                Modifier.fillMaxWidth().height(240.dp).clickable(
                    remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !session.readOnly,
                    onClickLabel = "Seguir escribiendo",
                ) { view?.focusEnd() },
            )
        }
        if (!session.readOnly) FormatBar(bar, view)
    }
    table?.let { offset ->
        LedgerSheet(remember(offset) { session.editor.ledgerAt(offset).orEmpty() }) { json ->
            table = null
            view?.act { if (json == null) deleteLedger(offset) else setLedger(offset, json) }
        }
    }
}

@Composable
private fun ConflictWarning() {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth()
            .background(colors.warningBg, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp), tint = colors.warning)
        Text(
            "Resuelve los conflictos de notas para poder editar",
            Modifier.weight(1f),
            color = colors.warning,
            fontSize = 13.sp,
            fontWeight = FontWeight.W500,
        )
    }
}
