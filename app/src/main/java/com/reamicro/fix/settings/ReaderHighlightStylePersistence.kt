package com.reamicro.fix.settings

import com.reamicro.fix.reader.ReaderHighlightCss
import org.json.JSONObject

internal fun normalizeHighlightStyleId(id: String): String = when (id) {
    ModuleSettings.LEGACY_READER_HIGHLIGHT_LIGHT_STYLE_ID -> ModuleSettings.BUILTIN_READER_HIGHLIGHT_RAINBOW_GLASS_STYLE_ID
    ModuleSettings.LEGACY_READER_HIGHLIGHT_DARK_STYLE_ID -> ModuleSettings.DEFAULT_READER_HIGHLIGHT_STYLE_ID
    else -> id
}

internal fun normalizeHighlightColor(value: String): String {
    val trimmed = value.trim()
    val hex = when {
        trimmed.matches(Regex("^#[0-9a-fA-F]{6}$")) -> trimmed
        trimmed.matches(Regex("^#[0-9a-fA-F]{8}$")) -> "#${trimmed.takeLast(6)}"
        trimmed.matches(Regex("^[0-9a-fA-F]{6}$")) -> "#$trimmed"
        trimmed.matches(Regex("^[0-9a-fA-F]{8}$")) -> "#${trimmed.takeLast(6)}"
        else -> ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR
    }
    return hex.uppercase()
}

internal fun normalizeSavedHighlightStyle(
    style: ReaderHighlightStyle,
    restoreLegacyAlpha: Boolean = false,
): ReaderHighlightStyle {
    val id = normalizeHighlightStyleId(style.id)
    val builtIn = ReaderHighlightStyle.builtIns().firstOrNull { it.id == id }
    return style.copy(
        id = id,
        name = style.name.ifBlank { builtIn?.name ?: id },
        color = normalizeHighlightColor(style.color),
        css = ReaderHighlightCss.sanitize(style.css, restoreLegacyAlpha),
        darkColor = style.darkColor.takeIf(String::isNotBlank)?.let(::normalizeHighlightColor).orEmpty(),
        darkCss = ReaderHighlightCss.sanitize(style.darkCss, restoreLegacyAlpha),
    )
}

internal fun mergeReaderHighlightBuiltIns(
    builtIns: List<ReaderHighlightStyle>,
    saved: List<ReaderHighlightStyle>,
): List<ReaderHighlightStyle> {
    val savedById = saved.associateBy { it.id }
    return builtIns.map { savedById[it.id] ?: it } + saved.filterNot { style -> builtIns.any { it.id == style.id } }
}

internal fun readSavedReaderHighlightStyle(item: JSONObject, builtIn: ReaderHighlightStyle?): ReaderHighlightStyle =
    normalizeSavedHighlightStyle(ReaderHighlightStyle(
        id = normalizeHighlightStyleId(item.optString("id")),
        name = item.optString("name").ifBlank { builtIn?.name.orEmpty() },
        color = item.optString("color", builtIn?.color.orEmpty()),
        fontFamily = item.optString("fontFamily", builtIn?.fontFamily.orEmpty()),
        css = item.optString("css", builtIn?.css.orEmpty()),
        ninePatchPath = item.optString("ninePatchPath", builtIn?.ninePatchPath.orEmpty()),
        ninePatchSlice = item.optString("ninePatchSlice", builtIn?.ninePatchSlice.orEmpty()),
        darkUsesLight = item.optBoolean("darkUsesLight", true),
        darkColor = item.optString("darkColor"),
        darkFontFamily = item.optString("darkFontFamily"),
        darkCss = item.optString("darkCss"),
        darkNinePatchPath = item.optString("darkNinePatchPath"),
        darkNinePatchSlice = item.optString("darkNinePatchSlice"),
    ), restoreLegacyAlpha = true)

internal fun savedReaderHighlightStyleJson(style: ReaderHighlightStyle): JSONObject =
    normalizeSavedHighlightStyle(style).let { saved ->
        JSONObject()
            .put("id", saved.id)
            .put("name", saved.name)
            .put("color", saved.color)
            .put("fontFamily", saved.fontFamily)
            .put("css", saved.css)
            .put("ninePatchPath", saved.ninePatchPath)
            .put("ninePatchSlice", saved.ninePatchSlice)
            .put("darkUsesLight", saved.darkUsesLight)
            .put("darkColor", saved.darkColor)
            .put("darkFontFamily", saved.darkFontFamily)
            .put("darkCss", saved.darkCss)
            .put("darkNinePatchPath", saved.darkNinePatchPath)
            .put("darkNinePatchSlice", saved.darkNinePatchSlice)
    }

internal fun readerHighlightCssBackgroundPath(css: String): String? =
    ReaderHighlightCss.properties(css)["background-image"]?.let(ReaderHighlightCss::imagePath)

internal fun writeReaderHighlightStyleImages(
    item: JSONObject,
    style: ReaderHighlightStyle,
    imageJson: (String) -> JSONObject?,
) {
    imageJson(style.ninePatchPath)?.let { item.put("ninePatchFile", it) }
    imageJson(style.darkNinePatchPath)?.let { item.put("darkNinePatchFile", it) }
    readerHighlightCssBackgroundPath(style.css)?.let(imageJson)?.let { item.put("cssBackgroundFile", it) }
    readerHighlightCssBackgroundPath(style.darkCss)?.let(imageJson)?.let { item.put("darkCssBackgroundFile", it) }
}

internal fun restoreReaderHighlightStyleImages(
    item: JSONObject,
    style: ReaderHighlightStyle,
    restoreImage: (JSONObject?) -> String?,
): ReaderHighlightStyle {
    fun restoredCss(css: String, key: String): String {
        val values = ReaderHighlightCss.properties(css, restoreLegacyAlpha = true).toMutableMap()
        if (values["background-image"]?.let(ReaderHighlightCss::imagePath) != null) {
            restoreImage(item.optJSONObject(key))?.let { path -> values["background-image"] = "url(\"$path\")" }
        }
        return values.entries.joinToString("; ") { "${it.key}: ${it.value}" }
    }
    return style.copy(
        ninePatchPath = restoreImage(item.optJSONObject("ninePatchFile")) ?: style.ninePatchPath,
        darkNinePatchPath = restoreImage(item.optJSONObject("darkNinePatchFile")) ?: style.darkNinePatchPath,
        css = restoredCss(style.css, "cssBackgroundFile"),
        darkCss = restoredCss(style.darkCss, "darkCssBackgroundFile"),
    )
}
