package com.itos.coui.effect

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** bounds 是未缩放的绘制坐标, 位移已计入 bounds, 缩放围绕中心。cornerRadius 使用像素, null 表示短边的一半。 */
data class CouiFloatingSurface(
    val bounds: Rect,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val cornerWeight: Float = 1f,
    val alpha: Float = 1f,
    val cornerRadius: Float? = null,
) {
    init {
        require(cornerRadius == null || (cornerRadius.isFinite() && cornerRadius >= 0f)) {
            "浮动表面的圆角半径必须是有限的非负值"
        }
    }

    internal val resolvedCornerRadius: Float
        get() {
            val limit = (min(bounds.width, bounds.height) * 0.5f).coerceAtLeast(0f)
            return cornerRadius?.coerceAtMost(limit) ?: limit
        }
}

internal fun CouiFloatingSurface.ball(height: Float, origin: Offset): FloatArray = floatArrayOf(
    bounds.center.x - origin.x, height - bounds.center.y + origin.y,
    bounds.width * 0.5f, bounds.height * 0.5f,
    resolvedCornerRadius, cornerWeight, 1f / scaleX, 1f / scaleY,
)

internal fun CouiFloatingSurface.mapRect(rect: Rect): Rect = Rect(
    bounds.center.x + (rect.left - bounds.width * 0.5f) * scaleX,
    bounds.center.y + (rect.top - bounds.height * 0.5f) * scaleY,
    bounds.center.x + (rect.right - bounds.width * 0.5f) * scaleX,
    bounds.center.y + (rect.bottom - bounds.height * 0.5f) * scaleY,
)

// forceDraw 先扩本地 rect, 再映射至 surface; extension 已是 dimensionPixelSize。
internal fun CouiFloatingSurface.materialRect(extension: Int): Rect {
    val x = if (extension > 0) extension + 51f else 1f
    val y = if (extension > 0) 11f else 1f
    return mapRect(Rect(-x, -y, bounds.width + x, bounds.height + y))
}

// FillShapeCtx / FillShadowShapeCtx 与 cornerType=4 的 12 / 24 槽位保持一致。
internal fun floatingShapeContext(halfX: Float, halfY: Float, weight: Float, radius: Float): FloatArray {
    val smaller = min(halfX, halfY)
    val larger = max(halfX, halfY)
    val xBand = smaller / 80f * 70f
    return floatArrayOf(
        halfX, halfY, weight, radius, if (halfX < halfY) 1f else 0f,
        larger, smaller, max(larger - smaller, 0f), smaller / 80f * 26.6f,
        xBand, smaller / 80f * 60f, max(xBand, 4f),
    )
}

internal fun floatingShadowShapeContext(ball: FloatArray, shadow: FloatArray): FloatArray = FloatArray(24).apply {
    floatingShapeContext(shadow[16], shadow[17], ball[5], shadow[18]).copyInto(this)
    floatingShapeContext(ball[2], ball[3], ball[5], shadow[20]).copyInto(this, 12)
}

internal const val LightGlassPanelStroke = 3
internal const val DarkGlassPanelStroke = 4

internal fun floatingEdge(ball: FloatArray, width: Float, alpha: Float, type: Int): FloatArray {
    val halfX = ball[2]
    val halfY = ball[3]
    val perimeterHalf = max(2f * (halfX + halfY), 1f)
    val phase = (halfX / perimeterHalf * 0.5f + 0.5f) % 1f
    val circle = type == 2
    val referenceWidth = if (circle) 160f else 400f
    val referenceHeight = if (circle) 160f else 100f
    // 原厂 fade 使用映射后的主体尺寸, 周长与相位仍使用未缩放的 ball。
    val mappedWidth = halfX * 2f / ball[6]
    val mappedHeight = halfY * 2f / ball[7]
    val near = mapEdgeFade(mappedWidth, mappedHeight, if (circle) 0.06f else 0.2f,
        if (circle) 0.4f else 0.35f, referenceWidth, referenceHeight)
    val far = mapEdgeFade(mappedWidth, mappedHeight, if (circle) 0.01f else 0.15f,
        if (circle) 0.28f else 0.35f, referenceWidth, referenceHeight)
    val darkGlass = type == DarkGlassPanelStroke
    // 浅色两侧均从外沿渐隐。深色只柔化上沿的远光，近光沿用胶囊描边。
    val start = when {
        type == LightGlassPanelStroke -> 0f
        circle -> width * 0.25f
        else -> width * 0.2f
    }
    val farStart = if (darkGlass) -0.15f * width else start
    val rimWidth = if (darkGlass) max(1f, width * 0.2f) else 0f
    val farWidth = when {
        darkGlass || type == LightGlassPanelStroke -> width
        circle -> width * 0.75f
        else -> width * 0.5f
    }
    return floatArrayOf(
        1f, 1f, 1f, start, width, farStart, farWidth,
        0.7f * alpha, alpha, rimWidth, 0f, 0f, 0f, 0f, if (circle) 3f else 4f, 0.8f,
        perimeterHalf, phase, perimeterHalf * min(phase, 1f - phase) * 2f,
        if (phase > 0.5f) -1f else 1f,
        near.second * perimeterHalf, near.first * perimeterHalf,
        far.second * perimeterHalf, far.first * perimeterHalf,
        -halfY, halfX, perimeterHalf * 2f, width,
    )
}

internal fun floatingInnerGlow(ball: FloatArray, alpha: Float, type: Int, fadeScale: Float = 1f): FloatArray {
    val halfX = ball[2]
    val halfY = ball[3]
    val corner = ball[4]
    val circle = type == 2
    val fadeIn = (if (circle) 140f else 120f) * fadeScale
    val fadeOut = 20f * fadeScale
    val scaleX = 1f + (if (circle) 160f * 0.4f else 400f * 0.3f) / max(2f * halfX / ball[6], 1f)
    val scaleY = 1f + (if (circle) 160f * 0.35f else 100f * 0.15f) / max(2f * halfY / ball[7], 1f)
    val fadeX = halfX * scaleX
    val fadeY = halfY * scaleY
    val fadeCorner = min(max(fadeIn * 1.2f, corner), min(fadeX, fadeY))
    val outerCorner = min(max(corner, fadeOut * 1.2f), min(halfX, halfY))
    return floatArrayOf(
        1f, 1f, 1f, (if (circle) 0.4f else 0.5f) * alpha, 0f, 0f, fadeIn, 0f, 20f,
        scaleX, scaleY, 4f, 0.9f, fadeOut, 4f, 0.7f,
        fadeX, fadeY, fadeCorner, min(halfX, halfY), outerCorner,
        min(fadeCorner, min(halfX, halfY)), if (abs(outerCorner - corner) < 0.000001f) 1f else 0f,
        min(outerCorner, min(halfX, halfY)), fadeX - fadeCorner, fadeY - fadeCorner,
        halfX - outerCorner, halfY - outerCorner,
    )
}

private fun mapEdgeFade(
    width: Float, height: Float, start: Float, length: Float, referenceWidth: Float, referenceHeight: Float,
): Pair<Float, Float> {
    val perimeter = 2f * (max(width, 1f) + max(height, 1f))
    val referencePerimeter = 2f * (referenceWidth + referenceHeight)
    val referenceLength = referencePerimeter * (start + length)
    val mappedLength: Float
    val mappedStart: Float
    if (referenceLength <= referenceWidth) {
        val mappedTotal = (max(width, 1f) + referenceLength - referenceWidth) / perimeter
        mappedStart = start * mappedTotal / (start + length)
        mappedLength = length * mappedTotal / (start + length)
    } else {
        mappedLength = length * referencePerimeter / perimeter
        mappedStart = (max(width, 1f) + referenceLength - referenceWidth - length * referencePerimeter) / perimeter
    }
    return mappedStart to mappedStart + mappedLength
}
