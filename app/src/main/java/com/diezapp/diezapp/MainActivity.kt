package com.diezapp.diezapp

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.rememberNavController
import com.diezapp.diezapp.data.useDefaultFolder
import com.diezapp.diezapp.ui.AppState
import com.diezapp.diezapp.ui.kit.DiezTheme
import com.diezapp.diezapp.ui.kit.LightColors
import com.diezapp.diezapp.ui.kit.ProgressDialog
import com.diezapp.diezapp.ui.kit.ToastState
import com.diezapp.diezapp.ui.nav.DiezNavHost
import com.diezapp.diezapp.ui.nav.LeaveGuard
import com.diezapp.diezapp.ui.nav.Routes
import com.diezapp.diezapp.ui.nav.go
import com.diezapp.diezapp.ui.nav.screens
import kotlinx.coroutines.async

class MainActivity : ComponentActivity() {
    /** El enlace de vuelta del OAuth de Google, mientras no se ha procesado. */
    private var oauthLink by mutableStateOf<Uri?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeLink(intent)
    }

    private fun takeLink(intent: Intent) {
        // Abrir desde recientes repite el intent con el que se creó: ese enlace ya se usó.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val data = intent.data ?: return
        if (data.scheme != "com.diezapp.diezapp" || data.host != "oauth2redirect") return
        oauthLink = data
        intent.data = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Como en Flet, una pantalla recreada empieza en Inicio; `ResumeRoute` decide si volver.
        super.onCreate(null)
        enableEdgeToEdge()
        takeLink(intent)
        val start = runCatching {
            val container = (application as DiezApp).container
            // Lee los ajustes ya: una base dañada tiene que fallar aquí, no a media pantalla.
            container.settings.load()
            container to container.resumeRoute.take()
        }
        setContent {
            start.fold(
                onSuccess = { (container, resume) -> App(container, resume) },
                onFailure = {
                    // El fondo es claro aunque el sistema esté en oscuro.
                    LaunchedEffect(Unit) { systemBars(false) }
                    FatalError(it)
                },
            )
        }
    }

    /** Cada vez que la app pasa a primer plano, no solo al arrancar. */
    override fun onStart() {
        super.onStart()
        scheduleBackups(this)
    }

    @Composable
    private fun App(container: AppContainer, resume: String?) {
        val navController = rememberNavController()
        val app = remember { AppState(container, navController, ToastState(), LeaveGuard()) }
        val dark = app.settings.themeMode == "dark"
        LaunchedEffect(dark) { systemBars(dark) }
        DiezTheme(dark) {
            DiezNavHost(app)
            if (app.searchingFolder) ProgressDialog("Google Drive", "Buscando tu carpeta de copias…", null)
        }
        LaunchedEffect(Unit) {
            if (resume != null && resume in screens) navController.go(resume)
        }
        LaunchedEffect(oauthLink) {
            val link = oauthLink ?: return@LaunchedEffect
            val params = link.queryParameterNames.associateWith { link.getQueryParameter(it).orEmpty() }
            val before = container.driveAccounts.list().map { it.id }
            val message = container.driveLink.complete(params)
            val added = container.driveAccounts.list().firstOrNull { it.id !in before }
            // La página de cuentas se construye de nuevo, aunque ya estuviera delante.
            navController.go(Routes.BACKUP)
            navController.go(Routes.GOOGLE_DRIVE)
            app.searchingFolder = added != null
            // En `background`: la búsqueda termina aunque se recree la pantalla.
            val folder = added?.let {
                container.background.async { useDefaultFolder(it, container.driveAccounts, container.driveApi) }.await()
            }
            app.searchingFolder = false
            if (folder != null) scheduleBackups(this@MainActivity)
            app.showToast(message, detail = folder?.let { "Las copias se guardarán en «$it»" })
            oauthLink = null
        }
    }
}
/** Los `system_overlay_style` de `theme.py`. */
internal fun ComponentActivity.systemBars(dark: Boolean) {
    val surface = (if (dark) com.diezapp.diezapp.ui.kit.DarkColors else LightColors).surface.toArgb()
    fun style(scrim: Int) =
        if (dark) SystemBarStyle.dark(scrim) else SystemBarStyle.light(scrim, scrim)
    enableEdgeToEdge(statusBarStyle = style(Color.TRANSPARENT), navigationBarStyle = style(surface))
}

/** `show_fatal_error`: un fallo al arrancar se ve en pantalla. */
@Composable
private fun FatalError(error: Throwable) {
    Column(
        Modifier
            .fillMaxSize()
            .background(LightColors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Text(
            "Error al iniciar la app",
            color = androidx.compose.ui.graphics.Color(0xFFF44336),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        SelectionContainer {
            Column {
                Text(error.message.orEmpty(), color = LightColors.onSurface, fontSize = 13.sp)
                Text(error.stackTraceToString(), color = LightColors.onSurface, fontSize = 11.sp)
            }
        }
    }
}
