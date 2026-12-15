package com.reamicro.fix.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Lifted look of a dragged task card: a soft drop shadow that sinks as the card rises, a slight
 * scale, and in dark mode a faint highlight, since a shadow alone is invisible on black.
 *
 * Apply after the SectionCard's external margins, so only its actual silhouette casts a shadow.
 * [lift] runs from 0 (resting) to 1 (lifted) and is read only while drawing and in the layer
 * block, so the animation never recomposes or remeasures the card.
 */
@Composable
internal fun Modifier.moduleTaskShadow(lift: () -> Float): Modifier {
    val continuous = isSquircleEnabled()
    val outline = remember(continuous) {
        if (continuous) ModuleTaskCardShape else RoundedCornerShape(CardDefaults.CornerRadius)
    }
    val dark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val shadowContext = LocalGraphicsContext.current.shadowContext
    // The Shadow never changes, so the context blurs one mask per card size and reuses it. The
    // animation only varies alpha and transforms; animating Modifier.dropShadow would re-blur
    // every frame.
    val shadow = remember(shadowContext, outline, dark) {
        shadowContext.createDropShadowPainter(outline, if (dark) DarkLiftShadow else LightLiftShadow)
    }
    // Shadow and highlight draw outside the card's own layer, so a changing lift re-records only
    // these few calls and leaves the card's content display list untouched.
    return drawWithCache {
        val highlight = if (dark) outline.createOutline(size, layoutDirection, this) else null
        val sink = LiftShadowSink.toPx()
        onDrawWithContent {
            val progress = lift()
            if (progress <= 0f) {
                drawContent()
                return@onDrawWithContent
            }
            val cardScale = 1f + LiftScale * progress
            scale(cardScale) {
                translate(top = sink * progress) {
                    with(shadow) { draw(size, alpha = progress) }
                }
            }
            drawContent()
            if (highlight != null) {
                scale(cardScale) { drawOutline(highlight, Color.White, alpha = DarkLiftHighlight * progress) }
            }
        }
    }.graphicsLayer {
        val cardScale = 1f + LiftScale * lift()
        scaleX = cardScale
        scaleY = cardScale
    }
}

private const val LiftScale = 0.02f
private const val DarkLiftHighlight = 0.06f
private val LiftShadowSink = 8.dp
private val LightLiftShadow = Shadow(radius = 24.dp, color = Color.Black, alpha = 0.14f)
// On black the shadow only shows where it falls across neighbouring cards.
private val DarkLiftShadow = Shadow(radius = 24.dp, color = Color.Black, alpha = 0.45f)

internal object ModuleTaskCardShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply {
            addSquircleRect(
                width = size.width,
                height = size.height,
                cornerRadius = with(density) { CardDefaults.CornerRadius.toPx() },
            )
        })
}
