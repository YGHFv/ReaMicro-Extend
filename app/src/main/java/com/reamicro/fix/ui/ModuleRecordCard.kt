package com.reamicro.fix.ui

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

/**
 * Records need both immediate Sink feedback and long-click selection. The public interactive Card
 * does not expose its interaction source, so this surface composes its public non-interactive Card
 * with one callback owner and the same public feedback primitives.
 */
@Composable
internal fun ModuleRecordCard(
    title: String,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    titleColor: Color = Color.Unspecified,
    description: String? = null,
    containerColor: Color = Color.Unspecified,
    leading: (@Composable () -> Unit)? = null,
    leadingVisible: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val currentClick = rememberUpdatedState(onClick)
    val currentLongPress = rememberUpdatedState(onLongPress)
    val longClickHandler: (() -> Unit)? = if (onLongPress != null) {
        { currentLongPress.value?.invoke() }
    } else {
        null
    }
    if (isModuleCouiStyle()) {
        val scheme = CouiTheme.colorScheme
        val resolvedTitle = if (titleColor != Color.Unspecified) titleColor else scheme.onSurface
        val resolvedContainer = if (containerColor != Color.Unspecified) containerColor else scheme.card
        val desc = description?.takeIf(String::isNotBlank)
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = CouiPageDefaults.horizontalMargin)
                .padding(bottom = CouiPageDefaults.groupSpacing)
                .clip(CouiPageDefaults.shape)
                .background(resolvedContainer)
                .couiButtonFeedback(CouiTheme.isDark, interactions, enabled = enabled, list = true)
                .combinedClickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    onClick = { currentClick.value() },
                    onLongClick = longClickHandler,
                    hapticFeedbackEnabled = false,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) leading()
            if (leadingVisible) Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(CouiPageDefaults.summarySpacing),
            ) {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = resolvedTitle,
                )
                if (desc != null) {
                    CouiText(
                        text = desc,
                        kind = CouiTextKind.ItemSummary,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
        return
    }
    val resolvedTitle = if (titleColor != Color.Unspecified) titleColor else MiuixTheme.colorScheme.onSurface
    val resolvedContainer = if (containerColor != Color.Unspecified) containerColor else MiuixTheme.colorScheme.surfaceContainer
    val sink = remember { ModuleJoinedPressIndication(SinkFeedback()) }
    val indication = LocalIndication.current
    val dim = remember(indication) {
        if (indication is IndicationNodeFactory) ModuleJoinedPressIndication(indication) else indication
    }
    Card(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
            .pressable(
                interactionSource = interactions,
                indication = sink,
                enabled = enabled,
                delay = null,
            ),
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(color = resolvedContainer),
    ) {
        Column(
            Modifier.combinedClickable(
                interactionSource = interactions,
                indication = dim,
                enabled = enabled,
                onClick = { currentClick.value() },
                onLongClick = longClickHandler,
                // The existing record-selection callback supplies its single haptic.
                hapticFeedbackEnabled = false,
            ),
        ) {
            BasicComponent(
                title = title,
                titleColor = BasicComponentDefaults.titleColor(color = resolvedTitle),
                summary = description?.takeIf(String::isNotBlank),
                startAction = leading,
                endActions = if (trailing == null) null else ({ trailing() }),
                insideMargin = PaddingValues(16.dp),
            )
        }
    }
}
