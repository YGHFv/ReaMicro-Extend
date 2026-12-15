package com.reamicro.fix.reader

import java.util.Locale

/** The declaration subset rendered by both the Android preview and the host text spans. */
internal object ReaderHighlightCss {
    private val number = "[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)"
    private val length = Regex("^($number)\\s*(px|dp|sp|em|rem|pt|%)?$", RegexOption.IGNORE_CASE)
    private val rgbFunction = Regex(
        "rgba?\\(\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})(?:\\s*,\\s*($number))?\\s*\\)",
        RegexOption.IGNORE_CASE,
    )
    private val colors = setOf("transparent", "black", "darkgray", "gray", "lightgray", "white", "red", "green", "blue", "yellow", "cyan", "magenta", "aqua", "fuchsia", "darkgrey", "grey", "lightgrey", "lime", "maroon", "navy", "olive", "purple", "silver", "teal")

    fun properties(css: String, restoreLegacyAlpha: Boolean = false): Map<String, String> = buildMap {
        for ((key, raw) in declarations(css)) {
            val value = if (restoreLegacyAlpha) migrateColor(key, raw) else raw
            if (!isSupported(key, value)) continue
            val replaced = when (key) {
                "border" -> listOf("border-width", "border-color")
                // This subset keeps background as a fill-color alias alongside the selected image.
                "background" -> listOf("background-color")
                "text-decoration" -> listOf("text-decoration-line")
                "padding", "margin" -> listOf("$key-left", "$key-top", "$key-right", "$key-bottom")
                else -> emptyList()
            }
            replaced.forEach(::remove)
            put(key, value)
        }
    }

    fun sanitize(css: String, restoreLegacyAlpha: Boolean = false): String =
        properties(css, restoreLegacyAlpha).entries.joinToString("; ") { "${it.key}: ${it.value}" }

    // Old saved styles used alpha values above 1 as Android byte values, including in border shorthands.
    private fun migrateColor(key: String, value: String): String = when (key) {
        "color", "background", "background-color", "border-color", "border" -> rgbFunction.replace(value) { match ->
            val (red, green, blue, rawAlpha) = match.destructured
            val alpha = rawAlpha.toFloatOrNull() ?: return@replace match.value
            if (alpha <= 1f || alpha > 255f) return@replace match.value
            "rgba($red, $green, $blue, ${alpha.toInt() / 255f})"
        }
        else -> value
    }

    fun unsupported(css: String): List<String> = declarations(css)
        .filterNot { (key, value) -> isSupported(key, value) }.map { it.first }.distinct()

    private fun declarations(css: String): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        var start = 0
        var quote: Char? = null
        var depth = 0
        var escaped = false
        val source = css.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        fun add(end: Int) {
            val part = source.substring(start, end).trim()
            if (part.isEmpty()) return
            val colon = part.indexOf(':')
            if (colon <= 0) { result += part to ""; return }
            result += part.substring(0, colon).trim().lowercase(Locale.ROOT) to part.substring(colon + 1).trim()
        }
        source.forEachIndexed { index, char ->
            if (escaped) { escaped = false; return@forEachIndexed }
            if (char == '\\' && quote != null) { escaped = true; return@forEachIndexed }
            if (quote != null) { if (char == quote) quote = null; return@forEachIndexed }
            when (char) {
                '\'', '"' -> quote = char
                '(' -> depth++
                ')' -> depth--
                ';' -> if (depth == 0) { add(index); start = index + 1 }
            }
        }
        add(source.length)
        return result
    }

    fun isSupported(key: String, value: String): Boolean {
        if (value.isBlank()) return false
        val v = value.lowercase(Locale.ROOT)
        return when (key) {
            "color", "background", "background-color", "border-color" -> color(value) != null
            "font-style" -> v in setOf("normal", "italic", "oblique")
            "font-weight" -> fontWeight(value) != null
            "font-family" -> fontFamily(value) != null
            "font-size" -> scalar(value, percent = false)?.let { it.first > 0 && it.second != "dp" } == true
            "letter-spacing" -> v == "normal" || scalar(value, percent = false) != null
            "text-decoration", "text-decoration-line" -> v == "none" || v.split(Regex("\\s+")).let { it.isNotEmpty() && it.all { token -> token == "underline" || token == "line-through" } }
            "font-feature-settings" -> v == "normal" || value.matches(Regex("(?:['\"][A-Za-z0-9]{4}['\"](?:\\s+(?:on|off|\\d+))?)(?:\\s*,\\s*['\"][A-Za-z0-9]{4}['\"](?:\\s+(?:on|off|\\d+))?)*"))
            "background-image" -> v == "none" || imagePath(value) != null
            "background-size" -> v in setOf("cover", "contain", "stretch", "auto") || v.split(Regex("\\s+")).let { p -> p.size in 1..2 && p.all { it == "auto" || scalar(it)?.first?.let { n -> n > 0 } == true } }
            "background-position" -> position(value) != null
            "background-repeat" -> v in setOf("repeat", "no-repeat", "repeat-x", "repeat-y") || v.split(Regex("\\s+")).let { it.size == 2 && it.all { p -> p == "repeat" || p == "no-repeat" } }
            "border" -> v == "none" || borderTokens(value).let { p -> p.size in 2..3 &&
                p.count { color(it) != null } == 1 && p.count { scalar(it, false)?.first?.let { n -> n >= 0 } == true } == 1 &&
                p.all { it.equals("solid", true) || color(it) != null || scalar(it, false)?.first?.let { n -> n >= 0 } == true } }
            "border-width", "border-radius", "padding-left", "padding-top", "padding-right", "padding-bottom", "margin-left", "margin-top", "margin-right", "margin-bottom" -> scalar(value, false)?.first?.let { it >= 0 } == true
            "padding", "margin" -> value.split(Regex("\\s+")).let { p -> p.size in 1..4 && p.all { scalar(it, false)?.first?.let { n -> n >= 0 } == true } }
            "reeden-background-nine-slice", "--reeden-background-nine-slice" -> Regex(number).findAll(value).count() in 4..6
            else -> false
        }
    }

    fun scalar(value: String, percent: Boolean = true): Pair<Float, String>? {
        val match = length.matchEntire(value.trim()) ?: return null
        val amount = match.groupValues[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
        val unit = match.groupValues[2].lowercase(Locale.ROOT)
        if (!percent && unit == "%") return null
        return amount to unit
    }

    fun fontWeight(value: String): Int? = when (value.lowercase(Locale.ROOT)) {
        "normal" -> 400
        "bold" -> 700
        else -> value.toIntOrNull()?.takeIf { it in 1..1000 }
    }

    fun fontFamily(value: String): String? {
        val name = value.trim().let { raw ->
            if (raw.length > 1 && (raw.first() == '\'' && raw.last() == '\'' || raw.first() == '"' && raw.last() == '"')) raw.substring(1, raw.length - 1)
            else raw
        }
        return when (name.lowercase(Locale.ROOT)) {
            "system", "sans-serif" -> "system"
            "serif" -> "serif"
            else -> name.takeIf { it.isNotBlank() && ',' !in it && ';' !in it && '\n' !in it && '\r' !in it && '\u0000' !in it &&
                it.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("ttf", "otf") }
        }
    }

    fun decoration(values: Map<String, String>): Int? = (values["text-decoration-line"] ?: values["text-decoration"])?.let {
        (if (it.contains("underline", true)) 1 else 0) or (if (it.contains("line-through", true)) 2 else 0)
    }

    fun imagePath(value: String): String? {
        val match = Regex("^url\\(\\s*(.*?)\\s*\\)$", RegexOption.IGNORE_CASE).matchEntire(value.trim()) ?: return null
        val raw = match.groupValues[1]
        val path = when (val quote = raw.firstOrNull()) {
            '\'', '"' -> {
                if (raw.length < 2 || raw.last() != quote) return null
                raw.substring(1, raw.lastIndex)
            }
            else -> raw
        }
        return path.removePrefix("file://").takeIf { (it.startsWith('/') || it.startsWith("asset://")) && '\n' !in it && '\r' !in it && '\u0000' !in it }
    }

    fun backgroundPath(values: Map<String, String>, selectedPath: String): String = when (val image = values["background-image"]) {
        null -> selectedPath
        else -> if (image.equals("none", true)) "" else imagePath(image).orEmpty()
    }

    fun hasBoxDrawing(values: Map<String, String>): Boolean = values.keys.any {
        it == "background" || it == "background-color" || it == "border" || it.startsWith("border-")
    }

    private fun borderTokens(value: String): List<String> =
        Regex("rgba?\\([^)]*\\)|[^\\s]+", RegexOption.IGNORE_CASE).findAll(value).map { it.value }.toList()

    fun border(values: Map<String, String>): Pair<String?, Int?> {
        val shorthand = values["border"].orEmpty()
        val tokens = borderTokens(shorthand)
        val width = if (shorthand.equals("none", true)) "0" else values["border-width"] ?: tokens.firstOrNull { scalar(it, false) != null }
        val color = values["border-color"]?.let(::color) ?: tokens.firstNotNullOfOrNull(::color)
        return width to color
    }

    fun boxPixels(value: String, density: Float): Float = scalar(value, false)?.let { (n, unit) ->
        when (unit) {
            "em", "rem" -> n * 16f * density
            "pt" -> n * 96f / 72f * density
            else -> n * density
        }.coerceAtLeast(0f)
    } ?: 0f

    fun position(value: String): Pair<String, String>? {
        val p = value.trim().lowercase(Locale.ROOT).split(Regex("\\s+"))
        fun x(s: String) = s in setOf("left", "center", "right") || scalar(s) != null
        fun y(s: String) = s in setOf("top", "center", "bottom") || scalar(s) != null
        return when {
            p.size == 1 && x(p[0]) -> p[0] to "center"
            p.size == 1 && y(p[0]) -> "center" to p[0]
            p.size == 2 && x(p[0]) && y(p[1]) -> p[0] to p[1]
            p.size == 2 && y(p[0]) && x(p[1]) -> p[1] to p[0]
            else -> null
        }
    }

    fun color(value: String): Int? {
        val v = value.trim().lowercase(Locale.ROOT)
        if (v == "transparent") return 0
        if (v in colors) return namedColors[v]
        if (v.matches(Regex("#[0-9a-f]{3}|#[0-9a-f]{4}|#[0-9a-f]{6}|#[0-9a-f]{8}"))) {
            val hex = v.drop(1).let { if (it.length <= 4) it.map { c -> "$c$c" }.joinToString("") else it }
            return (if (hex.length == 6) "ff$hex" else hex).toLong(16).toInt()
        }
        val m = rgbFunction.matchEntire(v) ?: return null
        val rgb = (1..3).map { m.groupValues[it].toInt() }
        if (rgb.any { it !in 0..255 }) return null
        val alpha = m.groupValues[4].takeIf { it.isNotBlank() }?.toFloatOrNull() ?: 1f
        if (!alpha.isFinite() || alpha !in 0f..1f || (v.startsWith("rgba") != m.groupValues[4].isNotBlank())) return null
        return ((alpha * 255f + .5f).toInt() shl 24) or (rgb[0] shl 16) or (rgb[1] shl 8) or rgb[2]
    }

    private val namedColors = mapOf("black" to 0xff000000, "darkgray" to 0xff444444, "gray" to 0xff888888, "lightgray" to 0xffcccccc, "white" to 0xffffffff, "red" to 0xffff0000, "green" to 0xff008000, "blue" to 0xff0000ff, "yellow" to 0xffffff00, "cyan" to 0xff00ffff, "magenta" to 0xffff00ff, "aqua" to 0xff00ffff, "fuchsia" to 0xffff00ff, "darkgrey" to 0xff444444, "grey" to 0xff888888, "lightgrey" to 0xffcccccc, "lime" to 0xff00ff00, "maroon" to 0xff800000, "navy" to 0xff000080, "olive" to 0xff808000, "purple" to 0xff800080, "silver" to 0xffc0c0c0, "teal" to 0xff008080).mapValues { it.value.toInt() }
}
