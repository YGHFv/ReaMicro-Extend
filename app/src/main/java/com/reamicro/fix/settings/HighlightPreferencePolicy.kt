package com.reamicro.fix.settings

internal object HighlightPreferencePolicy {
    fun affectsReader(key: String?): Boolean = key == null || key == "module_enabled" ||
        key.startsWith("reader_highlight_") || key.startsWith("reader_dialogue_highlight_") || key.startsWith("font_")
}

internal fun ReaderHighlightSettingsSnapshot.withSavedStyle(
    style: ReaderHighlightStyle,
    asLightDefault: Boolean,
    asDarkDefault: Boolean,
): ReaderHighlightSettingsSnapshot {
    val remaining = styles.filterNot { it.id == style.id }
    return copy(
        styles = if (styles.any { it.id == style.id }) listOf(style) + remaining else remaining + style,
        defaultLightStyleId = if (asLightDefault) style.id else defaultLightStyleId,
        defaultDarkStyleId = if (asDarkDefault) style.id else defaultDarkStyleId,
    )
}

internal fun ReaderHighlightSettingsSnapshot.nextDefaultStyleId(styleId: String, dark: Boolean): String? {
    val current = if (dark) defaultDarkStyleId else defaultLightStyleId
    if (current != styleId) return styleId
    val fallback = if (dark) ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID
        else ModuleSettings.DEFAULT_READER_HIGHLIGHT_LIGHT_STYLE_ID
    return fallback.takeUnless { it == styleId }
}

internal fun ReaderHighlightSettingsSnapshot.enabledHighlightRulesForBook(
    bookKey: String,
    bookTitle: String,
): List<ReaderHighlightRule> {
    val globalIds = effectiveGlobalRuleIdsForBook(bookKey, bookTitle)
    return rules.filter { rule ->
        if (rule.bookKey.isBlank()) rule.id in globalIds
        else rule.enabled && rule.appliesToBook(bookKey, bookTitle)
    }
}

internal fun ReaderHighlightStyle.hasCustomDarkVariant(): Boolean =
    !darkUsesLight && listOf(
        darkColor,
        darkFontFamily,
        darkCss,
        darkNinePatchPath,
        darkNinePatchSlice,
    ).any(String::isNotBlank)

internal fun buildEditedHighlightStyle(
    original: ReaderHighlightStyle,
    name: String,
    lightColor: String,
    lightFontFamily: String,
    lightCss: String,
    lightNinePatchPath: String,
    lightNinePatchSlice: String = original.ninePatchSlice,
    darkColor: String = "",
    darkFontFamily: String = "",
    darkCss: String = "",
    darkNinePatchPath: String = "",
    darkNinePatchSlice: String = original.darkNinePatchSlice,
): ReaderHighlightStyle {
    val trimmedLightPath = lightNinePatchPath.trim()
    val trimmedLightSlice = if (trimmedLightPath.isBlank()) "" else lightNinePatchSlice.trim()
    val trimmedDarkColor = darkColor.trim()
    val trimmedDarkPath = darkNinePatchPath.trim()
    val trimmedDarkSlice = if (trimmedDarkPath.isBlank()) "" else darkNinePatchSlice.trim()
    val hasDarkOverrides = listOf(
        trimmedDarkColor,
        darkFontFamily.trim(),
        darkCss.trim(),
        trimmedDarkPath,
        trimmedDarkSlice,
    ).any(String::isNotBlank)
    return original.copy(
        name = name.trim().ifBlank { original.name },
        color = lightColor.trim(),
        fontFamily = lightFontFamily,
        css = lightCss,
        ninePatchPath = trimmedLightPath,
        ninePatchSlice = trimmedLightSlice,
        darkUsesLight = !hasDarkOverrides,
        darkColor = if (hasDarkOverrides) trimmedDarkColor else "",
        darkFontFamily = if (hasDarkOverrides) darkFontFamily else "",
        darkCss = if (hasDarkOverrides) darkCss else "",
        darkNinePatchPath = if (hasDarkOverrides) trimmedDarkPath else "",
        darkNinePatchSlice = if (hasDarkOverrides) trimmedDarkSlice else "",
    )
}

internal class HighlightConfigCache<V : Any> {
    private var input: List<String?>? = null
    private var snapshot: V? = null

    @Synchronized
    fun get(current: List<String?>, create: () -> V): V {
        snapshot?.takeIf { input == current }?.let { return it }
        return create().also { input = current.toList(); snapshot = it }
    }

    @Synchronized
    fun clear() { input = null; snapshot = null }
}
