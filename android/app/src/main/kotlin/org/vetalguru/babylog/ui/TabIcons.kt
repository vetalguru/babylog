package org.vetalguru.babylog.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Simple 24 dp line icons for the bottom tabs, drawn here so the app needs no icon library. */
object TabIcons {
    private fun icon(name: String, vararg paths: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (p in paths) addPath(addPathNodes(p), fill = SolidColor(Color.Black))
    }.build()

    /** A clock: what is happening now. */
    val now = icon(
        "now",
        "M12,2A10,10 0,1 1,2,12A10,10 0,0 1,12,2M12,4A8,8 0,1 0,20,12A8,8 0,0 0,12,4Z",
        "M11,7H13V11.6L16.2,14.8L14.8,16.2L11,12.4Z",
    )

    /** Lines of a list: the day's records. */
    val diary = icon(
        "diary",
        "M4,5H6V7H4Z M8,5H20V7H8Z",
        "M4,11H6V13H4Z M8,11H20V13H8Z",
        "M4,17H6V19H4Z M8,17H20V19H8Z",
    )

    /** Three bars. */
    val charts = icon("charts", "M4,13H8V20H4Z", "M10,4H14V20H10Z", "M16,9H20V20H16Z")

    /** A heart. */
    val health = icon(
        "health",
        "M12,21L10.6,19.7C5.4,15 2,11.9 2,8.1C2,5 4.4,2.6 7.5,2.6C9.2,2.6 10.9,3.4 12,4.7" +
            "C13.1,3.4 14.8,2.6 16.5,2.6C19.6,2.6 22,5 22,8.1C22,11.9 18.6,15 13.4,19.7Z",
    )

    /** Three dots. */
    val more = icon(
        "more",
        "M5,10A2,2 0,1 1,5,14A2,2 0,1 1,5,10Z",
        "M12,10A2,2 0,1 1,12,14A2,2 0,1 1,12,10Z",
        "M19,10A2,2 0,1 1,19,14A2,2 0,1 1,19,10Z",
    )
}
