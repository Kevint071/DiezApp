package com.diezapp.diezapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import com.diezapp.diezapp.AppContainer
import com.diezapp.diezapp.data.DriveFile
import com.diezapp.diezapp.domain.AppSettings
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.ui.conflicts.ConflictChoices
import com.diezapp.diezapp.ui.kit.BottomBar
import com.diezapp.diezapp.ui.kit.Screen
import com.diezapp.diezapp.ui.kit.ToastKind
import com.diezapp.diezapp.ui.kit.ToastState
import com.diezapp.diezapp.ui.nav.LeaveGuard
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.nav.go
import com.diezapp.diezapp.ui.nav.screens
import java.time.LocalDate

/**
 * Lo que las pantallas comparten. Los campos sin `mutableStateOf` son el `session.store` de Flet:
 * lo que una pantalla le pasa a la siguiente.
 */
class AppState(
    val container: AppContainer,
    val nav: NavHostController,
    val toast: ToastState,
    val guard: LeaveGuard,
) {
    var settings by mutableStateOf(container.settings.load())
        private set

    /** Mientras se busca en Drive la carpeta de una cuenta recién vinculada. */
    var searchingFolder by mutableStateOf(false)

    var calculationId: String? = null
    var exportRange: Pair<LocalDate, LocalDate>? = null
    var noteId: String? = null
    var driveAccountId: String? = null
    var driveCopy: Pair<DriveAccount, DriveFile>? = null
    var monthlyMonths: List<java.time.YearMonth> = emptyList()
    var monthlyIndicator = 2
    var monthlyYear = java.time.Year.now().value
    var monthlyGeneral = false
    var monthlySelected: java.time.YearMonth? = null
    var monthlyMany: Set<java.time.YearMonth> = emptySet()
    var conflictsKind = "calculations"
    var conflictIndex: Int? = null
    val conflictChoices = mutableMapOf<String, ConflictChoices>()

    /** Entre pestañas no hay transición: la barra anima su indicador desde la anterior. */
    internal var lastTab = 0

    fun saveSettings(value: AppSettings) {
        container.settings.save(value)
        settings = value
    }

    /** Flecha, pestañas y botones de la pantalla pasan por la guardia de salida. */
    fun go(route: String) = guard.run { nav.go(route) }

    fun showToast(message: String, kind: ToastKind = ToastKind.Info, detail: String? = null) =
        toast.show(message, kind, detail)
}

val LocalApp = staticCompositionLocalOf<AppState> { error("Sin AppState") }

/** La página de [route]: su título, su flecha y, en las raíces, la barra inferior. */
@Composable
fun AppScreen(
    route: String,
    title: String = screens.getValue(route).title,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    val app = LocalApp.current
    val tab = Routes.tabs.indexOf(route)
    Screen(
        title = title,
        onBack = screens.getValue(route).back?.let { back -> { app.go(back) } },
        actions = actions,
        bottomBar = if (tab < 0) bottomBar else {
            {
                val previous = remember { app.lastTab.also { app.lastTab = tab } }
                BottomBar(tab, previous) { app.go(Routes.tabs[it]) }
            }
        },
        compact = compact,
        content = content,
    )
}
