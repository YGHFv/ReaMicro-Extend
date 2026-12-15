package com.reamicro.fix.reader

internal data class HighlightBackgroundLayout(
    val left: Float, val top: Float, val width: Float, val height: Float,
    val repeatX: Boolean, val repeatY: Boolean,
) {
    companion object {
        fun resolve(imageWidth: Int, imageHeight: Int, boxWidth: Float, boxHeight: Float,
            values: Map<String, String>, density: Float): HighlightBackgroundLayout? {
            if (imageWidth <= 0 || imageHeight <= 0 || boxWidth <= 0 || boxHeight <= 0 || density <= 0) return null
            val naturalWidth = imageWidth * density
            val naturalHeight = imageHeight * density
            val size = values["background-size"].orEmpty().lowercase()
            var width: Float
            var height: Float
            when (size) {
                "", "cover", "contain" -> {
                    val scale = if (size == "contain") minOf(boxWidth / naturalWidth, boxHeight / naturalHeight)
                        else maxOf(boxWidth / naturalWidth, boxHeight / naturalHeight)
                    width = naturalWidth * scale; height = naturalHeight * scale
                }
                "stretch" -> { width = boxWidth; height = boxHeight }
                else -> {
                    val parts = size.split(Regex("\\s+"))
                    val w = pixels(parts[0], boxWidth, density)
                    val h = parts.getOrNull(1)?.let { pixels(it, boxHeight, density) }
                    width = w ?: h?.let { it * imageWidth / imageHeight } ?: naturalWidth
                    height = h ?: w?.let { it * imageHeight / imageWidth } ?: naturalHeight
                }
            }
            if (!width.isFinite() || !height.isFinite() || width <= 0 || height <= 0) return null
            val position = ReaderHighlightCss.position(values["background-position"] ?: "center") ?: ("center" to "center")
            fun offset(value: String, box: Float, tile: Float): Float = when (value) {
                "left", "top" -> 0f
                "center" -> (box - tile) / 2
                "right", "bottom" -> box - tile
                else -> if (value.endsWith('%')) (box - tile) * (ReaderHighlightCss.scalar(value)?.first ?: 0f) / 100f
                    else pixels(value, box, density) ?: 0f
            }
            val repeat = values["background-repeat"].orEmpty().lowercase()
            val parts = repeat.split(Regex("\\s+"))
            return HighlightBackgroundLayout(offset(position.first, boxWidth, width), offset(position.second, boxHeight, height), width, height,
                repeat == "repeat" || repeat == "repeat-x" || parts.size == 2 && parts[0] == "repeat",
                repeat == "repeat" || repeat == "repeat-y" || parts.size == 2 && parts[1] == "repeat")
        }

        private fun pixels(value: String, box: Float, density: Float): Float? = ReaderHighlightCss.scalar(value)?.let { (n, unit) ->
            when (unit) {
                "%" -> box * n / 100
                "em", "rem" -> n * 16 * density
                "pt" -> n * 96 / 72 * density
                else -> n * density
            }
        }
    }
}
