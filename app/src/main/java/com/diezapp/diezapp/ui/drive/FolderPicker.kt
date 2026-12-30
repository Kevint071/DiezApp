package com.diezapp.diezapp.ui.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.DriveException
import com.diezapp.diezapp.data.DriveFile
import com.diezapp.diezapp.data.FOLDER_MIME
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.kit.DialogCancelButton
import com.diezapp.diezapp.ui.kit.DialogPrimaryButton
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezDialog
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.DiezTextField
import com.diezapp.diezapp.ui.kit.ToastKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val ROOT = "root"

/**
 * `GoogleDriveFolderPicker`: las carpetas de «Mi unidad» de una cuenta. La lista se guarda mientras
 * la pantalla de la cuenta siga abierta.
 *
 * [authenticate] comprueba la cuenta (y actualiza su estado) y devuelve el token, o null.
 */
class FolderPicker(
    private val app: AppState,
    private val accountId: String,
    private val scope: CoroutineScope,
    private val authenticate: suspend () -> String?,
    private val onPicked: (name: String) -> Unit,
) {
    private var folders by mutableStateOf<List<DriveFile>?>(null)
    private var open by mutableStateOf(false)
    private var creating by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var deleting by mutableStateOf(false)
    private var marked by mutableStateOf(emptySet<String>())
    private var selected by mutableStateOf<DriveFile?>(null)
    private var error by mutableStateOf<String?>(null)
    private var newName by mutableStateOf("")
    private var working = false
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
        deleting = false
        marked = emptySet()
        busy = false
        selected = null
        error = null
        open = true
        if (folders == null) {
            loading = true
            scope.launch {
                load(interactive = true)
                loading = false
            }
        }
    }

    private suspend fun load(interactive: Boolean) = loadLock.withLock {
        if (folders != null) return@withLock
        val account = account() ?: return@withLock
        // Precargando no se avisa: la pantalla de la cuenta ya dice su estado.
        val token = if (interactive) authenticate() else token(account)
        if (token == null) return@withLock
        try {
            folders = withContext(Dispatchers.IO) { app.container.driveApi.listFolders(token, ROOT) }
        } catch (failure: DriveException) {
            if (interactive) show(failure)
        }
    }

    private fun show(failure: DriveException) {
        if (failure.status != null) {
            app.showToast("Drive ${failure.status} (${failure.reason})", ToastKind.Error, failure.message)
        } else {
            app.showToast(failure.message.orEmpty(), ToastKind.Error)
        }
    }

    private fun authenticationFailed() = app.showToast("No se pudo autenticar la cuenta", ToastKind.Error)

    private fun toggle(folder: DriveFile) {
        error = null
        selected = folder.takeUnless { selected?.id == folder.id }
    }

    private fun stopDeleting() {
        deleting = false
        marked = emptySet()
    }

    private fun deleteMarked() {
        val ids = marked
        if (ids.isEmpty()) {
            app.showToast("Selecciona al menos una carpeta", ToastKind.Warning)
            return
        }
        val account = account() ?: return
        scope.launch {
            val token = token(account) ?: return@launch authenticationFailed()
            try {
                withContext(Dispatchers.IO) { ids.forEach { app.container.driveApi.trash(token, it) } }
            } catch (failure: DriveException) {
                show(failure)
                return@launch
            }
            if (account.folderId in ids) app.container.driveAccounts.setFolder(account.id, null, null)
            folders = folders?.filterNot { it.id in ids }
            if (selected?.id in ids) selected = null
            stopDeleting()
            app.showToast("Carpetas eliminadas", ToastKind.Success)
        }
    }

    private fun useSelected() {
        val chosen = selected ?: return
        val name = chosen.name.orEmpty()
        val account = account() ?: return
        busy = true
        scope.launch {
            val token = token(account)
            if (token == null) {
                busy = false
                return@launch authenticationFailed()
            }
            val folder = try {
                withContext(Dispatchers.IO) { app.container.driveApi.folder(token, chosen.id) }
            } catch (failure: DriveException) {
                if (failure.status == 404) {
                    reject(name)
                } else {
                    busy = false
                    error = failure.message
                }
                return@launch
            }
            if (folder.trashed || folder.mimeType != FOLDER_MIME) return@launch reject(name)
            busy = false
            app.container.driveAccounts.setFolder(accountId, chosen.id, name)
            open = false
            onPicked(name)
        }
    }

    /** La carpeta desapareció después de listarla: se dice y se vuelve a listar. */
    private suspend fun reject(name: String) {
        error = "No se puede usar la carpeta «$name» porque ya no existe."
        selected = null
        folders = null
        loading = true
        load(interactive = true)
        busy = false
        loading = false
    }

    private fun create() {
        if (working) return
        val account = account()
        val name = newName.trim()
        if (account == null || name.isEmpty()) {
            app.showToast("Escribe un nombre para la carpeta", ToastKind.Warning)
            return
        }
        working = true
        scope.launch {
            try {
                val token = token(account) ?: return@launch authenticationFailed()
                val id = try {
                    withContext(Dispatchers.IO) { app.container.driveApi.createFolder(token, name, ROOT) }
                } catch (failure: DriveException) {
                    show(failure)
                    return@launch
                }
                val folder = DriveFile(id, name)
                folders = folders.orEmpty() + folder
                toggle(folder)
                newName = ""
                creating = false
            } finally {
                working = false
            }
        }
    }

    @Composable
    fun Dialogs() {
        if (!open) return
        DiezDialog(
            "Seleccionar carpeta",
            { open = false },
            actions = {
                DialogCancelButton("Cancelar") { open = false }
                DialogPrimaryButton("Usar carpeta", ::useSelected, enabled = !busy && selected != null)
            },
            header = { Header() },
        ) { Body() }
        if (creating) CreateDialog()
    }

    @Composable
    private fun Header() {
        val colors = Diez.colors
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Text("Seleccionar carpeta", color = colors.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Elige dónde guardar tus respaldos", color = colors.onSurfaceVariant, fontSize = 12.sp)
                Text("Mi unidad", color = colors.onSurfaceVariant, fontSize = 13.sp)
            }
            if (deleting) {
                DiezIconButton(Icons.Filled.Close, "Cancelar eliminación", ::stopDeleting)
                DiezIconButton(Icons.Filled.Check, "Eliminar seleccionadas", ::deleteMarked, tint = colors.primary)
            } else {
                DiezIconButton(
                    Icons.Filled.Add,
                    "Crear carpeta",
                    {
                        newName = ""
                        creating = true
                    },
                    tint = colors.primary,
                )
                DiezIconButton(Icons.Outlined.DeleteOutline, "Eliminar carpetas", { deleting = true }, tint = DangerRed)
            }
        }
    }

    @Composable
    private fun Body() {
        val colors = Diez.colors
        if (loading) {
            Row(Modifier.fillMaxWidth(), Arrangement.End) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
            }
            Spacer(Modifier.height(10.dp))
        }
        error?.let {
            Text(
                it,
                Modifier.fillMaxWidth()
                    .background(DangerBackground, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                color = DangerRed,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(10.dp))
        }
        Column(Modifier.fillMaxWidth().height(260.dp).verticalScroll(rememberScrollState())) {
            val list = folders ?: return@Column
            if (list.isEmpty()) {
                Text("No hay subcarpetas", Modifier.padding(vertical = 16.dp), color = colors.onSurfaceVariant)
            }
            for (folder in list) {
                val checked = folder.id in marked
                val mark = { marked = if (checked) marked - folder.id else marked + folder.id }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable { if (deleting) mark() else toggle(folder) }
                        .padding(start = 16.dp, end = 24.dp),
                    Arrangement.spacedBy(16.dp),
                    Alignment.CenterVertically,
                ) {
                    if (deleting) {
                        Checkbox(checked, { mark() })
                    } else {
                        Icon(Icons.Outlined.Folder, null, tint = colors.primary)
                    }
                    Text(folder.name.orEmpty(), Modifier.weight(1f), fontSize = 16.sp)
                    if (!deleting && selected?.id == folder.id) {
                        Icon(Icons.Filled.CheckCircle, "Seleccionada", Modifier.size(22.dp), tint = colors.primary)
                    }
                }
            }
        }
    }

    @Composable
    private fun CreateDialog() {
        val colors = Diez.colors
        DiezDialog(
            "Nueva carpeta",
            { creating = false },
            modal = true,
            actions = {
                DialogCancelButton("Cancelar") { creating = false }
                DialogPrimaryButton("Crear", ::create)
            },
        ) {
            DiezTextField(
                newName,
                { newName = it },
                "Nombre de la carpeta",
                colors.inputBorder,
                colors.inputFocused,
                Modifier.fillMaxWidth(),
                keyboardActions = KeyboardActions(onDone = { create() }),
            )
        }
    }
}
