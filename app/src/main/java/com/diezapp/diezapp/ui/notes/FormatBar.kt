package com.diezapp.diezapp.ui.notes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatClear
import androidx.compose.material.icons.automirrored.rounded.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.diezapp.diezapp.ui.kit.Diez
import com.diezapp.diezapp.ui.kit.ink

private val PanelEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)

/** El nombre que se guarda en la nota (null: la del sistema) y el que se ve. */
private val FONT_CHOICES = listOf(
    null to "Normal",
    "Nunito" to "Redonda",
    "Lora" to "Clásica",
    "JetBrains Mono" to "Máquina",
    "Caveat" to "A mano",
)

/** La barra de formato de `note_editor.dart`: deshacer, panel de estilo y botones. */
@Composable
internal fun FormatBar(bar: BarState, view: NoteEditText?) {
    val colors = Diez.colors
    var panel by remember { mutableStateOf(false) }
    val isCheck = bar.list == "checked" || bar.list == "unchecked"
    Column(Modifier.fillMaxWidth().background(colors.cardBg)) {
        Line()
        Row(
            Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 8.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            HistoryButton(Icons.AutoMirrored.Rounded.Undo, "Deshacer", bar.canUndo, iconAfter = false) {
                view?.act { undo() }
            }
            HistoryButton(Icons.AutoMirrored.Rounded.Redo, "Rehacer", bar.canRedo, iconAfter = true) {
                view?.act { redo() }
            }
        }
        Line()
        AnimatedVisibility(
            panel,
            enter = expandVertically(tween(180, easing = PanelEasing), expandFrom = Alignment.Top),
            exit = shrinkVertically(tween(180, easing = PanelEasing), shrinkTowards = Alignment.Top),
        ) { StylePanel(bar, view) }
        Row(
            Modifier.fillMaxWidth().height(56.dp).horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tool("Estilo y tipo de letra", panel, { panel = !panel }, width = 60) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Aa", color = colors.onSurface, fontSize = 17.sp, fontWeight = FontWeight.W700)
                    Icon(
                        if (panel) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        null,
                        Modifier.size(16.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
            Separator()
            Tool(Icons.Rounded.FormatBold, "Negrita", bar.bold) { view?.act { toggleInline("bold") } }
            Tool(Icons.Rounded.FormatItalic, "Cursiva", bar.italic) { view?.act { toggleInline("italic") } }
            Tool(Icons.Rounded.FormatUnderlined, "Subrayado", bar.underline) {
                view?.act { toggleInline("underline") }
            }
            Tool(Icons.Rounded.FormatStrikethrough, "Tachado", bar.strike) { view?.act { toggleInline("strike") } }
            Separator()
            Tool(Icons.AutoMirrored.Rounded.FormatListBulleted, "Lista con viñetas", bar.list == "bullet") {
                view?.act { toggleList("bullet") }
            }
            Tool(Icons.Rounded.FormatListNumbered, "Lista numerada", bar.list == "ordered") {
                view?.act { toggleList("ordered") }
            }
            Tool(Icons.Rounded.Checklist, "Lista de tareas", isCheck) { view?.act { toggleCheckList() } }
            Tool(Icons.AutoMirrored.Rounded.FormatIndentDecrease, "Reducir sangría") { view?.act { indent(false) } }
            Tool(Icons.AutoMirrored.Rounded.FormatIndentIncrease, "Aumentar sangría") { view?.act { indent(true) } }
            Separator()
            Tool(Icons.Outlined.TableChart, "Tabla con fecha") { view?.insertTable() }
            Separator()
            Tool(Icons.Rounded.FormatClear, "Quitar formato") { view?.act { clearInline() } }
        }
    }
}

@Composable
private fun Line() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Diez.colors.headerDivider))
}

@Composable
private fun Separator() {
    Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(24.dp).background(Diez.colors.headerDivider))
}

@Composable
private fun HistoryButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    iconAfter: Boolean,
    onClick: () -> Unit,
) {
    val colors = Diez.colors
    val tint = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.55f)
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).ink(colors.onSurface, enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        if (!iconAfter) Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.W600)
        if (iconAfter) Icon(icon, null, Modifier.size(20.dp), tint = tint)
    }
}

@Composable
private fun Tool(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    width: Int = 44,
    content: @Composable () -> Unit,
) {
    val colors = Diez.colors
    Box(
        Modifier
            .padding(horizontal = 1.dp, vertical = 6.dp)
            .width(width.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) colors.navigationIndicator else Color.Transparent)
            .ink(colors.onSurface, onClick = onClick)
            .semantics {
                contentDescription = label
                selected = active
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Tool(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val colors = Diez.colors
    Tool(label, active, onClick) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (active) colors.primary else colors.onSurfaceVariant)
    }
}

@Composable
private fun StylePanel(bar: BarState, view: NoteEditText?) {
    val colors = Diez.colors
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val styles = listOf(
                Triple("Título", 1, 19 to FontWeight.W700),
                Triple("Subtítulo", 2, 16 to FontWeight.W600),
                Triple("Texto", null, 14 to FontWeight.W400),
            )
            for ((label, level, look) in styles) {
                val active = bar.header == level
                Chip(active, Modifier.weight(1f), { view?.act { setHeader(level.takeUnless { active }) } }) {
                    Text(
                        label,
                        color = if (active) colors.primary else colors.onSurface,
                        fontSize = look.first.sp,
                        fontWeight = look.second,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.height(64.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((family, label) in FONT_CHOICES) {
                val active = bar.font == family
                Chip(active, Modifier.width(76.dp).fillMaxHeight(), { view?.act { setFont(family) } }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Aa",
                            color = colors.onSurface,
                            fontFamily = family?.let { FontFamily(Font(NOTE_FONTS.getValue(it), FontWeight.W600)) },
                            fontSize = if (family == "Caveat") 26.sp else 20.sp,
                            fontWeight = FontWeight.W600,
                        )
                        Text(
                            label,
                            color = if (active) colors.primary else colors.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.W700 else FontWeight.W500,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(active: Boolean, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = Diez.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (active) colors.navigationIndicator else Color.Transparent)
            .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.headerDivider, shape)
            .ink(colors.onSurface, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}
