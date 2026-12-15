package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.checkbox.Checkbox as CouiCheckbox
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.slider.Slider as CouiSlider
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

// Dialogs already supply the horizontal inset. Match the merchant selector rows.
internal val CouiDialogRowPadding = PaddingValues(vertical = 8.dp)
internal val CouiTaskFieldSpacing = 12.dp

@Composable
internal fun taskEditorRowPadding(): PaddingValues =
    if (isModuleCouiStyle()) CouiDialogRowPadding else PaddingValues(vertical = 12.dp)

@Composable
internal fun ModuleSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    insideMargin: PaddingValues? = null,
    startAction: (@Composable () -> Unit)? = null,
) {
    if (!isModuleCouiStyle()) {
        SwitchPreference(
            title = title,
            summary = summary,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            insideMargin = insideMargin ?: BasicComponentDefaults.InsideMargin,
            startAction = startAction,
        )
        return
    }
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val rowPadding = insideMargin ?: LocalModuleCouiRowPadding.current
    val minHeight = LocalModuleCouiRowMinHeight.current
    CouiItem(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .couiButtonFeedback(dark, source, enabled, list = true)
            .toggleable(checked, source, null, enabled, Role.Switch) { target ->
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                onCheckedChange(target)
            },
        icon = startAction,
        contentPadding = rowPadding,
        dark = dark,
        title = {
            CouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = if (enabled) colors.title else colors.disabled,
            )
        },
        summary = summary?.takeIf(String::isNotBlank)?.let { text ->
            {
                CouiText(
                    text = text,
                    kind = CouiTextKind.ItemSummary,
                    color = if (enabled) colors.summary else colors.disabled,
                )
            }
        },
        trailing = {
            Spacer(Modifier.width(12.dp))
            CouiSwitch(
                checked = checked,
                onCheckedChange = null,
                onDragCheckedChange = { target ->
                    if (enabled) onCheckedChange(target)
                },
                interactionSource = source,
                enabled = enabled,
                dark = dark,
            )
        },
    )
}

@Composable
internal fun ModuleArrowPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    titleDanger: Boolean = false,
    summaryDanger: Boolean = false,
    holdDownState: Boolean = false,
    insideMargin: PaddingValues? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    if (!isModuleCouiStyle()) {
        ArrowPreference(
            title = title,
            titleColor = if (titleDanger) BasicComponentDefaults.titleColor(color = moduleDangerColor())
            else BasicComponentDefaults.titleColor(),
            summary = summary,
            summaryColor = if (summaryDanger) BasicComponentDefaults.summaryColor(color = moduleDangerColor())
            else BasicComponentDefaults.summaryColor(),
            enabled = enabled,
            holdDownState = holdDownState,
            insideMargin = insideMargin ?: BasicComponentDefaults.InsideMargin,
            startAction = startAction,
            endActions = endActions ?: {},
            bottomAction = bottomAction,
            onClick = onClick,
            modifier = modifier,
        )
        return
    }
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    val dangerColor = moduleDangerColor()
    val source = remember { MutableInteractionSource() }
    val rowPadding = insideMargin ?: LocalModuleCouiRowPadding.current
    val minHeight = LocalModuleCouiRowMinHeight.current
    val clickableModifier = if (onClick != null) {
        Modifier
            .couiButtonFeedback(dark, source, enabled, list = true, hoverLocked = holdDownState)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Column(modifier = modifier.fillMaxWidth()) {
        CouiItem(
            modifier = Modifier
                .defaultMinSize(minHeight = minHeight)
                .then(clickableModifier),
            icon = startAction,
            contentPadding = if (bottomAction != null && insideMargin == null) {
                PaddingValues(
                    start = CouiPageDefaults.rowPadding,
                    end = CouiPageDefaults.rowPadding,
                    top = CouiPageDefaults.contentPadding,
                    bottom = 6.dp,
                )
            } else {
                rowPadding
            },
            dark = dark,
            title = {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = when {
                        !enabled -> colors.disabled
                        titleDanger -> dangerColor
                        else -> colors.title
                    },
                )
            },
            summary = summary?.takeIf(String::isNotBlank)?.let { text ->
                {
                    CouiText(
                        text = text,
                        kind = CouiTextKind.ItemSummary,
                        color = when {
                            !enabled -> colors.disabled
                            summaryDanger -> dangerColor
                            else -> colors.summary
                        },
                    )
                }
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (endActions != null) {
                        Spacer(Modifier.width(12.dp))
                        endActions()
                    }
                    CouiIcon(
                        modifier = Modifier.size(12.dp, 24.dp),
                        imageVector = CouiIcons.Outlined.Next,
                        contentDescription = null,
                        tint = couiRowIndicatorColor(enabled),
                    )
                }
            },
        )
        if (bottomAction != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, bottom = 12.dp),
            ) {
                bottomAction()
            }
        }
    }
}

@Composable
internal fun ModuleBasicRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    titleColor: Color = Color.Unspecified,
    summaryDanger: Boolean = false,
    insideMargin: PaddingValues? = null,
    role: Role? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    if (!isModuleCouiStyle()) {
        val resolvedTitleColor = if (titleColor == Color.Unspecified) {
            BasicComponentDefaults.titleColor()
        } else {
            BasicComponentDefaults.titleColor(color = titleColor)
        }
        val resolvedSummaryColor = if (summaryDanger) {
            BasicComponentDefaults.summaryColor(color = moduleDangerColor())
        } else {
            BasicComponentDefaults.summaryColor()
        }
        BasicComponent(
            title = title,
            titleColor = resolvedTitleColor,
            summary = summary,
            summaryColor = resolvedSummaryColor,
            enabled = enabled,
            insideMargin = insideMargin ?: BasicComponentDefaults.InsideMargin,
            startAction = startAction,
            endActions = endActions ?: {},
            bottomAction = bottomAction,
            onClick = onClick,
            modifier = modifier.then(if (role != null) Modifier.semantics { this.role = role } else Modifier),
        )
        return
    }
    val dark = CouiTheme.isDark
    val colors = CouiPageDefaults.themeColors(dark)
    val dangerColor = moduleDangerColor()
    val resolvedTitle = when {
        !enabled -> colors.disabled
        titleColor != Color.Unspecified -> titleColor
        else -> colors.title
    }
    val resolvedSummary = when {
        !enabled -> colors.disabled
        summaryDanger -> dangerColor
        else -> colors.summary
    }
    val rowPadding = insideMargin ?: LocalModuleCouiRowPadding.current
    val minHeight = LocalModuleCouiRowMinHeight.current
    Column(modifier = modifier.fillMaxWidth()) {
        CouiItem(
            modifier = Modifier
                .defaultMinSize(minHeight = minHeight)
                .then(if (role != null) Modifier.semantics { this.role = role } else Modifier),
            icon = startAction,
            onClick = onClick,
            enabled = enabled,
            dark = dark,
            contentPadding = if (bottomAction != null && insideMargin == null) {
                PaddingValues(
                    start = CouiPageDefaults.rowPadding,
                    end = CouiPageDefaults.rowPadding,
                    top = CouiPageDefaults.contentPadding,
                    bottom = 6.dp,
                )
            } else {
                rowPadding
            },
            title = {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = resolvedTitle,
                )
            },
            summary = summary?.takeIf(String::isNotBlank)?.let { text ->
                {
                    CouiText(
                        text = text,
                        kind = CouiTextKind.ItemSummary,
                        color = resolvedSummary,
                    )
                }
            },
            trailing = {
                if (endActions != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Spacer(Modifier.width(4.dp))
                        endActions()
                    }
                }
            },
        )
        if (bottomAction != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = CouiPageDefaults.rowPadding, end = CouiPageDefaults.rowPadding, bottom = 12.dp),
            ) {
                bottomAction()
            }
        }
    }
}

@Composable
internal fun ModuleSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (!isModuleCouiStyle()) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
        return
    }
    CouiSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        dark = CouiTheme.isDark,
    )
}

@Composable
internal fun ModuleCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (!isModuleCouiStyle()) {
        Checkbox(
            state = androidx.compose.ui.state.ToggleableState(checked),
            onClick = if (onCheckedChange != null) ({ onCheckedChange(!checked) }) else null,
            modifier = modifier,
            enabled = enabled,
        )
        return
    }
    if (onCheckedChange == null) {
        CouiCheckbox(
            checked = checked,
            enabled = enabled,
            modifier = modifier,
        )
    } else {
        val source = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .size(32.dp)
                .toggleable(
                    value = checked,
                    interactionSource = source,
                    indication = null,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CouiCheckbox(checked = checked, enabled = enabled)
        }
    }
}

@Composable
internal fun ModuleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    showTickMarks: Boolean = false,
    keyPoints: List<Float> = emptyList(),
    onValueChangeFinished: (() -> Unit)? = null,
) {
    if (!isModuleCouiStyle()) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            showKeyPoints = keyPoints.isNotEmpty(),
            keyPoints = keyPoints,
            magnetThreshold = if (keyPoints.isNotEmpty()) 0.01f else 0f,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
        )
        return
    }
    CouiSlider(
        modifier = modifier,
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        dark = CouiTheme.isDark,
        valueRange = valueRange,
        steps = steps,
        showTickMarks = showTickMarks,
        enabled = enabled,
        onValueChangeFinished = { onValueChangeFinished?.invoke() },
    )
}

@Composable
internal fun ModuleCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    pressFeedbackType: PressFeedbackType = PressFeedbackType.None,
    onClick: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!isModuleCouiStyle()) {
        val resolvedColor = if (containerColor == Color.Unspecified) {
            MiuixTheme.colorScheme.surfaceContainer
        } else {
            containerColor
        }
        Card(
            modifier = modifier,
            insideMargin = insideMargin,
            colors = CardDefaults.defaultColors(color = resolvedColor),
            pressFeedbackType = pressFeedbackType,
            onClick = onClick,
            onLongPress = onLongPress,
            showIndication = onClick != null || onLongPress != null,
            content = content,
        )
        return
    }
    val dark = CouiTheme.isDark
    val resolvedColor = if (containerColor == Color.Unspecified) {
        CouiTheme.colorScheme.card
    } else {
        containerColor
    }
    val source = remember { MutableInteractionSource() }
    val clickMod = if (onClick != null) {
        Modifier
            .couiButtonFeedback(dark, source, enabled = true, list = true)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .clip(CouiPageDefaults.shape)
            .background(resolvedColor)
            .then(clickMod)
            .padding(insideMargin),
        content = content,
    )
}

@Composable
internal fun ModuleRowValueText(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (!isModuleCouiStyle()) {
        top.yukonga.miuix.kmp.basic.Text(
            text = text,
            modifier = modifier,
            style = MiuixTheme.textStyles.body2,
            color = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantActions
            else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    val colors = CouiPageDefaults.themeColors()
    CouiText(
        text = text,
        kind = CouiTextKind.ItemValue,
        color = if (enabled) colors.summary else colors.disabled,
        modifier = modifier.widthIn(max = 146.dp),
        textAlign = TextAlign.End,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun couiRowIndicatorColor(enabled: Boolean): Color {
    if (!enabled) return CouiPageDefaults.themeColors().disabled
    return CouiTheme.colorScheme.onSurface.copy(alpha = if (CouiTheme.isDark) 0.30f else 0.26f)
}

@Composable
internal fun CouiDropdownValue(text: String, enabled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (text.isNotEmpty()) {
            ModuleRowValueText(text, Modifier.padding(start = 16.dp), enabled)
        }
        CouiIcon(
            imageVector = CouiIcons.Outlined.Popup,
            contentDescription = null,
            modifier = Modifier.padding(start = 4.dp).size(14.dp, 24.dp),
            tint = couiRowIndicatorColor(enabled),
        )
    }
}
