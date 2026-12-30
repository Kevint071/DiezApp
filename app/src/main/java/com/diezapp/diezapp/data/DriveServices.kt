package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.parseDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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

// ── Copias ────────────────────────────────────────────

enum class BackupStatus(val stored: String) {
    SUCCESS("success"), PARTIAL("partial"), FAILED("failed"), SKIPPED("skipped")
}

class BackupSummary(val status: BackupStatus, val message: String? = null)

private class UploadResult(val email: String, val error: String?)

/** `GoogleDriveBackupService`: una foto de la base a cada cuenta con carpeta. */
class BackupRunner(
    private val listAccounts: () -> List<DriveAccount>,
    private val snapshot: () -> File,
    private val token: (DriveAccount) -> String?,
    private val upload: (token: String, folderId: String, file: File) -> Unit,
    private val writeHistory: (OffsetDateTime, OffsetDateTime, String, JsonArray) -> Unit,
    private val saveSuccessAt: (OffsetDateTime) -> Unit,
    private val sleep: suspend (seconds: Int) -> Unit = { delay(it * 1000L) },
) {
    private val running = AtomicBoolean(false)

    suspend fun run(accountIds: Set<String>? = null): BackupSummary {
        // Nunca dos a la vez.
        if (!running.compareAndSet(false, true)) {
            return BackupSummary(BackupStatus.SKIPPED, "Ya hay una copia de seguridad en curso")
        }
        try {
            val accounts = listAccounts().filter {
                !it.folderId.isNullOrEmpty() && (accountIds == null || it.id in accountIds)
            }
            if (accounts.isEmpty()) return BackupSummary(BackupStatus.SKIPPED, "No hay cuentas configuradas")
            val startedAt = OffsetDateTime.now()
            val file = snapshot()
            val results = try {
                coroutineScope { accounts.map { async { uploadWithRetry(it, file) } }.awaitAll() }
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
            return BackupSummary(status)
        } finally {
            running.set(false)
        }
    }

    private suspend fun uploadWithRetry(account: DriveAccount, file: File): UploadResult {
        var lastError = "Error desconocido"
        for (seconds in RETRY_DELAYS) {
            if (seconds > 0) sleep(seconds)
            try {
                val access = token(account)
                if (access == null) {
                    lastError = "No se pudo renovar el token de acceso"
                    continue
                }
                upload(access, account.folderId!!, file)
                return UploadResult(account.email, null)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Cualquier fallo de subida se reintenta.
                lastError = (error as? DriveException)?.describe() ?: error.message.orEmpty()
            }
        }
        return UploadResult(account.email, lastError)
    }
}

// ── Programador ───────────────────────────────────────

/** Segundos que faltan para la siguiente copia; null si no está programada. */
fun secondsUntilBackup(interval: Int?, last: OffsetDateTime?, now: OffsetDateTime = OffsetDateTime.now()): Long? {
    if (interval == null) return null
    if (last == null) return 0
    return interval - Duration.between(last, now).seconds
}

/** Mientras la app viva: a los 5 s de arrancar si toca, y luego se revisa cada 60 s como mucho. */
suspend fun backupLoop(
    remaining: () -> Long?,
    backup: suspend () -> Unit,
    sleep: suspend (seconds: Long) -> Unit = { delay(it * 1000) },
) {
    suspend fun backupIfDue() {
        try {
            if ((remaining() ?: return) <= 0) backup()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Un fallo no puede tumbar la app ni parar las copias siguientes.
        }
    }
    sleep(5)
    while (true) {
        backupIfDue()
        val wait = runCatching { remaining() }.getOrNull()
        sleep(if (wait == null) 60 else wait.coerceIn(1, 60))
    }
}

// ── Validación de una cuenta ──────────────────────────

enum class AccountStatus { VALID, NO_FOLDER, UNAUTHENTICATED, UNAVAILABLE, FOLDER_UNAVAILABLE }

class AccountCheck(val status: AccountStatus, val folderName: String? = null)

/** `ValidateDriveAccount`: el token sirve para esa cuenta y la carpeta sigue ahí. */
fun checkAccount(api: DriveApi, token: String, email: String, folderId: String?): AccountCheck {
    val actual = try {
        api.email(token)
    } catch (error: DriveException) {
        val rejected = error.status == 401 || error.status == 403
        return AccountCheck(if (rejected) AccountStatus.UNAUTHENTICATED else AccountStatus.UNAVAILABLE)
    }
    if (!actual.equals(email, ignoreCase = true)) return AccountCheck(AccountStatus.UNAUTHENTICATED)
    if (folderId.isNullOrEmpty()) return AccountCheck(AccountStatus.NO_FOLDER)
    val folder = try {
        api.folder(token, folderId)
    } catch (error: DriveException) {
        return AccountCheck(if (error.status == 404) AccountStatus.NO_FOLDER else AccountStatus.FOLDER_UNAVAILABLE)
    }
    if (folder.trashed || folder.mimeType != FOLDER_MIME || folder.name.isNullOrEmpty()) {
        return AccountCheck(AccountStatus.NO_FOLDER)
    }
    return AccountCheck(AccountStatus.VALID, folder.name)
}
