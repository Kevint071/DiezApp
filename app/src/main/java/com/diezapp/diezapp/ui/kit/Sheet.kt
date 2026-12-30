package com.diezapp.diezapp.ui.kit

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** `ft.BottomSheet`: esquinas de 28, asa y a la altura de su contenido. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiezSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = Diez.colors.cardBg,
        contentColor = Diez.colors.onSurface,
        scrimColor = Color.Black.copy(alpha = 0.54f),
        content = content,
    )
}
