package com.diezapp.diezapp.ui.kit

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** La línea bajo la cabecera: aparece solo al pasar de 1 de scroll. */
@Composable
fun ScrollDivider(state: ScrollState) {
    val one = with(LocalDensity.current) { 1.dp.toPx() }
    val scrolled by remember(state, one) { derivedStateOf { state.value > one } }
    Line(scrolled)
}

@Composable
fun ScrollDivider(state: LazyListState) {
    val one = with(LocalDensity.current) { 1.dp.toPx() }
    val scrolled by remember(state, one) {
        derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > one }
    }
    Line(scrolled)
}

@Composable
private fun Line(scrolled: Boolean) {
    val color = if (scrolled) Diez.colors.headerDivider else Color.Transparent
    Box(Modifier.fillMaxWidth().height(1.dp).background(color))
}
