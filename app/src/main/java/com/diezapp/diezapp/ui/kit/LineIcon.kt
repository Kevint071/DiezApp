package com.diezapp.diezapp.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Icono de línea en dos capas: [line] es el trazo y [fill] el interior, que solo se tiñe al
 * seleccionarlo. [body] es la silueta que se rellena; con [outlined] a false no se traza, porque
 * [details] ya trae su contorno.
 */
class LineIcon(body: String, details: String = "", outlined: Boolean = true) {
    val line = vector("line") {
        addPath(
            addPathNodes(if (outlined) "$body $details" else details),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }

    // EvenOdd: la puerta de la casa y el centro del engranaje quedan huecos.
    val fill = vector("fill") {
        addPath(addPathNodes(body), PathFillType.EvenOdd, fill = SolidColor(Color.Black))
    }

    private fun vector(name: String, paths: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(paths).build()
}

/** Trazados de Lucide (lucide.dev, licencia ISC), como la flecha de atrás. */
object LineIcons {
    val Home = LineIcon(
        "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z " +
            "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
    )
    val History = LineIcon(
        "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z",
        "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5 M12 7v5l4 2",
        outlined = false,
    )
    val Export = LineIcon(
        "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",
        "M14 2v4a2 2 0 0 0 2 2h4 M12 18v-6 M9 15l3 3 3-3",
    )

    /** La nota de Lucide con el doblez abajo y dos renglones, como la del dibujo de Notas. */
    val Note = LineIcon(
        "M16 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v11Z",
        "M15 21v-4a2 2 0 0 1 2-2h4 M8 8h8 M8 12h4",
    )
    val Settings = LineIcon(
        "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 " +
            "2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 " +
            "2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 " +
            "2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915 " +
            "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z",
    )
    val Wallet = LineIcon(
        "M5 3h13a1 1 0 0 1 1 1v3h1a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        "M19 7V4a1 1 0 0 0-1-1H5a2 2 0 0 0 0 4h15a1 1 0 0 1 1 1v4h-3a2 2 0 0 0 0 4h3a1 1 0 0 0 1-1v-2a1 1 0 0 0-1-1 " +
            "M3 5v14a2 2 0 0 0 2 2h15a1 1 0 0 0 1-1v-4",
        outlined = false,
    )
    val HandHeart = LineIcon(
        "M14.45 13.39l5.05-4.694C20.196 8 21 6.85 21 5.75a2.75 2.75 0 0 0-4.797-1.837.276.276 0 0 1-.406 0" +
            "A2.75 2.75 0 0 0 11 5.75c0 1.2.802 2.248 1.5 2.946L16 11.95",
        "M11 14h2a2 2 0 0 0 0-4h-3c-.6 0-1.1.2-1.4.6L3 16 M2 15l6 6 " +
            "M7 20l1.6-1.4c.3-.4.8-.6 1.4-.6h4c1.1 0 2.1-.4 2.8-1.2l4.6-4.4a1 1 0 0 0-2.75-2.91",
    )
    val Percent = LineIcon(
        "M6.5 4a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z M17.5 15a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z",
        "M19 5L5 19",
    )
    val PiggyBank = LineIcon(
        "M11 17h3v2a1 1 0 0 0 1 1h2a1 1 0 0 0 1-1v-3a3.16 3.16 0 0 0 2-2h1a1 1 0 0 0 1-1v-2a1 1 0 0 0-1-1h-1" +
            "a5 5 0 0 0-2-4V3a4 4 0 0 0-3.2 1.6l-.3.4H11a6 6 0 0 0-6 6v1a5 5 0 0 0 2 4v3a1 1 0 0 0 1 1h2a1 1 0 0 0 1-1z",
        "M16 10h.01 M2 8v1a2 2 0 0 0 2 2h1",
    )
}
