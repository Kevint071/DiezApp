package com.diezapp.diezapp.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatColorReset
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.diezapp.diezapp.domain.NoteCard
import com.diezapp.diezapp.domain.noteDate
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.DialogBodyText
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.EmptyState
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.kit.artClock
import com.diezapp.diezapp.ui.kit.ink
import com.diezapp.diezapp.ui.nav.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Lo que se espera a que se deje de escribir antes de buscar. */
private const val SEARCH_DELAY_MS = 150L

/** `NOTE_COLORS`: clave guardada, nombre, tono claro y tono oscuro. */
private val CARD_COLORS = listOf(
    CardColor("red", "Rojo", Color(0xFFFDE2E1), Color(0xFF8F1D2C)),
    CardColor("orange", "Naranja", Color(0xFFFFEDD5), Color(0xFF88350E)),
    CardColor("yellow", "Amarillo", Color(0xFFFEF3C7), Color(0xFF6E4B05)),
    CardColor("green", "Verde", Color(0xFFDCFCE7), Color(0xFF155C33)),
    CardColor("teal", "Turquesa", Color(0xFFCCFBF1), Color(0xFF0F5A55)),
    CardColor("blue", "Azul", Color(0xFFDBEAFE), Color(0xFF1E40AF)),
    CardColor("purple", "Morado", Color(0xFFEDE9FE), Color(0xFF5B21B6)),
    CardColor("pink", "Rosa", Color(0xFFFCE7F3), Color(0xFF8E1D57)),
)

private class CardColor(val key: String, val label: String, val light: Color, val dark: Color)

/** El arrastre de una nota en el modo «Reordenar». */
private class Reorder(
    val list: LazyListState,
    private val indexOf: (String) -> Int,
    private val swap: (Int, Int) -> Unit,
) {
    var dragging by mutableStateOf<String?>(null)
    var offset by mutableFloatStateOf(0f)

    fun drag(dy: Float) {
        offset += dy
        settle()
    }

    /** Cambia de sitio con la vecina cuando la arrastrada pasa de su mitad. */
    fun settle() {
        val id = dragging ?: return
        val items = list.layoutInfo.visibleItemsInfo
        val current = items.firstOrNull { it.key == id } ?: return
        // Si la lista aún no se ha vuelto a medir tras el último cambio, se espera.
        if (current.index != indexOf(id)) return
        val top = current.offset + offset
        val next = items.firstOrNull { it.index == current.index + 1 }
        val previous = items.firstOrNull { it.index == current.index - 1 }
        val newOffset = when {
            next != null && top + current.size > next.offset + next.size / 2 ->
                next.offset + next.size - current.size
            previous != null && top < previous.offset + previous.size / 2 -> previous.offset
            else -> return
        }
        val target = if (newOffset > current.offset) current.index + 1 else current.index - 1
        offset += current.offset - newOffset
        // LazyColumn sigue a la clave del primer elemento visible: aquí no debe saltar.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        swap(current.index, target)
    }
}

@Composable
fun NotesScreen() {
    val app = LocalApp.current
    val colors = Diez.colors
    var notes by remember { mutableStateOf(app.container.notes.cards()) }
    var query by remember { mutableStateOf("") }
    // Las que encontró la última búsqueda; null mientras no haya terminado ninguna.
    var found by remember { mutableStateOf<Set<String>?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var reordering by remember { mutableStateOf(false) }
    var painting by remember { mutableStateOf<Set<String>?>(null) }
    var deleting by remember { mutableStateOf<Set<String>?>(null) }
    val listState = remember { LazyListState() }
    val matches = found.takeUnless { reordering || query.isBlank() }
    val visible = if (matches == null) notes else notes.filter { it.id in matches }
    val reorder = remember {
        Reorder(listState, { id -> notes.indexOfFirst { it.id == id } }) { from, to ->
            notes = notes.toMutableList().apply { add(to, removeAt(from)) }
        }
    }

    // Los resúmenes que falten, para la próxima vez; mientras, cada tarjeta visible calcula el suyo.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { app.container.notes.fillPreviews { ensureActive() } }
    }
    // Con otra letra se cancela y empieza de nuevo.
    LaunchedEffect(query) {
        if (query.isBlank()) {
            found = null
            return@LaunchedEffect
        }
        delay(SEARCH_DELAY_MS)
        found = withContext(Dispatchers.IO) { app.container.notes.search(query) { ensureActive() } }
        listState.requestScrollToItem(0)
    }

    /** Cambiar notas con conflictos pendientes los enredaría. */
    fun blocked(): Boolean {
        if (app.container.noteConflicts.count() == 0) return false
        app.showToast("Resuelve los conflictos de notas primero", ToastKind.Warning)
        return true
    }

    fun reload() {
        notes = app.container.notes.cards()
        selected = emptySet()
    }

    fun search(text: String) {
        query = text
        listState.requestScrollToItem(0)
    }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    fun startReordering() {
        if (blocked()) return
        if (query.isNotEmpty()) listState.requestScrollToItem(0)
        reordering = true
        selected = emptySet()
        query = ""
    }

    fun askColor(ids: Set<String>) {
        if (ids.isNotEmpty() && !blocked()) painting = ids
    }

    fun askDelete(ids: Set<String>) {
        if (ids.isNotEmpty() && !blocked()) deleting = ids
    }

    fun move(id: String, to: Int) {
        app.container.notes.move(id, to)
        notes = app.container.notes.cards()
    }

    AppScreen(Routes.NOTES) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (notes.isNotEmpty()) {
                    Box(Modifier.padding(horizontal = 24.dp)) {
                        when {
                            reordering -> ReorderBar { reordering = false }
                            selected.isNotEmpty() -> SelectionBar(
                                count = selected.size,
                                onCancel = { selected = emptySet() },
                                onAll = {
                                    val ids = visible.map { it.id }.toSet()
                                    selected = if (selected.containsAll(ids)) emptySet() else ids
                                },
                                onColor = { askColor(selected) },
                                onDelete = { askDelete(selected) },
                            )
                            else -> SearchField(query, ::search)
                        }
                    }
                }
                when {
                    notes.isEmpty() -> EmptyState("No hay notas guardadas") {
                        NotesArt(artClock(7000), Modifier.size(200.dp))
                    }
                    visible.isEmpty() -> NothingFound()
                    else -> LazyColumn(
                        Modifier.fillMaxWidth().weight(1f),
                        state = listState,
                        // La última tarjeta puede subir por encima del botón «+».
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        items(visible, key = { it.id }) { note ->
                            NoteItem(
                                note = note,
                                selecting = selected.isNotEmpty(),
                                selected = note.id in selected,
                                reorder = reorder.takeIf { reordering },
                                onOpen = {
                                    app.noteId = note.id
                                    app.go(Routes.NOTES_DETAIL)
                                },
                                onToggle = { toggle(note.id) },
                                onDrop = { move(note.id, notes.indexOfFirst { it.id == note.id }) },
                                onStep = { step -> move(note.id, notes.indexOfFirst { it.id == note.id } + step) },
                                onColor = { askColor(setOf(note.id)) },
                                onReorder = ::startReordering,
                                onDelete = { askDelete(setOf(note.id)) },
                            )
                        }
                    }
                }
            }
            DiezButton(
                onClick = {
                    app.noteId = null
                    app.go(Routes.NOTES_NEW)
                },
                container = colors.button,
                content = colors.onButton,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 20.dp).size(56.dp),
                radius = 28.dp,
                elevation = 4.dp,
                horizontal = 0.dp,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nueva nota", Modifier.size(30.dp))
            }
        }
    }

    AutoScroll(reorder)

    painting?.let { ids ->
        ColorDialog(
            count = ids.size,
            current = notes.filter { it.id in ids }.map { it.color }.toSet(),
            onDismiss = { painting = null },
        ) { key ->
            app.container.notes.setColor(ids, key)
            painting = null
            reload()
        }
    }
    deleting?.let { ids ->
        val count = ids.size
        DiezDialog(
            if (count == 1) "Eliminar nota" else "Eliminar $count notas",
            { deleting = null },
            modal = true,
            actions = {
                DialogCancelButton("Cancelar") { deleting = null }
                DialogPrimaryButton("Eliminar", {
                    app.container.notes.delete(ids)
                    deleting = null
                    reload()
                }, destructive = true)
            },
        ) {
            DialogBodyText(
                if (count == 1) {
                    "¿Estás seguro de que deseas eliminar esta nota?"
                } else {
                    "¿Estás seguro de que deseas eliminar estas $count notas?"
                },
            )
        }
    }
}

/** Mientras se arrastra cerca de un borde, la lista se desplaza. */
@Composable
private fun AutoScroll(reorder: Reorder) {
    val density = LocalDensity.current
    val id = reorder.dragging
    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        val step = with(density) { 8.dp.toPx() }
        while (true) {
            withFrameNanos { }
            val info = reorder.list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == id } ?: continue
            val top = item.offset + reorder.offset
            val delta = when {
                top + item.size > info.viewportEndOffset && reorder.offset > 0 -> step
                top < info.viewportStartOffset && reorder.offset < 0 -> -step
                else -> continue
            }
            reorder.offset += reorder.list.scrollBy(delta)
            reorder.settle()
        }
    }
}

/** Arriba y no en el centro: al buscar, el teclado tapa la mitad de abajo. */
@Composable
private fun NothingFound() {
    val color = Diez.colors.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(top = 72.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.SearchOff, contentDescription = null, Modifier.size(48.dp), tint = color)
        Spacer(Modifier.height(12.dp))
        Text(
            "No se encontraron notas",
            color = color,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val colors = Diez.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            // Relleno y no `cardBg`: en claro este es blanco como la página.
            .background(colors.divider, shape)
            .then(if (focused) Modifier.border(2.dp, colors.inputFocused, shape) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.onSurfaceVariant)
        }
        BasicTextField(
            value = query,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 52.dp, end = 44.dp)
                .onFocusChanged { focused = it.isFocused },
            textStyle = androidx.compose.material3.LocalTextStyle.current.copy(color = colors.onSurface),
            singleLine = true,
            cursorBrush = SolidColor(colors.primary),
        ) { field ->
            if (query.isEmpty()) {
                Text("Buscar por título o contenido", color = colors.onSurfaceVariant, maxLines = 1)
            }
            field()
        }
        if (query.isNotEmpty()) {
            DiezIconButton(
                Icons.Rounded.Close,
                "Limpiar búsqueda",
                { onChange("") },
                size = 32.dp,
                iconSize = 18.dp,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp),
            )
        }
    }
}

@Composable
private fun ActionBar(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(Diez.colors.divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun ReorderBar(onDone: () -> Unit) {
    val colors = Diez.colors
    ActionBar {
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Rounded.DragIndicator, contentDescription = null, Modifier.size(20.dp), colors.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text("Arrastra las notas para ordenarlas", Modifier.weight(1f), fontWeight = FontWeight.Medium)
        DiezButton(onDone, container = Color.Transparent, content = colors.primary, horizontal = 12.dp) {
            Text("Listo")
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    onCancel: () -> Unit,
    onAll: () -> Unit,
    onColor: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = Diez.colors
    ActionBar {
        DiezIconButton(Icons.Rounded.Close, "Cancelar selección", onCancel, colors.onSurface, iconSize = 22.dp)
        Text(
            if (count == 1) "1 seleccionada" else "$count seleccionadas",
            Modifier.weight(1f),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        DiezIconButton(Icons.Rounded.SelectAll, "Todas", onAll, colors.onSurface, iconSize = 22.dp)
        DiezIconButton(Icons.Outlined.Palette, "Color", onColor, colors.onSurface, iconSize = 22.dp)
        DiezIconButton(Icons.Rounded.DeleteOutline, "Eliminar", onDelete, colors.error, iconSize = 22.dp)
    }
}

@Composable
private fun NoteItem(
    note: NoteCard,
    selecting: Boolean,
    selected: Boolean,
    reorder: Reorder?,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onDrop: () -> Unit,
    onStep: (Int) -> Unit,
    onColor: () -> Unit,
    onReorder: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = Diez.colors
    val light = !colors.isDark
    val muted = colors.onSurfaceVariant
    val tone = CARD_COLORS.firstOrNull { it.key == note.color }
    val background = tone?.let { if (light) it.light else it.dark } ?: colors.divider
    val shape = RoundedCornerShape(12.dp)
    val dragged = reorder?.dragging == note.id
    val title = note.title.trim()
    val notes = LocalApp.current.container.notes
    val preview = note.preview ?: remember(note.id) { notes.preview(note.id) }
    val gestures = when {
        reorder != null -> Modifier
        selecting -> Modifier.combinedClickable(onClick = onToggle, onLongClick = onToggle)
        else -> Modifier.combinedClickable(
            onClick = onOpen,
            onLongClickLabel = "Seleccionar",
            onLongClick = onToggle,
        )
    }
    // El borde de 2 de la seleccionada se suma al margen interior, como en Flutter.
    val border = if (selected) 2.dp else 0.dp

    Row(
        Modifier
            .zIndex(if (dragged) 1f else 0f)
            .graphicsLayer { translationY = if (dragged) reorder?.offset ?: 0f else 0f }
            .padding(start = if (selecting) 12.dp else 24.dp, end = 24.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(
                selected,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.primary,
                    uncheckedColor = colors.onSurfaceVariant,
                ),
            )
        }
        Row(
            Modifier
                .weight(1f)
                .shadow(if (dragged) 6.dp else 0.dp, shape)
                .clip(shape)
                .background(background)
                .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                .then(gestures)
                // Arriba y a la derecha casi sin margen: el menú va en la esquina.
                .padding(start = 16.dp + border, top = 2.dp + border, end = 2.dp + border, bottom = 16.dp + border),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    noteDate(note.updatedAt?.ifEmpty { null } ?: note.createdAt),
                    color = muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (title.isNotEmpty()) {
                    Text(
                        title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    preview,
                    color = when {
                        title.isEmpty() -> colors.onSurface
                        light -> Color(0xFF334155)
                        else -> Color(0xFFE2E8F0)
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (reorder != null) {
                DragHandle(note.id, reorder, muted, onDrop, onStep)
            } else if (!selecting) {
                CardMenu(muted, onColor, onReorder, onToggle, onDelete)
            }
        }
    }
}

@Composable
private fun DragHandle(id: String, reorder: Reorder, tint: Color, onDrop: () -> Unit, onStep: (Int) -> Unit) {
    fun end() {
        reorder.dragging = null
        reorder.offset = 0f
        onDrop()
    }
    Box(
        Modifier
            .pointerInput(id) {
                detectDragGestures(
                    onDragStart = {
                        reorder.offset = 0f
                        reorder.dragging = id
                    },
                    onDragEnd = ::end,
                    onDragCancel = ::end,
                ) { change, amount ->
                    change.consume()
                    reorder.drag(amount.y)
                }
            }
            // Para TalkBack, que no puede arrastrar.
            .semantics(mergeDescendants = true) {
                contentDescription = "Reordenar"
                customActions = listOf(
                    CustomAccessibilityAction("Subir") {
                        onStep(-1)
                        true
                    },
                    CustomAccessibilityAction("Bajar") {
                        onStep(1)
                        true
                    },
                )
            }
            // 48 de lado, como el botón del menú, para que quede en el mismo sitio.
            .padding(13.dp),
    ) {
        Icon(Icons.Rounded.DragIndicator, contentDescription = null, Modifier.size(22.dp), tint = tint)
    }
}

@Composable
private fun CardMenu(
    tint: Color,
    onColor: () -> Unit,
    onReorder: () -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = Diez.colors
    var open by remember { mutableStateOf(false) }
    Box {
        DiezIconButton(Icons.Rounded.MoreVert, "Opciones", { open = true }, tint, iconSize = 20.dp)
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.width(168.dp),
            // Encima del botón, como el menú de Flutter.
            offset = DpOffset(0.dp, (-48).dp),
            shape = RoundedCornerShape(12.dp),
            containerColor = colors.cardBg,
        ) {
            @Composable
            fun item(icon: ImageVector, text: String, color: Color, onClick: () -> Unit) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .ink(color) {
                            open = false
                            onClick()
                        }
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = color)
                    Text(text, color = color)
                }
            }
            item(Icons.Outlined.Palette, "Color", colors.onSurface, onColor)
            item(Icons.Rounded.SwapVert, "Reordenar", colors.onSurface, onReorder)
            item(Icons.Outlined.CheckBox, "Seleccionar", colors.onSurface, onSelect)
            item(Icons.Rounded.DeleteOutline, "Eliminar", colors.error, onDelete)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorDialog(count: Int, current: Set<String?>, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val colors = Diez.colors
    DiezDialog(
        if (count == 1) "Color de la nota" else "Color de $count notas",
        onDismiss,
        actions = { DialogCancelButton("Cancelar", onDismiss) },
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            @Composable
            fun swatch(key: String?, background: Color, label: String, icon: ImageVector?) {
                // Con colores distintos entre las elegidas no hay ninguno marcado.
                val active = current.size == 1 && current.first() == key
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(background)
                        .border(
                            if (active) 2.5.dp else 1.dp,
                            if (active) colors.primary else colors.outline,
                            CircleShape,
                        )
                        .ink(colors.onSurface) { onPick(key) }
                        .semantics {
                            contentDescription = label
                            selected = active
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val shown = if (active) Icons.Rounded.Check else icon
                    if (shown != null) {
                        Icon(shown, contentDescription = null, Modifier.size(20.dp), tint = colors.onSurface)
                    }
                }
            }
            swatch(null, colors.cardBg, "Sin color", Icons.Filled.FormatColorReset)
            CARD_COLORS.forEach {
                swatch(it.key, if (colors.isDark) it.dark else it.light, it.label, null)
            }
        }
    }
}
