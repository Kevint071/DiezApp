package com.diezapp.diezapp.ui.drive

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.DriveException
import com.diezapp.diezapp.data.DriveFile
import com.diezapp.diezapp.data.FOLDER_MIME
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogOptionPadding
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.DiezTextField
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val ROOT = "root"
private const val NO_ACCESS = "No se pudo entrar en la cuenta. Revisa tu conexión."

/**
 * `GoogleDriveFolderPicker`: las carpetas de «Mi unidad» de una cuenta. La lista se guarda mientras
 * la pantalla de la cuenta siga abierta. Los fallos se dicen dentro: el diálogo taparía un aviso.
 *
 * [authenticate] comprueba la cuenta (y actualiza su estado) y devuelve el token, o null.
 */
class FolderPicker(
    private val app: AppState,
    private val accountId: String,
    private val scope: CoroutineScope,
    private val authenticate: suspend () -> String?,
    /** El nombre de la carpeta elegida, o null si se eliminó la que se usaba. */
    private val onFolderChange: (name: String?) -> Unit,
) {
    private enum class Mode { PICK, CREATE, DELETE }

    private var folders by mutableStateOf<List<DriveFile>?>(null)
    private var open by mutableStateOf(false)
    private var mode by mutableStateOf(Mode.PICK)
    private var loading by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var marked by mutableStateOf(emptySet<String>())
    private var selected by mutableStateOf<DriveFile?>(null)
    /** La carpeta que la cuenta usa ahora. */
    private var inUse by mutableStateOf<String?>(null)
    private var error by mutableStateOf<String?>(null)
    private var newName by mutableStateOf("")
    private var choosing: Job? = null
    private val loadLock = Mutex()

    private fun account(): DriveAccount? = app.container.driveAccounts.list().firstOrNull { it.id == accountId }

    private suspend fun token(account: DriveAccount): String? = withContext(Dispatchers.IO) {
        freshToken(account, app.container.driveAccounts, app.container.driveApi)
    }

    /** Llena la lista en segundo plano para que el diálogo abra al momento. */
    fun prefetch() {
        scope.launch { load(interactive = false) }
    }

    fun open() {
        inUse = account()?.folderId
        selected = folders?.firstOrNull { it.id == inUse }
        show(Mode.PICK)
        open = true
        if (folders == null) reload()
    }

    private fun close() {
        // Cancelar es cancelar: que no cambie la carpeta con el diálogo ya cerrado.
        choosing?.cancel()
        open = false
    }

    private fun show(next: Mode) {
        mode = next
        marked = emptySet()
        newName = ""
        error = null
    }

    private fun reload() {
        loading = true
        scope.launch {
            load(interactive = true)
            if (selected == null) selected = folders?.firstOrNull { it.id == inUse }
            loading = false
        }
    }

    /** Si falla, [folders] se queda en null y el diálogo ofrece reintentar. */
    private suspend fun load(interactive: Boolean) = loadLock.withLock {
        if (folders != null) return@withLock
        val account = account() ?: return@withLock
        val token = (if (interactive) authenticate() else token(account)) ?: return@withLock
        folders = try {
            withContext(Dispatchers.IO) { app.container.driveApi.listFolders(token, ROOT) }
        } catch (_: DriveException) {
            null
        }
    }

    /** Una petición cada vez, con su fallo a la vista. */
    private fun work(what: String, block: suspend (token: String) -> Unit): Job? {
        if (busy) return null
        val account = account() ?: return null
        busy = true
        error = null
        return scope.launch {
            try {
                val token = token(account)
                if (token == null) error = NO_ACCESS else block(token)
            } catch (failure: DriveException) {
                error = if (failure.status == null) "$what. Revisa tu conexión." else "$what (${failure.describe()})"
            } finally {
                busy = false
            }
        }
    }

    private fun deleteMarked() {
        val ids = marked
        work("No se pudo eliminar") { token ->
            // De una en una: si falla a medias, la lista ya no enseña las que sí se eliminaron.
            for (id in ids) {
                withContext(Dispatchers.IO) { app.container.driveApi.trash(token, id) }
                folders = folders?.filterNot { it.id == id }
                marked = marked - id
                if (selected?.id == id) selected = null
                if (inUse == id) {
                    app.container.driveAccounts.setFolder(accountId, null, null)
                    inUse = null
                    onFolderChange(null)
                }
            }
            if (mode == Mode.DELETE) show(Mode.PICK)
        }
    }

    private fun useSelected() {
        val chosen = selected ?: return
        val name = chosen.name.orEmpty()
        choosing = work("No se pudo comprobar la carpeta") { token ->
            val folder = try {
                withContext(Dispatchers.IO) { app.container.driveApi.folder(token, chosen.id) }
            } catch (failure: DriveException) {
                if (failure.status != 404) throw failure
                null
            }
            if (folder == null || folder.trashed || folder.mimeType != FOLDER_MIME) {
                // Desapareció después de listarla: se dice y se vuelve a listar.
                error = "La carpeta «$name» ya no existe. Elige otra."
                selected = null
                folders = null
                reload()
            } else {
                app.container.driveAccounts.setFolder(accountId, chosen.id, name)
                open = false
                onFolderChange(name)
            }
        }
    }

    private fun create() {
        val name = newName.trim()
        if (name.isEmpty()) return
        work("No se pudo crear la carpeta") { token ->
            val id = withContext(Dispatchers.IO) { app.container.driveApi.createFolder(token, name, ROOT) }
            val folder = DriveFile(id, name)
            folders = folders.orEmpty() + folder
            selected = folder
            if (mode == Mode.CREATE) show(Mode.PICK)
        }
    }

    @Composable
    fun Dialogs() {
        if (!open) return
        DiezDialog(
            "",
            { if (mode == Mode.PICK) close() else show(Mode.PICK) },
            // Un toque fuera no debe tirar el nombre a medio escribir.
            modal = mode == Mode.CREATE,
            contentPadding = DialogOptionPadding,
            actions = { Actions() },
            header = { Header() },
        ) {
            // El mismo ancho en los tres pasos: el diálogo lo recorta si la pantalla es más estrecha.
            Column(Modifier.width(360.dp).animateContentSize()) {
                error?.let { ErrorNote(it) }
                if (mode == Mode.CREATE) NameField() else FolderList()
            }
        }
    }

    @Composable
    private fun Actions() {
        when (mode) {
            Mode.PICK -> {
                DialogCancelButton("Cancelar", ::close)
                val current = selected != null && selected?.id == inUse
                DialogPrimaryButton(
                    when {
                        busy -> "Comprobando…"
                        current -> "En uso"
                        else -> "Usar carpeta"
                    },
                    ::useSelected,
                    enabled = !busy && selected != null && !current,
                )
            }
            Mode.CREATE -> {
                DialogCancelButton("Volver") { show(Mode.PICK) }
                DialogPrimaryButton(
                    if (busy) "Creando…" else "Crear",
                    ::create,
                    enabled = !busy && newName.isNotBlank(),
                )
            }
            Mode.DELETE -> {
                DialogCancelButton("Volver") { show(Mode.PICK) }
                DialogPrimaryButton(
                    when {
                        busy -> "Eliminando…"
                        marked.isEmpty() -> "Eliminar"
                        else -> "Eliminar ${marked.size}"
                    },
                    ::deleteMarked,
                    destructive = true,
                    enabled = !busy && marked.isNotEmpty(),
                )
            }
        }
    }

    @Composable
    private fun Header() {
        val colors = Diez.colors
        val (title, subtitle) = when (mode) {
            Mode.PICK -> "Carpeta de respaldo" to "Elige en qué carpeta de tu Drive se guardan las copias"
            Mode.CREATE -> "Nueva carpeta" to "Se creará en «Mi unidad», en tu Google Drive"
            Mode.DELETE -> "Eliminar carpetas" to "Irán a la papelera de Drive con las copias que tengan dentro"
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(title, color = colors.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = colors.onSurfaceVariant, fontSize = 13.sp)
            }
            if (mode == Mode.PICK && !folders.isNullOrEmpty()) {
                DiezIconButton(
                    Icons.Outlined.DeleteOutline,
                    "Eliminar carpetas",
                    { show(Mode.DELETE) },
                    tint = colors.error,
                    size = 40.dp,
                    iconSize = 22.dp,
                    enabled = !busy,
                )
            }
        }
    }

    @Composable
    private fun FolderList() {
        val colors = Diez.colors
        val list = folders
        when {
            loading -> LoadingRows()
            list == null -> Column(
                Modifier.fillMaxWidth().padding(vertical = 20.dp),
                Arrangement.spacedBy(14.dp),
                Alignment.CenterHorizontally,
            ) {
                Text(
                    "No se pudieron leer tus carpetas. Revisa tu conexión.",
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                RetryButton(onClick = ::reload)
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (list.isEmpty()) {
                    Text(
                        "DiezApp solo ve las carpetas que crea ella. Crea la primera para empezar.",
                        Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        color = colors.onSurfaceVariant,
                    )
                }
                list.forEach { FolderRow(it) }
                if (mode == Mode.PICK) {
                    Box(Modifier.clip(RowShape)) {
                        TintedCell(Icons.Filled.Add, "Nueva carpeta", colors.primary) { show(Mode.CREATE) }
                    }
                }
            }
        }
    }

    /** Al elegir se marca una; al eliminar, las que se quiera y en rojo. */
    @Composable
    private fun FolderRow(folder: DriveFile) {
        val colors = Diez.colors
        val deleting = mode == Mode.DELETE
        val checked = if (deleting) folder.id in marked else selected?.id == folder.id
        val tone = if (deleting) colors.error else colors.primary
        val background by animateColorAsState(tone.copy(alpha = if (checked) 0.14f else 0f), label = "folder")
        val click = if (deleting) {
            Modifier.toggleable(checked, enabled = !busy, role = Role.Checkbox) {
                marked = if (it) marked + folder.id else marked - folder.id
            }
        } else {
            Modifier.selectable(checked, enabled = !busy, role = Role.RadioButton) {
                error = null
                selected = folder
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RowShape).background(background).then(click)
                .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp),
            Arrangement.spacedBy(14.dp),
            Alignment.CenterVertically,
        ) {
            Icon(
                if (checked) Icons.Filled.Folder else Icons.Outlined.Folder,
                null,
                Modifier.size(22.dp),
                tint = if (checked) tone else colors.onSurfaceVariant,
            )
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(
                    folder.name.orEmpty(),
                    color = colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (folder.id == inUse) Text("En uso ahora", color = colors.onSurfaceVariant, fontSize = 12.sp)
            }
            Icon(
                when {
                    deleting && checked -> Icons.Rounded.CheckBox
                    deleting -> Icons.Rounded.CheckBoxOutlineBlank
                    checked -> Icons.Rounded.RadioButtonChecked
                    else -> Icons.Rounded.RadioButtonUnchecked
                },
                null,
                Modifier.size(22.dp),
                tint = if (checked) tone else colors.onSurfaceVariant,
            )
        }
    }

    @Composable
    private fun NameField() {
        val colors = Diez.colors
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        DiezTextField(
            newName,
            { newName = it },
            "Nombre de la carpeta",
            colors.inputBorder,
            colors.inputFocused,
            Modifier.padding(horizontal = 4.dp, vertical = 8.dp).fillMaxWidth().focusRequester(focus),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { create() }),
        )
    }
}

private val RowShape = RoundedCornerShape(12.dp)

@Composable
private fun LoadingRows() {
    Column(Modifier.semantics { contentDescription = "Cargando carpetas" }) {
        listOf(150, 110).forEach { width ->
            Row(
                Modifier.height(60.dp).padding(horizontal = 18.dp),
                Arrangement.spacedBy(14.dp),
                Alignment.CenterVertically,
            ) {
                Placeholder(22, 22, radius = 6)
                Placeholder(width, 12)
            }
        }
    }
}

@Composable
private fun ErrorNote(text: String) {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth().clip(RowShape).background(colors.errorBg)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = colors.error)
        Text(text, color = colors.error, fontSize = 13.sp)
    }
    Spacer(Modifier.height(8.dp))
}
