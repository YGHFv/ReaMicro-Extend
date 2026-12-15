package com.reamicro.fix.hook

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal object HostEmbeddedIcons {
    private fun icon(name: String, path: String, mirrored: Boolean = false) = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f, autoMirror = mirrored,
    ).apply {
        addPath(PathParser().parsePathString(path).toNodes(),
            fill = SolidColor(Color(0xFF231F20)))
    }.build()

    val Back = icon("AutoMirrored.Filled.ArrowBack",
        "M20,11 H7.83 l5.59,-5.59 L12,4 l-8,8 8,8 1.41,-1.41 L7.83,13 H20 Z", mirrored = true)

    val Import = icon("Plus",
        "M19,11 H13 V5 a1,1 0 0,0 -2,0 v6 H5 a1,1 0 0,0 0,2 h6 v6 a1,1 0 0,0 2,0 V13 h6 a1,1 0 0,0 0,-2 Z")

    val Expanded = icon("ArrowIosDownward",
        "M12,16 a1,1 0 0,1 -0.64,-0.23 l-6,-5 A1,1 0 1,1 6.64,9.23 L12,13.71 l5.36,-4.32 a1,1 0 0,1 1.41,0.15 A1,1 0 0,1 18.63,11 l-6,4.83 A1,1 0 0,1 12,16 Z")

    val Collapsed = icon("ArrowIosForward",
        "M10,19 a1,1 0 0,1 -0.64,-0.23 a1,1 0 0,1 -0.13,-1.41 L13.71,12 L9.39,6.63 a1,1 0 0,1 0.15,-1.41 A1,1 0 0,1 11,5.37 l4.83,6 a1,1 0 0,1 0,1.27 l-5,6 A1,1 0 0,1 10,19 Z")

    val Close = icon("Close",
        "M13.41,12 l4.3,-4.29 a1,1 0 1,0 -1.42,-1.42 L12,10.59 L7.71,6.29 A1,1 0 0,0 6.29,7.71 L10.59,12 l-4.3,4.29 a1,1 0 0,0 0,1.42 a1,1 0 0,0 1.42,0 L12,13.41 l4.29,4.3 a1,1 0 0,0 1.42,0 a1,1 0 0,0 0,-1.42 Z")

    // Native image sheets use this outlined circle; the host loader supplies its runtime type.
    val Cancel = icon("Outlined.Cancel",
        "M12,2 C6.47,2 2,6.47 2,12 s4.47,10 10,10 s10,-4.47 10,-10 S17.53,2 12,2 Z " +
        "M12,20 c-4.41,0 -8,-3.59 -8,-8 s3.59,-8 8,-8 s8,3.59 8,8 s-3.59,8 -8,8 Z " +
        "M15.59,7 L12,10.59 8.41,7 7,8.41 10.59,12 7,15.59 8.41,17 12,13.41 15.59,17 17,15.59 13.41,12 17,8.41 Z")

    val Link = icon("Outlined.Link",
        "M17,7 h-4 v2 h4 c1.65,0 3,1.35 3,3 s-1.35,3 -3,3 h-4 v2 h4 c2.76,0 5,-2.24 5,-5 s-2.24,-5 -5,-5 Z " +
        "M11,15 H7 c-1.65,0 -3,-1.35 -3,-3 s1.35,-3 3,-3 h4 V7 H7 c-2.76,0 -5,2.24 -5,5 s2.24,5 5,5 h4 Z M8,11 h8 v2 H8 Z")

    val LinkOff = icon("Outlined.LinkOff",
        "M17,7 h-4 v2 h4 c1.65,0 3,1.35 3,3 c0,1.21 -0.73,2.25 -1.77,2.72 l1.46,1.46 C21.08,15.29 22,13.76 22,12 c0,-2.76 -2.24,-5 -5,-5 Z " +
        "M16,11 h-1.17 L16,12.17 Z M2.81,2.81 L1.39,4.22 4.77,7.6 C3.12,8.42 2,10.08 2,12 c0,2.76 2.24,5 5,5 h4 v-2 H7 c-1.65,0 -3,-1.35 -3,-3 c0,-1.37 0.93,-2.52 2.18,-2.88 L8.06,11 H8 v2 h2.06 l9.72,9.72 1.41,-1.41 Z")

    val SearchNavigationClose = ImageVector.Builder(
        name = "SearchNavigation.Close", defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        addPath(PathParser().parsePathString(
            "M6,5 L18,19 M18,5 L6,19"
        ).toNodes(), fill = null, stroke = SolidColor(Color(0xFF231F20)),
            strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round)
    }.build()
    val SearchResults = icon("SearchNavigation.List",
        "M3,5 H5 V7 H3 Z M8,5 H21 V7 H8 Z M3,11 H5 V13 H3 Z M8,11 H21 V13 H8 Z M3,17 H5 V19 H3 Z M8,17 H21 V19 H8 Z")
    val Edit2 = icon("Edit2",
        "M19,20 H5 a1,1 0 0,0 0,2 H19 a1,1 0 0,0 0,-2 Z " +
        "M5,18 h0.09 l4.17,-0.38 a2,2 0 0,0 1.21,-0.57 l9,-9 a1.92,1.92 0 0,0 -0.07,-2.71 h0 L16.66,2.6 A2,2 0 0,0 14,2.53 l-9,9 a2,2 0 0,0 -0.57,1.21 L4,16.91 a1,1 0 0,0 0.29,0.8 A1,1 0 0,0 5,18 Z " +
        "M15.27,4 L18,6.73 L16,8.68 L13.32,6 Z M6.37,12.91 L12,7.32 l2.7,2.7 l-5.6,5.6 l-3,0.28 Z")
    val ImageOutline = icon("Outlined.Image",
        "M19,5 v14 L5,19 L5,5 h14 m0,-2 L5,3 c-1.1,0 -2,0.9 -2,2 v14 c0,1.1 0.9,2 2,2 h14 c1.1,0 2,-0.9 2,-2 L21,5 c0,-1.1 -0.9,-2 -2,-2 Z M14.14,11.86 l-3,3.87 L9,13.14 L6,17 h12 l-3.86,-5.14 Z")

    val DeleteOutline = icon("Outlined.DeleteOutline",
        "M6,19 c0,1.1 0.9,2 2,2 h8 c1.1,0 2,-0.9 2,-2 L18,7 L6,7 v12 Z M8,9 h8 v10 L8,19 L8,9 Z M15.5,4 l-1,-1 h-5 l-1,1 L5,4 v2 h14 L19,4 h-3.5 Z")
    val DeleteForever = icon("Filled.DeleteForever",
        "M6,19 c0,1.1 0.9,2 2,2 h8 c1.1,0 2,-0.9 2,-2 L18,7 L6,7 v12 Z M8.46,11.88 l1.41,-1.41 L12,12.59 l2.12,-2.12 1.41,1.41 L13.41,14 l2.12,2.12 -1.41,1.41 L12,15.41 l-2.12,2.12 -1.41,-1.41 L10.59,14 l-2.13,-2.12 Z M15.5,4 l-1,-1 h-5 l-1,1 L5,4 v2 h14 L19,4 Z")

    val Copy = icon("Outlined.ContentCopy",
        "M16,1 H4 C2.9,1 2,1.9 2,3 v14 h2 V3 h12 V1 Z M19,5 H8 C6.9,5 6,5.9 6,7 v14 c0,1.1 0.9,2 2,2 h11 c1.1,0 2,-0.9 2,-2 V7 c0,-1.1 -0.9,-2 -2,-2 Z M19,21 H8 V7 h11 v14 Z")
    val NavigateNext = icon("AutoMirrored.Filled.NavigateNext",
        "M10,6 L8.59,7.41 L13.17,12 L8.59,16.59 L10,18 L16,12 Z", mirrored = true)
    val AutoAwesome = icon("Outlined.AutoAwesome",
        "M19,9 l1.25,-2.75 L23,5 l-2.75,-1.25 L19,1 l-1.25,2.75 L15,5 l2.75,1.25 Z " +
        "M19,15 l-1.25,2.75 L15,19 l2.75,1.25 L19,23 l1.25,-2.75 L23,19 l-2.75,-1.25 Z " +
        "M11.5,9.5 L9,4 L6.5,9.5 L1,12 l5.5,2.5 L9,20 l2.5,-5.5 L17,12 L11.5,9.5 Z " +
        "M9.99,12.99 L9,15.17 l-0.99,-2.18 L5.83,12 l2.18,-0.99 L9,8.83 l0.99,2.18 L12.17,12 L9.99,12.99 Z")
    val Download = icon("Outlined.Download",
        "M19,9 h-4 V3 H9 v6 H5 l7,7 7,-7 Z M11,11 V5 h2 v6 h1.17 L12,13.17 9.83,11 H11 Z M5,18 h14 v2 H5 Z")
    val Check = icon("Outlined.Check",
        "M9,16.17 L4.83,12 l-1.42,1.41 L9,19 21,7 l-1.41,-1.41 Z")
    val CheckCircle = icon("Outlined.CheckCircle",
        "M12,2 C6.48,2 2,6.48 2,12 s4.48,10 10,10 s10,-4.48 10,-10 S17.52,2 12,2 Z " +
        "M12,20 c-4.41,0 -8,-3.59 -8,-8 s3.59,-8 8,-8 s8,3.59 8,8 s-3.59,8 -8,8 Z " +
        "M16.59,7.58 L10,14.17 l-2.59,-2.58 L6,13 l4,4 l8,-8 Z")
    val ErrorOutline = icon("Outlined.ErrorOutline",
        "M11,15 h2 v2 h-2 Z M11,7 h2 v6 h-2 Z " +
        "M11.99,2 C6.47,2 2,6.48 2,12 s4.47,10 9.99,10 C17.52,22 22,17.52 22,12 S17.52,2 11.99,2 Z " +
        "M12,20 c-4.42,0 -8,-3.58 -8,-8 s3.58,-8 8,-8 s8,3.58 8,8 s-3.58,8 -8,8 Z")
    val Refresh = icon("Outlined.Refresh",
        "M17.65,6.35 C16.2,4.9 14.21,4 12,4 c-4.42,0 -7.99,3.58 -7.99,8 s3.57,8 7.99,8 " +
        "c3.73,0 6.84,-2.55 7.73,-6 h-2.08 c-0.82,2.33 -3.04,4 -5.65,4 c-3.31,0 -6,-2.69 -6,-6 " +
        "s2.69,-6 6,-6 c1.66,0 3.14,0.69 4.22,1.78 L13,11 h7 V4 l-2.35,2.35 Z")
    val Palette = icon("Outlined.Palette",
        "M12,3 c-4.97,0 -9,4.03 -9,9 s4.03,9 9,9 c0.83,0 1.5,-0.67 1.5,-1.5 c0,-0.39 -0.15,-0.74 -0.39,-1.01 " +
        "c-0.23,-0.26 -0.38,-0.61 -0.38,-0.99 c0,-0.83 0.67,-1.5 1.5,-1.5 H16 c2.76,0 5,-2.24 5,-5 " +
        "c0,-4.42 -4.03,-8 -9,-8 Z M12,5 c3.86,0 7,2.69 7,6 c0,1.66 -1.34,3 -3,3 h-1.77 " +
        "c-1.93,0 -3.5,1.57 -3.5,3.5 c0,0.54 0.12,1.06 0.35,1.5 C7.58,18.78 5,15.69 5,12 c0,-3.86 3.14,-7 7,-7 Z " +
        "M6.5,11.5 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0 " +
        "M9.5,7.5 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0 " +
        "M14.5,7.5 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0 " +
        "M17.5,11.5 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0")
    val TextFields = icon("Outlined.TextFields",
        "M2.5,4 v3 h5 v12 h3 V7 h5 V4 H2.5 Z M21.5,9 h-9 v3 h3 v7 h3 v-7 h3 V9 Z")
    val Tune = icon("Outlined.Tune",
        "M3,17 v2 h6 v-2 H3 Z M3,5 v2 h10 V5 H3 Z M13,21 v-2 h8 v-2 h-8 v-2 h-2 v6 h2 Z " +
        "M7,9 v2 H3 v2 h4 v2 h2 V9 H7 Z M21,13 v-2 H11 v2 h10 Z M15,9 h2 V7 h4 V5 h-4 V3 h-2 v6 Z")
}
