package com.festmesh.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * FestMesh's own icon set: one consistent line style (24 grid, 2 px round strokes), so the app
 * doesn't mix Material defaults and emoji. Tint them like any Icon.
 */
object FmIcons {
    val Map = line("M3 6.5 9 4l6 2.5L21 4v13.5L15 20l-6-2.5L3 20z", "M9 4v13.5", "M15 6.5V20")
    val Chat = line("M5 4.5h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-8l-5 3.5v-3.5H5a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2z")
    val Crew = line(
        "M9 4.5a3.25 3.25 0 1 0 0 6.5a3.25 3.25 0 1 0 0-6.5z",
        "M2.5 20c0-3.6 2.9-6.2 6.5-6.2s6.5 2.6 6.5 6.2",
        "M15.5 4.8a3.2 3.2 0 0 1 0 6",
        "M18 14.2c2 0.8 3.5 2.9 3.5 5.8",
    )
    val Mesh = line(
        "M12 4.5a1.8 1.8 0 1 0 0 3.6a1.8 1.8 0 1 0 0-3.6z",
        "M5 15.5a1.8 1.8 0 1 0 0 3.6a1.8 1.8 0 1 0 0-3.6z",
        "M19 15.5a1.8 1.8 0 1 0 0 3.6a1.8 1.8 0 1 0 0-3.6z",
        "M11 8 6 15.6", "M13 8l5 7.6", "M6.8 17.3h10.4",
    )
    val Search = line("M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13z", "M15.5 15.5 20.5 20.5")
    val Locate = line(
        "M12 6.5a5.5 5.5 0 1 0 0 11a5.5 5.5 0 1 0 0-11z",
        "M12 2.5v4", "M12 17.5v4", "M2.5 12h4", "M17.5 12h4",
    )
    val Close = line("M6 6l12 12", "M18 6 6 18")
    val Back = line("M15 5l-7 7 7 7")
    val Send = line("M4 12 20 4l-4.5 16-3.5-6.5z", "M12 13.5 20 4")
    val Flag = line("M5.5 21V4", "M5.5 4.5h11l-2.5 4 2.5 4h-11")
    val Pin = line("M12 21s-6.5-6-6.5-11a6.5 6.5 0 0 1 13 0c0 5-6.5 11-6.5 11z", "M12 7.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z")
    val Navigate = line("M12 3 19 20l-7-3.5L5 20z")
    val Qr = line(
        "M4 4h6v6H4z", "M14 4h6v6h-6z", "M4 14h6v6H4z",
        "M14 14h2.5", "M20 14v2.5", "M14 18v2", "M17.5 17.5H20V20h-2.5z",
    )
    val Scan = line("M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8", "M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8", "M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16", "M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16", "M7.5 12h9")
    val Sos = line("M12 3.5 21.5 20h-19z", "M12 9.5v5", "M12 17.2v0.3")
    val Shield = line("M12 3 19.5 6v5.5c0 4.6-3.2 8.2-7.5 9.5-4.3-1.3-7.5-4.9-7.5-9.5V6z", "M12 8.5v5", "M9.5 11h5")
    val Lock = line("M6 11h12v9.5H6z", "M8.5 11V8a3.5 3.5 0 0 1 7 0v3", "M12 14.5v2.5")
    val Check = line("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M8 12.2l2.7 2.7L16.2 9.4")
    val Bell = line("M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15z", "M10 20.5a2 2 0 0 0 4 0")

    // Place types (for places that have no printed number or letter)
    val Cocktail = line("M4.5 4.5h15L12 13z", "M12 13v7", "M8 20.5h8")
    val Cross = fill("M9.5 3.5h5v6h6v5h-6v6h-5v-6h-6v-5h6z")
    val Mic = line("M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3z", "M5.5 11a6.5 6.5 0 0 0 13 0", "M12 17.5V21")
    val Food = line("M7 3v18", "M4.5 3v5a2.5 2.5 0 0 0 5 0V3", "M17 21V3c-2.2 1.2-3.5 4-3.5 7.5H17")
    val Toilet = line(
        "M7.5 3.5a1.6 1.6 0 1 0 0 3.2a1.6 1.6 0 1 0 0-3.2z", "M5.5 9h4v6h-1v5.5h-2V15h-1z",
        "M16.5 3.5a1.6 1.6 0 1 0 0 3.2a1.6 1.6 0 1 0 0-3.2z", "M16.5 9l3 7h-6z", "M15.5 16v4.5", "M17.5 16v4.5",
    )
    val Door = line("M5 21V4.5A1.5 1.5 0 0 1 6.5 3H17a1.5 1.5 0 0 1 1.5 1.5V21", "M3 21h18", "M14.5 12v0.5")
    val Note = line("M9 18V5l11-2v13", "M6.5 15.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z", "M17.5 13.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z")
    val Star = line("M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-.8z")
    val Cup = line("M5 8h11v6a5 5 0 0 1-5 5h-1a5 5 0 0 1-5-5z", "M16 9.5h1.5a2.5 2.5 0 0 1 0 5H16", "M8.5 3.5v2", "M12 3.5v2")
    val Bag = line("M5 7.5h14l-1 13H6z", "M9 10V6.5a3 3 0 0 1 6 0V10")
    val Info = line("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 11v5.5", "M12 7.8v0.4")
    val Ball = line("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M3.5 10c3 1.2 6 1.2 8.5 0s5.5-1.2 8.5 0", "M12 3c-2.5 3-2.5 15 0 18")
    val Wave = line("M3 9c2-2 4-2 6 0s4 2 6 0 4-2 6 0", "M3 15c2-2 4-2 6 0s4 2 6 0 4-2 6 0")
    val Spark = line("M12 3v4", "M12 17v4", "M3 12h4", "M17 12h4", "M5.6 5.6l2.8 2.8", "M15.6 15.6l2.8 2.8", "M18.4 5.6l-2.8 2.8", "M8.4 15.6l-2.8 2.8")
    val Dot = fill("M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z")

    // Small printed map symbols (FestivalMap badges)
    val Cash = line("M3 7h18v10H3z", "M12 9.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z", "M6 10v4", "M18 10v4")
    val Atm = line("M3.5 6.5h17v11h-17z", "M3.5 10h17", "M7 14h4")
    val Enter = line("M11 4h7.5A1.5 1.5 0 0 1 20 5.5v13a1.5 1.5 0 0 1-1.5 1.5H11", "M3.5 12H14.5", "M11 8.5 14.5 12 11 15.5")
    val Heart = line("M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20z")
    val Ticket = line("M4 7h16v3a2 2 0 0 0 0 4v3H4v-3a2 2 0 0 0 0-4z", "M14.5 7.5v1.5", "M14.5 11.25v1.5", "M14.5 15v1.5")

    private fun line(vararg paths: String): ImageVector = build(paths, stroke = true)
    private fun fill(vararg paths: String): ImageVector = build(paths, stroke = false)

    private fun build(paths: Array<out String>, stroke: Boolean): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = addPathNodes(d),
                    fill = if (stroke) null else SolidColor(Color.Black),
                    stroke = if (stroke) SolidColor(Color.Black) else null,
                    strokeLineWidth = if (stroke) 2f else 0f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
