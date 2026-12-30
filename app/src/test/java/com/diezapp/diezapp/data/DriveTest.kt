package com.diezapp.diezapp.data

import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.formatInterval
import com.diezapp.diezapp.domain.parseInterval
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.time.OffsetDateTime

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
        assertNull(assertThrows(DriveException::class.java) { offline.email("t") }.status)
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

    @Test(timeout = 20_000)
    fun anUploadNobodyReadsDoesNotHangForever() {
        // Acepta la conexión y no lee nada: el envío se queda sin avanzar.
        ServerSocket(0).use { server ->
            val url = "http://127.0.0.1:${server.localPort}"
            val request = HttpRequest("POST", url, body = ByteArray(64 shl 20), timeoutSeconds = 1)
            assertThrows(IOException::class.java) { httpSend(request) }
        }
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
        upload = { _, _, _ -> upload() },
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

    @Test
    fun twoBackupsNeverRunAtOnce(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var attempts = 0
        val runner = runner({ if (attempts++ == 0) throw IOException("x") }, sleep = { gate.await() })
        val first = launch { assertEquals(BackupStatus.SUCCESS, runner.run().status) }
        yield()
        yield()
        assertEquals("Ya hay una copia de seguridad en curso", runner.run().message)
        gate.complete(Unit)
        first.join()
    }

    @Test
    fun theScheduleWaitsFiveSecondsThenAtMostAMinute(): Unit = runBlocking {
        val now = OffsetDateTime.parse("2026-08-17T10:00:00Z")
        assertNull(secondsUntilBackup(null, now, now))
        assertEquals(0L, secondsUntilBackup(28800, null, now))
        assertEquals(100L, secondsUntilBackup(28800, now.minusSeconds(28700), now))

        val sleeps = mutableListOf<Long>()
        var backups = 0
        var left = 0L
        assertThrows(CancellationException::class.java) {
            runBlocking {
                backupLoop(
                    remaining = { left },
                    backup = { backups++; left = 28800 },
                    sleep = { sleeps += it; if (sleeps.size == 3) throw CancellationException() },
                )
            }
        }
        assertEquals(listOf(5L, 60L, 60L), sleeps)
        assertEquals(1, backups)
    }

    @Test
    fun frequencyIsValidatedInOrder() {
        assertEquals("Ingresa valores numéricos válidos", parseInterval("a", "0", "0").second)
        assertEquals("Los días deben ser entre 0 y 365", parseInterval("366", "99", "0").second)
        assertEquals("Las horas deben ser entre 0 y 23", parseInterval("0", "24", "0").second)
        assertEquals("Los minutos deben ser entre 0 y 59", parseInterval("0", "0", "60").second)
        assertEquals("La frecuencia debe ser mayor a 0", parseInterval("", "", "").second)
        assertEquals("La frecuencia mínima es de 8 horas", parseInterval("0", "7", "59").second)
        assertEquals(28800, parseInterval("", "8", "").first)
        assertEquals("1d 2h 30min", formatInterval(86400 + 2 * 3600 + 30 * 60))
        assertEquals("Sin configurar", formatInterval(null))
    }
}
