package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.formatBytes
import com.diezapp.diezapp.domain.formatInterval
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.time.OffsetDateTime
import kotlin.concurrent.thread

class DriveTest {
    /** Cambio acordado 1: borrar es mandar a la papelera, nunca `DELETE`. */
    @Test
    fun deletingSendsTheFileToTheTrash() {
        val sent = mutableListOf<HttpRequest>()
        val api = DriveApi { sent += it; HttpResponse(200, "{}".encodeToByteArray()) }
        api.trash("token", "abc")
        val request = sent.single()
        assertEquals("PATCH", request.method)
        assertEquals("https://www.googleapis.com/drive/v3/files/abc", request.url)
        assertEquals("""{"trashed":true}""", request.body!!.decodeToString())
        assertEquals("Bearer token", request.headers["Authorization"])
    }

    @Test
    fun driveErrorsKeepStatusAndReason() {
        val body = """{"error":{"message":"No existe","errors":[{"reason":"notFound"}]}}"""
        val api = DriveApi { HttpResponse(404, body.encodeToByteArray()) }
        val error = assertThrows(DriveException::class.java) { api.folder("t", "x") }
        assertEquals("404 notFound: No existe", error.describe())
        val offline = DriveApi { throw IOException("sin red") }
        assertNull(assertThrows(DriveException::class.java) { offline.about("t") }.status)
    }

    @Test
    fun theAccountTellsItsFreeSpaceUnlessItHasNoLimit() {
        fun storage(quota: String) = DriveApi {
            HttpResponse(200, """{"user":{"emailAddress":"u@x.com"}$quota}""".encodeToByteArray())
        }.about("t").storage
        val some = storage(""","storageQuota":{"limit":"16106127360","usage":"2899102925"}""")!!
        assertEquals("12,3 GB", formatBytes("${some.free}"))
        assertEquals("15 GB", formatBytes("${some.limit}"))
        assertEquals("2 TB", formatBytes("${2L shl 40}"))
        // Pasarse del límite es no tener nada libre.
        assertEquals(0L, storage(""","storageQuota":{"limit":"10","usage":"20"}""")!!.free)
        assertNull(storage(""","storageQuota":{"usage":"20"}"""))
        assertNull(storage(""))
    }

    @Test
    fun linkingOnlyAcceptsTheAnswerToItsOwnRequest() {
        val added = mutableListOf<String>()
        var count = 0
        val link = DriveLink({ count }, { email, _, _, _ -> added += email; count++ }, { "s1" })
        val answer = mapOf("app_state" to "s1", "access_token" to "a", "email" to "u@x.com")
        assertEquals("No se pudo completar la vinculación", link.complete(answer))
        link.start()
        assertEquals("No se pudo completar la vinculación", link.complete(answer + ("app_state" to "otro")))
        link.start()
        assertEquals("Cuenta u@x.com vinculada", link.complete(answer))
        assertEquals("La vinculación ya fue procesada", link.complete(answer))
        assertEquals(listOf("u@x.com"), added)
        count = 2
        assertNull(link.start())
    }

    /** Cada carpeta: cuándo se creó y la fecha de su última copia, si tiene. */
    private fun defaultOf(vararg folders: Triple<String, Int, Int?>): String? {
        fun time(day: Int) = "2026-12-%02dT10:00:00.000Z".format(day)
        val api = DriveApi { request ->
            val parent = folders.firstOrNull { "%27${it.first}%27" in request.url }
            val files = if (parent == null) {
                folders.joinToString { (id, created, _) -> """{"id":"$id","name":"$id","createdTime":"${time(created)}"}""" }
            } else {
                parent.third?.let { """{"id":"c","modifiedTime":"${time(it)}"}""" }.orEmpty()
            }
            HttpResponse(200, """{"files":[$files]}""".encodeToByteArray())
        }
        return defaultFolder(api, "t")?.id
    }

    @Test
    fun theDefaultFolderHasTheNewestCopyOrIsTheNewest() {
        assertNull(defaultOf())
        assertEquals("unica", defaultOf(Triple("unica", 1, null)))
        // Todas vacías: la última creada.
        assertEquals("nueva", defaultOf(Triple("vieja", 1, null), Triple("nueva", 9, null), Triple("media", 5, null)))
        // Todas con copias: la de la copia más reciente, aunque la carpeta sea más vieja.
        assertEquals("vieja", defaultOf(Triple("nueva", 9, 10), Triple("vieja", 1, 20)))
        // Una con copia y otra vacía: la que tiene copia.
        assertEquals("vieja", defaultOf(Triple("nueva", 9, null), Triple("vieja", 1, 2)))
    }

    @Test(timeout = 20_000)
    fun anUploadNobodyReadsDoesNotHangForever() {
        // Acepta la conexión y no lee nada: el envío se queda sin avanzar.
        ServerSocket(0).use { server ->
            val url = "http://127.0.0.1:${server.localPort}"
            val request = HttpRequest("POST", url, body = ByteArray(64 shl 20), timeoutSeconds = 1)
            assertThrows(IOException::class.java) { httpSend(request) }
        }
    }

    @Test(timeout = 20_000)
    fun aRequestTellsHowMuchHasBeenSent() {
        val body = ByteArray(200_000)
        val sent = mutableListOf<Int>()
        ServerSocket(0).use { server ->
            thread {
                server.accept().use { socket ->
                    val input = socket.getInputStream().buffered()
                    var head = ""
                    while (!head.endsWith("\r\n\r\n")) head += input.read().toChar()
                    repeat(body.size) { input.read() }
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".encodeToByteArray())
                }
            }
            val url = "http://127.0.0.1:${server.localPort}"
            assertEquals(200, httpSend(HttpRequest("POST", url, body = body, onSent = { sent += it })).status)
        }
        assertEquals(listOf(65536, 131072, 196608, 200_000), sent)
    }

    /** Con copias grandes, tener el archivo entero en memoria cierra la app. */
    @Test
    fun uploadingDoesNotLoadTheFileIntoMemory() {
        val file = File.createTempFile("copia", ".db").apply { deleteOnExit(); writeBytes(ByteArray(1 shl 20)) }
        var sent: HttpRequest? = null
        DriveApi { sent = it; HttpResponse(200, """{"id":"x"}""".encodeToByteArray()) }
            .upload("t", "f", file, "copia.db")
        assertTrue("en memoria: ${sent!!.body!!.size} bytes", sent!!.body!!.size < 1_000)
    }

    /** Lo que llega por la red, byte a byte: los datos de Drive, el archivo entero y el cierre. */
    @Test(timeout = 20_000)
    fun theUploadArrivesWithTheWholeFile() {
        val content = kotlin.random.Random(10).nextBytes(200_000)
        val file = File.createTempFile("copia", ".db").apply { deleteOnExit(); writeBytes(content) }
        var received = ByteArray(0)
        var progress = 0 to 0
        ServerSocket(0).use { server ->
            val reader = thread {
                server.accept().use { socket ->
                    val input = socket.getInputStream().buffered()
                    var head = ""
                    while (!head.endsWith("\r\n\r\n")) head += input.read().toChar()
                    val length = Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()
                    received = ByteArray(length)
                    java.io.DataInputStream(input).readFully(received)
                    val answer = """{"id":"x"}"""
                    socket.getOutputStream().write(
                        "HTTP/1.1 200 OK\r\nContent-Length: ${answer.length}\r\n\r\n$answer".encodeToByteArray(),
                    )
                }
            }
            val url = "http://127.0.0.1:${server.localPort}"
            val api = DriveApi { r ->
                httpSend(HttpRequest(r.method, url, r.headers, r.body, r.timeoutSeconds, r.onSent, r.file, r.tail))
            }
            assertEquals("x", api.upload("t", "f", file, "copia.db") { sent, total -> progress = sent to total })
            reader.join()
        }
        val head = "--diezapp_backup_boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" +
            """{"name":"copia.db","parents":["f"]}""" + "\r\n" +
            "--diezapp_backup_boundary\r\nContent-Type: application/octet-stream\r\n\r\n"
        val expected = head.encodeToByteArray() + content + "\r\n--diezapp_backup_boundary--".encodeToByteArray()
        assertArrayEquals(expected, received)
        assertEquals(expected.size to expected.size, progress)
    }

    /** Sirve [status] y [content] una vez, con un [DriveApi] que habla con ese servidor. */
    private fun served(status: String, content: ByteArray, block: (DriveApi, () -> HttpResponse) -> Unit) {
        ServerSocket(0).use { server ->
            thread {
                server.accept().use { socket ->
                    val input = socket.getInputStream().buffered()
                    var head = ""
                    while (!head.endsWith("\r\n\r\n")) head += input.read().toChar()
                    val output = socket.getOutputStream()
                    output.write("HTTP/1.1 $status\r\nContent-Length: ${content.size}\r\n\r\n".encodeToByteArray())
                    output.write(content)
                }
            }
            val url = "http://127.0.0.1:${server.localPort}"
            var answered: HttpResponse? = null
            val api = DriveApi { r ->
                httpSend(HttpRequest(r.method, url, r.headers, r.body, r.timeoutSeconds, destination = r.destination))
                    .also { answered = it }
            }
            block(api) { answered!! }
        }
    }

    private fun emptyFolder() = java.nio.file.Files.createTempDirectory("descarga").toFile().apply { deleteOnExit() }

    @Test(timeout = 20_000)
    fun downloadingDoesNotLoadTheCopyIntoMemory() {
        val content = kotlin.random.Random(10).nextBytes(200_000)
        val folder = emptyFolder()
        val target = File(folder, "copia.db")
        served("200 OK", content) { api, answered ->
            api.download("t", "f", target)
            assertEquals("bytes en memoria", 0, answered().body.size)
        }
        assertArrayEquals(content, target.readBytes())
        assertEquals(listOf("copia.db"), folder.list()!!.toList())
    }

    @Test(timeout = 20_000)
    fun aRefusedDownloadSaysWhyAndWritesNothing() {
        val folder = emptyFolder()
        val answer = """{"error":{"message":"No existe","errors":[{"reason":"notFound"}]}}"""
        served("404 Not Found", answer.encodeToByteArray()) { api, _ ->
            val error = assertThrows(DriveException::class.java) { api.download("t", "f", File(folder, "copia.db")) }
            assertEquals("404 notFound: No existe", error.describe())
        }
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    @Test
    fun aCutDownloadLeavesThePreviousCopyAlone() {
        val folder = emptyFolder()
        val target = File(folder, "copia.db").apply { writeText("la de antes") }
        val api = DriveApi { r ->
            r.destination!!.writeText("a medias")
            throw IOException("se cortó")
        }
        assertThrows(DriveException::class.java) { api.download("t", "f", target) }
        assertEquals("la de antes", target.readText())
        assertEquals(listOf("copia.db"), folder.list()!!.toList())
    }

    @Test
    fun aBackupTellsWhereItIs(): Unit = runBlocking {
        val steps = mutableListOf<String>()
        var attempts = 0
        runner({ if (attempts++ == 0) throw IOException("x") }).run(setOf(account.id)) {
            steps += "${it.message} ${it.fraction}"
        }
        assertEquals(
            listOf(
                "Preparando la copia… null",
                "Conectando con Google Drive… null",
                "Falló. Reintentando en 5 s… null",
                "Conectando con Google Drive… null",
                "Subiendo a Google Drive… 0.5",
                "Confirmando la copia… 1.0",
            ),
            steps,
        )
    }

    /** La segunda cuenta falla del todo: mientras cuenta es la mitad, y luego la suma llega al final. */
    @Test
    fun aBackupToTwoAccountsAddsThemUp(): Unit = runBlocking {
        val other = account.copy(id = "2", email = "v@x.com", folderId = "otra")
        val steps = mutableListOf<String>()
        val runner = BackupRunner(
            listAccounts = { listOf(account, other) },
            snapshot = { File.createTempFile("backup", ".db") },
            token = { "t" },
            upload = { _, folder, _, onSent ->
                if (folder == "otra") throw IOException("x")
                onSent(50, 100)
                onSent(100, 100)
            },
            writeHistory = { _, _, _, _ -> },
            saveSuccessAt = {},
            sleep = {},
        )
        val result = runner.run(setOf("1", "2")) { steps += "${it.sent}/${it.total}" }
        assertEquals(BackupStatus.PARTIAL, result.status)
        assertEquals(listOf("0/0", "0/0", "50/200", "100/200"), steps.take(4))
        assertEquals("100/100", steps.last())
    }

    private val account =
        DriveAccount("1", "u@x.com", "u", "folder", "Carpeta", "access", "refresh", "", "")

    private fun runner(
        upload: () -> Unit,
        waits: MutableList<Int> = mutableListOf(),
        sleep: suspend (Int) -> Unit = { waits += it },
        history: MutableList<String> = mutableListOf(),
    ) = BackupRunner(
        listAccounts = { listOf(account) },
        snapshot = { File.createTempFile("backup", ".db") },
        token = { "t" },
        upload = { _, _, _, onSent -> upload(); onSent(50, 100); onSent(100, 100) },
        writeHistory = { _, _, status, _: JsonArray -> history += status },
        saveSuccessAt = {},
        sleep = sleep,
    )

    @Test
    fun uploadsAreRetriedAfterFiveAndThirtySeconds(): Unit = runBlocking {
        val waits = mutableListOf<Int>()
        val history = mutableListOf<String>()
        var attempts = 0
        val result = runner({ attempts++; throw IOException("x") }, waits, history = history).run()
        assertEquals(BackupStatus.FAILED, result.status)
        assertEquals(3, attempts)
        assertEquals(listOf(5, 30), waits)
        assertEquals(listOf("failed"), history)
    }

    /** Esperar no libera espacio, y antes de subir ya se sabe si cabe. */
    @Test
    fun aFullAccountIsNotRetried(): Unit = runBlocking {
        val waits = mutableListOf<Int>()
        val about = """{"user":{"emailAddress":"u@x.com"},"storageQuota":{"limit":"100","usage":"90"}}"""
        val api = DriveApi { HttpResponse(200, about.encodeToByteArray()) }
        api.requireSpace("t", 10)
        val result = runner({ api.requireSpace("t", 11) }, waits).run()
        assertEquals(BackupStatus.FAILED, result.status)
        assertEquals(listOf("u@x.com"), result.full)
        assertEquals(emptyList<Int>(), waits)
        // Si no se puede saber, que decida la subida.
        DriveApi { throw IOException("sin red") }.requireSpace("t", 11)
    }

    @Test
    fun twoBackupsNeverRunAtOnce(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var attempts = 0
        val runner = runner({ if (attempts++ == 0) throw IOException("x") }, sleep = { gate.await() })
        val manual = setOf(account.id)
        val first = launch { assertEquals(BackupStatus.SUCCESS, runner.run(manual).status) }
        yield()
        yield()
        assertEquals("Ya hay una copia de seguridad en curso", runner.run(manual).message)
        assertEquals(BackupStatus.SKIPPED, runner.run().status)
        gate.complete(Unit)
        first.join()
        assertEquals(2, attempts)
    }

    /** La automática no la pidió nadie: la manual espera su turno en vez de rechazarse. */
    @Test(timeout = 10_000)
    fun aManualBackupWaitsForTheAutomaticOne(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var attempts = 0
        val runner = runner({ if (attempts++ == 0) throw IOException("x") }, sleep = { gate.await() })
        val automatic = async { runner.run() }
        yield()
        yield()
        val manual = async { runner.run(setOf(account.id)) }
        yield()
        assertEquals(1, attempts)
        gate.complete(Unit)
        assertEquals(BackupStatus.SUCCESS, automatic.await().status)
        assertEquals(BackupStatus.SUCCESS, manual.await().status)
        assertEquals(3, attempts)
    }

    @Test
    fun theNextBackupCountsFromTheLastOne() {
        val now = OffsetDateTime.parse("2026-08-17T10:00:00Z")
        assertEquals(0L, secondsUntilBackup(28800, null, now))
        assertEquals(100L, secondsUntilBackup(28800, now.minusSeconds(28700), now))
        assertEquals(-60L, secondsUntilBackup(28800, now.minusSeconds(28860), now))
    }

    @Test
    fun frequencyIsShownInItsUnits() {
        assertEquals("1d 2h 30min", formatInterval(86400 + 2 * 3600 + 30 * 60))
        assertEquals("Sin configurar", formatInterval(null))
    }
}
