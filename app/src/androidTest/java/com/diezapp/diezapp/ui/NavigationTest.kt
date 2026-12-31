package com.diezapp.diezapp.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.diezapp.diezapp.AppContainer
import com.diezapp.diezapp.data.BackupContent
import com.diezapp.diezapp.data.BackupStatus
import com.diezapp.diezapp.data.DriveFile
import com.diezapp.diezapp.data.HttpResponse
import com.diezapp.diezapp.data.HttpSend
import com.diezapp.diezapp.data.ImportMode
import com.diezapp.diezapp.data.importBackup
import com.diezapp.diezapp.data.snapshot
import com.diezapp.diezapp.data.useDefaultFolder
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.domain.shortDate
import com.diezapp.diezapp.ui.kit.DiezTheme
import com.diezapp.diezapp.ui.kit.ToastState
import com.diezapp.diezapp.ui.nav.DiezNavHost
import com.diezapp.diezapp.ui.nav.LeaveGuard
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.nav.go
import com.diezapp.diezapp.ui.nav.screens
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class NavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController
    private val guard = LeaveGuard()
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "navtest")
    private lateinit var container: AppContainer
    private lateinit var state: AppState
    private var send: HttpSend = { throw IOException() }

    @Before
    fun setUp() {
        dir.deleteRecursively()
        // Base propia y sin red: nada de esto toca los datos ni las cuentas del dispositivo.
        container = AppContainer(File(dir, "app.db"), send = { send(it) })
        compose.setContent {
            nav = rememberNavController()
            val app = remember { AppState(container, nav, ToastState(), guard) }
            state = app
            DiezTheme(dark = false) { DiezNavHost(app) }
        }
    }

    @After
    fun tearDown() {
        container.database.close()
        dir.deleteRecursively()
    }

    /** Lo que las pantallas de detalle necesitan para no volverse a su lista. */
    private fun seed() = compose.runOnIdle {
        val calculation = container.calculations.add(1000.0, 10)
        val note = Note("n1", "Apunte", "Texto", "2026-08-17T10:00:00-05:00")
        container.database.importBackup(BackupContent(emptyList(), listOf(note)), ImportMode.MERGE)
        // El mismo cálculo con otro monto: un conflicto pendiente.
        val changed = BackupContent(listOf(calculation.copy(amount = 2000.0)), emptyList())
        container.database.importBackup(changed, ImportMode.MERGE)
        state.calculationId = calculation.id
        state.noteId = note.id
        state.conflictIndex = 0
        val account = DriveAccount("1", "u@x.com", "u", null, null, "a", "r", "", "")
        state.driveCopy = account to DriveFile("f", "copia.db")
    }

    private fun go(route: String) = compose.runOnIdle { nav.go(route) }

    private val current: String?
        get() {
            compose.waitForIdle()
            return nav.currentDestination?.route
        }

    /** La ruta de debajo: a la que iría «atrás»; null si cerraría la app. */
    private val previous: String?
        get() {
            compose.waitForIdle()
            return nav.previousBackStackEntry?.destination?.route
        }

    @Test
    fun everyRouteShowsItsTitleAndOnlyTabsHaveBottomBar() {
        assertEquals(20, screens.size)
        seed()
        screens.forEach { (route, spec) ->
            go(route)
            assertEquals(route, current)
            compose.onNodeWithText(spec.title).assertIsDisplayed()
            compose.onAllNodesWithContentDescription("Historial")
                .assertCountEquals(if (route in Routes.tabs) 1 else 0)
        }
    }

    @Test
    fun tabsReplaceTheStack() {
        compose.onNodeWithContentDescription("Notas").performClick()
        assertEquals(Routes.NOTES, current)
        assertNull(previous)
        compose.onNodeWithContentDescription("Notas").assertIsSelected()
        compose.onNodeWithContentDescription("Ajustes").performClick()
        assertEquals(Routes.SETTINGS, current)
        assertNull(previous)
    }

    @Test
    fun arrowGoesBackToItsRoute() {
        go(Routes.MONTHLY)
        go(Routes.MONTHLY_BREAKDOWN)
        compose.onNodeWithContentDescription("Atrás").performClick()
        assertEquals(Routes.MONTHLY, current)
        assertEquals(Routes.HOME, previous)
    }

    @Test
    fun homeOpensTheCalculatorAndTheBalances() {
        compose.onNodeWithText("Distribución porcentual").performClick()
        assertEquals(Routes.CALCULATOR, current)
        compose.onNodeWithContentDescription("Atrás").performClick()
        assertEquals(Routes.HOME, current)
        compose.onNodeWithText("Detalle Balances").performClick()
        assertEquals(Routes.MONTHLY, current)
    }

    /** Una copia puede traer abril antes que diciembre: cada mes sale una vez y la lista no salta al volver. */
    @Test
    fun historyShowsEachMonthOnceAndKeepsItsPlace() {
        fun calc(id: String, date: String, amount: Double) =
            Calculation(id, "${date}T12:00:00Z", amount, 0.0, 0.0, 0.0, 0.0, 1)
        val december = (1..28).map { calc("d$it", "2025-12-%02d".format(it), 1000.0 + it) }
        val stored = listOf(december.last(), calc("a", "2025-04-02", 5000.0)) + december.dropLast(1)
        compose.runOnIdle {
            container.database.importBackup(BackupContent(stored, emptyList()), ImportMode.REPLACE)
        }
        go(Routes.SAVED)
        compose.onAllNodesWithText("Diciembre 2025").assertCountEquals(1)
        compose.onNodeWithText("28 cálculos").assertIsDisplayed()
        compose.onNodeWithText("Abril 2025").assertDoesNotExist()

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Abril 2025"))
        compose.onAllNodesWithText("Diciembre 2025").assertCountEquals(1)
        compose.onNodeWithText("$1.002").performClick()
        assertEquals(Routes.SAVED_DETAIL, current)
        compose.onNodeWithContentDescription("Atrás").performClick()
        assertEquals(Routes.SAVED, current)
        compose.onNodeWithText("$1.002").assertIsDisplayed()
    }

    /** Recoger un mes a mitad de sus filas deja su cabecera arriba, y sigue recogido al volver del detalle. */
    @Test
    fun tappingAMonthFoldsAndUnfoldsItsRows() {
        fun calc(id: String, date: String, amount: Double) =
            Calculation(id, "${date}T12:00:00Z", amount, 0.0, 0.0, 0.0, 0.0, 1)
        val stored = (28 downTo 1).map { calc("d$it", "2025-12-%02d".format(it), 1000.0 + it) } +
            calc("a", "2025-04-02", 5000.0)
        compose.runOnIdle {
            container.database.importBackup(BackupContent(stored, emptyList()), ImportMode.REPLACE)
        }
        go(Routes.SAVED)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("$1.010"))
        val top = compose.onNodeWithText("Diciembre 2025").getBoundsInRoot().top
        compose.onNodeWithText("Diciembre 2025").performClick()
        compose.onNodeWithText("$1.010").assertDoesNotExist()
        assertEquals(top, compose.onNodeWithText("Diciembre 2025").getBoundsInRoot().top)

        compose.onNodeWithText("Fondo 1%", substring = true).performClick()
        assertEquals(Routes.SAVED_DETAIL, current)
        compose.onNodeWithContentDescription("Atrás").performClick()
        compose.onNodeWithText("Abril 2025").assertIsDisplayed()
        compose.onNodeWithText("$1.028").assertDoesNotExist()

        compose.onNodeWithText("Diciembre 2025").performClick()
        compose.onNodeWithText("$1.028").assertIsDisplayed()
        assertEquals(top, compose.onNodeWithText("Diciembre 2025").getBoundsInRoot().top)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Abril 2025"))
        compose.onNodeWithText("$1.001").assertIsDisplayed()
    }

    /** Todas las copias en una sola lista, que no salta al volver del detalle. */
    @Test
    fun driveCopiesAreOneListThatKeepsItsPlace() {
        val first = LocalDate.of(2025, 1, 1)
        val files = (0L until 120).joinToString {
            """{"id":"f$it","name":"c$it.db","size":"1024","modifiedTime":"${first.plusDays(it)}T12:00:00Z"}"""
        }
        send = { HttpResponse(200, """{"files":[$files]}""".encodeToByteArray()) }
        compose.runOnIdle {
            val id = container.driveAccounts.add("u@x.com", "a", "r", 3600)
            container.driveAccounts.setFolder(id, "folder", "Carpeta")
            state.driveAccountId = id
        }
        fun label(day: Long) = first.plusDays(day).atTime(12, 0).atOffset(ZoneOffset.UTC)
            .let { "${shortDate(it)} ${it.year}" }
        fun waitForList() = compose.waitUntil(5_000) {
            compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty()
        }

        go(Routes.GOOGLE_DRIVE_HISTORY)
        waitForList()
        compose.onNodeWithText(label(119)).assertIsDisplayed()
        compose.onNodeWithText(label(0)).assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label(0)))
        compose.onNodeWithText(label(0)).performClick()
        assertEquals(Routes.GOOGLE_DRIVE_BACKUP_DETAIL, current)
        compose.onNodeWithContentDescription("Atrás").performClick()
        assertEquals(Routes.GOOGLE_DRIVE_HISTORY, current)
        waitForList()
        compose.onNodeWithText(label(0)).assertIsDisplayed()
    }

    /** El diálogo sigue la subida, y ocultarlo no la detiene: se puede volver a abrir. */
    @Test
    fun theManualBackupShowsItsProgress() {
        val finish = CountDownLatch(1)
        val answer = """{"id":"f","name":"Carpeta","mimeType":"application/vnd.google-apps.folder","files":[],
            "user":{"emailAddress":"u@x.com"}}"""
        send = {
            if ("/upload/" in it.url) {
                it.onSent((it.length / 2).toInt())
                finish.await(20, TimeUnit.SECONDS)
            }
            HttpResponse(200, answer.encodeToByteArray())
        }
        compose.runOnIdle {
            val id = container.driveAccounts.add("u@x.com", "a", "r", 3600)
            container.driveAccounts.setFolder(id, "f", "Carpeta")
        }
        fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

        go(Routes.BACKUP)
        try {
            compose.onNodeWithText("Crear copia").performClick()
            compose.onNodeWithText("Google Drive").performClick()
            compose.onNodeWithText("Exportar").performClick()
            compose.waitUntil(5_000) { shown("50 %") }
            compose.onNodeWithText("Subiendo a Google Drive…").assertIsDisplayed()
            compose.onNodeWithText("Ocultar").performClick()
            compose.onNodeWithText("50 %").assertDoesNotExist()
            compose.onNodeWithText("Ver progreso").performClick()
            compose.onNodeWithText("50 %").assertIsDisplayed()
        } finally {
            finish.countDown()
        }
        compose.waitUntil(5_000) { shown("Hace un momento") }
        compose.onNodeWithText("50 %").assertDoesNotExist()
        assertEquals("success", container.backupHistory.list().single().status)
    }

    /** Si no cabe, lo dice el mismo diálogo, sin subir nada, y se queda hasta que se cierra. */
    @Test
    fun aFullAccountIsToldInTheProgressDialog() {
        var uploads = 0
        send = {
            if ("/upload/" in it.url) uploads++
            val quota = """"storageQuota":{"limit":"100","usage":"100"}"""
            HttpResponse(200, """{"user":{"emailAddress":"u@x.com"},$quota}""".encodeToByteArray())
        }
        compose.runOnIdle {
            val id = container.driveAccounts.add("u@x.com", "a", "r", 3600)
            container.driveAccounts.setFolder(id, "f", "Carpeta")
        }
        go(Routes.BACKUP)
        compose.onNodeWithText("Crear copia").performClick()
        compose.onNodeWithText("Google Drive").performClick()
        compose.onNodeWithText("Exportar").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Drive está lleno").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("u@x.com").assertIsDisplayed()
        compose.onNodeWithText("Libera espacio y vuelve a intentarlo.").assertIsDisplayed()
        compose.onNodeWithText("Cerrar").performClick()
        compose.onNodeWithText("Drive está lleno").assertDoesNotExist()
        compose.onNodeWithText("Crear copia").assertIsDisplayed()
        assertEquals(0, uploads)
    }

    /** Se sube solo a las cuentas marcadas, y sin ninguna no se puede exportar. */
    @Test
    fun theBackupGoesOnlyToTheCheckedAccounts() {
        send = { HttpResponse(200, """{"id":"f","user":{"emailAddress":"u@x.com"}}""".encodeToByteArray()) }
        compose.runOnIdle {
            listOf("u@x.com", "v@x.com").forEach {
                val id = container.driveAccounts.add(it, "a", "r", 3600)
                container.driveAccounts.setFolder(id, "f", "Carpeta")
            }
        }
        go(Routes.BACKUP)
        compose.onNodeWithText("Crear copia").performClick()
        compose.onNodeWithText("Google Drive").performClick()
        compose.onNodeWithText("u@x.com").assertIsOn().performClick()
        compose.onNodeWithText("v@x.com").assertIsOn().performClick()
        compose.onNodeWithText("Exportar").assertIsNotEnabled()
        compose.onNodeWithText("v@x.com").performClick()
        compose.onNodeWithText("Exportar").performClick()
        compose.waitUntil(5_000) { container.backupHistory.list().isNotEmpty() }
        val details = container.backupHistory.list().single().details.toString()
        assertTrue("v@x.com" in details)
        assertFalse("u@x.com" in details)
    }

    /** Menos de 8 horas no se guarda: avisa al intentarlo y el aviso se va al corregirlo. */
    @Test
    fun theBackupFrequencyWheelsRejectLessThanEightHours() {
        fun spin(wheel: String, value: Int) {
            compose.onNodeWithContentDescription(wheel)
                .performSemanticsAction(SemanticsActions.SetProgress) { it(value.toFloat()) }
            compose.onNodeWithContentDescription(wheel).assert(hasStateDescription("$value"))
        }
        go(Routes.BACKUP)
        compose.onNodeWithText("Copia automática").performClick()
        compose.onNodeWithContentDescription("Horas").assert(hasStateDescription("20"))
        spin("Horas", 7)
        spin("Minutos", 59)
        compose.onNodeWithText("Elige 8 horas o más").assertDoesNotExist()
        compose.onNodeWithText("Guardar").performClick()
        compose.onNodeWithText("Elige 8 horas o más").assertIsDisplayed()
        assertEquals(72_000, container.settings.backupIntervalSeconds)

        spin("Minutos", 0)
        spin("Horas", 8)
        compose.onNodeWithText("Elige 8 horas o más").assertDoesNotExist()
        spin("Días", 365)
        spin("Días", 1)
        compose.onNodeWithText("Guardar").performClick()
        compose.onNodeWithText("1d 8h").assertIsDisplayed()
        assertEquals(86_400 + 28_800, container.settings.backupIntervalSeconds)
    }

    @Test
    fun breakdownAccumulatesEachMonthAndAveragesThem() {
        val stored = (30 downTo 1).map {
            Calculation("c$it", "2025-11-%02dT12:00:00Z".format(it), 1000.0, 210.0, 790.0, 79.0, 711.0, 10)
        } + Calculation("o", "2025-10-05T12:00:00Z", 500.0, 105.0, 395.0, 40.0, 355.0, 10)
        compose.runOnIdle {
            container.database.importBackup(BackupContent(stored, emptyList()), ImportMode.REPLACE)
            state.monthlyIndicator = 0
            state.monthlyMonths = listOf(YearMonth.of(2025, 11), YearMonth.of(2025, 9), YearMonth.of(2025, 10))
        }
        go(Routes.MONTHLY_BREAKDOWN)
        compose.onNodeWithText("Septiembre 2025").assertIsDisplayed()
        compose.onNodeWithText("Sin cálculos en este mes").assertIsDisplayed()
        compose.onNodeWithText("05/10").assertIsDisplayed()
        compose.onNodeWithText("01/11").assertIsDisplayed()

        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("$29.000"))
        compose.onNodeWithText("29/11").assertIsDisplayed()
        // (30.000 + 500 + 0) / 3
        list.performScrollToNode(hasText("Promedio"))
        compose.onNodeWithText("$10.167").assertIsDisplayed()
        compose.onNodeWithContentDescription("Fondo local").performClick()
        list.performScrollToNode(hasText("Suma total"))
        compose.onNodeWithText("$2.410").assertIsDisplayed()
    }

    @Test
    fun exportCountsTheChosenRange() {
        compose.runOnIdle {
            container.calculations.add(1000.0, 10)
            container.calculations.add(2500.0, 10)
            container.calculations.add(9000.0, 10, LocalDate.now().minusMonths(2))
        }
        go(Routes.PDF_EXPORT)
        compose.onNodeWithText("Ver cálculos").assertIsDisplayed()
        compose.onNodeWithText("Mes entero").performClick()
        compose.onNodeWithText("$3.500").assertIsDisplayed()
        compose.onNodeWithText("2 cálculos").assertIsDisplayed()
        compose.onNodeWithText("Ver cálculos").performClick()
        assertEquals(Routes.PDF_PREVIEW, current)
        compose.onNodeWithText("2 cálculos").assertIsDisplayed()
        compose.onNodeWithText("$9.000").assertDoesNotExist()
    }

    /** Desde un archivo o desde Drive se restaura igual: se elige qué y si se mezcla o se reemplaza. */
    @Test
    fun aDriveCopyCanReplaceOnlyTheNotes() {
        lateinit var backup: ByteArray
        send = {
            it.destination?.writeBytes(backup)
            HttpResponse(200, ByteArray(0))
        }
        compose.runOnIdle {
            container.calculations.add(1000.0, 10)
            val note = Note("n1", "Vieja", "Texto", "2026-08-17T10:00:00-05:00")
            container.database.importBackup(BackupContent(notes = listOf(note)), ImportMode.REPLACE)
            backup = container.database.snapshot(dir).readBytes()
            container.calculations.add(2000.0, 10)
            container.database.importBackup(BackupContent(notes = listOf(note.copy(id = "n2"))), ImportMode.REPLACE)
            container.driveAccounts.add("u@x.com", "a", "r", 3600)
            state.driveCopy = container.driveAccounts.list().single() to DriveFile("f", "copia.db")
        }
        go(Routes.GOOGLE_DRIVE_BACKUP_DETAIL)
        compose.onNodeWithText("Restaurar en la app").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Esta copia tiene 1 cálculo y 1 nota.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Solo notas").performClick()
        compose.onNodeWithText("Reemplazar todo").performClick()
        compose.onNodeWithText("Se borrarán las notas que hay ahora en la app.").assertIsDisplayed()
        compose.onNodeWithText("Restaurar").performClick()
        compose.waitUntil(5_000) { container.notes.list().single().id == "n1" }
        assertEquals(2, container.calculations.list().size)
    }

    /** Antes, una copia de Drive con conflictos pisaba los pendientes y se perdían. */
    @Test
    fun nothingIsRestoredWhileThereAreConflicts() {
        var requests = 0
        send = { requests++; throw IOException() }
        seed()
        go(Routes.GOOGLE_DRIVE_BACKUP_DETAIL)
        assertEquals(Routes.GOOGLE_DRIVE_BACKUP_DETAIL, current)
        // Con el reloj suelto, el aviso ya se habría cerrado al mirarlo.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Restaurar en la app").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Resuelve los conflictos antes de restaurar").assertIsDisplayed()
        compose.mainClock.autoAdvance = true
        assertEquals(0, requests)
        assertEquals(1, container.calculationConflicts.count())
        go(Routes.BACKUP)
        compose.onNodeWithText("1 conflicto por resolver").performClick()
        assertEquals(Routes.SETTINGS_CONFLICTS, current)
        assertEquals(Routes.BACKUP, previous)
    }

    @Test
    fun restoringFromDriveOpensTheCopiesOfThatAccount() {
        compose.runOnIdle {
            container.driveAccounts.add("u@x.com", "a", "r", 3600)
            container.driveAccounts.add("v@x.com", "a", "r", 3600)
        }
        go(Routes.BACKUP)
        compose.onNodeWithText("Restaurar").performClick()
        compose.onNodeWithText("Un archivo").assertIsDisplayed()
        compose.onNodeWithText("v@x.com").performClick()
        assertEquals(Routes.GOOGLE_DRIVE_HISTORY, current)
        assertEquals("v@x.com", container.driveAccounts.list().single { it.id == state.driveAccountId }.email)
    }

    /** La lista se abre antes de encontrar la carpeta: al acabar la búsqueda tiene que enterarse. */
    @Test
    fun theAccountListShowsWhichOnesHaveAFolder() {
        go(Routes.GOOGLE_DRIVE)
        compose.onNodeWithText("Conectar Google").assertIsDisplayed()
        go(Routes.BACKUP)
        val id = compose.runOnIdle {
            state.searchingFolder = true
            container.driveAccounts.add("u@x.com", "a", "r", 3600)
        }
        go(Routes.GOOGLE_DRIVE)
        compose.onNodeWithText("Elige una carpeta para hacer copias").assertIsDisplayed()
        compose.runOnIdle {
            container.driveAccounts.setFolder(id, "f", "Diezmos")
            state.searchingFolder = false
        }
        compose.onNodeWithText("Copias en «Diezmos»").assertIsDisplayed()
        compose.onNodeWithText("Añadir cuenta").assertIsDisplayed()

        go(Routes.BACKUP)
        compose.runOnIdle { container.driveAccounts.add("v@x.com", "a", "r", 3600) }
        go(Routes.GOOGLE_DRIVE)
        compose.onNodeWithText("Añadir cuenta").assertDoesNotExist()
        compose.onNodeWithText("v@x.com").performClick()
        assertEquals(Routes.GOOGLE_DRIVE_ACCOUNT, current)
        assertEquals("v@x.com", container.driveAccounts.list().single { it.id == state.driveAccountId }.email)
    }

    /** Sin conexión se puede reintentar, y una cuenta sin espacio o sin carpeta no se da por lista. */
    @Test
    fun theAccountSaysIfItCanMakeCopies() {
        fun answer(used: Long) = """{"id":"f","name":"Diezmos","mimeType":"application/vnd.google-apps.folder",
            "files":[],"user":{"emailAddress":"u@x.com"},
            "storageQuota":{"limit":"16106127360","usage":"$used"}}"""
        fun waitFor(text: String) = compose.waitUntil(5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        val id = compose.runOnIdle {
            container.driveAccounts.add("u@x.com", "a", "r", 3600).also {
                container.driveAccounts.setFolder(it, "f", "Diezmos")
                state.driveAccountId = it
            }
        }
        go(Routes.GOOGLE_DRIVE_ACCOUNT)
        waitFor("No se pudo conectar con Google Drive. Revisa tu conexión.")
        compose.onNodeWithText("Almacenamiento").assertDoesNotExist()
        send = { HttpResponse(200, answer(used = 16106127360).encodeToByteArray()) }
        compose.onNodeWithText("Reintentar").performClick()
        waitFor("No queda espacio en Google Drive")
        compose.onNodeWithText("0 B libres de 15 GB").assertIsDisplayed()
        compose.onNodeWithText("Reintentar").assertDoesNotExist()
        send = { HttpResponse(200, answer(used = 2899102925).encodeToByteArray()) }
        compose.onNodeWithText("Comprobar espacio").performClick()
        waitFor("Lista para hacer copias")
        compose.onNodeWithText("12,3 GB libres de 15 GB").assertIsDisplayed()
        compose.onNodeWithText("Diezmos").assertIsDisplayed()
        compose.onNodeWithText("Comprobar espacio").assertDoesNotExist()
        compose.onNodeWithText("Reintentar").assertDoesNotExist()

        go(Routes.GOOGLE_DRIVE)
        compose.runOnIdle { container.driveAccounts.setFolder(id, null, null) }
        go(Routes.GOOGLE_DRIVE_ACCOUNT)
        waitFor("Elige una carpeta para hacer copias")
        compose.onNodeWithText("Sin elegir").assertIsDisplayed()
    }

    /** Elegir, crear y eliminar en el mismo diálogo; eliminar la que se usa deja la cuenta sin carpeta. */
    @Test
    fun theFolderPickerChoosesCreatesAndDeletes() {
        val names = mutableMapOf("f" to "Diezmos", "g" to "Otra")
        var online = true
        fun json(id: String) = """{"id":"$id","name":"${names[id]}","mimeType":"application/vnd.google-apps.folder"}"""
        send = { request ->
            if (!online) throw IOException()
            val body = when {
                "/about" in request.url -> """{"user":{"emailAddress":"u@x.com"}}"""
                request.method == "POST" -> json("n".also { names[it] = "Nueva" })
                request.method == "PATCH" -> "{}".also { names.remove(request.url.substringAfterLast('/')) }
                "files?q=" in request.url -> """{"files":[${names.keys.joinToString { json(it) }}]}"""
                else -> json(request.url.substringAfterLast('/').substringBefore('?'))
            }
            HttpResponse(200, body.encodeToByteArray())
        }
        fun waitFor(text: String) = compose.waitUntil(5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        fun folderId() = container.driveAccounts.list().single().folderId
        compose.runOnIdle {
            val id = container.driveAccounts.add("u@x.com", "a", "r", 3600)
            container.driveAccounts.setFolder(id, "f", "Diezmos")
            state.driveAccountId = id
        }
        go(Routes.GOOGLE_DRIVE_ACCOUNT)
        waitFor("Lista para hacer copias")
        compose.onNodeWithText("Diezmos").performClick()
        waitFor("En uso ahora")
        compose.onNodeWithText("En uso ahora").assertIsSelected()
        compose.onNodeWithText("En uso").assertIsNotEnabled()

        // El fallo se dice dentro del diálogo y no cambia nada.
        online = false
        compose.onNodeWithText("Otra").performClick()
        compose.onNodeWithText("Usar carpeta").performClick()
        waitFor("No se pudo comprobar la carpeta. Revisa tu conexión.")
        assertEquals("f", folderId())
        online = true
        compose.onNodeWithText("Usar carpeta").performClick()
        compose.waitUntil(5_000) { folderId() == "g" }
        compose.onNodeWithText("Usar carpeta").assertDoesNotExist()

        compose.onNodeWithText("Otra").performClick()
        compose.onNodeWithText("Nueva carpeta").performClick()
        compose.onNodeWithText("Crear").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("Nueva")
        compose.onNodeWithText("Crear").performClick()
        waitFor("Nueva")
        compose.onNodeWithText("Nueva").assertIsSelected()

        compose.onNodeWithContentDescription("Eliminar carpetas").performClick()
        compose.onNodeWithText("Eliminar").assertIsNotEnabled()
        compose.onNodeWithText("En uso ahora").performClick()
        compose.onNodeWithText("Eliminar 1").performClick()
        waitFor("Elige una carpeta para hacer copias")
        assertEquals(setOf("f", "n"), names.keys.toSet())
        assertNull(folderId())
        compose.onNodeWithText("Otra").assertDoesNotExist()
    }

    /** Una cuenta nueva estrena la carpeta que ya había en Drive, pero nunca pisa la elegida a mano. */
    @Test
    fun aNewAccountUsesItsOldFolderUnlessAnotherWasChosen() {
        val answer = """{"files":[{"id":"f","name":"Diezmos","createdTime":"2026-12-01T10:00:00.000Z"}]}"""
        fun link() = useDefaultFolder(container.driveAccounts.list().single(), container.driveAccounts, container.driveApi)
        val id = container.driveAccounts.add("u@x.com", "a", "r", 3600)
        // Sin conexión se queda sin carpeta, como antes.
        assertNull(link())
        assertNull(container.driveAccounts.list().single().folderId)
        send = { HttpResponse(200, answer.encodeToByteArray()) }
        assertEquals("Diezmos", link())
        assertEquals("f", container.driveAccounts.list().single().folderId)
        container.driveAccounts.setFolder(id, "otra", "Otra")
        assertNull(link())
        assertEquals("otra", container.driveAccounts.list().single().folderId)
    }

    /** La automática viene activada: no puede subir una copia vacía ni intentarlo sin carpeta. */
    @Test
    fun theAutomaticBackupNeedsAFolderAndSomethingToCopy() {
        val id = container.driveAccounts.add("u@x.com", "a", "r", 3600)
        container.driveAccounts.setFolder(id, "f", "Carpeta")
        assertNull(container.secondsUntilAutomaticBackup())
        container.calculations.add(1000.0, 10)
        assertEquals(0L, container.secondsUntilAutomaticBackup())
        container.driveAccounts.setFolder(id, null, null)
        assertNull(container.secondsUntilAutomaticBackup())
    }

    /** Lo que corre en segundo plano: copia si toca, y no repite hasta que vuelva a tocar. */
    @Test
    fun theAutomaticBackupUploadsOnceWhenItIsDue() {
        var uploads = 0
        send = { request ->
            if ("/upload/" in request.url) uploads++
            HttpResponse(200, """{"id":"c"}""".encodeToByteArray())
        }
        val id = container.driveAccounts.add("u@x.com", "a", "r", 3600)
        container.driveAccounts.setFolder(id, "f", "Carpeta")
        container.calculations.add(1000.0, 10)
        fun run() = runBlocking { container.runAutomaticBackup() }
        assertEquals(BackupStatus.SUCCESS, run()!!.status)
        assertNull(run())
        assertEquals(1, uploads)
        // Pasadas las 20 horas vuelve a tocar.
        container.settings.lastBackupAt = OffsetDateTime.now().minusHours(20)
        assertEquals(BackupStatus.SUCCESS, run()!!.status)
        assertEquals(2, uploads)
    }

    /** La pila de Flet solo depende de la ruta (`build_nested`), no de por dónde se llegó. */
    @Test
    fun theStackUnderAScreenIsItsParentsNotTheHistory() {
        seed()
        go(Routes.GOOGLE_DRIVE_BACKUP_DETAIL)
        assertEquals(Routes.GOOGLE_DRIVE_HISTORY, previous)
        // Tras restaurar una copia, la app vuelve a la lista: «atrás» no puede regresar al detalle.
        go(Routes.GOOGLE_DRIVE_HISTORY)
        assertEquals(Routes.BACKUP, previous)
        go(Routes.NOTES_NEW)
        assertEquals(Routes.NOTES, previous)
    }

    @Test
    fun theLeaveGuardHoldsArrowAndTabs() {
        var pending: (() -> Unit)? = null
        go(Routes.NOTES)
        go(Routes.NOTES_NEW)
        compose.runOnIdle { guard.check = { pending = it } }
        compose.onNodeWithContentDescription("Atrás").performClick()
        assertEquals(Routes.NOTES_NEW, current)
        compose.runOnIdle { pending!!() }
        assertEquals(Routes.NOTES, current)
        compose.onNodeWithContentDescription("Inicio").performClick()
        assertEquals(Routes.NOTES, current)
    }
}
