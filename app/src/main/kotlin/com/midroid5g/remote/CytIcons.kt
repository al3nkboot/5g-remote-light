package com.midroid5g.remote

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// The four remote icons extracted from Mi5G TV CytIcons (outline strokes on a 24 grid).
object CytIcons {
    val Back: ImageVector by lazy { icon("Back", "M15 5l-7 7 7 7", mirror = true) }
    val Home: ImageVector by lazy { icon("Home", "M4 11l8-6.5 8 6.5", "M6 9.5v10h12v-10") }
    val Mute: ImageVector by lazy { icon("Mute", "M4 9.5h3.5L12 6v12l-4.5-3.5H4z", "M16 9.5l5 5M21 9.5l-5 5") }
    val PlayPause: ImageVector by lazy { icon("PlayPause", "M4 6.5v11l7.5-5.5z", "M15.5 6.5v11M19.5 6.5v11", width = 1.8f) }

    val Remote: ImageVector by lazy { icon("Remote", "M9 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", "M12 7h.01", "M10 12h4", "M12 17h.01") }
    val Wrench: ImageVector by lazy { icon("Wrench", "M14.5 6.5a4 4 0 0 1 5.6-3.6l-3 3 1.4 2.8 3.2-.7a4 4 0 0 1-5.2 4.5L7 21.5a2.1 2.1 0 0 1-3-3l9-9a4 4 0 0 1 1.5-3z") }
    val Grid: ImageVector by lazy { icon("Grid", "M4 4h7v7H4z", "M13 4h7v7h-7z", "M4 13h7v7H4z", "M13 13h7v7h-7z") }
    val Terminal: ImageVector by lazy { icon("Terminal", "M4 5h16v14H4z", "M7 9l3 3-3 3", "M12.5 15H17") }
    val Info: ImageVector by lazy { icon("Info", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z", "M12 11v5", "M12 8h.01") }
    val Folder: ImageVector by lazy { icon("Folder", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z") }
    val File: ImageVector by lazy { icon("File", "M7 3h7l4 4v14H7z", "M14 3v4h4") }
    val Download: ImageVector by lazy { icon("Download", "M12 4v11", "M7 11l5 5 5-5", "M5 20h14") }
    val Upload: ImageVector by lazy { icon("Upload", "M12 15V4", "M7 8l5-5 5 5", "M5 20h14") }
    val Camera: ImageVector by lazy { icon("Camera", "M4 8h3l2-3h6l2 3h3v11H4z", "M12 16a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z") }
    val Power: ImageVector by lazy { icon("Power", "M12 3v8", "M6.3 6.5a8 8 0 1 0 11.4 0") }
    val Refresh: ImageVector by lazy { icon("Refresh", "M20 12a8 8 0 1 1-2.3-5.6", "M20 3v5h-5") }
    val Trash: ImageVector by lazy { icon("Trash", "M4 7h16", "M9 7V4h6v3", "M6 7l1 13h10l1-13") }
    val Search: ImageVector by lazy { icon("Search", "M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16z", "M21 21l-4.3-4.3") }
    val More: ImageVector by lazy { icon("More", "M12 5h.01", "M12 12h.01", "M12 19h.01") }
    val Chevron: ImageVector by lazy { icon("Chevron", "M9 5l7 7-7 7", mirror = true) }
    val Record: ImageVector by lazy { icon("Record", "M12 19a7 7 0 1 0 0-14 7 7 0 0 0 0 14z", "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z") }
    val Broom: ImageVector by lazy { icon("Broom", "M14 4l6 6", "M13 5l6 6-3 3H8l-4 6 6-4v-8z") }
    val Rotate: ImageVector by lazy { icon("Rotate", "M4 9a8 8 0 0 1 14-3l2 2", "M20 3v5h-5", "M20 15a8 8 0 0 1-14 3l-2-2", "M4 21v-5h5") }
    val Check: ImageVector by lazy { icon("Check", "M4 12.5l5 5L20 6.5") }
    val Mic: ImageVector by lazy { icon("Mic", "M12 15a3.5 3.5 0 0 0 3.5-3.5v-6a3.5 3.5 0 1 0-7 0v6A3.5 3.5 0 0 0 12 15z", "M5 11a7 7 0 0 0 14 0", "M12 18v3") }
    val Moon: ImageVector by lazy { icon("Moon", "M20 13.5A8.5 8.5 0 1 1 10.5 4a7 7 0 0 0 9.5 9.5z") }
    val Globe: ImageVector by lazy { icon("Globe", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z", "M3 12h18", "M12 3c2.8 2.6 4 5.6 4 9s-1.2 6.4-4 9c-2.8-2.6-4-5.6-4-9s1.2-6.4 4-9z") }
    val Activity: ImageVector by lazy { icon("Activity", "M3 12h4l3 8 4-16 3 8h4") }
    val Monitor: ImageVector by lazy { icon("Monitor", "M4 5h16v11H4z", "M9 20h6", "M12 16v4") }
    val FolderPlus: ImageVector by lazy { icon("FolderPlus", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z", "M12 11v6M9 14h6") }
    val Edit: ImageVector by lazy { icon("Edit", "M4 20h4L19 9a2.1 2.1 0 0 0-3-3L5 17z", "M13.5 6.5l3 3") }
    val Copy: ImageVector by lazy { icon("Copy", "M9 9h11v11H9z", "M5 15H4V4h11v1") }
    val Move: ImageVector by lazy { icon("Move", "M4 8h13", "M13 4l4 4-4 4", "M20 16H7", "M11 12l-4 4 4 4") }
    val Play: ImageVector by lazy { icon("Play", "M7 5l12 7-12 7z") }
    val Rewind: ImageVector by lazy { icon("Rewind", "M12 6l-8 6 8 6z", "M20 6l-8 6 8 6z") }
    val FastForward: ImageVector by lazy { icon("FastForward", "M4 6l8 6-8 6z", "M12 6l8 6-8 6z") }
    val Keyboard: ImageVector by lazy { icon("Keyboard", "M4 7h16v10H4z", "M7 10h.01", "M11 10h.01", "M15 10h.01", "M17 10h.01", "M7 14h10") }
    val Menu: ImageVector by lazy { icon("Menu", "M4 7h16", "M4 12h16", "M4 17h16") }
    val Alert: ImageVector by lazy { icon("Alert", "M12 3l10 18H2z", "M12 10v5", "M12 18.5h.01") }
    private fun icon(name: String, vararg paths: String, width: Float = 1.5f, mirror: Boolean = false): ImageVector {
        val b = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = mirror)
        for (d in paths) {
            b.addPath(
                PathParser().parsePathString(d).toNodes(),
                fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }
}
