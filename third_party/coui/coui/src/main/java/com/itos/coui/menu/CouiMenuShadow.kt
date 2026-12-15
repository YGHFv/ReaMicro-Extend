package com.itos.coui.menu

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.shadow.ShadowContext
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.CouiShadowDefaults
import com.itos.coui.effect.CouiShadowOutline
import com.itos.coui.effect.CouiShadowRenderer
import com.itos.coui.motion.CouiTouchMotion

/** drawing 挂未变换的外层 Box, surface 挂原面板 Column; 两者不能合并到同一 LayoutNode。 */
internal data class CouiMenuShadow(val drawing: Modifier, val surface: Modifier)

@Composable
internal fun rememberCouiMenuShadow(
    shape: Shape,
    motion: CouiMenuMotion,
    touchMotion: CouiTouchMotion,
): CouiMenuShadow {
    val dark = LocalCouiMenuStyle.current.isDark
    if (Build.VERSION.SDK_INT < 34) {
        // shortcut: 旧平台保留局部 Compose 投影; 公开 Mesh 可用后才承接原厂 LV4。
        val shadow = Shadow(12.dp, Color.Black.copy(alpha = if (dark) .24f else .12f),
            offset = DpOffset(0.dp, 3.dp))
        val legacy = remember(shape, shadow) {
            Modifier.drawWithCache {
                val painter = ShadowContext().createDropShadowPainter(shape, shadow)
                onDrawBehind { painter.apply { draw(size) } }
            }
        }
        return CouiMenuShadow(Modifier, legacy)
    }
    val renderer = remember { CouiShadowRenderer() }
    val density = LocalDensity.current
    val radius = with(density) { LocalCouiMenuStyle.current.resolvedRadius.toPx() }
    val style = CouiShadowDefaults.menu(dark)
    val elevation = with(density) { style.elevation.roundToPx().toFloat() }
    val lightY = with(density) { style.lightY.roundToPx().toFloat() }
    val lightZ = with(density) { style.lightZ.roundToPx().toFloat() }
    val lightRadius = with(density) { style.lightRadius.roundToPx().toFloat() }
    val color = style.color.toArgb()
    var outer: LayoutCoordinates? by remember { mutableStateOf(null, neverEqualPolicy()) }
    var surface: LayoutCoordinates? by remember { mutableStateOf(null, neverEqualPolicy()) }
    val drawing = Modifier.onGloballyPositioned { outer = it }.drawWithContent {
        // 图层可独立更新; 显式订阅全部变换, 不等待下一次布局回调。
        val frame = motion.frame
        val scaleX = frame.scale * touchMotion.scaleX.value
        val scaleY = frame.scale * touchMotion.scaleY.value
        val translation = frame.translation + Offset(
            touchMotion.translationX.value,
            touchMotion.translationY.value,
        )
        val alpha = frame.alpha.coerceIn(0f, 1f)
        val from = outer
        val target = surface
        val height = size.height
        if (from != null && from.isAttached && target != null && target.isAttached &&
            scaleX > 0f && scaleY > 0f && translation.isFinite && size.width > 0f && height > 0f
        ) {
            val point = Offset.Zero
            val origin = from.localPositionOf(target, point)
            val sx = (from.localPositionOf(target, point + Offset(size.width, 0f)).x - origin.x) / size.width
            val sy = (from.localPositionOf(target, point + Offset(0f, height)).y - origin.y) / height
            val window = target.localToWindow(point)
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                native.save()
                native.translate(origin.x, origin.y)
                renderer.draw(native, size.width, height, sx, sy, window.x, window.y,
                    alpha, color, elevation, lightY, lightZ, lightRadius,
                    CouiShadowOutline.RoundRect, radius, clipping = false)
                native.restore()
            }
        }
        drawContent()
    }
    return CouiMenuShadow(drawing, Modifier.onGloballyPositioned { surface = it })
}
