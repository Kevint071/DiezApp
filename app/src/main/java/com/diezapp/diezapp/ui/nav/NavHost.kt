package com.diezapp.diezapp.ui.nav

import android.graphics.Path
import android.view.animation.PathInterpolator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.calculations.CalculationDetailScreen
import com.diezapp.diezapp.ui.calculations.ExportScreen
import com.diezapp.diezapp.ui.calculations.HistoryScreen
import com.diezapp.diezapp.ui.calculations.PdfPreviewScreen
import com.diezapp.diezapp.ui.calculator.CalculatorScreen
import com.diezapp.diezapp.ui.drive.BackupDetailScreen
import com.diezapp.diezapp.ui.drive.DriveAccountScreen
import com.diezapp.diezapp.ui.drive.DriveHistoryScreen
import com.diezapp.diezapp.ui.drive.DriveScreen
import com.diezapp.diezapp.ui.home.HomeScreen
import com.diezapp.diezapp.ui.conflicts.ConflictDetailScreen
import com.diezapp.diezapp.ui.conflicts.ConflictsScreen
import com.diezapp.diezapp.ui.monthly.MonthlyBreakdownScreen
import com.diezapp.diezapp.ui.monthly.MonthlyScreen
import com.diezapp.diezapp.ui.notes.NoteEditorScreen
import com.diezapp.diezapp.ui.notes.NotesScreen
import com.diezapp.diezapp.ui.settings.BackupScreen
import com.diezapp.diezapp.ui.settings.SettingsScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.NavigationBarHeight
import com.diezapp.diezapp.ui.kit.ToastHost

/**
 * La guardia de cambios sin guardar: flecha, pestañas y «atrás» pasan por aquí. La pantalla la
 * pone con [LeaveGuardEffect] y decide si llama a `proceed`.
 */
class LeaveGuard {
    var check: ((proceed: () -> Unit) -> Unit)? = null

    fun run(proceed: () -> Unit) {
        check?.invoke(proceed) ?: proceed()
    }
}

@Composable
fun LeaveGuardEffect(guard: LeaveGuard, onBack: () -> Unit, check: (proceed: () -> Unit) -> Unit) {
    DisposableEffect(guard, check) {
        guard.check = check
        onDispose { if (guard.check === check) guard.check = null }
    }
    BackHandler { guard.run(onBack) }
}

/**
 * `page.navigate`. Como en Flet (`build_nested`), la pila solo depende de la ruta: debajo de una
 * pantalla están sus padres, venga de donde venga. Si ya está en la pila se vuelve a ella. Una
 * pestaña sustituye toda la pila, así que la pantalla se reconstruye y «atrás» cierra la app.
 */
fun NavController.go(route: String) {
    if (currentDestination?.route == route || popBackStack(route, inclusive = false)) return
    if (route in Routes.tabs) {
        navigate(route) { popUpTo(graph.id) { inclusive = true } }
    } else {
        go(screens.getValue(route).back!!)
        navigate(route)
    }
}

// `FadeForwardsPageTransitionsBuilder` de Flutter: 450 ms, un cuarto de ancho y
// `easeInOutCubicEmphasized`. La que entra funde en el primer 75 % y la que sale en el 25 %.
private const val DURATION = 450
private val Emphasized = Path().run {
    moveTo(0f, 0f)
    cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
    cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
    PathInterpolator(this)
}.let { Easing(it::getInterpolation) }

private val slide = tween<androidx.compose.ui.unit.IntOffset>(DURATION, easing = Emphasized)
private val appear = fadeIn(tween(DURATION * 3 / 4, easing = LinearEasing))
private val vanish = fadeOut(tween(DURATION / 4, easing = LinearEasing))
private val popEnter = slideInHorizontally(slide) { -it / 4 } + appear
private val popExit = slideOutHorizontally(slide) { it / 4 } + vanish

/** Entre pestañas no hay animación. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() =
    initialState.destination.route in Routes.tabs && targetState.destination.route in Routes.tabs

@Composable
fun DiezNavHost(app: AppState) {
    val navController = app.nav
    val entry by navController.currentBackStackEntryAsState()
    CompositionLocalProvider(LocalApp provides app) {
        // Flutter pinta `surface` detrás de las dos páginas mientras se cruzan.
        Box(Modifier.fillMaxSize().background(Diez.colors.surface)) {
            NavHost(
                navController,
                startDestination = Routes.HOME,
                enterTransition = {
                    if (betweenTabs()) EnterTransition.None else slideInHorizontally(slide) { it / 4 } + appear
                },
                exitTransition = {
                    if (betweenTabs()) ExitTransition.None else slideOutHorizontally(slide) { -it / 4 } + vanish
                },
                popEnterTransition = { popEnter },
                popExitTransition = { popExit },
                // Sin esto, el gesto de atrás del sistema encoge la pantalla en vez de deslizarla.
                predictivePopEnterTransition = { popEnter },
                predictivePopExitTransition = { popExit },
            ) {
                screens.keys.forEach { route -> composable(route) { Page(route) } }
            }
            val onTab = entry?.destination?.route in Routes.tabs
            ToastHost(
                app.toast,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (onTab) NavigationBarHeight else 0.dp),
            )
        }
    }
}

@Composable
private fun Page(route: String) {
    when (route) {
        Routes.HOME -> HomeScreen()
        Routes.CALCULATOR -> CalculatorScreen()
        Routes.SAVED -> HistoryScreen()
        Routes.SAVED_DETAIL, Routes.PDF_PREVIEW_DETAIL -> CalculationDetailScreen(route)
        Routes.PDF_EXPORT -> ExportScreen()
        Routes.PDF_PREVIEW -> PdfPreviewScreen()
        Routes.MONTHLY -> MonthlyScreen()
        Routes.MONTHLY_BREAKDOWN -> MonthlyBreakdownScreen()
        Routes.SETTINGS -> SettingsScreen()
        Routes.BACKUP -> BackupScreen()
        Routes.SETTINGS_CONFLICTS -> ConflictsScreen()
        Routes.SETTINGS_CONFLICT_DETAIL -> ConflictDetailScreen()
        Routes.NOTES -> NotesScreen()
        Routes.NOTES_NEW, Routes.NOTES_DETAIL -> NoteEditorScreen(route)
        Routes.GOOGLE_DRIVE -> DriveScreen()
        Routes.GOOGLE_DRIVE_ACCOUNT -> DriveAccountScreen()
        Routes.GOOGLE_DRIVE_HISTORY -> DriveHistoryScreen()
        Routes.GOOGLE_DRIVE_BACKUP_DETAIL -> BackupDetailScreen()
        else -> AppScreen(route) {}
    }
}
