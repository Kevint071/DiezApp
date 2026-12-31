package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.parseJsonOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/*
 * La API de Drive v3 y el backend de OAuth, con `HttpURLConnection`. Los tokens van en cabeceras
 * y cuerpos: nada de aquí se escribe en el log.
 */

const val BACKEND_URL = "https://diezapp-api.vercel.app"
private const val FILES = "https://www.googleapis.com/drive/v3/files"
private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
private const val ABOUT = "https://www.googleapis.com/drive/v3/about"
const val FOLDER_MIME = "application/vnd.google-apps.folder"
private const val BOUNDARY = "diezapp_backup_boundary"
private const val TIMEOUT = 20
private const val TRANSFER_TIMEOUT = 60
private const val CHUNK = 64 * 1024
private val watchdog = Executors.newSingleThreadScheduledExecutor { Thread(it).apply { isDaemon = true } }

class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val timeoutSeconds: Int = TIMEOUT,
    /** Los bytes enviados hasta el momento, según salen. */
    val onSent: (Int) -> Unit = {},
    /** Si va, se envían [body], este archivo y [tail]; el archivo se lee por trozos. */
    val file: File? = null,
    val tail: ByteArray = ByteArray(0),
    /** Si va y la respuesta es buena, el cuerpo se guarda aquí y no en memoria. */
    val destination: File? = null,
) {
    val length: Long get() = (body?.size ?: 0) + (file?.length() ?: 0) + tail.size

    fun open(): InputStream {
        val head = (body ?: ByteArray(0)).inputStream()
        val file = file ?: return head
        return SequenceInputStream(Collections.enumeration(listOf(head, file.inputStream(), tail.inputStream())))
    }
}

class HttpResponse(val status: Int, val body: ByteArray) {
    val ok get() = status in 200..299
}

/** Bloquea; lanza [IOException] si no hay respuesta. */
typealias HttpSend = (HttpRequest) -> HttpResponse

fun httpSend(request: HttpRequest): HttpResponse {
    val connection = URL(request.url).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = request.method
        connection.connectTimeout = request.timeoutSeconds * 1000
        connection.readTimeout = request.timeoutSeconds * 1000
        // Una redirección no puede llevarse el token a otro sitio.
        connection.instanceFollowRedirects = false
        request.headers.forEach(connection::setRequestProperty)
        if (request.body != null) {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(request.length)
            connection.send(request)
        }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        val destination = request.destination?.takeIf { status in 200..299 }
        if (destination != null) {
            stream.use { it.saveTo(destination) }
            return HttpResponse(status, ByteArray(0))
        }
        return HttpResponse(status, stream?.use { it.readBytes() } ?: ByteArray(0))
    } finally {
        connection.disconnect()
    }
}

/** Un fallo al escribir (no queda espacio) no es un fallo de la red, y se dice aparte. */
private fun InputStream.saveTo(file: File) {
    fun <T> writing(block: () -> T): T = try {
        block()
    } catch (_: IOException) {
        throw DriveException("No se pudo guardar la copia en este dispositivo")
    }
    writing { file.outputStream() }.use { output ->
        val chunk = ByteArray(CHUNK)
        while (true) {
            val size = read(chunk)
            if (size < 0) break
            writing { output.write(chunk, 0, size) }
        }
    }
}

/**
 * `HttpURLConnection` no limita el tiempo de envío: si la red se corta a medias, se queda colgado
 * para siempre. Si un trozo no avanza en el tiempo de la petición, se corta la conexión.
 */
private fun HttpURLConnection.send(request: HttpRequest) {
    fun arm() = watchdog.schedule(::disconnect, request.timeoutSeconds.toLong(), TimeUnit.SECONDS)
    var alarm = arm()
    try {
        request.open().use { input ->
            outputStream.use { output ->
                val chunk = ByteArray(CHUNK)
                var sent = 0
                while (true) {
                    val size = input.read(chunk)
                    if (size < 0) break
                    output.write(chunk, 0, size)
                    alarm.cancel(false)
                    alarm = arm()
                    sent += size
                    request.onSent(sent)
                }
            }
        }
    } finally {
        alarm.cancel(false)
    }
}

private const val NO_SPACE = "storageQuotaExceeded"

/** Un fallo de Drive en algo que se puede enseñar. [status] null: no hubo respuesta. */
class DriveException(message: String, val status: Int? = null, val reason: String = "") : IOException(message) {
    val noSpace get() = reason == NO_SPACE

    fun describe() = if (status == null) message.orEmpty() else "$status $reason: $message"
}

class DriveFile(
    val id: String,
    val name: String?,
    val size: String? = null,
    val modifiedTime: String? = null,
    val createdTime: String? = null,
)

class DriveFolder(val name: String?, val mimeType: String?, val trashed: Boolean)

/** El espacio de la cuenta, en bytes; [used] cuenta también Gmail y Fotos, que lo comparten. */
class DriveStorage(val limit: Long, val used: Long) {
    val free get() = (limit - used).coerceAtLeast(0)
}

/** [storage] null: la cuenta no tiene límite o Drive no lo dice. */
class DriveAbout(val email: String, val storage: DriveStorage?)

class AccessToken(val value: String, val expiresIn: Int)

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

class DriveApi(private val send: HttpSend = ::httpSend) {
    private fun call(
        token: String,
        method: String,
        url: String,
        body: ByteArray? = null,
        contentType: String = "application/json",
        timeout: Int = TIMEOUT,
        file: File? = null,
        tail: ByteArray = ByteArray(0),
        destination: File? = null,
        onSent: (Int) -> Unit = {},
    ): HttpResponse {
        val headers = buildMap {
            put("Authorization", "Bearer $token")
            if (body != null) put("Content-Type", contentType)
        }
        val response = try {
            send(HttpRequest(method, url, headers, body, timeout, onSent, file, tail, destination))
        } catch (error: DriveException) {
            throw error
        } catch (_: IOException) {
            throw DriveException("No se pudo conectar con Google Drive")
        }
        if (!response.ok) throw error(response)
        return response
    }

    private fun error(response: HttpResponse): DriveException {
        val raw = response.body.decodeToString()
        val error = (parseJsonOrNull(raw) as? JsonObject)?.get("error") as? JsonObject
        val detail = (error?.get("errors") as? JsonArray)?.firstOrNull() as? JsonObject
        return DriveException(
            error?.text("message") ?: raw.take(240),
            response.status,
            detail?.text("reason") ?: error?.text("status") ?: "http_error",
        )
    }

    private fun HttpResponse.json(): JsonObject =
        parseJsonOrNull(body.decodeToString()) as? JsonObject
            ?: throw DriveException("Respuesta de Google Drive no válida")

    private fun JsonObject.require(key: String) =
        text(key) ?: throw DriveException("Respuesta de Google Drive no válida")

    fun about(token: String): DriveAbout {
        val fields = encode("user(emailAddress),storageQuota(limit,usage)")
        val json = call(token, "GET", "$ABOUT?fields=$fields").json()
        val email = (json["user"] as? JsonObject)?.require("emailAddress")
            ?: throw DriveException("Respuesta de Google Drive no válida")
        val quota = json["storageQuota"] as? JsonObject
        val limit = quota?.text("limit")?.toLongOrNull()?.takeIf { it > 0 }
        val used = quota?.text("usage")?.toLongOrNull()
        return DriveAbout(email, if (limit != null && used != null) DriveStorage(limit, used) else null)
    }

    /** Falla como lo haría Drive si [bytes] no caben, pero sin subirlos antes para nada. */
    fun requireSpace(token: String, bytes: Long) {
        val storage = try {
            about(token).storage
        } catch (_: DriveException) {
            // Es solo un atajo: si no se sabe, lo dirá la subida.
            null
        } ?: return
        if (storage.free < bytes) throw DriveException("No queda espacio en la cuenta", 403, NO_SPACE)
    }

    fun createFolder(token: String, name: String, parentId: String): String {
        val body = buildJsonObject {
            put("name", name)
            put("mimeType", FOLDER_MIME)
            put("parents", buildJsonArray { add(JsonPrimitive(parentId)) })
        }
        return call(token, "POST", FILES, body.toString().encodeToByteArray()).json().require("id")
    }

    /** A la papelera, nunca `DELETE`, que borra para siempre. Vale para copias y carpetas. */
    fun trash(token: String, fileId: String) {
        val body = buildJsonObject { put("trashed", true) }
        call(token, "PATCH", "$FILES/${encode(fileId)}", body.toString().encodeToByteArray())
    }

    fun folder(token: String, folderId: String): DriveFolder {
        val url = "$FILES/${encode(folderId)}?fields=${encode("id,name,mimeType,trashed")}"
        val json = call(token, "GET", url).json()
        return DriveFolder(json.text("name"), json.text("mimeType"), json.text("trashed") == "true")
    }

    fun listFolders(token: String, parentId: String): List<DriveFile> = list(
        token,
        "'$parentId' in parents and mimeType = '$FOLDER_MIME' and trashed = false",
        "nextPageToken,files(id,name,createdTime)",
        "name",
    )

    fun listBackups(token: String, parentId: String): List<DriveFile> = list(
        token,
        "'$parentId' in parents and trashed = false and mimeType != '$FOLDER_MIME'",
        "nextPageToken,files(id,name,size,modifiedTime,createdTime,mimeType)",
        "modifiedTime desc",
    )

    private fun list(token: String, query: String, fields: String, orderBy: String): List<DriveFile> {
        val files = mutableListOf<DriveFile>()
        var page: String? = null
        do {
            var url = "$FILES?q=${encode(query)}&fields=${encode(fields)}&orderBy=${encode(orderBy)}&pageSize=1000"
            page?.let { url += "&pageToken=${encode(it)}" }
            val json = call(token, "GET", url).json()
            for (item in (json["files"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()) {
                val id = item.text("id") ?: continue
                files += DriveFile(
                    id,
                    item.text("name"),
                    item.text("size"),
                    item.text("modifiedTime"),
                    item.text("createdTime"),
                )
            }
            page = json.text("nextPageToken")?.takeIf { it.isNotEmpty() }
        } while (page != null)
        return files
    }

    fun download(token: String, fileId: String, destination: File) {
        val url = "$FILES/${encode(fileId)}?alt=media"
        // Se baja aparte: si se corta a medias, lo que hubiera en [destination] sigue entero.
        val partial = File("${destination.path}.part")
        try {
            call(token, "GET", url, timeout = TRANSFER_TIMEOUT, destination = partial)
            if (!partial.renameTo(destination)) throw DriveException("No se pudo guardar la copia en este dispositivo")
        } finally {
            partial.delete()
        }
    }

    fun upload(
        token: String,
        folderId: String,
        file: File,
        name: String,
        onSent: (sent: Int, total: Int) -> Unit = { _, _ -> },
    ): String {
        val metadata = buildJsonObject {
            put("name", name)
            put("parents", buildJsonArray { add(JsonPrimitive(folderId)) })
        }
        val head = "--$BOUNDARY\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$BOUNDARY\r\nContent-Type: application/octet-stream\r\n\r\n"
        val body = head.encodeToByteArray()
        val tail = "\r\n--$BOUNDARY--".encodeToByteArray()
        val total = body.size + file.length().toInt() + tail.size
        return call(
            token,
            "POST",
            "$UPLOAD?uploadType=multipart",
            body,
            "multipart/related; boundary=$BOUNDARY",
            TRANSFER_TIMEOUT,
            file,
            tail,
        ) { onSent(it, total) }.json().require("id")
    }

    /** Un token de acceso nuevo desde el backend; null si no se pudo. */
    fun refresh(refreshToken: String): AccessToken? {
        val body = buildJsonObject { put("refresh_token", refreshToken) }.toString().encodeToByteArray()
        val response = try {
            send(
                HttpRequest("POST", "$BACKEND_URL/api/auth/refresh", mapOf("Content-Type" to "application/json"), body),
            )
        } catch (_: IOException) {
            return null
        }
        if (!response.ok) return null
        val json = parseJsonOrNull(response.body.decodeToString()) as? JsonObject ?: return null
        val token = json.text("access_token") ?: return null
        return AccessToken(token, json.text("expires_in")?.toIntOrNull() ?: 3600)
    }
}
