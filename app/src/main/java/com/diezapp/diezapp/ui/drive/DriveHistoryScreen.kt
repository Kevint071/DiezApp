package com.diezapp.diezapp.ui.drive

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.data.DriveException
import com.diezapp.diezapp.data.DriveFile
import com.diezapp.diezapp.data.freshToken
import com.diezapp.diezapp.domain.DriveAccount
import com.diezapp.diezapp.domain.clock
import com.diezapp.diezapp.domain.formatBytes
import com.diezapp.diezapp.domain.inLocalZone
import com.diezapp.diezapp.domain.parseDateTime
import com.diezapp.diezapp.domain.shortDate
import com.diezapp.diezapp.ui.AppScreen
import com.diezapp.diezapp.ui.LocalApp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.DiezButton
import com.diezapp.diezapp.ui.kit.DiezIconButton
import com.diezapp.diezapp.ui.kit.Pager
import com.diezapp.diezapp.ui.kit.ScrollDivider
import com.diezapp.diezapp.ui.kit.pageCount
import com.diezapp.diezapp.ui.nav.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.OffsetDateTime

private const val STALE_AFTER_DAYS = 7
private val PAGE_SIZES = listOf(5, 10, 20, 50)

private data class Copy(val file: DriveFile, val moment: OffsetDateTime?)

private sealed interface Listing {
    data object Loading : Listing
    data object Failed : Listing
    data class Loaded(val copies: List<Copy>) : Listing
}

/** `google_drive_history_page.py`: todas las copias de la carpeta, la más nueva primero. */
@Composable
fun DriveHistoryScreen() {
    val app = LocalApp.current
    val colors = Diez.colors
    val account = remember { app.container.driveAccounts.list().firstOrNull { it.id == app.driveAccountId } }
    var listing by remember { mutableStateOf<Listing>(Listing.Loading) }
    var reload by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(0) }
    var size by remember { mutableIntStateOf(10) }
    var menu by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun toTop() {
        scope.launch { scroll.animateScrollTo(0, tween(260)) }
    }

    LaunchedEffect(reload) {
        if (account?.folderId == null) return@LaunchedEffect
        listing = Listing.Loading
        val files = withContext(Dispatchers.IO) {
            try {
                freshToken(account, app.container.driveAccounts, app.container.driveApi)
                    ?.let { app.container.driveApi.listBackups(it, account.folderId) }
            } catch (_: DriveException) {
                null
            }
        }
        page = 0
        listing = if (files == null) Listing.Failed else Listing.Loaded(newestFirst(files))
    }

    AppScreen(
        Routes.GOOGLE_DRIVE_HISTORY,
        actions = {
            DiezIconButton(
                Icons.Filled.Refresh,
                "Actualizar",
                { reload++ },
                tint = colors.onSurfaceVariant,
                iconSize = 20.dp,
            )
            Box {
                DiezIconButton(
                    Icons.Rounded.Tune,
                    "Copias por página",
                    { menu = true },
                    tint = colors.onSurfaceVariant,
                    iconSize = 20.dp,
                )
                DropdownMenu(menu, { menu = false }) {
                    for (value in PAGE_SIZES) {
                        DropdownMenuItem(
                            text = { Text("$value por página") },
                            leadingIcon = {
                                if (value == size) Icon(Icons.Filled.Check, "Seleccionado") else Spacer(Modifier.size(24.dp))
                            },
                            onClick = {
                                menu = false
                                if (value != size) {
                                    // La primera fila visible sigue a la vista.
                                    page = page * size / value
                                    size = value
                                    toTop()
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
        },
    ) {
        val copies = (listing as? Listing.Loaded)?.copies.orEmpty()
        val pages = pageCount(copies.size, size)
        val index = page.coerceIn(0, pages - 1)
        val start = index * size
        val window = copies.drop(start).take(size)
        Column(Modifier.fillMaxSize().padding(top = 4.dp)) {
            ScrollDivider(scroll)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 20.dp)) {
                val retry: @Composable () -> Unit = { RetryButton { reload++ } }
                when {
                    account == null -> MessageState(
                        Icons.Outlined.PersonOff,
                        "Cuenta no encontrada",
                        "Vuelve atrás y elige una cuenta vinculada.",
                        tone = colors.error,
                    )
                    account.folderId == null -> MessageState(
                        Icons.Outlined.FolderOff,
                        "Falta la carpeta de respaldo",
                        "Elige una carpeta de Google Drive en la cuenta para empezar a guardar copias.",
                    )
                    listing == Listing.Loading -> Skeleton()
                    listing == Listing.Failed -> MessageState(
                        Icons.Outlined.CloudOff,
                        "No se pudo leer la carpeta",
                        "Revisa tu conexión o vuelve a vincular la cuenta de Google Drive.",
                        tone = colors.error,
                        action = retry,
                    )
                    copies.isEmpty() -> MessageState(
                        Icons.Outlined.Inbox,
                        "Todavía no hay copias",
                        "Usa «Respaldar ahora» en la cuenta para guardar tu primera copia en Google Drive.",
                        action = retry,
                    )
                    else -> {
                        Summary(copies)
                        BackupCard(Modifier.padding(top = 10.dp, bottom = 20.dp)) {
                            window.forEachIndexed { i, copy ->
                                BackupRow(copy) { open(app, account, copy.file) }
                                if (i < window.lastIndex) Hairline(16)
                            }
                        }
                    }
                }
            }
            Pager(index, pages, start, window.size, copies.size) { delta ->
                page = (index + delta).coerceIn(0, pages - 1)
                toTop()
            }
        }
    }
}

private fun open(app: com.diezapp.diezapp.ui.AppState, account: DriveAccount, file: DriveFile) {
    app.driveCopy = account to file
    app.go(Routes.GOOGLE_DRIVE_BACKUP_DETAIL)
}

/** Las copias sin fecha se quedan al final, para que cada página sea un tramo real de tiempo. */
private fun newestFirst(files: List<DriveFile>): List<Copy> {
    val copies = files.map { file ->
        val raw = file.modifiedTime?.ifEmpty { null } ?: file.createdTime
        Copy(file, raw?.let(::parseDateTime)?.inLocalZone())
    }
    return copies.filter { it.moment != null }.sortedByDescending { it.moment!!.toInstant() } +
        copies.filter { it.moment == null }
}

@Composable
private fun Summary(copies: List<Copy>) {
    val colors = Diez.colors
    val total = copies.sumOf { it.file.size?.toLongOrNull() ?: 0L }
    Text(
        "${copies.size} ${if (copies.size == 1) "copia" else "copias"}, ${formatBytes(total.toString())} en total",
        Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
        color = colors.onSurfaceVariant,
        fontSize = 12.sp,
    )
    val newest = copies.firstOrNull()?.moment ?: return
    if (Duration.between(newest, OffsetDateTime.now()).toDays() < STALE_AFTER_DAYS) return
    Row(
        Modifier.padding(top = 10.dp).fillMaxWidth()
            .background(colors.warningBg, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WarningAmber, null, Modifier.size(16.dp), tint = colors.warning)
        Text(
            "Hace más de una semana que no respaldas",
            Modifier.weight(1f),
            color = colors.warning,
            fontSize = 12.sp,
            fontWeight = FontWeight.W500,
        )
    }
}

/** La tarjeta de las pantallas de copias: radio 16 y aire arriba y abajo. */
@Composable
internal fun BackupCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Diez.colors.cardBg)
            .padding(vertical = 6.dp),
    ) { content() }
}

/** En oscuro `divider` se confunde con la tarjeta; por eso aquí va `outline`. */
@Composable
internal fun Hairline(horizontal: Int) {
    Box(Modifier.padding(horizontal = horizontal.dp).fillMaxWidth().height(1.dp).background(Diez.colors.outline))
}

@Composable
private fun BackupRow(copy: Copy, onClick: () -> Unit) {
    val colors = Diez.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(58.dp, 40.dp).background(colors.heroBg, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                copy.moment?.let(::clock) ?: "--:--",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.W700,
            )
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                copy.moment?.let { "${shortDate(it)} ${it.year}" } ?: copy.file.name ?: "Copia sin fecha",
                fontSize = 14.sp,
                fontWeight = FontWeight.W600,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(formatBytes(copy.file.size), color = colors.onSurfaceVariant, fontSize = 11.5.sp)
        }
        Icon(Icons.Filled.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

@Composable
private fun Skeleton() {
    Box(Modifier.padding(start = 4.dp, top = 12.dp, bottom = 14.dp)) { Placeholder(150, 11) }
    BackupCard {
        repeat(6) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                Placeholder(58, 40, radius = 10)
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Placeholder(128, 12)
                    Placeholder(64, 10)
                }
            }
        }
    }
}

@Composable
private fun Placeholder(width: Int, height: Int, radius: Int = 8) {
    Box(Modifier.size(width.dp, height.dp).background(Diez.colors.outline, RoundedCornerShape(radius.dp)))
}

@Composable
private fun MessageState(
    icon: ImageVector,
    title: String,
    message: String,
    tone: Color = Diez.colors.onSurfaceVariant,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = Diez.colors
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).background(colors.divider, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(32.dp), tint = tone)
        }
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.W600, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, color = colors.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
private fun RetryButton(onClick: () -> Unit) {
    DiezButton(
        onClick,
        container = MaterialTheme.colorScheme.secondaryContainer,
        content = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
        Text("Reintentar")
    }
}
