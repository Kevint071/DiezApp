package com.diezapp.diezapp.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.diezapp.diezapp.AppContainer
import com.diezapp.diezapp.data.BackupContent
import com.diezapp.diezapp.data.DriveFile
import com.diezapp.diezapp.data.ImportMode
import com.diezapp.diezapp.data.importBackup
import com.diezapp.diezapp.domain.Calculation
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.Note
import com.diezapp.diezapp.ui.calculator.MONTH_NAMES
import com.diezapp.diezapp.ui.kit.DiezTheme
import com.diezapp.diezapp.ui.kit.ToastState
import com.diezapp.diezapp.ui.nav.DiezNavHost
import com.diezapp.diezapp.ui.nav.LeaveGuard
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.nav.go
import com.diezapp.diezapp.ui.nav.screens
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth

class NavigationTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController
    private val guard = LeaveGuard()
    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "navtest")
    private lateinit var container: AppContainer
    private lateinit var state: AppState

    @Before
    fun setUp() {
        dir.deleteRecursively()
        // Base propia y sin red: nada de esto toca los datos ni las cuentas del dispositivo.
        container = AppContainer(File(dir, "app.db"), send = { throw IOException() })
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
        assertEquals(19, screens.size)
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
        // El nombre del mes elige el mes entero.
        compose.onNodeWithText(MONTH_NAMES[LocalDate.now().monthValue - 1]).performClick()
        compose.onNodeWithText("$3.500").assertIsDisplayed()
        compose.onNodeWithText("Ver 2 cálculos").performClick()
        assertEquals(Routes.PDF_PREVIEW, current)
        compose.onNodeWithText("2 cálculos").assertIsDisplayed()
        compose.onNodeWithText("$9.000").assertDoesNotExist()
    }

    @Test
    fun driveIsARootAndItsArrowOpensSettings() {
        go(Routes.SETTINGS)
        go(Routes.GOOGLE_DRIVE)
        assertNull(previous)
        compose.onNodeWithContentDescription("Atrás").performClick()
        assertEquals(Routes.SETTINGS, current)
        assertNull(previous)
    }

    /** La pila de Flet solo depende de la ruta (`build_nested`), no de por dónde se llegó. */
    @Test
    fun theStackUnderAScreenIsItsParentsNotTheHistory() {
        seed()
        go(Routes.GOOGLE_DRIVE_BACKUP_DETAIL)
        assertEquals(Routes.GOOGLE_DRIVE_HISTORY, previous)
        // Tras restaurar una copia, la app vuelve a la lista: «atrás» no puede regresar al detalle.
        go(Routes.GOOGLE_DRIVE_HISTORY)
        assertEquals(Routes.GOOGLE_DRIVE_ACCOUNT, previous)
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
