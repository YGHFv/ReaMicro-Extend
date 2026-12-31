package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.reamicro.fix.R
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MultiSelectDialogBody(
    options: List<MultiSelectOption>,
    picked: MutableList<String>,
    enabled: Boolean,
    hint: String,
    statusText: String,
    emptyText: String,
    onRetry: (() -> Unit)? = null,
    optionHint: (MultiSelectOption) -> String? = { it.detail },
) {
    val coui = isModuleCouiStyle()
    val darkTheme = modulePageBackgroundColor().luminance() < 0.5f
    val haptic = LocalHapticFeedback.current
    val cardColor = if (coui) {
        moduleSecondaryContainerColor()
    } else {
        MiuixTheme.colorScheme.secondaryContainer.copy(alpha = if (darkTheme) 0.44f else 0.40f)
    }
    val dividerColor = MiuixTheme.colorScheme.outline.copy(alpha = if (darkTheme) 0.26f else 0.20f)
    val cardShape = if (coui) CouiPageDefaults.shape else RoundedCornerShape(16.dp)

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = hint,
            style = moduleBodyTextStyle(),
            color = moduleSecondaryTextColor(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = statusText,
                style = moduleFieldHintTextStyle().copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = moduleSecondaryTextColor(),
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                Text(
                    text = stringResource(R.string.auto_read_books_retry),
                    color = moduleAccentColor(),
                    style = moduleFieldValueTextStyle(),
                    modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onRetry)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            if (options.isNotEmpty()) {
                val hasSelected = options.any { it.value in picked }
                val actionLabel = stringResource(
                    if (hasSelected) R.string.pawn_clear_selection else R.string.pawn_select_all,
                )
                Text(
                    text = actionLabel,
                    style = moduleFieldValueTextStyle().copy(fontWeight = FontWeight.Medium),
                    color = if (enabled) moduleAccentColor() else moduleDisabledTextColor(),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = enabled, role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (hasSelected) {
                                picked.clear()
                            } else {
                                selectAllOptions(options, picked)
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }

        if (options.isEmpty() && emptyText.isEmpty()) return@Column
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(cardColor),
        ) {
            if (options.isEmpty()) {
                Text(
                    text = emptyText,
                    style = moduleBodyTextStyle(),
                    color = moduleSecondaryTextColor(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 26.dp),
                )
            } else {
                options.forEachIndexed { index, option ->
                    if (index > 0) {
                        if (coui) {
                            CouiDivider()
                        } else {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                thickness = 0.5.dp,
                                color = dividerColor,
                            )
                        }
                    }
                    MultiSelectRow(
                        option = option,
                        hint = optionHint(option),
                        checked = option.value in picked,
                        enabled = enabled,
                        onToggle = { selected ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (selected) {
                                if (option.value !in picked) picked.add(option.value)
                            } else {
                                picked.remove(option.value)
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun MultiSelectRow(
    option: MultiSelectOption,
    hint: String?,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val itemColor = option.color?.let { Color(it) } ?: moduleOnSurfaceColor()
    val dotColor = option.color?.let { Color(it) } ?: moduleSecondaryTextColor().copy(alpha = 0.45f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onToggle)
            .heightIn(min = 52.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (enabled) dotColor else dotColor.copy(alpha = 0.4f)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                style = moduleTitleTextStyle().copy(fontWeight = FontWeight.Medium),
                color = if (enabled) itemColor else moduleDisabledTextColor(),
            )
            if (!hint.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = hint,
                    style = moduleFieldHintTextStyle(),
                    color = if (enabled) moduleSecondaryTextColor() else moduleDisabledTextColor(),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        ModuleCheckbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
        )
    }
}
