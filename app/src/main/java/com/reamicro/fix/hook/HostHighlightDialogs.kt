package com.reamicro.fix.hook

import android.app.Activity
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.reamicro.fix.reader.ReaderHighlightRegex
import com.reamicro.fix.reader.ReaderHighlightCss
import com.reamicro.fix.settings.ModuleSettings
import com.reamicro.fix.settings.READER_HIGHLIGHT_CROSS_PARAGRAPH_TYPES
import com.reamicro.fix.settings.READER_HIGHLIGHT_SELECTABLE_TYPES
import com.reamicro.fix.settings.ReaderHighlightRule
import com.reamicro.fix.settings.ReaderHighlightRuleType
import com.reamicro.fix.settings.ReaderHighlightStyle
import com.reamicro.fix.settings.buildEditedHighlightStyle
import com.reamicro.fix.settings.hasCustomDarkVariant
import com.reamicro.fix.settings.nextDefaultStyleId

private const val DEFAULT_HIGHLIGHT_PREVIEW_TEXT = "“这是一段对话高亮预览，点击此处可直接输入内容。”"

private val HIGHLIGHT_COLOR_SWATCHES = listOf(
    "#A04124",
    "#FF9800",
    "#D84315",
    "#2E7D32",
    "#1565C0",
    "#6A1B9A",
    "#FFCA28",
    "#607D8B",
)

private val BUILTIN_PROTECTED_STYLE_IDS = setOf(
    ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID,
    ModuleSettings.BUILTIN_READER_HIGHLIGHT_RAINBOW_GLASS_STYLE_ID,
)

private fun highlightImageDisplayName(path: String): String? =
    path.trim().takeIf(String::isNotBlank)?.substringAfterLast('/')?.ifBlank { path.trim() }

private fun ReaMicroSettingsHook.resolveStyleColor(
    style: ReaderHighlightStyle,
    dark: Boolean = false,
): Color? {
    val cssValues = readerHighlightCssProperties(style.cssForTheme(dark))
    val argb = parseSettingsColor(cssValues["color"].orEmpty())
        ?: parseSettingsColor(style.colorForTheme(dark))
        ?: parseSettingsColor(cssValues["background-color"].orEmpty())
        ?: parseSettingsColor(cssValues["background"].orEmpty())
    return argb?.let(::Color)
}

/** 沿用宿主阅读设置的全屏布局，合并浅色／深色编辑和阅读预览。 */
internal fun ReaMicroSettingsHook.showHostHighlightStyleSheet(
    activity: Activity,
    styleId: String?,
) {
    val hook = this
    val style = if (styleId == null) {
        newReaderHighlightStyle()
    } else {
        settings.highlightSettings().styles.firstOrNull { it.id == styleId }
    }
    if (style == null) {
        showToast("这个样式已删除")
        return
    }
    val initialHasDark = style.hasCustomDarkVariant()
    val dialog = HostComposeDialog(
        activity = activity,
        adjustResize = true,
        allowCancel = true,
    ) { dlg, look ->
        val palette = look.palette
        var editingDark by remember { mutableStateOf(palette.dark && initialHasDark) }
        var name by remember { mutableStateOf(style.name) }
        var colorText by remember { mutableStateOf(style.color) }
        var fontSelection by remember { mutableStateOf(style.fontFamily) }
        var cssText by remember { mutableStateOf(hook.sanitizeReaderHighlightCss(style.css)) }
        var ninePatchPath by remember { mutableStateOf(style.ninePatchPath) }
        var ninePatchSlice by remember { mutableStateOf(style.ninePatchSlice) }
        var darkColorText by remember { mutableStateOf(if (initialHasDark) style.darkColor else "") }
        var darkFontSelection by remember { mutableStateOf(if (initialHasDark) style.darkFontFamily else "") }
        var darkCssText by remember {
            mutableStateOf(if (initialHasDark) hook.sanitizeReaderHighlightCss(style.darkCss) else "")
        }
        var darkNinePatchPath by remember { mutableStateOf(if (initialHasDark) style.darkNinePatchPath else "") }
        var darkNinePatchSlice by remember { mutableStateOf(if (initialHasDark) style.darkNinePatchSlice else "") }
        var defaultVersion by remember { mutableIntStateOf(0) }
        var readerThemes by remember { mutableStateOf<Map<Boolean, HostThemeColors.Snapshot>>(emptyMap()) }
        var readerTypeface by remember { mutableStateOf<Typeface?>(null) }
        val readerFontFamily = remember(readerTypeface) { readerTypeface?.let { FontFamily(it) } }

        val snapshot = remember(defaultVersion) { hook.settings.highlightSettings() }
        val isLightDefault = snapshot.defaultLightStyleId == style.id
        val isDarkDefault = snapshot.defaultDarkStyleId == style.id
        val isSaved = remember(snapshot) { snapshot.styles.any { it.id == style.id } }
        val fontSettingsVersion = hook.fontSettingsVersionValue()
        val lightFontSummary = remember(fontSelection, fontSettingsVersion) {
            hook.dialogueHighlightFontSummary(fontSelection)
        }
        val darkFontSummary = remember(darkFontSelection, fontSettingsVersion) {
            hook.dialogueHighlightFontSummary(darkFontSelection)
        }
        val draft = buildEditedHighlightStyle(
            original = style,
            name = name,
            lightColor = colorText,
            lightFontFamily = fontSelection,
            lightCss = cssText,
            lightNinePatchPath = ninePatchPath,
            lightNinePatchSlice = ninePatchSlice,
            darkColor = darkColorText,
            darkFontFamily = darkFontSelection,
            darkCss = darkCssText,
            darkNinePatchPath = darkNinePatchPath,
            darkNinePatchSlice = darkNinePatchSlice,
        )
        val hasDarkOverrides = draft.hasCustomDarkVariant()
        val lightResolvedColor = remember(colorText, cssText) {
            hook.resolveStyleColor(draft, dark = false)
        }
        val previewCss = draft.cssForTheme(editingDark)
        val previewFont = draft.fontFamilyForTheme(editingDark)
        val previewTypeface = remember(previewFont, fontSettingsVersion) {
            hook.resolveHighlightPreviewTypeface(activity, previewFont)
        }
        val lightImageFileName = remember(ninePatchPath) { highlightImageDisplayName(ninePatchPath) }
        val darkImageFileName = remember(darkNinePatchPath) { highlightImageDisplayName(darkNinePatchPath) }

        DisposableEffect(Unit) {
            onDispose {
                hook.pendingHighlightNinePatchCallback = null
            }
        }

        fun resetDarkToLight() {
            darkColorText = ""
            darkFontSelection = ""
            darkCssText = ""
            darkNinePatchPath = ""
            darkNinePatchSlice = ""
        }

        fun saveStyle(asLightDefault: Boolean = false, asDarkDefault: Boolean = false): Boolean {
            if (isSaved && hook.settings.highlightSettings().styles.none { it.id == style.id }) {
                hook.showToast("这个样式已删除")
                return false
            }
            val lightUnsupported = ReaderHighlightCss.unsupported(cssText)
            val darkUnsupported = ReaderHighlightCss.unsupported(darkCssText)
            if (lightUnsupported.isNotEmpty() || darkUnsupported.isNotEmpty()) {
                val unsupported = (lightUnsupported + darkUnsupported).distinct()
                if (lightUnsupported.isNotEmpty() && editingDark) editingDark = false
                else if (darkUnsupported.isNotEmpty() && !editingDark && lightUnsupported.isEmpty()) editingDark = true
                hook.showToast("暂不支持的 CSS：${unsupported.joinToString("、")}")
                return false
            }
            val sanitizedDraft = draft.copy(
                css = hook.sanitizeReaderHighlightCss(draft.css),
                darkCss = hook.sanitizeReaderHighlightCss(draft.darkCss),
            )
            val saved = hook.saveSetting("highlight_style") {
                hook.settings.setReaderHighlightStyle(
                    sanitizedDraft,
                    asLightDefault = asLightDefault,
                    asDarkDefault = asDarkDefault,
                )
            }
            if (!saved) return false
            hook.bumpReaderHighlightVersion()
            defaultVersion++
            return true
        }

        fun changeDefault(dark: Boolean) {
            val next = hook.settings.highlightSettings().nextDefaultStyleId(style.id, dark) ?: return
            val assigning = next == style.id
            if (assigning) {
                if (!saveStyle(asLightDefault = !dark, asDarkDefault = dark)) return
            } else {
                if (!hook.saveSetting("highlight_style_default") {
                    if (dark) hook.settings.setReaderHighlightDefaultDarkStyle(next)
                    else hook.settings.setReaderHighlightDefaultLightStyle(next)
                }) return
                hook.bumpReaderHighlightVersion()
                defaultVersion++
            }
            val theme = if (dark) "深色" else "浅色"
            hook.showToast(if (assigning) "已设为${theme}默认" else "已恢复内置${theme}默认")
        }

        fun saveAndClose() {
            if (saveStyle()) dlg.dismiss()
        }

        HostSubPageScaffold(
            dialog = dlg,
            look = look,
            title = "高亮样式",
        ) {
            // 1) 样式名称 + 浅色/深色切换与实时预览一体化顶卡
            Spacer(Modifier.height(look.dp(6f)))
            HostPageCard(look) {
                HostPageField(
                    look = look,
                    label = "样式名称",
                    value = name,
                    hint = "输入样式名称",
                    singleLine = true,
                ) { name = it }
                HostDialogDivider(look, inset = look.dp(18f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(look.dp(14f)),
                    verticalArrangement = Arrangement.spacedBy(look.dp(12f)),
                ) {
                    HostCapsuleSegmentedControl(
                        look = look,
                        options = listOf(false to "浅色", true to "深色"),
                        selected = editingDark,
                        onSelect = { editingDark = it },
                    )
                    val readerTheme = readerThemes[editingDark]
                    val paperBg = readerTheme?.pageArgb?.let(::Color)
                        ?: if (editingDark) Color(0xFF191C20) else Color(0xFFFDF6EE)
                    val paperText = readerTheme?.roles?.get("OnBackground")?.let(::Color)
                        ?: if (editingDark) Color(0xFFE2E2E9) else Color(0xFF1E1B13)
                    val previewShape = RoundedCornerShape(look.dp(12f))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(previewShape)
                            .background(paperBg)
                            .border(look.border, palette.borderVariant.copy(alpha = 0.7f), previewShape),
                    ) {
                        AndroidView(
                            modifier = Modifier.matchParentSize(),
                            factory = { ctx ->
                                runCatching {
                                    HostReaderPreviewBackground(activity, editingDark) { side, theme, typeface ->
                                        readerThemes = readerThemes + (side to theme)
                                        readerTypeface = typeface
                                    }
                                }.onFailure {
                                    com.reamicro.fix.xposed.HookRuntime.logError("ReaMicro reader preview background unavailable", it)
                                }.getOrElse { android.view.View(ctx) }
                            },
                            update = { (it as? HostReaderPreviewBackground)?.update(editingDark) },
                            onRelease = { (it as? HostReaderPreviewBackground)?.close() },
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = look.dp(16f), vertical = look.dp(14f)),
                            verticalArrangement = Arrangement.spacedBy(look.dp(8f)),
                        ) {
                            HostDialogLabel(
                                text = "窗外细雨微凉，灯火透纸，书页间浮起一行低语。",
                                style = look.type.bodyLarge.copy(fontFamily = readerFontFamily ?: look.type.bodyLarge.fontFamily),
                                color = paperText,
                            )
                            AndroidView(
                                modifier = Modifier.fillMaxWidth(),
                                factory = { ctx ->
                                    ReaderHighlightPreviewEditText(ctx).apply {
                                        textSize = 16.5f
                                        includeFontPadding = true
                                        background = null
                                        gravity = Gravity.TOP or Gravity.START
                                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                                        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                                        minLines = 1
                                        typeface = previewTypeface
                                        hint = DEFAULT_HIGHLIGHT_PREVIEW_TEXT
                                        setLineSpacing(hook.settingsDp(ctx, 3).toFloat(), 1.0f)
                                        setPadding(
                                            hook.settingsDp(ctx, 10),
                                            hook.settingsDp(ctx, 8),
                                            hook.settingsDp(ctx, 10),
                                            hook.settingsDp(ctx, 8),
                                        )
                                        addTextChangedListener(object : TextWatcher {
                                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                                            override fun afterTextChanged(s: Editable?) {
                                                invalidate()
                                            }
                                        })
                                    }
                                },
                                update = { view ->
                                    val cssValues = hook.readerHighlightCssProperties(previewCss)
                                    val resolvedText = hook.parseSettingsColor(cssValues["color"].orEmpty())
                                        ?: hook.parseSettingsColor(draft.colorForTheme(editingDark))
                                        ?: paperText.toArgb()
                                    val resolvedFill = hook.parseSettingsColor(cssValues["background-color"].orEmpty())
                                        ?: hook.parseSettingsColor(cssValues["background"].orEmpty())
                                        ?: paperBg.toArgb()
                                    view.setTextColor(resolvedText)
                                    view.setHintTextColor(resolvedText)
                                    view.background = null
                                    hook.applyReaderHighlightTextCss(view, previewCss, previewTypeface, 16.5f)
                                    view.setHighlightPreview(
                                        css = previewCss,
                                        path = draft.ninePatchPathForTheme(editingDark),
                                        slice = draft.ninePatchSliceForTheme(editingDark).ifBlank { hook.reedenNineSlice(previewCss) },
                                        fallbackColor = resolvedFill,
                                        hasFallbackFill = cssValues.containsKey("background-color") || cssValues.containsKey("background"),
                                    )
                                    view.invalidate()
                                },
                            )
                        }
                    }
                }
            }

            // 2) 单一合并样式参数卡（随上方「浅色 / 深色」切换原地编辑）
            HostPageSectionTitle(
                look = look,
                title = if (editingDark) "深色样式" else "浅色样式",
                topPadding = look.dp(18f),
                bottomPadding = look.dp(10f),
                trailing = {
                    if (editingDark && hasDarkOverrides) {
                        HostInlineActionChip(
                            look = look,
                            label = "恢复同浅色",
                            color = palette.primary,
                            onClick = ::resetDarkToLight,
                        )
                    } else {
                        val status = when {
                            editingDark -> "留空项沿用浅色"
                            hasDarkOverrides -> "深色已单独设置"
                            else -> "深色默认同浅色"
                        }
                        HostDialogLabel(status, look.type.bodyMedium, palette.caption, maxLines = 1)
                    }
                },
            )
            HostPageCard(look) {
                key(editingDark) {
                    val activeColor = if (editingDark) darkColorText else colorText
                    val colorHint = if (editingDark) {
                        colorText.trim().takeIf(String::isNotEmpty)?.let { "留空沿用浅色（$it）" } ?: "留空沿用浅色"
                    } else {
                        "#FF9800（留空则遵循主题或 CSS）"
                    }
                    hook.HostHighlightColorField(
                        look = look,
                        value = activeColor,
                        label = "颜色",
                        hint = colorHint,
                        fallbackColor = if (editingDark) lightResolvedColor else null,
                        onValueChange = { updated ->
                            if (editingDark) darkColorText = updated else colorText = updated
                        },
                    )
                }
                HostDialogDivider(look, inset = look.dp(18f))
                val fontSubtitle = if (editingDark) {
                    if (darkFontSelection.isBlank()) "沿用浅色（$lightFontSummary）" else darkFontSummary
                } else {
                    lightFontSummary
                }
                HostPageSettingRow(
                    look = look,
                    title = "字体",
                    subtitle = fontSubtitle,
                    icon = HostEmbeddedIcons.TextFields,
                    trailingAction = if (editingDark && darkFontSelection.isNotBlank()) {
                        {
                            HostInlineActionChip(look, "清除", palette.error) {
                                darkFontSelection = ""
                            }
                        }
                    } else {
                        null
                    },
                ) {
                    val targetDark = editingDark
                    hook.openSettingsFontSelectionDialog(
                        activity = activity,
                        title = "字体",
                        currentSelection = if (targetDark) darkFontSelection else fontSelection,
                        clearTitle = if (targetDark) "沿用浅色字体" else "跟随全局字体",
                    ) { selected ->
                        if (targetDark) darkFontSelection = selected else fontSelection = selected
                    }
                }
                HostDialogDivider(look, inset = look.dp(18f))
                val activeImagePath = if (editingDark) darkNinePatchPath else ninePatchPath
                val imageSubtitle = if (editingDark) {
                    darkImageFileName ?: (lightImageFileName?.let { "沿用浅色（$it）" } ?: "未设置（可选九宫格 PNG 背景图）")
                } else {
                    lightImageFileName ?: "未设置（可选九宫格 PNG 背景图）"
                }
                HostPageSettingRow(
                    look = look,
                    title = "背景图片",
                    subtitle = imageSubtitle,
                    icon = HostEmbeddedIcons.ImageOutline,
                    trailingAction = if (activeImagePath.isNotBlank()) {
                        {
                            HostInlineActionChip(look, "清除", palette.error) {
                                if (editingDark) {
                                    darkNinePatchPath = ""
                                    darkNinePatchSlice = ""
                                } else {
                                    ninePatchPath = ""
                                    ninePatchSlice = ""
                                }
                            }
                        }
                    } else {
                        null
                    },
                ) {
                    val targetDark = editingDark
                    hook.openHighlightNinePatchPickerWithCallback(activity) { pickedPath ->
                        if (targetDark) {
                            darkNinePatchPath = pickedPath
                            darkNinePatchSlice = ""
                        } else {
                            ninePatchPath = pickedPath
                            ninePatchSlice = ""
                        }
                    }
                }
                HostDialogDivider(look, inset = look.dp(18f))
                key(editingDark) {
                    val activeCss = if (editingDark) darkCssText else cssText
                    val cssHint = if (editingDark && cssText.isNotBlank()) {
                        "留空沿用浅色 CSS"
                    } else {
                        "支持 font-style、font-weight、color、background 等"
                    }
                    HostPageField(
                        look = look,
                        label = "自定义 CSS",
                        value = activeCss,
                        hint = cssHint,
                        singleLine = false,
                        minLines = 1,
                        maxLines = 6,
                        trailing = when {
                            editingDark && darkCssText.isBlank() && cssText.isNotBlank() -> {
                                {
                                    HostInlineActionChip(look, "复制浅色", palette.primary) {
                                        darkCssText = cssText
                                    }
                                }
                            }
                            activeCss.isNotBlank() -> {
                                {
                                    HostInlineActionChip(look, "清除", palette.error) {
                                        if (editingDark) darkCssText = "" else cssText = ""
                                    }
                                }
                            }
                            else -> null
                        },
                    ) { updated ->
                        if (editingDark) darkCssText = updated else cssText = updated
                    }
                }
            }

            // 3) 默认预设与底部保存/删除操作区
            Spacer(Modifier.height(look.dp(18f)))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(look.dp(12f)),
            ) {
                DefaultPresetBlock(
                    look = look,
                    label = "浅色默认",
                    active = isLightDefault,
                    enabled = snapshot.nextDefaultStyleId(style.id, dark = false) != null,
                    modifier = Modifier.weight(1f),
                ) { changeDefault(dark = false) }
                DefaultPresetBlock(
                    look = look,
                    label = "深色默认",
                    active = isDarkDefault,
                    enabled = snapshot.nextDefaultStyleId(style.id, dark = true) != null,
                    modifier = Modifier.weight(1f),
                ) { changeDefault(dark = true) }
            }

            Spacer(Modifier.height(look.dp(16f)))
            HostDialogButton(
                look = look,
                label = "保存修改",
                style = HostDialogButtonStyle.Primary,
                icon = HostEmbeddedIcons.Check,
                modifier = Modifier.fillMaxWidth(),
                onClick = ::saveAndClose,
            )
            if (isSaved && style.id !in BUILTIN_PROTECTED_STYLE_IDS) {
                Spacer(Modifier.height(look.dp(12f)))
                HostConfirmDeleteCard(
                    look = look,
                    label = "删除样式",
                ) {
                    if (!hook.saveSetting("highlight_style") { hook.settings.removeReaderHighlightStyle(style.id) }) {
                        return@HostConfirmDeleteCard
                    }
                    hook.bumpReaderHighlightVersion()
                    dlg.dismiss()
                }
            }
        }
    }
    dialog.show()
}

private fun highlightPatternError(type: ReaderHighlightRuleType, pattern: String): String? =
    when (type) {
        ReaderHighlightRuleType.FixedText -> if (pattern.isBlank()) "请输入要高亮的文字" else null
        ReaderHighlightRuleType.Range -> if (pattern.isBlank()) "请输入区间界定符，例如【】" else null
        ReaderHighlightRuleType.Regex -> if (pattern.isBlank()) "请输入正则表达式，最多 ${ReaderHighlightRegex.MAX_PATTERN} 个字符"
            else ReaderHighlightRegex.validationError(pattern.trim())
        else -> null
    }

internal fun ReaMicroSettingsHook.showHostHighlightRuleSheet(
    activity: Activity,
    initialRule: ReaderHighlightRule,
    isNew: Boolean,
) {
    val hook = this
    val highlight = settings.highlightSettings()
    val rule = if (isNew) initialRule else highlight.rules.firstOrNull { it.id == initialRule.id }
    if (rule == null) {
        showToast("这条规则已删除")
        return
    }
    val styles = highlight.styles
    val builtInRule = isDefaultReaderHighlightRule(rule.id)

    val dialog = HostComposeDialog(
        activity = activity,
        adjustResize = true,
        allowCancel = true,
    ) { dlg, look ->
        val palette = look.palette
        var name by remember { mutableStateOf(rule.name) }
        var selectedType by remember {
            mutableStateOf(
                if (builtInRule) rule.type
                else rule.type.takeIf { it in READER_HIGHLIGHT_SELECTABLE_TYPES } ?: ReaderHighlightRuleType.FixedText,
            )
        }
        var pattern by remember { mutableStateOf(rule.pattern) }
        var allowCrossParagraph by remember { mutableStateOf(rule.allowCrossParagraph) }
        var selectedStyleId by remember {
            mutableStateOf(rule.styleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID })
        }
        var selectedDarkStyleId by remember {
            mutableStateOf(rule.darkStyleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID })
        }

        val draft = remember(selectedType) { rule.copy(type = selectedType) }
        val patternError = remember(selectedType, pattern) {
            if (pattern.isEmpty()) null else highlightPatternError(selectedType, pattern)
        }
        val lightStyleLabel = remember(selectedStyleId) {
            hook.readerHighlightLightStyleLabel(highlight, selectedStyleId)
        }
        val darkStyleLabel = remember(selectedDarkStyleId) {
            hook.readerHighlightDarkStyleLabel(highlight, selectedDarkStyleId)
        }
        val lightStyleColor = remember(selectedStyleId) {
            hook.resolveStyleColor(highlight.styleById(selectedStyleId), dark = false)
        }
        val darkStyleColor = remember(selectedDarkStyleId) {
            hook.resolveStyleColor(highlight.styleById(selectedDarkStyleId), dark = true)
        }

        fun saveAndClose() {
            highlightPatternError(selectedType, pattern)?.let { error ->
                hook.showToast(error)
                return
            }
            val saved = hook.settings.highlightSettings().rules.firstOrNull { it.id == rule.id }
            val current = when {
                !isNew -> saved
                saved == null -> rule
                else -> rule.copy(id = hook.uniqueReaderHighlightId("rule"))
            }
            if (current == null) {
                hook.showToast("这条规则已删除")
                return
            }
            val updated = current.copy(
                name = if (builtInRule) rule.name else name.trim().ifBlank { rule.name },
                type = selectedType,
                styleId = selectedStyleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID },
                darkStyleId = selectedDarkStyleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID },
                pattern = if (builtInRule) "" else pattern.trim(),
                allowCrossParagraph = selectedType in READER_HIGHLIGHT_CROSS_PARAGRAPH_TYPES && allowCrossParagraph,
            )
            if (!hook.saveSetting("highlight_rule") { hook.settings.setReaderHighlightRule(updated) }) {
                return
            }
            hook.bumpReaderHighlightVersion()
            dlg.dismiss()
        }

        HostSubPageScaffold(
            dialog = dlg,
            look = look,
            title = "高亮规则",
        ) {
            // 1) 规则概览卡
            Spacer(Modifier.height(look.dp(6f)))
            HostPageCard(look) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = look.dp(18f), vertical = look.dp(16f)),
                    verticalArrangement = Arrangement.spacedBy(look.dp(8f)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(look.dp(8f)),
                    ) {
                        HostDialogBadge(
                            look = look,
                            text = hook.highlightRuleTypeTitle(draft),
                            contentColor = if (palette.dark) palette.native.role("OnPrimaryContainer") else palette.primary,
                            containerColor = palette.primary.copy(alpha = if (palette.dark) 0.18f else 0.11f),
                            borderColor = palette.primary.copy(alpha = if (palette.dark) 0.34f else 0.24f),
                        )
                        if (builtInRule) {
                            HostDialogBadge(
                                look = look,
                                text = "内置规则",
                                contentColor = palette.caption,
                                containerColor = palette.content,
                                borderColor = palette.borderVariant,
                            )
                        }
                    }
                    HostDialogLabel(
                        text = hook.highlightRuleDescription(draft),
                        style = look.type.bodyLarge,
                        color = palette.text,
                    )
                    if (builtInRule) {
                        HostDialogLabel(
                            text = "内置规则仅支持切换浅色与深色样式，匹配逻辑由模块自动处理。",
                            style = look.type.bodyMedium,
                            color = palette.caption,
                        )
                    }
                }
            }

            // 2) 匹配条件分组（自定义规则）
            if (!builtInRule) {
                HostPageSectionTitle(look = look, title = "匹配条件")
                HostPageCard(look) {
                    HostPageField(
                        look = look,
                        label = "规则名称",
                        value = name,
                        hint = "输入规则名称",
                        singleLine = true,
                    ) { name = it }
                    HostDialogDivider(look, inset = look.dp(18f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = look.dp(18f), vertical = look.dp(14f)),
                        verticalArrangement = Arrangement.spacedBy(look.dp(10f)),
                    ) {
                        HostDialogLabel("匹配类型", look.type.labelMedium, palette.caption)
                        HostOptionBlockRow(
                            look = look,
                            options = READER_HIGHLIGHT_SELECTABLE_TYPES.map { type ->
                                type to hook.highlightRuleTypeTitle(rule.copy(type = type))
                            },
                            selected = selectedType,
                            onSelect = { selectedType = it },
                        )
                    }
                    if (draft.needsPattern) {
                        HostDialogDivider(look, inset = look.dp(18f))
                        val patternHint = when (selectedType) {
                            ReaderHighlightRuleType.FixedText -> "固定文本，例如：重要"
                            ReaderHighlightRuleType.Regex -> ReaderHighlightRegex.HELP
                            ReaderHighlightRuleType.Range -> "区间界定符，例如：【】"
                            else -> "匹配内容"
                        }
                        HostPageField(
                            look = look,
                            label = "匹配内容",
                            value = pattern,
                            hint = patternHint,
                            singleLine = false,
                            minLines = 1,
                            maxLines = 6,
                            error = patternError,
                        ) { pattern = it }
                    }
                    if (draft.supportsCrossParagraph) {
                        HostDialogDivider(look, inset = look.dp(18f))
                        HostDialogSwitchRow(
                            look = look,
                            title = "允许跨段",
                            subtitle = "最多匹配 ${ModuleSettings.READER_HIGHLIGHT_CROSS_PARAGRAPH_LIMIT} 个自然段",
                            checked = allowCrossParagraph,
                            onCheckedChange = { allowCrossParagraph = it },
                        )
                    }
                }
            }

            // 3) 绑定样式分组
            HostPageSectionTitle(look = look, title = "绑定样式")
            HostPageCard(look) {
                StyleBindingRow(
                    look = look,
                    label = "浅色样式",
                    value = lightStyleLabel,
                    dotColor = lightStyleColor,
                ) {
                    hook.showHostHighlightStylePickerSheet(
                        activity = activity,
                        title = "选择浅色样式",
                        styles = styles,
                        currentStyleId = selectedStyleId,
                        defaultReferenceId = ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID,
                        defaultLabel = "浅色默认",
                    ) { pickedId ->
                        selectedStyleId = pickedId.ifBlank { ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID }
                    }
                }
                HostDialogDivider(look, inset = look.dp(18f))
                StyleBindingRow(
                    look = look,
                    label = "深色样式",
                    value = darkStyleLabel,
                    dotColor = darkStyleColor,
                ) {
                    hook.showHostHighlightStylePickerSheet(
                        activity = activity,
                        title = "选择深色样式",
                        styles = styles,
                        currentStyleId = selectedDarkStyleId,
                        defaultReferenceId = ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID,
                        defaultLabel = "深色默认",
                    ) { pickedId ->
                        selectedDarkStyleId = pickedId.ifBlank { ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID }
                    }
                }
            }

            // 4) 底部保存与宿主同款二次确认删除区
            Spacer(Modifier.height(look.dp(24f)))
            HostDialogButton(
                look = look,
                label = "保存规则",
                style = HostDialogButtonStyle.Primary,
                icon = HostEmbeddedIcons.Check,
                modifier = Modifier.fillMaxWidth(),
                onClick = ::saveAndClose,
            )
            if (!builtInRule && !isNew) {
                Spacer(Modifier.height(look.dp(12f)))
                HostConfirmDeleteCard(
                    look = look,
                    label = "删除规则",
                ) {
                    if (!hook.saveSetting("highlight_rule") { hook.settings.removeReaderHighlightRule(rule.id) }) {
                        return@HostConfirmDeleteCard
                    }
                    hook.bumpReaderHighlightVersion()
                    dlg.dismiss()
                }
            }
        }
    }
    dialog.show()
}

@Composable
private fun HostInlineActionChip(
    look: HostDialogLook,
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(look.dp(8f)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = look.dp(10f), vertical = look.dp(6f)),
    ) {
        HostDialogLabel(label, look.type.labelMedium, color, maxLines = 1)
    }
}

@Composable
private fun ReaMicroSettingsHook.HostHighlightColorField(
    look: HostDialogLook,
    value: String,
    label: String = "颜色",
    hint: String = "#FF9800",
    fallbackColor: Color? = null,
    allowClear: Boolean = true,
    onValueChange: (String) -> Unit,
) {
    val palette = look.palette
    val parsedColor = remember(value) {
        parseSettingsColor(value.trim())?.let(::Color)
    }
    HostPageField(
        look = look,
        label = label,
        value = value,
        hint = hint,
        singleLine = true,
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(look.dp(6f)),
            ) {
                if (allowClear && value.isNotBlank()) {
                    HostInlineActionChip(look, "清除", palette.error) {
                        onValueChange("")
                    }
                }
                HostDialogColorDot(
                    look = look,
                    color = parsedColor ?: fallbackColor,
                    sizeDp = 24f,
                    selected = parsedColor != null,
                )
            }
        },
        onValueChange = onValueChange,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = look.dp(18f),
                end = look.dp(18f),
                top = look.dp(2f),
                bottom = look.dp(16f),
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HIGHLIGHT_COLOR_SWATCHES.forEach { hex ->
            val swatchColor = parseSettingsColor(hex)?.let(::Color)
            val active = value.trim().equals(hex, ignoreCase = true) ||
                (parsedColor != null && swatchColor != null && parsedColor == swatchColor)
            Box(
                modifier = Modifier
                    .size(look.dp(32f))
                    .clip(CircleShape)
                    .then(
                        if (active) Modifier.border(look.dp(2f), palette.primary, CircleShape)
                        else Modifier,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = look.press,
                        role = Role.RadioButton,
                        onClick = { onValueChange(hex) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                HostDialogColorDot(
                    look = look,
                    color = swatchColor,
                    sizeDp = if (active) 22f else 24f,
                    selected = false,
                )
            }
        }
    }
}

@Composable
private fun HostPageField(
    look: HostDialogLook,
    label: String,
    value: String,
    hint: String = "",
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    error: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onValueChange: (String) -> Unit,
) {
    val palette = look.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = look.dp(18f), vertical = look.dp(14f)),
        verticalArrangement = Arrangement.spacedBy(look.dp(7f)),
    ) {
        HostDialogLabel(
            text = label,
            style = look.type.labelMedium,
            color = if (error != null) palette.error else palette.caption,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                @Suppress("DEPRECATION")
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    minLines = minLines,
                    maxLines = maxLines,
                    textStyle = look.type.bodyLarge.copy(color = palette.text),
                    cursorBrush = SolidColor(palette.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth()) {
                            if (value.isEmpty() && hint.isNotEmpty()) {
                                HostDialogLabel(
                                    text = hint,
                                    style = look.type.bodyLarge,
                                    color = palette.caption.copy(alpha = 0.65f),
                                    maxLines = 1,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            if (trailing != null) {
                Box(Modifier.padding(start = look.dp(10f)), contentAlignment = Alignment.Center) {
                    trailing()
                }
            }
        }
        if (!error.isNullOrBlank()) {
            HostDialogLabel(error, look.type.bodyMedium, palette.error)
        }
    }
}

@Composable
private fun HostPageSettingRow(
    look: HostDialogLook,
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    trailingAction: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = look.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(
                start = look.dp(18f),
                top = look.dp(14f),
                end = look.dp(14f),
                bottom = look.dp(14f),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HostDialogIcon(
            icon,
            palette.text.copy(alpha = 0.85f),
            Modifier.padding(end = look.dp(14f)).size(look.dp(20f)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(look.dp(3f)),
        ) {
            HostDialogLabel(title, look.type.bodyLarge, palette.text, maxLines = 1)
            if (!subtitle.isNullOrBlank()) {
                HostDialogLabel(subtitle, look.type.bodyMedium, palette.caption, maxLines = 2)
            }
        }
        if (trailingAction != null) {
            Box(Modifier.padding(start = look.dp(6f))) {
                trailingAction()
            }
        }
        HostDialogIcon(
            HostEmbeddedIcons.NavigateNext,
            palette.surfaceHighest,
            Modifier.padding(start = look.dp(4f)),
        )
    }
}

@Composable
private fun DefaultPresetBlock(
    look: HostDialogLook,
    label: String,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = look.palette
    val shape = RoundedCornerShape(look.dp(12f))
    val bg = if (active) palette.primary else palette.page
    val fg = if (active) palette.native.role("OnPrimary") else palette.text
    Row(
        modifier = modifier
            .heightIn(min = look.dp(46f))
            .clip(shape)
            .background(bg)
            .then(
                if (!active) Modifier.border(look.border, palette.borderVariant, shape)
                else Modifier,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = look.dp(12f), vertical = look.dp(11f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (active) {
            HostDialogIcon(
                HostEmbeddedIcons.Check,
                fg,
                Modifier.padding(end = look.dp(6f)).size(look.dp(17f)),
            )
        }
        HostDialogLabel(
            text = when {
                !enabled -> "内置$label"
                active -> "取消$label"
                else -> "设为$label"
            },
            style = look.type.labelLarge,
            color = fg,
            maxLines = 1,
            align = TextAlign.Center,
        )
    }
}

@Composable
private fun StyleBindingRow(
    look: HostDialogLook,
    label: String,
    value: String,
    dotColor: Color?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(
                start = look.dp(18f),
                top = look.dp(14f),
                end = look.dp(14f),
                bottom = look.dp(14f),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HostDialogColorDot(
            look = look,
            color = dotColor,
            sizeDp = 22f,
            modifier = Modifier.padding(end = look.dp(14f)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(look.dp(3f)),
        ) {
            HostDialogLabel(label, look.type.bodyLarge, look.palette.text)
            HostDialogLabel(value, look.type.bodyMedium, look.palette.caption, maxLines = 1)
        }
        HostDialogIcon(
            HostEmbeddedIcons.NavigateNext,
            look.palette.surfaceHighest,
            Modifier.padding(start = look.dp(4f)),
        )
    }
}

/**
 * 统一宿主底部工作表风格的三级弹窗：高亮样式选择器。
 * 注意：HostDialogSheet(choiceList = true) 已内置外层 HostDialogCard，此处直接放置列表行，避免双层圆角框。
 */
internal fun ReaMicroSettingsHook.showHostHighlightStylePickerSheet(
    activity: Activity,
    title: String,
    styles: List<ReaderHighlightStyle>,
    currentStyleId: String,
    defaultReferenceId: String,
    defaultLabel: String,
    dark: Boolean = defaultReferenceId == ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID,
    onSelected: (String) -> Unit,
) {
    val hook = this
    val highlight = settings.highlightSettings()
    val defaultStyle = highlight.styleById(defaultReferenceId)
    val defaultColor = resolveStyleColor(defaultStyle, dark = dark)

    val dialog = HostComposeDialog(
        activity = activity,
        adjustResize = false,
        allowCancel = true,
    ) { dlg, look ->
        HostDialogSheet(
            look = look,
            title = title,
            onDismiss = { dlg.dismiss() },
            cancelLabel = "取消",
            choiceList = true,
            body = {
                HostDialogChoiceRow(
                    look = look,
                    title = "$defaultLabel（${defaultStyle.name}）",
                    subtitle = "跟随全局默认设置",
                    selected = currentStyleId == defaultReferenceId,
                    leading = {
                        HostDialogColorDot(
                            look = look,
                            color = defaultColor,
                            sizeDp = 20f,
                            selected = currentStyleId == defaultReferenceId,
                        )
                    },
                    onClick = {
                        onSelected(defaultReferenceId)
                        dlg.dismiss()
                    },
                )
                styles.forEach { style ->
                    HostDialogDivider(look, inset = look.dp(18f))
                    val selected = style.id == currentStyleId
                    val dotColor = remember(style, dark) {
                        hook.resolveStyleColor(style, dark = dark)
                    }
                    val summary = remember(style, dark) {
                        hook.highlightStyleSummary(style, dark = dark)
                    }
                    HostDialogChoiceRow(
                        look = look,
                        title = style.name,
                        subtitle = summary,
                        selected = selected,
                        leading = {
                            HostDialogColorDot(
                                look = look,
                                color = dotColor,
                                sizeDp = 20f,
                                selected = selected,
                            )
                        },
                        onClick = {
                            onSelected(style.id)
                            dlg.dismiss()
                        },
                    )
                }
            },
        )
    }
    dialog.show()
}

/**
 * 统一宿主底部工作表风格的三级弹窗：字体选择器（支持真实字体预览）。
 * 注意：HostDialogSheet(choiceList = true) 已内置外层 HostDialogCard，此处直接放置列表行，避免滚动出现双层边框。
 */
internal fun ReaMicroSettingsHook.showHostFontPickerSheet(
    activity: Activity,
    title: String,
    currentSelection: String,
    clearTitle: String,
    onSelected: (String) -> Unit,
) {
    val hook = this
    val builtins = builtinFontSelections()
    val files = listFontFiles()

    val dialog = HostComposeDialog(
        activity = activity,
        adjustResize = false,
        allowCancel = true,
    ) { dlg, look ->
        HostDialogSheet(
            look = look,
            title = title,
            onDismiss = { dlg.dismiss() },
            cancelLabel = "取消",
            choiceList = true,
            body = {
                HostDialogChoiceRow(
                    look = look,
                    title = clearTitle,
                    selected = hook.sameFontSelection(currentSelection, ""),
                    onClick = {
                        onSelected("")
                        dlg.dismiss()
                    },
                )
                builtins.forEach { option ->
                    HostDialogDivider(look, inset = look.dp(18f))
                    val selected = hook.sameFontSelection(currentSelection, option.value)
                    val fontFamily = remember(option.value) {
                        hook.androidTypefaceForFontSelection(option.value)?.let(::FontFamily)
                    }
                    HostDialogChoiceRow(
                        look = look,
                        title = option.title,
                        subtitle = option.subtitle,
                        selected = selected,
                        titleFontFamily = fontFamily,
                        onClick = {
                            onSelected(option.value)
                            dlg.dismiss()
                        },
                    )
                }
                files.forEach { file ->
                    HostDialogDivider(look, inset = look.dp(18f))
                    val path = file.absolutePath
                    val selected = hook.sameFontSelection(currentSelection, path)
                    val fontFamily = remember(path) {
                        hook.androidTypefaceForFontSelection(path)?.let(::FontFamily)
                    }
                    HostDialogChoiceRow(
                        look = look,
                        title = hook.displayFontName(path),
                        subtitle = file.name,
                        selected = selected,
                        titleFontFamily = fontFamily,
                        onClick = {
                            onSelected(path)
                            dlg.dismiss()
                        },
                    )
                }
                if (files.isEmpty()) {
                    HostDialogDivider(look, inset = look.dp(18f))
                    HostDialogLabel(
                        text = "字体库暂无字体，可先在字体管理中添加。",
                        style = look.type.bodyMedium,
                        color = look.palette.caption,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = look.dp(18f), vertical = look.dp(12f)),
                    )
                }
            },
        )
    }
    dialog.show()
}
