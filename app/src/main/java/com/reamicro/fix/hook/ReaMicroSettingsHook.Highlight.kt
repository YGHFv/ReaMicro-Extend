package com.reamicro.fix.hook

import com.reamicro.fix.reload.runOnModuleUiThread

import android.app.Activity
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.util.Base64
import android.widget.TextView
import com.reamicro.fix.settings.ModuleSettings
import com.reamicro.fix.settings.ReaderHighlightSettingsSnapshot
import com.reamicro.fix.settings.ReaderHighlightRule
import com.reamicro.fix.settings.ReaderHighlightRuleType
import com.reamicro.fix.settings.ReaderHighlightStyle
import com.reamicro.fix.settings.hasCustomDarkVariant
import com.reamicro.fix.settings.restoreReaderHighlightStyleImages
import com.reamicro.fix.settings.writeReaderHighlightStyleImages
import com.reamicro.fix.xposed.HookRuntime
import java.io.File
import java.util.zip.GZIPInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import com.reamicro.fix.hook.settings.*

internal fun ReaMicroSettingsHook.beginHighlightScreenBuild(onClick: () -> Unit) {
    highlightScreenEntryOnClick = onClick
    highlightScreenBuildDepth.set((highlightScreenBuildDepth.get() ?: 0) + 1)
    highlightEntryInjected.set(false)
}

internal fun ReaMicroSettingsHook.endHighlightScreenBuild() {
    val depth = ((highlightScreenBuildDepth.get() ?: 0) - 1).coerceAtLeast(0)
    highlightScreenBuildDepth.set(depth)
}

internal fun ReaMicroSettingsHook.renderReaderHighlightSettingsContent(innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("ReaderHighlightSettingsList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        readerHighlightVersionValue()
        val highlight = settings.highlightSettings()
        val rows = listOf(
            ActionRow(
                key = "reader_highlight_config",
                title = "\u9ad8\u4eae\u6837\u5f0f",
                subtitle = "${highlight.styles.size} \u4e2a\u6837\u5f0f",
                singleLineSubtitle = true,
                onClick = { openNestedInjectedRoute(InjectedRoute.ReaderHighlightConfigSettings) },
            ),
            ActionRow(
                key = "reader_highlight_text",
                title = "\u9ad8\u4eae\u89c4\u5219",
                subtitle = "${highlight.rules.count { it.enabled }} / ${highlight.rules.size} \u6761\u89c4\u5219",
                singleLineSubtitle = true,
                onClick = { openNestedInjectedRoute(InjectedRoute.ReaderHighlightTextSettings) },
            ),
        )
        addLazyItem(lazyListScope, READER_HIGHLIGHT_SETTINGS_ITEM_KEY) { itemComposer ->
            renderHostActionCard(rows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.renderReaderHighlightConfigSettingsContent(innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("ReaderHighlightConfigSettingsList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        fontLibraryVersionValue()
        readerHighlightVersionValue()
        val highlight = settings.highlightSettings()
        val rows = buildList {
            add(
                ActionRow(
                    key = "reader_highlight_style_add",
                    title = "\u6dfb\u52a0\u914d\u7f6e",
                    subtitle = "\u65b0\u589e\u4e00\u7ec4\u9ad8\u4eae\u6837\u5f0f",
                    singleLineSubtitle = true,
                    onClick = { openReaderHighlightStyleDialog(newReaderHighlightStyle()) },
                    onLongClick = ::openReaderHighlightStyleImportPicker,
                ),
            )
            highlight.styles.forEach { style ->
                add(
                    ActionRow(
                        key = "reader_highlight_style_${style.id}",
                        title = style.name,
                        subtitle = highlightStyleSummary(style),
                        trailing = readerHighlightStyleDefaultTrailing(highlight, style),
                        singleLineSubtitle = true,
                        onClick = { openReaderHighlightStyleDialog(style) },
                        onLongClick = { exportReaderHighlightStyle(style) },
                    ),
                )
            }
        }
        addLazyItem(lazyListScope, READER_HIGHLIGHT_CONFIG_ITEM_KEY) { itemComposer ->
            renderHostActionCard(rows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.renderReaderHighlightTextSettingsContent(innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("ReaderHighlightTextSettingsList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        readerHighlightVersionValue()
        val highlight = settings.highlightSettings()
        val globalRows = buildList {
            add(
                ActionRow(
                    key = "reader_highlight_rule_add",
                    title = "\u6dfb\u52a0\u914d\u7f6e",
                    subtitle = "\u65b0\u589e\u4e00\u6761\u56fa\u5b9a\u6587\u672c\u6216\u6b63\u5219\u9ad8\u4eae\u89c4\u5219",
                    singleLineSubtitle = true,
                    onClick = { openReaderHighlightRuleDialog(newReaderHighlightRule()) },
                ),
            )
            highlight.rules.filter { it.bookKey.isBlank() }.forEach { rule ->
                add(
                    ActionRow(
                        key = "reader_highlight_rule_${rule.id}",
                        title = rule.name,
                        subtitle = "${highlightRuleSummary(rule)} / ${highlightRuleStyleSummary(highlight, rule)}",
                        trailingContent = { itemComposer ->
                            renderHostActionSwitch(
                                key = "reader_highlight_rule_switch_${rule.id}",
                                checked = rule.enabled,
                                composer = itemComposer,
                            ) { enabled ->
                                settings.setReaderHighlightRuleEnabled(rule.id, enabled)
                                bumpReaderHighlightVersion()
                            }
                        },
                        singleLineSubtitle = true,
                        onClick = { openReaderHighlightRuleDialog(rule) },
                    ),
                )
            }
        }
        val bookRows = buildList {
            val bookGroups = readerHighlightBookGroups(highlight)
            bookGroups.forEach { group ->
                add(
                    ActionRow(
                        key = "reader_highlight_book_${group.bookKey.hashCode()}",
                        title = group.bookTitle,
                        subtitle = group.subtitle,
                        trailing = "\u5355\u4e66",
                        singleLineSubtitle = true,
                        onClick = {
                            openNestedInjectedRoute(
                                InjectedRoute.ReaderBookHighlightRules(group.bookKey, group.bookTitle),
                            )
                        },
                    ),
                )
            }
            if (isEmpty()) {
                add(
                    ActionRow(
                        key = "reader_highlight_book_empty",
                        title = "\u6682\u65e0\u5355\u4e66\u89c4\u5219",
                        subtitle = "\u5728\u9605\u8bfb\u9875\u9009\u4e2d\u6587\u672c\u540e\u53ef\u6dfb\u52a0\u672c\u4e66\u9ad8\u4eae",
                        singleLineSubtitle = true,
                    ),
                )
            }
        }
        addLazyItem(lazyListScope, READER_HIGHLIGHT_TEXT_ITEM_KEY) { itemComposer ->
            renderHostActionCard(globalRows, itemComposer)
        }
        addLazyItem(lazyListScope, READER_HIGHLIGHT_BOOK_GROUPS_ITEM_KEY) { itemComposer ->
            renderHostActionCard(bookRows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.renderReaderBookHighlightRulesContent(route: InjectedRoute.ReaderBookHighlightRules, innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("ReaderBookHighlightRulesList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        readerHighlightVersionValue()
        val highlight = settings.highlightSettings()
        val rows = buildList {
            add(
                ActionRow(
                    key = "reader_book_highlight_rule_add_${route.bookKey.hashCode()}",
                    title = "\u6dfb\u52a0\u914d\u7f6e",
                    subtitle = "\u65b0\u589e\u672c\u4e66\u56fa\u5b9a\u6587\u672c\u6216\u6b63\u5219\u9ad8\u4eae\u89c4\u5219",
                    singleLineSubtitle = true,
                    onClick = {
                        openReaderHighlightRuleDialog(
                            newReaderHighlightRule(route.bookKey, route.bookTitle),
                        )
                    },
                ),
            )
            highlight.bookRules(route.bookKey).forEach { rule ->
                add(
                    ActionRow(
                        key = "reader_book_highlight_rule_${rule.id}",
                        title = rule.name,
                        subtitle = "${highlightRuleSummary(rule)} / ${highlightRuleStyleSummary(highlight, rule)}",
                        trailingContent = { itemComposer ->
                            renderHostActionSwitch(
                                key = "reader_book_highlight_rule_switch_${rule.id}",
                                checked = rule.enabled,
                                composer = itemComposer,
                            ) { enabled ->
                                settings.setReaderHighlightRuleEnabled(rule.id, enabled)
                                bumpReaderHighlightVersion()
                            }
                        },
                        singleLineSubtitle = true,
                        onClick = { openReaderHighlightRuleDialog(rule) },
                    ),
                )
            }
        }
        addLazyItem(lazyListScope, READER_HIGHLIGHT_BOOK_RULES_ITEM_KEY) { itemComposer ->
            renderHostActionCard(rows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.renderReaderBookOnlyHighlightRulesContent(route: InjectedRoute.ReaderBookOnlyHighlightRules, innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("ReaderBookOnlyHighlightRulesList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        readerHighlightVersionValue()
        val highlight = settings.highlightSettings()
        val rows = buildList {
            val bookRules = highlight.bookRules(route.bookKey)
            bookRules.forEach { rule ->
                add(
                    ActionRow(
                        key = "reader_book_only_highlight_rule_${rule.id}",
                        title = rule.name,
                        subtitle = "${highlightRuleSummary(rule)} / ${highlightRuleStyleSummary(highlight, rule)}",
                        trailingContent = { itemComposer ->
                            renderHostActionSwitch(
                                key = "reader_book_only_highlight_rule_switch_${rule.id}",
                                checked = rule.enabled,
                                composer = itemComposer,
                            ) { enabled ->
                                settings.setReaderHighlightRuleEnabled(rule.id, enabled)
                                bumpReaderHighlightVersion()
                            }
                        },
                        singleLineSubtitle = true,
                        onClick = { openReaderHighlightRuleDialog(rule) },
                    ),
                )
            }
            if (bookRules.isEmpty()) {
                add(
                    ActionRow(
                        key = "reader_book_only_highlight_empty_${route.bookKey.hashCode()}",
                        title = "\u6682\u65e0\u5355\u4e66\u89c4\u5219",
                        subtitle = "\u9009\u4e2d\u672c\u4e66\u6587\u672c\u540e\u53ef\u6dfb\u52a0\u9ad8\u4eae\u89c4\u5219",
                        singleLineSubtitle = true,
                    ),
                )
            }
        }
        addLazyItem(lazyListScope, "reader_book_only_rules_${route.bookKey}".hashCode()) { itemComposer ->
            renderHostActionCard(rows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.renderReaderBookGlobalHighlightRulesContent(route: InjectedRoute.ReaderBookGlobalHighlightRules, innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("ReaderBookGlobalHighlightRulesList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        readerHighlightVersionValue()
        val highlight = settings.highlightSettings()
        val globalRules = highlight.globalRules()
        val followsGlobal = highlight.bookFollowsGlobalRules(route.bookKey)
        val enabledIds = highlight.effectiveGlobalRuleIdsForBook(route.bookKey)
        val rows = buildList {
            add(
                ActionRow(
                    key = "reader_book_global_follow_${route.bookKey.hashCode()}",
                    title = "\u8ddf\u968f\u5168\u5c40",
                    subtitle = if (followsGlobal) "\u4fee\u6539\u4e0b\u65b9\u5f00\u5173\u65f6\u540c\u6b65\u4fee\u6539\u5168\u5c40\u89c4\u5219" else "\u4fee\u6539\u4e0b\u65b9\u5f00\u5173\u65f6\u4ec5\u5f71\u54cd\u672c\u4e66",
                    trailingContent = { itemComposer ->
                        renderHostActionSwitch(
                            key = "reader_book_global_follow_switch_${route.bookKey.hashCode()}",
                            checked = followsGlobal,
                            composer = itemComposer,
                        ) { enabled ->
                            settings.setReaderHighlightBookFollowsGlobalRules(route.bookKey, enabled)
                            bumpReaderHighlightVersion()
                        }
                    },
                    singleLineSubtitle = true,
                ),
            )
            globalRules.forEach { rule ->
                add(
                    ActionRow(
                        key = "reader_book_global_rule_${route.bookKey.hashCode()}_${rule.id}",
                        title = rule.name,
                        subtitle = "${highlightRuleSummary(rule)} / ${highlightRuleStyleSummary(highlight, rule)}",
                        trailingContent = { itemComposer ->
                            renderHostActionSwitch(
                                key = "reader_book_global_rule_switch_${route.bookKey.hashCode()}_${rule.id}",
                                checked = rule.id in enabledIds,
                                composer = itemComposer,
                            ) { enabled ->
                                if (followsGlobal) {
                                    settings.setReaderHighlightRuleEnabled(rule.id, enabled)
                                } else {
                                    settings.setReaderHighlightBookGlobalRuleEnabled(route.bookKey, rule.id, enabled)
                                }
                                bumpReaderHighlightVersion()
                            }
                        },
                        singleLineSubtitle = true,
                    ),
                )
            }
        }
        addLazyItem(lazyListScope, "reader_book_global_rules_${route.bookKey}".hashCode()) { itemComposer ->
            renderHostActionCard(rows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.renderReaderHighlightScreenContainer(
    bookKey: String,
    bookTitle: String,
    composer: Any,
    onEntryClick: () -> Unit,
) {
    readerHighlightVersionValue()
    val plan = readerHighlightScreenPlanValue()
    if (plan > 0) {
        renderReaderHighlightScreenPlanPage(bookKey, bookTitle, composer)
    } else {
        renderReaderHighlightScreenEntryCard(bookKey, bookTitle, composer, onEntryClick)
    }
}

internal fun ReaMicroSettingsHook.renderReaderHighlightScreenEntryCard(
    bookKey: String,
    bookTitle: String,
    composer: Any,
    onClick: () -> Unit,
) {
    readerHighlightVersionValue()
    val highlight = settings.highlightSettings()
    val enabled = highlight.rules.count { it.enabled }
    val rows = listOf(
        ActionRow(
            key = "reader_highlight_screen_entry_${bookKey.hashCode()}",
            title = "\u8865\u5168\u8ba1\u5212",
            subtitle = "$enabled / ${highlight.rules.size} \u6761\u9ad8\u4eae\u89c4\u5219 \u00b7 ${highlight.styles.size} \u4e2a\u6837\u5f0f",
            singleLineSubtitle = true,
            onClick = onClick,
        ),
    )
    val content = functionProxy("ReaderHighlightScreenEntryCard", FUNCTION3_CLASS) { args ->
        val innerComposer = args?.getOrNull(1) ?: return@functionProxy targetUnit()
        renderHostActionCard(rows, innerComposer)
        targetUnit()
    }
    val paddedModifier = nativeUi.padding(modifierInstance(), 0f, udp(12), 0f, udp(12))
    readerHighlightColumn(
        paddedModifier,
        arrangementTop(),
        alignmentStart(),
        content,
        composer,
    )
}

internal fun ReaMicroSettingsHook.addReaderHighlightScreenEntryLazyItem(
    lazyListScope: Any,
    bookKey: String,
    bookTitle: String,
    onClick: () -> Unit,
) {
    addLazyItem(lazyListScope, "reader_highlight_screen_entry_${bookKey.hashCode()}".hashCode()) { itemComposer ->
        renderReaderHighlightScreenEntryCard(
            bookKey = bookKey,
            bookTitle = bookTitle,
            composer = itemComposer,
            onClick = onClick,
        )
    }
}

internal fun ReaMicroSettingsHook.renderReaderHighlightRulesSheetFromReader(
    globalRules: Boolean,
    bookKey: String,
    bookTitle: String,
    composer: Any,
    onClose: () -> Unit,
) {
    val closeSheet: () -> Unit = {
        setReaderHighlightSheetSubPage(0)
        onClose()
    }
    val content = functionProxy("ReaderHighlightRulesSheetContent", FUNCTION3_CLASS) { args ->
        val innerComposer = args?.getOrNull(1) ?: return@functionProxy targetUnit()

        val subPage = readerHighlightSheetSubPageValue()

        val onBack: () -> Unit = if (subPage == 1) {
            { setReaderHighlightSheetSubPage(0) }
        } else {
            closeSheet
        }
        val title = if (subPage == 1) "\u9ad8\u4eae\u6837\u5f0f" else "\u9ad8\u4eae\u89c4\u5219"
        renderReaderSheetBackHandler(innerComposer, onBack)
        renderReaderSheetTopBar(title, innerComposer, onBack)
        if (subPage == 1) {
            renderReaderHighlightSheetStyleList(innerComposer)
        } else {
            renderReaderHighlightRulesSheetList(globalRules, bookKey, bookTitle, innerComposer)
        }
        targetUnit()
    }
    readerHighlightColumn(
        readerHighlightSheetModifier(composer),
        arrangementTop(),
        alignmentStart(),
        content,
        composer,
    )
}

internal fun ReaMicroSettingsHook.renderReaderHighlightSheetStyleList(composer: Any) {
    val listContent = functionProxy("ReaderHighlightSheetStyleList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        readerHighlightVersionValue()
        fontLibraryVersionValue()
        val highlight = settings.highlightSettings()
        val rows = buildList {
            add(
                ActionRow(
                    key = "reader_sheet_style_add",
                    title = "\u6dfb\u52a0\u914d\u7f6e",
                    subtitle = "\u65b0\u589e\u4e00\u7ec4\u9ad8\u4eae\u6837\u5f0f",
                    singleLineSubtitle = true,
                    onClick = { openReaderHighlightStyleDialog(newReaderHighlightStyle()) },
                    onLongClick = ::openReaderHighlightStyleImportPicker,
                ),
            )
            highlight.styles.forEach { style ->
                add(
                    ActionRow(
                        key = "reader_sheet_style_${style.id}",
                        title = style.name,
                        subtitle = highlightStyleSummary(style),
                        trailing = readerHighlightStyleDefaultTrailing(highlight, style),
                        singleLineSubtitle = true,
                        onClick = { openReaderHighlightStyleDialog(style) },
                        onLongClick = { exportReaderHighlightStyle(style) },
                    ),
                )
            }
        }
        addLazyItem(lazyListScope, "reader_sheet_style_list".hashCode()) { itemComposer ->
            renderHostActionCard(rows, itemComposer)
        }
        targetUnit()
    }
    readerHighlightLazyColumn(readerHighlightSheetListModifier(), spacedBy(12), listContent, composer)
}

internal fun ReaMicroSettingsHook.renderReaderHighlightScreenPlanPage(bookKey: String, bookTitle: String, composer: Any) {
    val plan = readerHighlightScreenPlanValue()
    val onBack: () -> Unit = when (plan) {
        2 -> { { setReaderHighlightScreenPlan(1) } }
        else -> { { setReaderHighlightScreenPlan(0) } }
    }
    renderReaderSheetBackHandler(composer, onBack)
    readerHighlightVersionValue()

    val content = functionProxy("ReaderHighlightPlanContent", FUNCTION3_CLASS) { args ->
        val innerComposer = args?.getOrNull(1) ?: return@functionProxy targetUnit()
        if (plan == 2) {
            renderHostActionCard(readerHighlightPlanStyleRows(), innerComposer)
        } else {
            renderHostActionCard(readerHighlightSheetStyleRows(), innerComposer)
            renderHostActionCard(readerHighlightSheetGlobalRows(bookKey), innerComposer)
            renderHostActionCard(readerHighlightSheetBookRows(bookKey, bookTitle), innerComposer)
        }
        targetUnit()
    }
    readerHighlightColumn(
        readerHighlightPlanColumnModifier(),
        spacedBy(12),
        alignmentStart(),
        content,
        composer,
    )
}

internal fun ReaMicroSettingsHook.readerHighlightPlanColumnModifier(): Any {
    val filled = nativeUi.fillWidth(modifierInstance())
    return readerHighlightHorizontalPadding(filled, udp(16), udp(8))
}

internal fun ReaMicroSettingsHook.readerHighlightPlanStyleRows(): List<ActionRow> {
    val highlight = settings.highlightSettings()
    return buildList {
        add(
            ActionRow(
                key = "reader_plan_style_add",
                title = "\u6dfb\u52a0\u914d\u7f6e",
                subtitle = "\u65b0\u589e\u4e00\u7ec4\u9ad8\u4eae\u6837\u5f0f",
                singleLineSubtitle = true,
                onClick = { openReaderHighlightStyleDialog(newReaderHighlightStyle()) },
                onLongClick = ::openReaderHighlightStyleImportPicker,
            ),
        )
        highlight.styles.forEach { style ->
            add(
                ActionRow(
                    key = "reader_plan_style_${style.id}",
                    title = style.name,
                    subtitle = highlightStyleSummary(style),
                    trailing = readerHighlightStyleDefaultTrailing(highlight, style),
                    singleLineSubtitle = true,
                    onClick = { openReaderHighlightStyleDialog(style) },
                    onLongClick = { exportReaderHighlightStyle(style) },
                ),
            )
        }
    }
}

internal fun ReaMicroSettingsHook.renderReaderHighlightRulesSheetList(
    globalRules: Boolean,
    bookKey: String,
    bookTitle: String,
    composer: Any,
) {
    val listContent = functionProxy("ReaderHighlightRulesSheetList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        readerHighlightVersionValue()

        val styleRows = readerHighlightSheetStyleRows()
        addLazyItem(lazyListScope, "reader_highlight_sheet_style_${bookKey}".hashCode()) { itemComposer ->
            renderHostActionCard(styleRows, itemComposer)
        }

        val globalRuleRows = readerHighlightSheetGlobalRows(bookKey)
        addLazyItem(lazyListScope, "reader_highlight_sheet_global_${bookKey}".hashCode()) { itemComposer ->
            renderHostActionCard(globalRuleRows, itemComposer)
        }

        val bookRuleRows = readerHighlightSheetBookRows(bookKey, bookTitle)
        addLazyItem(lazyListScope, "reader_highlight_sheet_book_${bookKey}".hashCode()) { itemComposer ->
            renderHostActionCard(bookRuleRows, itemComposer)
        }
        targetUnit()
    }
    readerHighlightLazyColumn(readerHighlightSheetListModifier(), spacedBy(12), listContent, composer)
}

internal fun ReaMicroSettingsHook.readerHighlightSheetStyleRows(): List<ActionRow> {
    val highlight = settings.highlightSettings()
    return listOf(
        ActionRow(
            key = "reader_sheet_style_entry",
            title = "\u9ad8\u4eae\u6837\u5f0f",
            subtitle = "${highlight.styles.size} \u4e2a\u6837\u5f0f",
            trailing = "\u7ba1\u7406",
            singleLineSubtitle = true,
            onClick = { setReaderHighlightSheetSubPage(1) },
        ),
    )
}

internal fun ReaMicroSettingsHook.readerHighlightSheetGlobalRows(bookKey: String): List<ActionRow> {
    val highlight = settings.highlightSettings()
    val rules = highlight.globalRules()
    val followsGlobal = highlight.bookFollowsGlobalRules(bookKey)
    val enabledIds = highlight.effectiveGlobalRuleIdsForBook(bookKey)
    return buildList {
        add(
            ActionRow(
                key = "reader_sheet_global_add_${bookKey.hashCode()}",
                title = "\u6dfb\u52a0\u5168\u5c40\u89c4\u5219",
                subtitle = "\u65b0\u589e\u4e00\u6761\u56fa\u5b9a\u6587\u672c\u6216\u6b63\u5219\u5168\u5c40\u9ad8\u4eae\u89c4\u5219",
                singleLineSubtitle = true,
                onClick = { openReaderHighlightRuleDialog(newReaderHighlightRule()) },
            ),
        )
        add(
            ActionRow(
                key = "reader_sheet_follow_${bookKey.hashCode()}",
                title = "\u8ddf\u968f\u5168\u5c40",
                subtitle = if (followsGlobal) {
                    "\u4fee\u6539\u4e0b\u65b9\u5f00\u5173\u65f6\u540c\u6b65\u4fee\u6539\u5168\u5c40\u89c4\u5219"
                } else {
                    "\u4fee\u6539\u4e0b\u65b9\u5f00\u5173\u65f6\u4ec5\u5f71\u54cd\u672c\u4e66"
                },
                trailingContent = { itemComposer ->
                    renderHostActionSwitch(
                        key = "reader_sheet_follow_switch_${bookKey.hashCode()}",
                        checked = followsGlobal,
                        composer = itemComposer,
                    ) { enabled ->
                        settings.setReaderHighlightBookFollowsGlobalRules(bookKey, enabled)
                        bumpReaderHighlightVersion()
                    }
                },
                singleLineSubtitle = true,
            ),
        )
        if (rules.isEmpty()) {
            add(
                ActionRow(
                    key = "reader_sheet_global_empty_${bookKey.hashCode()}",
                    title = "\u6682\u65e0\u5168\u5c40\u89c4\u5219",
                    subtitle = "\u53ef\u5728\u9ad8\u4eae\u7ba1\u7406\u4e2d\u6dfb\u52a0",
                    singleLineSubtitle = true,
                ),
            )
        }
        rules.forEach { rule ->
            add(
                ActionRow(
                    key = "reader_sheet_global_${bookKey.hashCode()}_${rule.id}",
                    title = rule.name,
                    subtitle = "${highlightRuleSummary(rule)} / ${highlightRuleStyleSummary(highlight, rule)}",
                    trailingContent = { itemComposer ->
                        renderHostActionSwitch(
                            key = "reader_sheet_global_switch_${bookKey.hashCode()}_${rule.id}",
                            checked = rule.id in enabledIds,
                            composer = itemComposer,
                        ) { enabled ->
                            if (followsGlobal) {
                                settings.setReaderHighlightRuleEnabled(rule.id, enabled)
                            } else {
                                settings.setReaderHighlightBookGlobalRuleEnabled(bookKey, rule.id, enabled)
                            }
                            bumpReaderHighlightVersion()
                        }
                    },
                    singleLineSubtitle = true,
                ),
            )
        }
    }
}

internal fun ReaMicroSettingsHook.readerHighlightSheetBookRows(bookKey: String, bookTitle: String): List<ActionRow> {
    val highlight = settings.highlightSettings()
    val rules = highlight.rules.filter { it.bookKey.isNotBlank() && it.appliesToBook(bookKey, bookTitle) }
    return buildList {
        add(
            ActionRow(
                key = "reader_sheet_book_add_${bookKey.hashCode()}",
                title = "\u6dfb\u52a0\u672c\u4e66\u89c4\u5219",
                subtitle = "\u65b0\u589e\u672c\u4e66\u56fa\u5b9a\u6587\u672c\u6216\u6b63\u5219\u9ad8\u4eae\u89c4\u5219",
                singleLineSubtitle = true,
                onClick = { openReaderHighlightRuleDialog(newReaderHighlightRule(bookKey, bookTitle)) },
            ),
        )
        if (rules.isEmpty()) {
            add(
                ActionRow(
                    key = "reader_sheet_book_empty_${bookKey.hashCode()}",
                    title = "\u6682\u65e0\u5355\u4e66\u89c4\u5219",
                    subtitle = "\u9009\u4e2d\u6587\u5b57\u540e\u53ef\u6dfb\u52a0\u672c\u4e66\u9ad8\u4eae",
                    singleLineSubtitle = true,
                ),
            )
        }
        rules.forEach { rule ->
            add(
                ActionRow(
                    key = "reader_sheet_book_${bookKey.hashCode()}_${rule.id}",
                    title = rule.name,
                    subtitle = "${highlightRuleSummary(rule)} / ${highlightRuleStyleSummary(highlight, rule)}",
                    trailingContent = { itemComposer ->
                        renderHostActionSwitch(
                            key = "reader_sheet_book_switch_${bookKey.hashCode()}_${rule.id}",
                            checked = rule.enabled,
                            composer = itemComposer,
                        ) { enabled ->
                            settings.setReaderHighlightRuleEnabled(rule.id, enabled)
                            bumpReaderHighlightVersion()
                        }
                    },
                    singleLineSubtitle = true,
                    onClick = { openReaderHighlightRuleDialog(rule) },
                ),
            )
        }
    }
}

internal fun ReaMicroSettingsHook.renderReaderHighlightColorPickerContent(innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("ReaderHighlightColorPickerList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        val current = settings.dialogueHighlightSettings().color
        val rows = READER_HIGHLIGHT_COLOR_OPTIONS.map { option ->
            ActionRow(
                key = "reader_dialogue_highlight_color_${option.value}",
                title = option.title,
                subtitle = option.value,
                trailing = if (option.value.equals(current, ignoreCase = true)) "\u5f53\u524d" else null,
                singleLineSubtitle = true,
                onClick = {
                    if (saveSetting("highlight_color") { settings.setReaderDialogueHighlightColor(option.value) }) {
                        navigateBackFromInjectedRoute()
                    }
                },
            )
        }
        addLazyItem(lazyListScope, READER_HIGHLIGHT_COLOR_PICKER_ITEM_KEY) { itemComposer ->
            renderHostActionCard(rows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.openReaderHighlightStyleDialog(style: ReaderHighlightStyle) {
    val activity = activityProvider() ?: return
    activity.runOnModuleUiThread {
        runCatching {
            showHostHighlightStyleSheet(activity, style)
        }.onFailure {
            HookRuntime.log("$LOG_PREFIX open highlight style dialog failed: ${it.stackTraceToString()}")
        }
    }
}

internal fun ReaMicroSettingsHook.exportReaderHighlightStyle(style: ReaderHighlightStyle) {        val activity = activityProvider() ?: return
    runCatching {
        val fileName = "reamicro_highlight_style_${safeDownloadName(style.name)}_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date()) + ".json"
        writeTextToDownloads(activity, fileName, readerHighlightStyleExportJson(activity, style).toString(2))
        showToast("\u5df2\u5bfc\u51fa\u9ad8\u4eae\u6837\u5f0f\uff1a$fileName")
    }.onFailure {
        showToast("\u5bfc\u51fa\u9ad8\u4eae\u6837\u5f0f\u5931\u8d25")
        HookRuntime.log("$LOG_PREFIX export highlight style failed: ${it.stackTraceToString()}")
    }
}

internal fun ReaMicroSettingsHook.readerHighlightCssProperties(css: String): Map<String, String> =
    com.reamicro.fix.reader.ReaderHighlightCss.properties(css)

internal fun ReaMicroSettingsHook.sanitizeReaderHighlightCss(css: String): String =
    com.reamicro.fix.reader.ReaderHighlightCss.sanitize(css)

internal fun ReaMicroSettingsHook.applyReaderHighlightTextCss(
    preview: TextView,
    css: String,
    baseTypeface: Typeface,
    baseSizeSp: Float,
) {
    val values = readerHighlightCssProperties(css)
    val textSize = values["font-size"]?.let { com.reamicro.fix.reader.ReaderHighlightCss.scalar(it, false) }
    val sizeSp = textSize?.let { (n, unit) -> when (unit) {
        "em", "rem" -> baseSizeSp * n
        "pt" -> n * 96f / 72f
        else -> n
    } }?.coerceIn(1f, 200f) ?: baseSizeSp
    preview.textSize = sizeSp
    val cssTypeface = values["font-family"]?.let(com.reamicro.fix.reader.ReaderHighlightCss::fontFamily)
        ?.let(::androidTypefaceForFontSelection) ?: baseTypeface
    val weight = values["font-weight"]?.let(com.reamicro.fix.reader.ReaderHighlightCss::fontWeight) ?: 400
    val italic = values["font-style"]?.let { !it.equals("normal", true) } ?: false
    val desiredTypeface = if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(cssTypeface, weight, italic)
        else Typeface.create(cssTypeface, when {
            weight >= 600 && italic -> Typeface.BOLD_ITALIC
            weight >= 600 -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        })
    if (preview.typeface != desiredTypeface) {
        preview.typeface = desiredTypeface
        val hint = preview.hint
        preview.hint = null
        preview.hint = hint
        preview.requestLayout()
    }
    val spacing = values["letter-spacing"]?.let { com.reamicro.fix.reader.ReaderHighlightCss.scalar(it, false) }
    preview.letterSpacing = spacing?.let { (n, unit) -> when (unit) {
        "em", "rem" -> n
        "pt" -> n * 96f / 72f / sizeSp
        else -> n / sizeSp
    } } ?: 0f
    val decoration = com.reamicro.fix.reader.ReaderHighlightCss.decoration(values) ?: 0
    val clear = Paint.UNDERLINE_TEXT_FLAG or Paint.STRIKE_THRU_TEXT_FLAG
    preview.paintFlags = (preview.paintFlags and clear.inv()) or
        (if (decoration and 1 != 0) Paint.UNDERLINE_TEXT_FLAG else 0) or
        (if (decoration and 2 != 0) Paint.STRIKE_THRU_TEXT_FLAG else 0)
    preview.fontFeatureSettings = values["font-feature-settings"]?.takeUnless { it.equals("normal", true) }
}

internal fun ReaMicroSettingsHook.openReaderHighlightStyleImportPicker() {
    val activity = activityProvider() ?: return
    runCatching {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
        }
        activity.startActivityForResult(intent, HIGHLIGHT_STYLE_DOCUMENT_REQUEST_CODE)
    }.onFailure {
        showToast("\u6253\u5f00\u9ad8\u4eae\u6837\u5f0f\u5bfc\u5165\u5931\u8d25")
        HookRuntime.log("$LOG_PREFIX open highlight style import failed: ${it.stackTraceToString()}")
    }
}

internal fun ReaMicroSettingsHook.openHighlightNinePatchPickerWithCallback(
    activity: Activity,
    onPicked: (String) -> Unit,
) {
    runCatching {
        pendingHighlightNinePatchInputRef = null
        pendingHighlightNinePatchCallback = onPicked
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/png"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/png", "application/octet-stream", "*/*"))
        }
        activity.startActivityForResult(intent, HIGHLIGHT_NINE_PATCH_DOCUMENT_REQUEST_CODE)
    }.onFailure {
        pendingHighlightNinePatchCallback = null
        showToast("\u6253\u5f00\u56fe\u7247\u9009\u62e9\u5931\u8d25")
        HookRuntime.log("$LOG_PREFIX open highlight image picker failed: ${it.stackTraceToString()}")
    }
}

internal fun ReaMicroSettingsHook.importHighlightNinePatchFromUri(activity: Activity, uri: Uri) {
    runCatching {
        val target = copyHighlightNinePatchUri(activity, uri)
        pendingHighlightNinePatchInputRef?.get()?.setText(target.absolutePath)
        pendingHighlightNinePatchCallback?.invoke(target.absolutePath)
        showToast("\u5df2\u9009\u62e9\u56fe\u7247\uff1a${target.name}")
    }.onFailure {
        showToast(it.message ?: "\u9009\u62e9\u56fe\u7247\u5931\u8d25")
        HookRuntime.log("$LOG_PREFIX import highlight image failed: ${it.stackTraceToString()}")
    }
}

internal fun ReaMicroSettingsHook.importReaderHighlightStyleFromUri(activity: Activity, uri: Uri) {
    runCatching {
        val bytes = activity.contentResolver.openInputStream(uri)
            ?.use { it.readBytes() }
            ?: error("empty highlight style file")
        val imported = readerHighlightImportFromBytes(activity, bytes)
        imported.styles.forEach(settings::setReaderHighlightStyle)
        imported.rules.forEach(settings::setReaderHighlightRule)
        bumpReaderHighlightVersion()
        showToast(
            if (imported.reeden) {
                if (imported.styles.isEmpty() && imported.skippedDuplicates > 0) {
                    "\u5df2\u5b58\u5728 Reeden \u9ad8\u4eae\u6837\u5f0f\uff1a${imported.skippedDuplicates} \u4e2a"
                } else if (imported.skippedDuplicates > 0) {
                    "\u5df2\u5bfc\u5165 Reeden \u9ad8\u4eae\u6837\u5f0f\uff1a${imported.styles.size} \u4e2a\uff0c\u8df3\u8fc7 ${imported.skippedDuplicates} \u4e2a\u91cd\u590d"
                } else {
                    "\u5df2\u5bfc\u5165 Reeden \u9ad8\u4eae\u6837\u5f0f\uff1a${imported.styles.size} \u4e2a"
                }
            } else if (imported.styles.size == 1) {
                "\u5df2\u5bfc\u5165\u9ad8\u4eae\u6837\u5f0f\uff1a${imported.styles.first().name}"
            } else {
                "\u5df2\u5bfc\u5165 ${imported.styles.size} \u4e2a\u9ad8\u4eae\u6837\u5f0f"
            },
        )
    }.onFailure {
        showToast(it.message ?: "\u5bfc\u5165\u9ad8\u4eae\u6837\u5f0f\u5931\u8d25")
        HookRuntime.log("$LOG_PREFIX import highlight style failed: ${it.stackTraceToString()}")
    }
}

internal fun ReaMicroSettingsHook.readerHighlightImportFromBytes(activity: Activity, bytes: ByteArray): ReaderHighlightImport {
    if (bytes.size >= 4 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'E'.code.toByte() &&
        bytes[2] == 'D'.code.toByte() && bytes[3] == 1.toByte()
    ) {
        return readerHighlightImportFromReedenRed(activity, bytes)
    }
    return ReaderHighlightImport(
        styles = listOf(readerHighlightStyleFromJson(activity, JSONObject(bytes.toString(Charsets.UTF_8)))),
        rules = emptyList(),
        reeden = false,
    )
}

internal fun ReaMicroSettingsHook.readerHighlightStyleExportJson(activity: Activity, style: ReaderHighlightStyle): JSONObject =
    JSONObject()
        .put("type", "reader_highlight_style")
        .put("version", 1)
        .put("style", readerHighlightStyleJson(style))

internal fun ReaMicroSettingsHook.readerHighlightStyleJson(style: ReaderHighlightStyle): JSONObject =
    JSONObject()
        .put("id", style.id)
        .put("name", style.name)
        .put("color", style.color)
        .put("fontFamily", style.fontFamily)
        .put("css", sanitizeReaderHighlightCss(style.css))
        .put("ninePatchPath", style.ninePatchPath)
        .put("ninePatchSlice", style.ninePatchSlice)
        .put("darkUsesLight", style.darkUsesLight)
        .put("darkColor", style.darkColor)
        .put("darkFontFamily", style.darkFontFamily)
        .put("darkCss", sanitizeReaderHighlightCss(style.darkCss))
        .put("darkNinePatchPath", style.darkNinePatchPath)
        .put("darkNinePatchSlice", style.darkNinePatchSlice)
        .apply {
            writeReaderHighlightStyleImages(this, style, ::highlightNinePatchJson)
        }

internal fun ReaMicroSettingsHook.readerHighlightStyleFromJson(activity: Activity, root: JSONObject): ReaderHighlightStyle {
    val item = root.optJSONObject("style") ?: root
    val existingIds = settings.highlightSettings().styles.map { it.id }.toSet()
    val rawId = item.optString("id").takeIf { it.isNotBlank() } ?: uniqueReaderHighlightId("style")
    val id = if (rawId in existingIds || rawId == ModuleSettings.DEFAULT_READER_HIGHLIGHT_STYLE_ID) {
        uniqueReaderHighlightId("style")
    } else {
        rawId
    }
    val style = ReaderHighlightStyle(
        id = id,
        name = item.optString("name").ifBlank { "\u5bfc\u5165\u9ad8\u4eae\u6837\u5f0f" },
        color = item.optString("color").ifBlank { ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR },
        fontFamily = item.optString("fontFamily"),
        css = item.optString("css"),
        ninePatchPath = item.optString("ninePatchPath"),
        ninePatchSlice = item.optString("ninePatchSlice"),
        darkUsesLight = item.optBoolean("darkUsesLight", true),
        darkColor = item.optString("darkColor"),
        darkFontFamily = item.optString("darkFontFamily"),
        darkCss = item.optString("darkCss"),
        darkNinePatchPath = item.optString("darkNinePatchPath"),
        darkNinePatchSlice = item.optString("darkNinePatchSlice"),
    )
    return restoreReaderHighlightStyleImages(item, style) { restoreHighlightNinePatchFromJson(activity, it) }
}

internal fun ReaMicroSettingsHook.readerHighlightImportFromReedenRed(activity: Activity, bytes: ByteArray): ReaderHighlightImport {
    val json = GZIPInputStream(bytes.copyOfRange(4, bytes.size).inputStream())
        .bufferedReader(Charsets.UTF_8)
        .use { it.readText() }
    val root = JSONObject(json)
    if (root.optString("type") != "highlightRule") error("not a Reeden highlight rule file")
    val data = root.optJSONArray("data") ?: JSONArray()
    val existingStyles = settings.highlightSettings().styles
    val existingIds = existingStyles.map { it.id }.toMutableSet()
    val existingKeys = existingStyles.mapNotNull(::readerHighlightStyleImportKey).toMutableSet()
    val imagePathByHash = HashMap<String, String>()
    val styles = ArrayList<ReaderHighlightStyle>()
    var skippedDuplicates = 0
    for (index in 0 until data.length()) {
        val item = data.optJSONObject(index) ?: continue
        val rawCss = item.optString("styleCssText")
        val css = com.reamicro.fix.reader.ReaderHighlightCss.sanitize(rawCss, restoreLegacyAlpha = true)
        val imageData = item.optString("backgroundImageData")
        if (css.isBlank() || imageData.isBlank()) continue
        val imageBytes = runCatching {
            GZIPInputStream(Base64.decode(imageData, Base64.DEFAULT).inputStream()).use { it.readBytes() }
        }.getOrNull() ?: continue
        val hash = md5Hex(imageBytes)
        val importKey = readerHighlightStyleImportKey(css, hash)
        if (!existingKeys.add(importKey)) {
            skippedDuplicates++
            continue
        }
        val imagePath = imagePathByHash.getOrPut(hash) {
            writeReaderHighlightImage(activity, imageBytes, "$hash.png").absolutePath
        }
        var id: String
        var suffix = 0
        do {
            id = "style_reeden_${System.currentTimeMillis()}_${index}_$suffix"
            suffix++
        } while (!existingIds.add(id))
        styles.add(
            ReaderHighlightStyle(
                id = id,
                name = item.optString("name").ifBlank { "Reeden \u9ad8\u4eae\u6837\u5f0f ${styles.size + 1}" },
                color = colorFromReedenCss(rawCss),
                fontFamily = "",
                css = css,
                ninePatchPath = imagePath,
                ninePatchSlice = reedenNineSlice(css),
            ),
        )
    }
    if (styles.isEmpty() && skippedDuplicates == 0) error("no Reeden highlight styles found")
    return ReaderHighlightImport(styles = styles, rules = emptyList(), reeden = true, skippedDuplicates = skippedDuplicates)
}

internal fun ReaMicroSettingsHook.readerHighlightStyleImportKey(style: ReaderHighlightStyle): String? {
    if (!style.darkUsesLight || listOf(style.darkColor, style.darkFontFamily, style.darkCss,
            style.darkNinePatchPath, style.darkNinePatchSlice).any(String::isNotBlank)) return null
    val path = style.ninePatchPath.trim()
    val css = sanitizeReaderHighlightCss(style.css)
    if (css.isBlank() || path.isBlank()) return null
    val file = File(path)
    if (!file.isFile) return null
    val hash = runCatching { md5Hex(file.readBytes()) }.getOrNull() ?: return null
    return readerHighlightStyleImportKey(css, hash)
}

internal fun ReaMicroSettingsHook.readerHighlightStyleImportKey(css: String, imageHash: String): String =
    "${sanitizeReaderHighlightCss(css)}|${imageHash.uppercase()}"

internal fun ReaMicroSettingsHook.copyHighlightNinePatchUri(activity: Activity, uri: Uri): File {
    val rawName = queryDisplayName(activity, uri) ?: uri.lastPathSegment.orEmpty()
    if (!rawName.endsWith(".png", ignoreCase = true)) {
        error("\u8bf7\u9009\u62e9 PNG \u56fe\u7247")
    }
    activity.contentResolver.openInputStream(uri)?.use(ReaderHighlightImageAssets::validateImageStream)
        ?: error("\u65e0\u6cd5\u8bfb\u53d6\u56fe\u7247")
    val target = if (rawName.endsWith(".9.png", ignoreCase = true)) {
        uniqueHighlightNinePatchFile(activity, sanitizeNinePatchFileName(rawName))
    } else {
        uniqueHighlightImageFile(activity, sanitizeHighlightImageFileName(rawName))
    }
    activity.contentResolver.openInputStream(uri)?.use { input ->
        target.outputStream().buffered().use { output -> input.copyTo(output) }
    } ?: error("\u65e0\u6cd5\u8bfb\u53d6\u56fe\u7247")
    return target
}

internal fun ReaMicroSettingsHook.highlightNinePatchJson(path: String): JSONObject? {
    val file = File(path)
    if (!file.isFile) return null
    return JSONObject()
        .put("name", file.name)
        .put("mime", "image/png")
        .put("base64", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
}

internal fun ReaMicroSettingsHook.restoreHighlightNinePatchFromJson(activity: Activity, item: JSONObject?): String? {
    item ?: return null
    val encoded = item.optString("base64")
    if (encoded.isBlank()) return null
    val name = sanitizeHighlightImageFileName(item.optString("name").ifBlank { "highlight.png" })
    val bytes = Base64.decode(encoded, Base64.DEFAULT)
    ReaderHighlightImageAssets.validateImageBytes(bytes)
    val target = uniqueHighlightImageFile(activity, name)
    target.writeBytes(bytes)
    return target.absolutePath
}

internal fun ReaMicroSettingsHook.uniqueHighlightNinePatchFile(activity: Activity, displayName: String): File {
    val dir = File(activity.filesDir, "reader_highlight_nine_patch").apply { mkdirs() }
    val base = displayName.removeSuffix(".9.png").ifBlank { "highlight" }
    var target = File(dir, "$base.9.png")
    var index = 1
    while (target.exists()) {
        target = File(dir, "${base}_$index.9.png")
        index++
    }
    return target
}

internal fun ReaMicroSettingsHook.writeReaderHighlightImage(activity: Activity, bytes: ByteArray, displayName: String): File {
    ReaderHighlightImageAssets.validateImageBytes(bytes)
    return uniqueHighlightImageFile(activity, sanitizeHighlightImageFileName(displayName)).apply {
        writeBytes(bytes)
    }
}

internal fun ReaMicroSettingsHook.sanitizeHighlightImageFileName(name: String): String {
    val cleaned = safeDownloadName(name)
        .removeSuffix(".png")
        .trim('.', ' ')
        .ifBlank { "highlight" }
    return "$cleaned.png"
}

internal fun ReaMicroSettingsHook.uniqueHighlightImageFile(activity: Activity, displayName: String): File {
    val dir = File(activity.filesDir, "reader_highlight_nine_patch").apply { mkdirs() }
    val base = displayName.removeSuffix(".png").ifBlank { "highlight" }
    var target = File(dir, "$base.png")
    var index = 1
    while (target.exists()) {
        target = File(dir, "${base}_$index.png")
        index++
    }
    return target
}

internal fun ReaMicroSettingsHook.openReaderHighlightRuleDialog(rule: ReaderHighlightRule) {
    val activity = activityProvider() ?: return
    activity.runOnModuleUiThread {
        runCatching {
            showHostHighlightRuleSheet(activity, rule)
        }.onFailure {
            HookRuntime.log("$LOG_PREFIX open highlight rule dialog failed: ${it.stackTraceToString()}")
        }
    }
}

internal fun ReaMicroSettingsHook.dialogueHighlightFontSummary(value: String): String {
    if (value.isNotBlank()) return displayFontName(value)
    val global = settings.fontSettings().globalFamily
    return if (global.isBlank()) "\u8ddf\u968f\u5168\u5c40\u5b57\u4f53" else "\u8ddf\u968f\u5168\u5c40\u5b57\u4f53\uff1a${displayFontName(global)}"
}

internal fun ReaMicroSettingsHook.dialogueHighlightColorSummary(value: String): String =
    READER_HIGHLIGHT_COLOR_OPTIONS.firstOrNull { it.value.equals(value, ignoreCase = true) }?.title ?: value

internal fun ReaMicroSettingsHook.readerHighlightSettingsSummary(): String {
    val highlight = settings.highlightSettings()
    return "${highlight.styles.size} \u4e2a\u6837\u5f0f / ${highlight.rules.count { it.enabled }} \u6761\u89c4\u5219"
}

internal fun ReaMicroSettingsHook.readerHighlightBookGroups(highlight: ReaderHighlightSettingsSnapshot): List<ReaderHighlightBookGroupRow> =
    buildList {
        highlight.bookRuleGroups().forEach { group ->
            add(
                ReaderHighlightBookGroupRow(
                    bookKey = group.bookKey,
                    bookTitle = displayReaderBookTitle(group.bookKey, group.bookTitle),
                    subtitle = "${group.enabledCount} / ${group.totalCount} \u6761\u672c\u4e66\u89c4\u5219",
                ),
            )
        }
    }.sortedBy { it.bookTitle }

internal fun ReaMicroSettingsHook.highlightStyleSummary(
    style: ReaderHighlightStyle,
    dark: Boolean? = null,
): String {
    val useDark = dark == true
    val color = style.colorForTheme(useDark)
    val font = style.fontFamilyForTheme(useDark)
    val css = style.cssForTheme(useDark)
    val path = style.ninePatchPathForTheme(useDark)
    val slice = style.ninePatchSliceForTheme(useDark)
    return listOfNotNull(
        dialogueHighlightColorSummary(color).takeIf(String::isNotBlank),
        dialogueHighlightFontSummary(font),
        css.takeIf { it.isNotBlank() }?.let { "CSS" },
        path.takeIf { it.isNotBlank() }?.let {
            if (slice.isNotBlank()) "Reeden \u4e5d\u5bab\u683c\u56fe" else "\u56fe\u7247\u80cc\u666f"
        },
        if (dark == null && style.hasCustomDarkVariant()) "\u542b\u6df1\u8272" else null,
    ).joinToString(" / ")
}

internal fun ReaMicroSettingsHook.readerHighlightStyleDefaultTrailing(
    highlight: ReaderHighlightSettingsSnapshot,
    style: ReaderHighlightStyle,
): String? =
    buildList {
        if (style.id == highlight.defaultLightStyleId) add("\u6d45\u8272\u9ed8\u8ba4")
        if (style.id == highlight.defaultDarkStyleId) add("\u6df1\u8272\u9ed8\u8ba4")
    }.takeIf { it.isNotEmpty() }?.joinToString(" / ")

internal fun ReaMicroSettingsHook.highlightRuleTypeTitle(rule: ReaderHighlightRule): String =
    when (rule.type) {
        ReaderHighlightRuleType.DoubleQuoteDialogue -> "\u53cc\u5f15\u53f7\u5bf9\u8bdd"
        ReaderHighlightRuleType.SingleQuotePhrase -> "\u5355\u5f15\u53f7\u8bcd\u7ec4"
        ReaderHighlightRuleType.FixedText -> "\u56fa\u5b9a\u6587\u672c"
        ReaderHighlightRuleType.Regex -> "\u6b63\u5219"
        ReaderHighlightRuleType.Range -> "\u533a\u95f4"
    }

internal fun ReaMicroSettingsHook.highlightRuleDescription(rule: ReaderHighlightRule): String =
    when (rule.type) {
        ReaderHighlightRuleType.DoubleQuoteDialogue -> "\u5339\u914d\u540c\u6bb5\u5185\u7684\u201c\u2026\u201d\u300c\u2026\u300d\u300e\u2026\u300f\u548c \"...\""
        ReaderHighlightRuleType.SingleQuotePhrase -> "\u5339\u914d\u540c\u6bb5\u5185\u7684\u2018\u2026\u2019 \u548c '...'"
        ReaderHighlightRuleType.FixedText -> "\u6309\u5b57\u9762\u91cf\u5339\u914d\u56fa\u5b9a\u6587\u672c"
        ReaderHighlightRuleType.Regex -> "\u6309\u6b63\u5219\u8868\u8fbe\u5f0f\u5339\u914d\u6587\u672c"
        ReaderHighlightRuleType.Range -> "\u586b\u3010\u3011\u9ad8\u4eae\u4ee5\u3010\u5f00\u5934\u3001\u4ee5\u3011\u7ed3\u5c3e\u7684\u90e8\u5206\uff0c\u542b\u754c\u5b9a\u7b26"
    }

internal fun ReaMicroSettingsHook.highlightRuleSummary(rule: ReaderHighlightRule): String {
    val base = highlightRuleTypeTitle(rule)
    val pattern = rule.pattern.takeIf { rule.needsPattern }?.compactOnlineSourceLine()
    return if (pattern.isNullOrBlank()) base else "$base: $pattern"
}

internal fun ReaMicroSettingsHook.highlightRuleStyleSummary(
    highlight: ReaderHighlightSettingsSnapshot,
    rule: ReaderHighlightRule,
): String {
    val light = readerHighlightLightStyleLabel(highlight, rule.styleId)
    val dark = readerHighlightDarkStyleLabel(highlight, rule.darkStyleId)
    return if (dark == light) {
        "\u6d45/\u6df1 $light"
    } else {
        "\u6d45 $light / \u6df1 $dark"
    }
}

internal fun ReaMicroSettingsHook.readerHighlightLightStyleLabel(
    highlight: ReaderHighlightSettingsSnapshot,
    styleId: String,
): String {
    val id = styleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID }
    return if (id == ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID) {
        "\u6d45\u8272\u9ed8\u8ba4\uff08${highlight.defaultLightStyle().name}\uff09"
    } else {
        highlight.styleById(id).name
    }
}

internal fun ReaMicroSettingsHook.readerHighlightDarkStyleLabel(
    highlight: ReaderHighlightSettingsSnapshot,
    styleId: String,
): String {
    val id = styleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID }
    return if (id == ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID) {
        "\u6df1\u8272\u9ed8\u8ba4\uff08${highlight.defaultDarkStyle().name}\uff09"
    } else {
        highlight.styleById(id).name
    }
}

internal fun ReaMicroSettingsHook.newReaderHighlightStyle(): ReaderHighlightStyle {
    val index = settings.highlightSettings().styles.size + 1
    return ReaderHighlightStyle(
        id = uniqueReaderHighlightId("style"),
        name = "\u9ad8\u4eae\u6837\u5f0f $index",
        color = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR,
    )
}

internal fun ReaMicroSettingsHook.newReaderHighlightRule(bookKey: String = "", bookTitle: String = ""): ReaderHighlightRule {
    val rules = settings.highlightSettings().rules
    val index = rules.count { it.bookKey == bookKey } + 1
    return ReaderHighlightRule(
        id = uniqueReaderHighlightId("rule"),
        name = if (bookKey.isBlank()) "\u9ad8\u4eae\u89c4\u5219 $index" else "\u672c\u4e66\u89c4\u5219 $index",
        type = ReaderHighlightRuleType.FixedText,
        styleId = ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID,
        darkStyleId = ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID,
        bookKey = bookKey,
        bookTitle = bookTitle,
    )
}

internal fun ReaMicroSettingsHook.uniqueReaderHighlightId(prefix: String): String {
    val highlight = settings.highlightSettings()
    val existing = highlight.styles.map { it.id }.toSet() + highlight.rules.map { it.id }.toSet()
    var id = "${prefix}_${System.currentTimeMillis()}"
    var suffix = 1
    while (id in existing) {
        id = "${prefix}_${System.currentTimeMillis()}_$suffix"
        suffix++
    }
    return id
}

internal fun ReaMicroSettingsHook.isDefaultReaderHighlightRule(ruleId: String): Boolean =
    ruleId == ModuleSettings.DEFAULT_READER_DOUBLE_QUOTE_RULE_ID ||
        ruleId == ModuleSettings.DEFAULT_READER_SINGLE_QUOTE_RULE_ID

internal fun ReaMicroSettingsHook.importExternalHighlight(activity: Activity, bytes: ByteArray) {
    runCatching {
        val imported = readerHighlightImportFromBytes(activity, bytes)
        imported.styles.forEach(settings::setReaderHighlightStyle)
        imported.rules.forEach(settings::setReaderHighlightRule)
        bumpReaderHighlightVersion()
        showToast(
            if (imported.reeden) {
                "已导入 Reeden 高亮样式：${imported.styles.size} 个"
            } else if (imported.styles.size == 1) {
                "已导入高亮样式：${imported.styles.first().name}"
            } else {
                "已导入 ${imported.styles.size} 个高亮样式"
            },
        )
    }.onFailure {
        showToast(it.message ?: "导入高亮样式失败")
        HookRuntime.log("$LOG_PREFIX external highlight import failed: ${it.stackTraceToString()}")
    }
}

internal fun ReaMicroSettingsHook.readerHighlightSheetModifier(composer: Any): Any {
    val ui = requireNotNull(com.reamicro.fix.core.HostUiBindings.current)
    val surface = ui.field("color.surface").getLong(ui.call("colorScheme", composer))
    return nativeUi.background(nativeUi.height(modifierInstance(), udp(READER_RULE_SHEET_HEIGHT_DP)), surface)
}
internal fun ReaMicroSettingsHook.readerHighlightSheetListModifier(): Any =
    readerHighlightHorizontalPadding(nativeUi.fillSize(modifierInstance()), udp(18), 0f)
private fun ReaMicroSettingsHook.readerHighlightHorizontalPadding(
    baseModifier: Any, horizontal: Float, vertical: Float,
): Any = nativeUi.padding(baseModifier, horizontal, vertical, horizontal, vertical)
private fun ReaMicroSettingsHook.readerHighlightColumn(
    modifier: Any, arrangement: Any, alignment: Any, content: Any, composer: Any,
) { nativeUi.column(modifier, arrangement, alignment, content, composer) }
private fun ReaMicroSettingsHook.readerHighlightLazyColumn(
    modifier: Any, arrangement: Any, content: Any, composer: Any,
) { nativeUi.lazyColumn(modifier, arrangement, content, composer) }
internal fun ReaMicroSettingsHook.readerHighlightVersionState(): Any {
    readerHighlightVersionUiState?.let { return it }
    return mutableState(0).also { readerHighlightVersionUiState = it }
}

internal fun ReaMicroSettingsHook.readerHighlightVersionValue(): Int =
    (stateValue(readerHighlightVersionState()) as? Number)?.toInt() ?: 0

internal fun ReaMicroSettingsHook.bumpReaderHighlightVersion() {
    val state = readerHighlightVersionState()
    val value = (stateValue(state) as? Number)?.toInt() ?: 0
    setStateValue(state, value + 1)
}

internal fun ReaMicroSettingsHook.readerHighlightSheetSubPageState(): Any {
    readerHighlightSheetSubPageUiState?.let { return it }
    return mutableState(0).also { readerHighlightSheetSubPageUiState = it }
}

internal fun ReaMicroSettingsHook.readerHighlightSheetSubPageValue(): Int =
    (stateValue(readerHighlightSheetSubPageState()) as? Number)?.toInt() ?: 0

internal fun ReaMicroSettingsHook.setReaderHighlightSheetSubPage(page: Int) {
    val state = readerHighlightSheetSubPageState()
    setStateValue(state, page)
}

internal fun ReaMicroSettingsHook.readerHighlightScreenPlanState(): Any {
    readerHighlightScreenPlanUiState?.let { return it }
    return mutableState(0).also { readerHighlightScreenPlanUiState = it }
}

internal fun ReaMicroSettingsHook.readerHighlightScreenPlanValue(): Int =
    (stateValue(readerHighlightScreenPlanState()) as? Number)?.toInt() ?: 0

internal fun ReaMicroSettingsHook.setReaderHighlightScreenPlan(page: Int) {
    val state = readerHighlightScreenPlanState()
    setStateValue(state, page)
}
