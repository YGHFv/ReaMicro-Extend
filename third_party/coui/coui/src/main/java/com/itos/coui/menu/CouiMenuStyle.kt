package com.itos.coui.menu

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.shape.CouiShape
import com.itos.coui.shape.resolveCouiCornerRadius
import com.itos.coui.theme.CouiTheme

data class CouiMenuColors(
    val surface: Color,
    val container: Color,
    val onSurface: Color,
    val outlineVariant: Color,
)

object CouiMenuDefaults {
    internal const val disabledContentAlpha = 0.38f
    val radius = 28.dp
    val shape = CouiShape(radius)
    val itemShape = CouiShape(radius)

    @Composable
    fun style(
        dark: Boolean = CouiTheme.isDark,
        themeTint: Color = CouiTheme.materialTintFor(dark),
    ): CouiMenuStyle {
        val colors = CouiTheme.colorSchemeFor(dark)
        return CouiMenuStyle(
            colors = CouiMenuColors(colors.menuSurface, colors.container,
                colors.onSurface, colors.outlineVariant),
            shape = shape, itemShape = itemShape,
            itemTextStyle = CouiTheme.typography.menuItem,
            themeTint = themeTint,
            dark = dark,
        )
    }
}

/** 仅描述宿主外观。CouiShape 自动提供半径；其他 Shape 须显式提供 radius；themeTint 为材质染色基准色。 */
data class CouiMenuStyle(
    val colors: CouiMenuColors,
    val shape: Shape,
    val itemShape: Shape,
    val radius: Dp = Dp.Unspecified,
    val itemTextStyle: TextStyle,
    val themeTint: Color = Color.Transparent,
    val dark: Boolean? = null,
)

internal val CouiMenuStyle.resolvedRadius: Dp
    get() = shape.resolveCouiCornerRadius(radius)

/** 旧完整 Style 未携带模式时保留原判定；自动主题必须提供实际模式。 */
internal val CouiMenuStyle.isDark: Boolean
    get() = dark ?: (colors.surface.luminance() < 0.5f)

internal val LocalCouiMenuStyle = staticCompositionLocalOf<CouiMenuStyle> {
    error("菜单样式必须由 Menu 提供")
}
