package com.diezapp.diezapp.ui.nav

/** `navigation/routes.py`. */
object Routes {
    const val HOME = "/"
    const val CALCULATOR = "/calculator"
    const val SAVED = "/saved"
    const val SAVED_DETAIL = "/saved/detail"
    const val PDF_EXPORT = "/pdf-export"
    const val PDF_PREVIEW = "/pdf-export/preview"
    const val PDF_PREVIEW_DETAIL = "/pdf-export/preview/detail"
    const val NOTES = "/notes"
    const val NOTES_NEW = "/notes/new"
    const val NOTES_DETAIL = "/notes/detail"
    const val MONTHLY = "/monthly"
    const val MONTHLY_BREAKDOWN = "/monthly/breakdown"
    const val SETTINGS = "/settings"
    const val BACKUP = "/settings/backup"
    const val SETTINGS_CONFLICTS = "/settings/conflicts"
    const val SETTINGS_CONFLICT_DETAIL = "/settings/conflicts/detail"
    const val GOOGLE_DRIVE = "/google-drive"
    const val GOOGLE_DRIVE_ACCOUNT = "/google-drive/account"
    const val GOOGLE_DRIVE_HISTORY = "/google-drive/history"
    const val GOOGLE_DRIVE_BACKUP_DETAIL = "/google-drive/backup"

    /** Las pestañas, en el orden de la barra inferior. */
    val tabs = listOf(HOME, SAVED, PDF_EXPORT, NOTES, SETTINGS)
}

class ScreenSpec(val title: String, val back: String? = null)

/** Título y destino de la flecha de cada ruta. Las pantallas reales llegan en la fase 4. */
val screens: Map<String, ScreenSpec> = with(Routes) {
    mapOf(
        HOME to ScreenSpec("Inicio"),
        CALCULATOR to ScreenSpec("Distribución", HOME),
        SAVED to ScreenSpec("Cálculos guardados"),
        SAVED_DETAIL to ScreenSpec("Cálculo", SAVED),
        PDF_EXPORT to ScreenSpec("Exportar PDF"),
        PDF_PREVIEW to ScreenSpec("Vista previa", PDF_EXPORT),
        PDF_PREVIEW_DETAIL to ScreenSpec("Cálculo", PDF_PREVIEW),
        NOTES to ScreenSpec("Notas"),
        NOTES_NEW to ScreenSpec("Nueva nota", NOTES),
        NOTES_DETAIL to ScreenSpec("Nota", NOTES),
        MONTHLY to ScreenSpec("Detalle Balances", HOME),
        MONTHLY_BREAKDOWN to ScreenSpec("Desglose de 21%", MONTHLY),
        SETTINGS to ScreenSpec("Configuración"),
        BACKUP to ScreenSpec("Copia de seguridad", SETTINGS),
        SETTINGS_CONFLICTS to ScreenSpec("Resolver conflictos", BACKUP),
        SETTINGS_CONFLICT_DETAIL to ScreenSpec("Conflicto 1", SETTINGS_CONFLICTS),
        GOOGLE_DRIVE to ScreenSpec("Cuentas de Google", BACKUP),
        GOOGLE_DRIVE_ACCOUNT to ScreenSpec("Cuenta de respaldo", GOOGLE_DRIVE),
        GOOGLE_DRIVE_HISTORY to ScreenSpec("Copias en Drive", BACKUP),
        GOOGLE_DRIVE_BACKUP_DETAIL to ScreenSpec("Detalle de copia", GOOGLE_DRIVE_HISTORY),
    )
}
