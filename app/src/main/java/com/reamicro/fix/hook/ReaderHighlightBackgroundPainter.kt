package com.reamicro.fix.hook

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import com.reamicro.fix.reader.HighlightBackgroundLayout

internal fun drawReaderHighlightBitmap(canvas: Canvas, bitmap: Bitmap, rect: Rect,
    values: Map<String, String>, density: Float) {
    val layout = HighlightBackgroundLayout.resolve(bitmap.width, bitmap.height, rect.width().toFloat(), rect.height().toFloat(), values, density) ?: return
    val left = rect.left + layout.left
    val top = rect.top + layout.top
    val shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
        setLocalMatrix(Matrix().apply {
            setScale(layout.width / bitmap.width, layout.height / bitmap.height)
            postTranslate(left, top)
        })
    }
    val save = canvas.save()
    try {
        canvas.clipRect(rect)
        if (!layout.repeatX) canvas.clipRect(left, rect.top.toFloat(), left + layout.width, rect.bottom.toFloat())
        if (!layout.repeatY) canvas.clipRect(rect.left.toFloat(), top, rect.right.toFloat(), top + layout.height)
        canvas.drawRect(rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
    } finally { canvas.restoreToCount(save) }
}
