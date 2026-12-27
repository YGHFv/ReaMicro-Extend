package com.reamicro.fix.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.itos.coui.icons.CouiIcons
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol

/**
 * Measured optical calibration for Miuix variable symbols at [ModuleDeskClockBarSpec.IconSize]
 * (`28.dp`) so top-bar left & right icons match the bottom navigation bar icons (`~20.5–21.5dp`)
 * and bottom delete icon (`20.5 × 22.4dp`) in actual visual size and dead-centered axis.
 */
internal data class SymbolOpticalSpec(
    val scale: Float = 1f,
    val offsetXFraction: Float = 0f,
    val offsetYFraction: Float = 0f,
    val weight: Float = SymbolWeights.Regular,
)

internal object ToolbarBackOpticalSpecs {
    val GlassBack = SymbolOpticalSpec(scale = 1.00f, offsetXFraction = 0.038f, weight = 350f)
    val StandardBack = SymbolOpticalSpec(scale = 0.94f, weight = 340f)
}

internal enum class ModuleActionIcon(
    val symbol: VariableSymbol,
    val opticalSpec: SymbolOpticalSpec,
) {
    Play(MiuixIcons.Symbol.Play, SymbolOpticalSpec(scale = 1.04f, offsetXFraction = -0.030f, weight = 340f)),
    Settings(MiuixIcons.Symbol.Settings, SymbolOpticalSpec(scale = 0.99f, weight = 330f)),
    Delete(MiuixIcons.Symbol.Delete, SymbolOpticalSpec(scale = 1.00f, weight = 330f)),
    Sort(MiuixIcons.Symbol.Sort1, SymbolOpticalSpec(scale = 1.12f, offsetYFraction = -0.013f, weight = 335f)),
    SelectAll(MiuixIcons.Symbol.SelectAll, SymbolOpticalSpec(scale = 1.08f, weight = 330f)),
    Close(MiuixIcons.Symbol.Close1, SymbolOpticalSpec(scale = 1.20f, weight = 340f)),
    Accounts(MiuixIcons.Symbol.Contacts, SymbolOpticalSpec(scale = 1.03f, offsetYFraction = -0.009f, weight = 330f)),
    Export(MiuixIcons.Symbol.Download, SymbolOpticalSpec(scale = 0.98f, weight = 330f)),
    Copy(MiuixIcons.Symbol.Copy, SymbolOpticalSpec(scale = 0.98f, weight = 330f)),
}

@Composable
internal fun ModuleActionIcon.couiImageVectorOrNull(): ImageVector? = when (this) {
    ModuleActionIcon.Settings -> CouiIcons.Outlined.Setting
    ModuleActionIcon.Delete -> CouiIcons.Outlined.Delete
    ModuleActionIcon.Sort -> CouiIcons.Outlined.ListFilter
    ModuleActionIcon.Close -> CouiIcons.Outlined.Close
    ModuleActionIcon.Accounts -> CouiIcons.Filled.UserCircle
    ModuleActionIcon.Export -> CouiIcons.Outlined.Share
    else -> null
}
