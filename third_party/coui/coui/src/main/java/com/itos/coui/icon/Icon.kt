package com.itos.coui.icon

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import com.itos.coui.theme.CouiTheme

private val DefaultIconSizeModifier = Modifier.size(24.dp)

/**
 * 显示矢量图标。默认使用矢量声明的宽高。
 *
 * @param modifier 应用到图标的修饰符，可通过 `Modifier.size` 指定尺寸。
 * @param imageVector 要绘制的矢量图形。
 * @param contentDescription 供无障碍服务朗读的描述。图标仅作装饰或父组件已提供描述时传 `null`。
 * @param tint 图标的着色，默认取 [CouiTheme.contentColor]（继承当前 COUI 内容色）。传 [Color.Unspecified] 保留原色。
 */
@Composable
fun Icon(
    modifier: Modifier = Modifier,
    imageVector: ImageVector,
    contentDescription: String?,
    tint: Color = CouiTheme.contentColor,
) {
    Icon(modifier, rememberVectorPainter(imageVector), contentDescription, tint)
}

/**
 * 使用 [Painter] 显示图标。默认采用其固有尺寸。固有尺寸未指定或宽高均为无限时，默认使用 24 dp 方框。
 *
 * @param modifier 应用到图标的修饰符，可通过 `Modifier.size` 指定尺寸。
 * @param painter 要绘制的图形，可通过 `painterResource` 加载。
 * @param contentDescription 供无障碍服务朗读的描述。图标仅作装饰或父组件已提供描述时传 `null`。
 * @param tint 图标的着色，默认取 [CouiTheme.contentColor]（继承当前 COUI 内容色）。传 [Color.Unspecified] 保留原色。
 */
@Composable
fun Icon(
    modifier: Modifier = Modifier,
    painter: Painter,
    contentDescription: String?,
    tint: Color = CouiTheme.contentColor,
) {
    val size = painter.intrinsicSize
    val useDefaultSize = size == Size.Unspecified || (size.width.isInfinite() && size.height.isInfinite())
    val colorFilter = remember(tint) { if (tint.isSpecified) ColorFilter.tint(tint) else null }
    Image(
        painter = painter,
        contentDescription = contentDescription,
        modifier = if (useDefaultSize) modifier.then(DefaultIconSizeModifier) else modifier,
        colorFilter = colorFilter,
    )
}

/**
 * 显示位图图标。默认采用位图的原始像素尺寸；指定尺寸后图形在可用空间内居中等比缩放。
 *
 * @param modifier 应用到图标的修饰符，可通过 `Modifier.size` 指定尺寸。
 * @param bitmap 要绘制的位图。
 * @param contentDescription 供无障碍服务朗读的描述。图标仅作装饰或父组件已提供描述时传 `null`。
 * @param tint 图标的着色，默认取 [CouiTheme.contentColor]（继承当前 COUI 内容色）。传 [Color.Unspecified] 保留原色。
 */
@Composable
fun Icon(
    modifier: Modifier = Modifier,
    bitmap: ImageBitmap,
    contentDescription: String?,
    tint: Color = CouiTheme.contentColor,
) {
    val painter = remember(bitmap) { BitmapPainter(bitmap) }
    Icon(modifier, painter, contentDescription, tint)
}
