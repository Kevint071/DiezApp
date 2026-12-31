package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.parseDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.net.URLEncoder
import java.time.Duration
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

const val MAX_DRIVE_ACCOUNTS = 2
const val MIN_BACKUP_INTERVAL = 8 * 3600
private val RETRY_DELAYS = listOf(0, 5, 30)

/** `RefreshAccessToken`: el token guardado si aún vale; si no, uno nuevo. */
fun freshToken(account: DriveAccount, accounts: DriveAccountRepository, api: DriveApi): String? {
    val expiry = parseDateTime(account.tokenExpiryAt)
    if (expiry != null && OffsetDateTime.now() < expiry) return account.accessToken
    if (account.refreshToken.isEmpty()) return account.accessToken.ifEmpty { null }
    val token = api.refresh(account.refreshToken) ?: return null
    accounts.updateTokens(account.id, token.value, account.refreshToken, token.expiresIn)
    return token.value
}

// ── Vinculación ───────────────────────────────────────

/** El OAuth de Google por el backend: abre el navegador y recibe el enlace de vuelta. */
class DriveLink(
    private val count: () -> Int,
    private val add: (email: String, accessToken: String, refreshToken: String, expiresIn: Int) -> Unit,
    private val newState: () -> String = { UUID.randomUUID().toString().replace("-", "") },
) {
    // Solo en memoria, como la sesión de Flet.
    private var pendingState: String? = null
    private var done = false

    /** La dirección que hay que abrir, o null si ya no caben más cuentas. */
    fun start(): String? {
        if (count() >= MAX_DRIVE_ACCOUNTS) return null
        val state = newState()
        pendingState = state
        done = false
        return "$BACKEND_URL/api/auth/login?app_state=${URLEncoder.encode(state, "UTF-8")}"
    }

    /** Los parámetros del enlace de vuelta; devuelve el aviso que se muestra. */
    fun complete(params: Map<String, String>): String {
        if (done) return "La vinculación ya fue procesada"
        // Cualquier app puede abrir el enlace: solo vale la respuesta a lo que se pidió desde aquí.
        if (pendingState == null || params["app_state"] != pendingState) {
            pendingState = null
            return "No se pudo completar la vinculación"
        }
        if (!params["error"].isNullOrEmpty()) {
            pendingState = null
            return "Vinculación cancelada"
        }
        val accessToken = params["access_token"]
        val email = params["email"]
        if (accessToken.isNullOrEmpty() || email.isNullOrEmpty()) return "El callback no recibió los datos de Google"
        if (count() >= MAX_DRIVE_ACCOUNTS) return "Ya hay $MAX_DRIVE_ACCOUNTS cuentas vinculadas"
        add(email, accessToken, params["refresh_token"].orEmpty(), params["expires_in"]?.toIntOrNull() ?: 3600)
        pendingState = null
        done = true
        return "Cuenta $email vinculada"
    }
}

/**
 * La carpeta por defecto: la que tiene la copia más reciente o, si todas están vacías, la última creada.
 * Con el permiso `drive.file`, Drive solo enseña lo que creó esta app, también en instalaciones anteriores.
 */
fun defaultFolder(api: DriveApi, token: String): DriveFile? =
    api.listFolders(token, "root")
        .map { folder -> folder to api.listBackups(token, folder.id).firstOrNull() }
        // Las fechas de Drive van todas en UTC y con el mismo formato: se ordenan como texto.
        .maxWithOrNull(compareBy({ (_, copy) -> copy?.modifiedTime }, { (folder, _) -> folder.createdTime }))
        ?.first

/** Pone la carpeta por defecto a una cuenta que aún no tiene; devuelve su nombre, o null si no la hay. */
fun useDefaultFolder(account: DriveAccount, accounts: DriveAccountRepository, api: DriveApi): String? {
    val folder = try {
        freshToken(account, accounts, api)?.let { defaultFolder(api, it) }
    } catch (_: DriveException) {
        // Sin conexión: se elige a mano, como siempre.
        null
    } ?: return null
    // Si mientras tanto se eligió otra, manda esa.
    if (accounts.list().none { it.id == account.id && it.folderId.isNullOrEmpty() }) return null
    accounts.setFolder(account.id, folder.id, folder.name)
    return folder.name
}

// ── Copias ────────────────────────────────────────────

enum class BackupStatus(val stored: String) {
    SUCCESS("success"), PARTIAL("partial"), FAILED("failed"), SKIPPED("skipped")
}

/** [full]: los correos de las cuentas en las que no cabía. */
class BackupSummary(val status: BackupStatus, val message: String? = null, val full: List<String> = emptyList())

/** Por dónde va una copia; [total] es 0 mientras no se está subiendo. */
class BackupProgress(val message: String, val sent: Int = 0, val total: Int = 0) {
    val fraction: Float? get() = if (total > 0) sent.toFloat() / total else null
}

private const val CONNECTING = "Conectando con Google Drive…"

/** Lo que va del mismo archivo a varias cuentas: la suma, con el mensaje de la más atrasada. */
private fun List<BackupProgress>.combined(): BackupProgress? {
    val slowest = minByOrNull { it.sent } ?: return null
    return BackupProgress(slowest.message, sumOf { it.sent }, maxOf { it.total } * size)
}

private class UploadResult(val email: String, val error: String?, val noSpace: Boolean = false)

/** `GoogleDriveBackupService`: una foto de la base a cada cuenta con carpeta. */
class BackupRunner(
    private val listAccounts: () -> List<DriveAccount>,
    private val snapshot: () -> File,
    private val token: (DriveAccount) -> String?,
    private val upload: (token: String, folderId: String, file: File, onSent: (sent: Int, total: Int) -> Unit) -> Unit,
    private val writeHistory: (OffsetDateTime, OffsetDateTime, String, JsonArray) -> Unit,
    private val saveSuccessAt: (OffsetDateTime) -> Unit,
    private val sleep: suspend (seconds: Int) -> Unit = { delay(it * 1000L) },
) {
    // Nunca dos a la vez.
    private val turn = Mutex()
    private val manualRunning = AtomicBoolean(false)

    /**
     * Sin [accountIds] es la automática, que cede el turno; la manual espera a que acabe la automática.
     * [onProgress] recibe el avance de todas las cuentas juntas.
     */
    suspend fun run(accountIds: Set<String>? = null, onProgress: (BackupProgress) -> Unit = {}): BackupSummary {
        val busy = BackupSummary(BackupStatus.SKIPPED, "Ya hay una copia de seguridad en curso")
        if (accountIds == null) {
            if (!turn.tryLock()) return busy
            return try { backup(null, onProgress) } finally { turn.unlock() }
        }
        if (!manualRunning.compareAndSet(false, true)) return busy
        return try {
            if (turn.isLocked) onProgress(BackupProgress("Esperando a la copia automática…"))
            turn.withLock { backup(accountIds, onProgress) }
        } finally {
            manualRunning.set(false)
        }
    }

    private suspend fun backup(accountIds: Set<String>?, onProgress: (BackupProgress) -> Unit): BackupSummary {
        val accounts = listAccounts().filter {
            !it.folderId.isNullOrEmpty() && (accountIds == null || it.id in accountIds)
        }
        if (accounts.isEmpty()) return BackupSummary(BackupStatus.SKIPPED, "No hay cuentas configuradas")
        val startedAt = OffsetDateTime.now()
        onProgress(BackupProgress("Preparando la copia…"))
        val file = snapshot()
        val steps = accounts.mapTo(mutableListOf<BackupProgress?>()) { BackupProgress(CONNECTING) }
        fun report(index: Int, step: BackupProgress?) = synchronized(steps) {
            steps[index] = step
            steps.filterNotNull().combined()?.let(onProgress)
        }
        val results = try {
            coroutineScope {
                accounts.mapIndexed { index, account ->
                    async {
                        uploadWithRetry(account, file) { report(index, it) }.also {
                            // La que falla del todo deja de contar, o la suma no llegaría al final.
                            if (it.error != null) report(index, null)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            file.delete()
        }
        val ok = results.count { it.error == null }
        val status = when (ok) {
            results.size -> BackupStatus.SUCCESS
            0 -> BackupStatus.FAILED
            else -> BackupStatus.PARTIAL
        }
        val finishedAt = OffsetDateTime.now()
        if (status != BackupStatus.FAILED) saveSuccessAt(finishedAt)
        val details = buildJsonArray {
            results.forEach { result ->
                add(
                    buildJsonObject {
                        put("email", result.email)
                        put("ok", result.error == null)
                        result.error?.let { put("error", it) }
                    },
                )
            }
        }
        writeHistory(startedAt, finishedAt, status.stored, details)
        return BackupSummary(status, full = results.filter { it.noSpace }.map { it.email })
    }

    private suspend fun uploadWithRetry(
        account: DriveAccount,
        file: File,
        onProgress: (BackupProgress) -> Unit,
    ): UploadResult {
        var lastError = "Error desconocido"
        for (seconds in RETRY_DELAYS) {
            if (seconds > 0) {
                onProgress(BackupProgress("Falló. Reintentando en $seconds s…"))
                sleep(seconds)
            }
            try {
                onProgress(BackupProgress(CONNECTING))
                val access = token(account)
                if (access == null) {
                    lastError = "No se pudo renovar el token de acceso"
                    continue
                }
                upload(access, account.folderId!!, file) { sent, total ->
                    val message = if (sent < total) "Subiendo a Google Drive…" else "Confirmando la copia…"
                    onProgress(BackupProgress(message, sent, total))
                }
                return UploadResult(account.email, null)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Cualquier fallo de subida se reintenta.
                lastError = (error as? DriveException)?.describe() ?: error.message.orEmpty()
                // Menos la falta de espacio, que no se arregla esperando.
                if (error is DriveException && error.noSpace) return UploadResult(account.email, lastError, true)
            }
        }
        return UploadResult(account.email, lastError)
    }
}

// ── Programador ───────────────────────────────────────

/** Segundos que faltan para la siguiente copia; 0 o menos si ya toca. */
fun secondsUntilBackup(interval: Int, last: OffsetDateTime?, now: OffsetDateTime = OffsetDateTime.now()): Long {
    if (last == null) return 0
    return interval - Duration.between(last, now).seconds
}

// ── Validación de una cuenta ──────────────────────────

enum class AccountStatus { VALID, NO_FOLDER, UNAUTHENTICATED, UNAVAILABLE, FOLDER_UNAVAILABLE }

class AccountCheck(val status: AccountStatus, val folderName: String? = null, val storage: DriveStorage? = null)

/** `ValidateDriveAccount`: el token sirve para esa cuenta y la carpeta sigue ahí. */
fun checkAccount(api: DriveApi, token: String, email: String, folderId: String?): AccountCheck {
    val about = try {
        api.about(token)
    } catch (error: DriveException) {
        val rejected = error.status == 401 || error.status == 403
        return AccountCheck(if (rejected) AccountStatus.UNAUTHENTICATED else AccountStatus.UNAVAILABLE)
    }
    if (!about.email.equals(email, ignoreCase = true)) return AccountCheck(AccountStatus.UNAUTHENTICATED)
    val noFolder = AccountCheck(AccountStatus.NO_FOLDER, storage = about.storage)
    if (folderId.isNullOrEmpty()) return noFolder
    val folder = try {
        api.folder(token, folderId)
    } catch (error: DriveException) {
        return if (error.status == 404) noFolder else AccountCheck(AccountStatus.FOLDER_UNAVAILABLE)
    }
    if (folder.trashed || folder.mimeType != FOLDER_MIME || folder.name.isNullOrEmpty()) return noFolder
    return AccountCheck(AccountStatus.VALID, folder.name, about.storage)
}
