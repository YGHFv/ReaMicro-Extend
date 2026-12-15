package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun GroupTitle(text: String) {
    if (isModuleCouiStyle()) {
        CouiText(
            text = text,
            kind = CouiTextKind.GroupTitle,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = CouiPageDefaults.horizontalMargin + CouiPageDefaults.rowPadding,
                end = CouiPageDefaults.horizontalMargin + CouiPageDefaults.rowPadding,
                top = CouiPageDefaults.categoryTopSpacing,
                bottom = 8.dp,
            ),
        )
        return
    }
    SmallTitle(text = text)
}

@Composable
internal fun CardDivider() {
    if (isModuleCouiStyle()) {
        CouiDivider(modifier = Modifier.padding(vertical = 8.dp))
        return
    }
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        thickness = 0.5.dp,
        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.5f),
    )
}

@Composable
internal fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    bodyModifier: Modifier = Modifier,
    titleColor: Color = Color.Unspecified,
    subtitle: String? = null,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    containerColor: Color = Color.Unspecified,
    pressFeedbackType: PressFeedbackType = PressFeedbackType.None,
    showActionDivider: Boolean = false,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val summaryText = listOfNotNull(subtitle, description)
        .filter(String::isNotBlank)
        .joinToString("\n")
        .takeIf(String::isNotBlank)
    if (isModuleCouiStyle()) {
        val scheme = CouiTheme.colorScheme
        val resolvedTitleColor = if (titleColor != Color.Unspecified) titleColor else scheme.onSurface
        val resolvedContainerColor = if (containerColor != Color.Unspecified) containerColor else scheme.card
        val interactive = onClick != null || onLongPress != null
        val interactionSource = remember { MutableInteractionSource() }
        val clickModifier = if (interactive) {
            Modifier
                .couiButtonFeedback(CouiTheme.isDark, interactionSource, enabled = true, list = true)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { onClick?.invoke() },
                    onLongClick = onLongPress,
                )
        } else {
            Modifier
        }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = CouiPageDefaults.horizontalMargin)
                .padding(bottom = CouiPageDefaults.groupSpacing)
                .then(bodyModifier)
                .clip(CouiPageDefaults.shape)
                .background(resolvedContainerColor)
                .then(clickModifier),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        top = 14.dp,
                        end = 16.dp,
                        bottom = if (showActionDivider && actions != null) 4.dp else 14.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(CouiPageDefaults.summarySpacing),
                ) {
                    CouiText(
                        text = title,
                        kind = CouiTextKind.ItemTitle,
                        color = resolvedTitleColor,
                    )
                    if (summaryText != null) {
                        CouiText(
                            text = summaryText,
                            kind = CouiTextKind.ItemSummary,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (trailing != null) {
                    trailing()
                }
            }
            if (actions != null) {
                if (showActionDivider) CardDivider()
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
        return
    }
    val resolvedTitleColor = if (titleColor != Color.Unspecified) titleColor else MiuixTheme.colorScheme.onSurface
    val resolvedContainerColor = if (containerColor != Color.Unspecified) containerColor else MiuixTheme.colorScheme.surfaceContainer
    Card(
        modifier = modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp).then(bodyModifier),
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(color = resolvedContainerColor),
        pressFeedbackType = pressFeedbackType,
        onClick = onClick,
        onLongPress = onLongPress,
        showIndication = onClick != null || onLongPress != null,
    ) {
        BasicComponent(
            title = title,
            titleColor = BasicComponentDefaults.titleColor(color = resolvedTitleColor),
            summary = summaryText,
            endActions = if (trailing == null) null else ({ trailing() }),
            insideMargin = PaddingValues(
                start = 16.dp, top = 16.dp, end = 16.dp,
                bottom = if (showActionDivider && actions != null) 0.dp else 16.dp,
            ),
        )
        if (actions != null) {
            if (showActionDivider) CardDivider()
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

@Composable
internal fun CapsuleButton(icon: ModuleActionIcon, label: String, onClick: () -> Unit) {
    if (isModuleCouiStyle()) {
        val couiVector = icon.couiImageVectorOrNull()
        val colors = CouiButtonDefaults.secondaryColors(CouiTheme.isDark)
        CouiButton(
            onClick = onClick,
            style = CouiButtonStyle.Secondary,
            colors = colors,
            modifier = Modifier.heightIn(min = 36.dp),
        ) {
            if (couiVector != null) {
                CouiIcon(
                    imageVector = couiVector,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.content,
                )
            } else {
                OpticallyAlignedToolbarIcon(
                    symbol = icon.symbol,
                    opticalSpec = icon.opticalSpec,
                    description = "",
                    iconSize = 18.dp,
                    tint = colors.content,
                )
            }
            Spacer(Modifier.width(5.dp))
            CouiText(
                text = label,
                kind = CouiTextKind.Button,
                color = colors.content,
            )
        }
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = Modifier.glassPress(interactionSource),
        interactionSource = interactionSource,
        minWidth = 35.dp,
        minHeight = 35.dp,
        cornerRadius = 50.dp,
        colors = ButtonDefaults.buttonColors(
            color = MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
        ),
        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    ) {
        Icon(painter = rememberSymbolPainter(icon.symbol), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, modifier = Modifier.padding(end = 3.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun CapsuleTextButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    if (isModuleCouiStyle()) {
        CouiButton(
            text = label,
            onClick = onClick,
            enabled = enabled,
            style = CouiButtonStyle.Secondary,
            modifier = Modifier.heightIn(min = 36.dp),
        )
        return
    }
    GlassDialogButton(
        onClick = onClick,
        enabled = enabled,
        minWidth = 35.dp,
        minHeight = 35.dp,
        cornerRadius = 50.dp,
        insideMargin = PaddingValues(horizontal = 10.dp),
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
