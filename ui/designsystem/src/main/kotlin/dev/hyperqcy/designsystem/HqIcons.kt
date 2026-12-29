package dev.hyperqcy.designsystem

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * HyperQCY's own line icons.
 *
 * One 24-unit grid, one 1.7-unit stroke, round caps: every row, tile and button draws from this
 * set, so the interface reads as one hand no matter which component family is active.
 */
object HqIcons {
    /** Over-ear headset. */
    val Headset by icon("Headset", "M4 15v-2a8 8 0 0 1 16 0v2", "M4 15.5a2 2 0 0 1 2-2h.5a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H6a2 2 0 0 1-2-2z", "M20 15.5a2 2 0 0 0-2-2h-.5a1 1 0 0 0-1 1v4a1 1 0 0 0 1 1h.5a2 2 0 0 0 2-2z")

    /** Sound held back behind a wall. */
    val NoiseCancel by icon("NoiseCancel", "M12 5v14", "M8.5 8.5v7", "M15.5 8.5v7", "M5 11v2", "M19 11v2", "M4 4l16 16")

    /** Sound passing through. */
    val Transparency by icon("Transparency", "M3 9c2.2-2 4.3-2 6 0s3.8 2 6 0 3.8-2 6 0", "M3 15c2.2-2 4.3-2 6 0s3.8 2 6 0 3.8-2 6 0")

    val Wind by icon("Wind", "M3 9h10.5a2.5 2.5 0 1 0-2.4-3.2", "M3 13h15a2.5 2.5 0 1 1-2.4 3.2", "M3 17h7.5a1.8 1.8 0 1 1-1.7 2.3")

    /** Switched off / passive. */
    val Off by icon("Off", "M12 4v7", "M7.6 7a7 7 0 1 0 8.8 0")

    /** Follows the surroundings. */
    val Adaptive by icon("Adaptive", "M12 4l1.7 4.8L18.5 10.500l-4.8 1.7L12 17l-1.7-4.8L5.5 10.500l4.8-1.700z", "M18.500 15.500v4", "M16.500 17.500h4")

    val Equalizer by icon("Equalizer", "M6 4v5", "M6 13v7", "M12 4v9", "M12 17v3", "M18 4v3", "M18 11v9", "M4 11h4", "M10 15h4", "M16 9h4")
    val Touch by icon("Touch", "M9 11.500V6a1.700 1.700 0 0 1 3.400 0v5", "M12.400 11a1.600 1.600 0 0 1 3.200 0v1", "M15.600 12a1.500 1.500 0 0 1 3 0v3.500a5 5 0 0 1-5 5h-1.300a5 5 0 0 1-4-2l-3-4.200a1.500 1.500 0 0 1 2.300-1.900L9 14", "M6.500 7.500a4.200 4.200 0 0 1 8.200-1.500")
    val Nod by icon("Nod", "M12 5.500a5 5 0 0 1 5 5v2a5 5 0 0 1-10 0v-2a5 5 0 0 1 5-5z", "M3.500 9v6", "M2 13.500L3.500 15 5 13.500", "M20.500 15V9", "M19 10.500L20.500 9l1.500 1.500")
    val Wear by icon("Wear", "M8 15.500a6 6 0 1 1 9.500-5c0 4-3.500 4.300-3.500 7.500a2.700 2.700 0 0 1-5 1.400", "M9.800 10.500a2.200 2.200 0 1 1 3.700 1.600c-.9.900-1.500 1.400-1.500 2.400")
    val Game by icon("Game", "M8 7h8a5 5 0 0 1 4.900 4l.8 4a2.600 2.600 0 0 1-4.600 2.100L15.500 15h-7l-1.600 2.100A2.600 2.600 0 0 1 2.300 15l.8-4A5 5 0 0 1 8 7z", "M8.500 9.800v2.800", "M7.100 11.200h2.800", "M15.800 10.200v.01", "M17.300 12.200v.01")
    val Moon by icon("Moon", "M19.500 14.200A8 8 0 1 1 9.800 4.500a6.300 6.300 0 0 0 9.700 9.700z")
    val Quality by icon("Quality", "M4 12h2l2-5 3 11 3-14 2.500 10 1.500-2h2")
    val Devices by icon("Devices", "M6 3.500h6a1.500 1.500 0 0 1 1.500 1.500v3", "M13.500 20H6a1.500 1.500 0 0 1-1.500-1.500V5A1.500 1.500 0 0 1 6 3.500", "M12.500 11h6a1.500 1.500 0 0 1 1.500 1.500v6a1.500 1.500 0 0 1-1.500 1.500h-6a1.500 1.500 0 0 1-1.500-1.500v-6a1.500 1.500 0 0 1 1.500-1.500z")
    val Power by icon("Power", "M12 3.500v8", "M7.200 6.800a7.500 7.500 0 1 0 9.600 0")
    val Light by icon("Light", "M9.500 17.500h5", "M10.500 20.500h3", "M9.500 17.500c0-2-3-3.200-3-7a5.500 5.500 0 0 1 11 0c0 3.800-3 5-3 7")
    val Alarm by icon("Alarm", "M12 6.500a7 7 0 1 1 0 14 7 7 0 0 1 0-14z", "M12 10v3.700l2.300 1.500", "M3.500 6.500L6.500 4", "M20.500 6.500L17.500 4")
    val Phone by icon("Phone", "M8 3h8a1.800 1.800 0 0 1 1.800 1.800v14.400A1.800 1.800 0 0 1 16 21H8a1.800 1.800 0 0 1-1.800-1.800V4.800A1.800 1.800 0 0 1 8 3z", "M10.800 18h2.400")
    val Bolt by icon("Bolt", "M13 3L5.500 13.500H11L10 21l8-11h-5.700z")
    val Lab by icon("Lab", "M9.500 3.500h5", "M10.500 3.500v5.800L5.400 18a1.800 1.800 0 0 0 1.600 2.700h10a1.800 1.800 0 0 0 1.600-2.700l-5.100-8.700V3.500", "M8 15h8")
    val Palette by icon("Palette", "M12 3.500a8.500 8.500 0 1 0 0 17c1.500 0 1.900-1 1.500-2-.6-1.600.3-2.800 2-2.800h1.700c2 0 3.300-1.400 3.300-3.600C20.500 7.200 16.700 3.500 12 3.500z", "M7.800 11.500v.01", "M10.300 7.800v.01", "M14.700 8v.01")
    val Info by icon("Info", "M12 3.500a8.500 8.500 0 1 1 0 17 8.500 8.500 0 0 1 0-17z", "M12 11v5", "M12 8v.01")
    val Tune by icon("Tune", "M4 7.500h9", "M17 7.500h3", "M4 16.500h3", "M11 16.500h9", "M15 5.500a2 2 0 1 1 0 4 2 2 0 0 1 0-4z", "M9 14.500a2 2 0 1 1 0 4 2 2 0 0 1 0-4z")
    val Usb by icon("Usb", "M12 20V4", "M9.800 6L12 3.500 14.200 6", "M12 16l-4.500-3v-2", "M12 14l4.500-3V9", "M6 9.500h3v-2H6z", "M12 20v.500")
    val Chip by icon("Chip", "M8 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", "M9.500 3v3", "M14.500 3v3", "M9.500 18v3", "M14.500 18v3", "M3 9.500h3", "M3 14.500h3", "M18 9.500h3", "M18 14.500h3")
    val Spatial by icon("Spatial", "M12 9.500a2.500 2.500 0 1 1 0 5 2.500 2.500 0 0 1 0-5z", "M7.200 7.200a6.800 6.800 0 0 0 0 9.600", "M16.800 7.200a6.800 6.800 0 0 1 0 9.600", "M4.300 4.800a10.300 10.300 0 0 0 0 14.400", "M19.700 4.800a10.300 10.300 0 0 1 0 14.400")
    val Link by icon("Link", "M10 14a4 4 0 0 0 5.700 0l3-3A4 4 0 0 0 13 5.300l-1 1", "M14 10a4 4 0 0 0-5.700 0l-3 3a4 4 0 0 0 5.700 5.700l1-1")
    val Refresh by icon("Refresh", "M19.500 12a7.500 7.500 0 1 1-2.200-5.300L19.500 9", "M19.500 4.500V9H15")
    val Bluetooth by icon("Bluetooth", "M7 8l10 8-5 4.500v-17L17 8 7 16")
    val Search by icon("Search", "M11 4.500a6.500 6.500 0 1 1 0 13 6.500 6.500 0 0 1 0-13z", "M15.800 15.800L20 20")
    val Check by icon("Check", "M5 12.500l4.500 4.500L19 7.500")
    val Chevron by icon("Chevron", "M9.500 6l6 6-6 6")
    val Close by icon("Close", "M6 6l12 12", "M18 6L6 18")
    val Plus by icon("Plus", "M12 5v14", "M5 12h14")
    val Trash by icon("Trash", "M4.500 7h15", "M9.500 7V4.500h5V7", "M6.500 7l.8 12a1.500 1.500 0 0 0 1.500 1.500h6.400a1.500 1.500 0 0 0 1.500-1.500l.8-12", "M10.200 11v5.500", "M13.800 11v5.500")
    val Edit by icon("Edit", "M4.500 19.500l1-4L16 5a2.100 2.100 0 0 1 3 3L8.500 18.500z", "M14 7l3 3")
    val Warning by icon("Warning", "M12 4.500l8.500 15h-17z", "M12 10.500v4", "M12 17v.01")
    val Share by icon("Share", "M12 15V4", "M8 7.500L12 3.500l4 4", "M5 13v5a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-5")
    val Paste by icon("Paste", "M9 5H7a1.500 1.500 0 0 0-1.500 1.500v12A1.500 1.500 0 0 0 7 20h10a1.500 1.500 0 0 0 1.500-1.500v-12A1.500 1.500 0 0 0 17 5h-2", "M9.500 3.500h5v3h-5z", "M9 12h6", "M9 15.500h4")
    val Globe by icon("Globe", "M12 3.500a8.500 8.500 0 1 1 0 17 8.500 8.500 0 0 1 0-17z", "M3.500 12h17", "M12 3.500c5 5.500 5 11.500 0 17", "M12 3.500c-5 5.500-5 11.500 0 17")
    val Code by icon("Code", "M8.500 7.500L4 12l4.500 4.500", "M15.500 7.500L20 12l-4.500 4.500")
    val Reset by icon("Reset", "M4.500 12a7.500 7.500 0 1 0 2.200-5.300L4.500 9", "M4.500 4.500V9H9")
    val Volume by icon("Volume", "M4 10v4h3l4.500 3.500v-11L7 10z", "M15 9.500a3.500 3.500 0 0 1 0 5", "M17.500 7a7 7 0 0 1 0 10")
    val Spark by icon("Spark", "M12 3.500l2 6.500 6.500 2-6.500 2-2 6.500-2-6.500-6.500-2L10 10z")
    val Place by icon("Place", "M12 20.500c-4-4-6.500-7.200-6.500-10.500a6.500 6.500 0 0 1 13 0c0 3.300-2.500 6.500-6.500 10.500z", "M12 7.800a2.200 2.200 0 1 1 0 4.400 2.200 2.200 0 0 1 0-4.400z")
    val Battery by icon("Battery", "M5.500 8h11a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2v-4a2 2 0 0 1 2-2z", "M21 11v2", "M7 11v2", "M10 11v2")
    val Apps by icon("Apps", "M5 4.500h4.500V9H5z", "M14.500 4.500H19V9h-4.500z", "M5 15h4.500v4.500H5z", "M14.500 15H19v4.500h-4.500z")
    val Widget by icon("Widget", "M6 4.500h12a1.500 1.500 0 0 1 1.500 1.500v12a1.500 1.500 0 0 1-1.500 1.500H6A1.500 1.500 0 0 1 4.500 18V6A1.500 1.500 0 0 1 6 4.500z", "M4.500 12h15", "M12 12v7.500")
    val Save by icon("Save", "M12 4v10.500", "M8 11l4 4 4-4", "M5 15.500v2.500a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-2.500")
    val Mic by icon("Mic", "M12 3.500a2.500 2.500 0 0 1 2.500 2.500v5a2.500 2.500 0 0 1-5 0V6A2.500 2.500 0 0 1 12 3.500z", "M6.500 11a5.500 5.500 0 0 0 11 0", "M12 16.500V20")
    val Music by icon("Music", "M9.500 17V6l9-2v11", "M7 14.500a2.500 2.500 0 1 1 0 5 2.500 2.500 0 0 1 0-5z", "M16 12.500a2.500 2.500 0 1 1 0 5 2.500 2.500 0 0 1 0-5z")
}

private fun icon(name: String, vararg paths: String): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "HyperQCY.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        for (path in paths) {
            addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}

/** One [HqIcons] glyph in [tint]. Decorative: the text beside it carries the meaning. */
@Composable
fun HqIcon(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    contentDescription: String? = null,
) {
    androidx.compose.foundation.Image(
        imageVector = icon,
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(size),
    )
}
