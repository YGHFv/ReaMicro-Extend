package com.reamicro.fix.ui

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.PaddingValues
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.reamicro.fix.R
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
internal fun TaskTimePicker(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    minMinutes: Int = 0,
    enabled: Boolean = true,
) {
    val minimum = minMinutes.coerceIn(0, 1439)
    val parts = value.split(':')
    val inputHour = (parts.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, 23)
    val inputMinute = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
    val selected = (inputHour * 60 + inputMinute).coerceAtLeast(minimum)
    val hour = selected / 60
    val minute = selected % 60
    fun update(h: Int, m: Int) {
        if (!enabled) return
        val total = (h * 60 + m).coerceIn(minimum, 1439)
        onValueChange((total / 60).toString().padStart(2, '0') + ":" + (total % 60).toString().padStart(2, '0'))
    }

    LaunchedEffect(value, minimum, enabled) {
        val normalized = hour.toString().padStart(2, '0') + ":" + minute.toString().padStart(2, '0')
        if (enabled && normalized != value) onValueChange(normalized)
    }
    val hourLabel = stringResource(R.string.time_picker_hour)
    val minuteLabel = stringResource(R.string.time_picker_minute)
    var expanded by remember { mutableStateOf(false) }
    BasicComponent(
        title = label,
        enabled = enabled,
        insideMargin = PaddingValues(vertical = 8.dp),
        endActions = {
            Text(hour.toString().padStart(2, '0') + ":" + minute.toString().padStart(2, '0'),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(end = 8.dp))
            DropdownArrowEndAction(actionColor = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        },
        onClick = { expanded = !expanded },
    )
    CapturedAnimatedVisibility(
        visible = expanded,
        enter = expandVertically(tween(220), expandFrom = Alignment.Top) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(180), shrinkTowards = Alignment.Top) + fadeOut(tween(120)),
    ) {

        val basePickerTextStyle = MiuixTheme.textStyles.main
        val pickerTextStyle = if (basePickerTextStyle.fontWeight == null) {
            basePickerTextStyle.copy(fontWeight = FontWeight.SemiBold)
        } else basePickerTextStyle
        val separatorWidth = 24.dp
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    hourLabel,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.width(separatorWidth))
                Text(
                    minuteLabel,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                NumberPicker(
                    value = hour,
                    enabled = enabled,
                    onValueChange = { update(it, minute) },
                    range = (minimum / 60)..23,
                    label = { it.toString().padStart(2, '0') },
                    visibleItemCount = 3,
                    textStyle = pickerTextStyle,
                    modifier = Modifier.weight(1f).pickerAccessibility(hour, (minimum / 60)..23, enabled, hourLabel) {
                        update(it, minute)
                    },
                )
                Text(
                    text = ":",
                    modifier = Modifier.width(separatorWidth),
                    textAlign = TextAlign.Center,
                    style = pickerTextStyle,
                )
                NumberPicker(
                    value = minute,
                    enabled = enabled,
                    onValueChange = { update(hour, it) },
                    range = (if (hour == minimum / 60) minimum % 60 else 0)..59,
                    label = { it.toString().padStart(2, '0') },
                    visibleItemCount = 3,
                    textStyle = pickerTextStyle,
                    modifier = Modifier.weight(1f).pickerAccessibility(
                        minute, (if (hour == minimum / 60) minimum % 60 else 0)..59, enabled, minuteLabel,
                    ) { update(hour, it) },
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** RC2's wheel handles touch dragging; this supplies its missing non-touch input contract. */
@Composable
private fun Modifier.pickerAccessibility(
    value: Int,
    range: IntRange,
    enabled: Boolean,
    label: String,
    onChange: (Int) -> Unit,
): Modifier {
    val increase = stringResource(R.string.action_increase)
    val decrease = stringResource(R.string.action_decrease)
    fun change(target: Int): Boolean {
        val next = target.coerceIn(range)
        if (!enabled || next == value) return false
        onChange(next)
        return true
    }
    return clearAndSetSemantics {
        contentDescription = label
        stateDescription = value.toString().padStart(2, '0')
        progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(),
            (range.last - range.first - 1).coerceAtLeast(0))
        if (!enabled) disabled() else {
            setProgress { target -> target.isFinite() && change(target.roundToInt()) }
            customActions = buildList {
                if (value < range.last) add(CustomAccessibilityAction(increase) { change(value + 1) })
                if (value > range.first) add(CustomAccessibilityAction(decrease) { change(value - 1) })
            }
        }
    }.onKeyEvent { event ->
        val delta = when (event.key) {
            Key.DirectionUp, Key.DirectionRight -> 1
            Key.DirectionDown, Key.DirectionLeft -> -1
            else -> 0
        }
        if (!enabled || delta == 0) false else {
            if (event.type == KeyEventType.KeyDown) change(value + delta)
            true
        }
    }.focusable(enabled)
}
