package com.reamicro.fix.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Delete
import top.yukonga.miuix.kmp.icon.glass.Info
import top.yukonga.miuix.kmp.icon.glass.Play
import top.yukonga.miuix.kmp.icon.glass.SettingsOutline
import top.yukonga.miuix.kmp.icon.glass.Sort
import top.yukonga.miuix.kmp.icon.glass.SelectAll
import top.yukonga.miuix.kmp.icon.glass.Contacts
import top.yukonga.miuix.kmp.icon.glass.Close
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin

internal enum class ModuleActionIcon { Play, Settings, Info, Delete, Sort, SelectAll, Close, Accounts, Export, Copy }

@Composable
internal fun moduleActionIcon(icon: ModuleActionIcon): ImageVector = when (icon) {
    ModuleActionIcon.Play -> MiuixIcons.Glass.Play
    ModuleActionIcon.Settings -> MiuixIcons.Glass.SettingsOutline
    ModuleActionIcon.Info -> MiuixIcons.Glass.Info
    ModuleActionIcon.Delete -> MiuixIcons.Glass.Delete
    ModuleActionIcon.Sort -> MiuixIcons.Glass.Sort
    ModuleActionIcon.SelectAll -> MiuixIcons.Glass.SelectAll
    ModuleActionIcon.Close -> MiuixIcons.Glass.Close
    ModuleActionIcon.Accounts -> MiuixIcons.Glass.Contacts
    ModuleActionIcon.Export -> ModuleExportIcon
    ModuleActionIcon.Copy -> ModuleCopyIcon
}

private val ModuleExportIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ModuleExport",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = listOf(
                PathNode.MoveTo(12f, 3.5f),
                PathNode.LineTo(12f, 14.5f),
                PathNode.MoveTo(7.75f, 10.5f),
                PathNode.LineTo(12f, 14.75f),
                PathNode.LineTo(16.25f, 10.5f),
                PathNode.MoveTo(4.5f, 15.5f),
                PathNode.LineTo(4.5f, 18.25f),
                PathNode.QuadTo(4.5f, 20f, 6.25f, 20f),
                PathNode.LineTo(17.75f, 20f),
                PathNode.QuadTo(19.5f, 20f, 19.5f, 18.25f),
                PathNode.LineTo(19.5f, 15.5f),
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }.build()
}

private val ModuleCopyIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ModuleCopy",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = listOf(
                PathNode.MoveTo(9.5f, 8.5f),
                PathNode.LineTo(17.5f, 8.5f),
                PathNode.QuadTo(19.2f, 8.5f, 19.2f, 10.2f),
                PathNode.LineTo(19.2f, 18.2f),
                PathNode.QuadTo(19.2f, 19.9f, 17.5f, 19.9f),
                PathNode.LineTo(9.5f, 19.9f),
                PathNode.QuadTo(7.8f, 19.9f, 7.8f, 18.2f),
                PathNode.LineTo(7.8f, 10.2f),
                PathNode.QuadTo(7.8f, 8.5f, 9.5f, 8.5f),
                PathNode.Close,
                PathNode.MoveTo(15.2f, 8.5f),
                PathNode.LineTo(15.2f, 6.0f),
                PathNode.QuadTo(15.2f, 4.3f, 13.5f, 4.3f),
                PathNode.LineTo(6.5f, 4.3f),
                PathNode.QuadTo(4.8f, 4.3f, 4.8f, 6.0f),
                PathNode.LineTo(4.8f, 14.0f),
                PathNode.QuadTo(4.8f, 15.7f, 6.5f, 15.7f),
                PathNode.LineTo(7.8f, 15.7f),
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }.build()
}
