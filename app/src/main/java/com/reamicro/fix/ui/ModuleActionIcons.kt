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
 * Measured optical calibration for Miuix variable symbols so top-bar left & right icons share
 * a consistent visual cap height (~69% of nominal box) and dead-centered horizontal/vertical axis.
 */
internal data class SymbolOpticalSpec(
    val scale: Float = 1f,
    val offsetXFraction: Float = 0f,
    val offsetYFraction: Float = 0f,
    val weight: Float = SymbolWeights.Regular,
)

internal object ToolbarBackOpticalSpecs {
    val GlassBack = SymbolOpticalSpec(scale = 0.91f, offsetXFraction = 0.032f, weight = 350f)
    val StandardBack = SymbolOpticalSpec(scale = 1.04f, weight = 340f)
}

internal enum class ModuleActionIcon(
    val symbol: VariableSymbol,
    val opticalSpec: SymbolOpticalSpec,
) {
    Play(MiuixIcons.Symbol.Play, SymbolOpticalSpec(scale = 0.96f, offsetXFraction = -0.025f, weight = 340f)),
    Settings(MiuixIcons.Symbol.Settings, SymbolOpticalSpec(scale = 0.91f, weight = 330f)),
    Delete(MiuixIcons.Symbol.Delete, SymbolOpticalSpec(scale = 0.87f, weight = 330f)),
    Sort(MiuixIcons.Symbol.Sort1, SymbolOpticalSpec(scale = 1.07f, offsetYFraction = -0.016f, weight = 335f)),
    SelectAll(MiuixIcons.Symbol.SelectAll, SymbolOpticalSpec(scale = 0.99f, weight = 330f)),
    Close(MiuixIcons.Symbol.Close1, SymbolOpticalSpec(scale = 1.12f, weight = 340f)),
    Accounts(MiuixIcons.Symbol.Contacts, SymbolOpticalSpec(scale = 0.95f, offsetYFraction = -0.010f, weight = 330f)),
    Export(MiuixIcons.Symbol.Download, SymbolOpticalSpec(scale = 0.87f, weight = 330f)),
    Copy(MiuixIcons.Symbol.Copy, SymbolOpticalSpec(scale = 0.88f, weight = 330f)),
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
