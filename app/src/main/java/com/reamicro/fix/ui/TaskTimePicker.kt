package com.reamicro.fix.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.view.ViewConfiguration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.CompositionLocalProvider
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.picker.CouiPickerDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.picker.WheelPicker
import com.itos.coui.picker.couiPickerSelectionLines
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.reamicro.fix.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private val WHEEL_HEIGHT = 215.dp
private const val COUNTDOWN_REFRESH_MS = 30_000L

@Composable
internal fun TaskTimePicker(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    minMinutes: Int = 0,
    enabled: Boolean = true,
    initialExpanded: Boolean = false,
    insideMargin: PaddingValues = taskEditorRowPadding(),
    showBottomDivider: Boolean = true,
    showSummary: Boolean = true,
    syncMinimumToValue: Boolean = true,
) {
    val minimum = minMinutes.coerceIn(0, 1439)
    val parts = value.split(':')
    val inputHour = (parts.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, 23)
    val inputMinute = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
    val selected = (inputHour * 60 + inputMinute).coerceAtLeast(minimum)
    val hour = selected / 60
    val minute = selected % 60
    val formattedTime = ClockWheelMath.formatClockTime(hour, minute)
    var expanded by remember { mutableStateOf(initialExpanded) }

    fun update(nextHour: Int, nextMinute: Int) {
        if (!enabled || !expanded) return
        val total = (nextHour * 60 + nextMinute).coerceIn(minimum, 1439)
        onValueChange(ClockWheelMath.formatClockTime(total / 60, total % 60))
    }

    val normalizedTime = if (syncMinimumToValue) formattedTime else ClockWheelMath.formatClockTime(inputHour, inputMinute)
    LaunchedEffect(value, normalizedTime, enabled) {
        if (enabled && normalizedTime != value) onValueChange(normalizedTime)
    }

    val nowMillis = rememberLiveNowMillis(hour, minute)
    val hapticFeedback = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }

    val countdownText = formatCountdownText(ClockWheelMath.computeNextDailyCountdown(hour, minute, nowMillis))
    val summaryText = if (!showSummary) {
        null
    } else if (minimum > 0) {
        val earliest = stringResource(
            R.string.time_picker_earliest_badge,
            ClockWheelMath.formatClockTime(minimum / 60, minimum % 60),
        )
        "$countdownText · $earliest"
    } else {
        countdownText
    }
    val darkTheme = modulePageBackgroundColor().luminance() < 0.5f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester),
    ) {
        TaskTimePickerHeader(
            label = label,
            summary = summaryText,
            formattedTime = formattedTime,
            expanded = expanded,
            enabled = enabled,
            insideMargin = insideMargin,
            onToggle = {
                val nextExpanded = !expanded
                if (nextExpanded) {
                    focusManager.clearFocus()
                    keyboard?.hide()
                }
                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                expanded = nextExpanded
            },
        )
        TaskTimePickerBody(
            expanded = expanded,
            bringIntoViewRequester = bringIntoViewRequester,
            hour = hour,
            minute = minute,
            minimumMinutes = minimum,
            enabled = enabled,
            darkTheme = darkTheme,
            showBottomDivider = showBottomDivider,
            onTimeChange = ::update,
        )
    }
}

@Composable
private fun rememberLiveNowMillis(hour: Int, minute: Int): Long {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(COUNTDOWN_REFRESH_MS)
            nowMillis = System.currentTimeMillis()
        }
    }
    LaunchedEffect(hour, minute) {
        nowMillis = System.currentTimeMillis()
    }
    return nowMillis
}

@Composable
private fun TimePickerVisibility(
    expanded: Boolean,
    bringIntoViewRequester: BringIntoViewRequester,
    content: @Composable () -> Unit,
) {
    if (isModuleCouiStyle()) {
        val visibility = remember { MutableTransitionState(expanded) }
        visibility.targetState = expanded
        LaunchedEffect(expanded) {
            if (!expanded) return@LaunchedEffect
            // Only scroll against the final bounds. Collapsing cancels a pending request.
            snapshotFlow { visibility.isIdle && visibility.currentState }.first { it }
            withFrameNanos { }
            bringIntoViewRequester.bringIntoView()
        }
        AnimatedVisibility(
            visibleState = visibility,
            enter = expandVertically(tween(250), expandFrom = Alignment.Top) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Top) + fadeOut(tween(130)),
        ) { content() }
        return
    }
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(220L)
            bringIntoViewRequester.bringIntoView()
        }
    }
    CapturedAnimatedVisibility(
        visible = expanded,
        enter = expandVertically(
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
            expandFrom = Alignment.Top,
        ) + fadeIn(tween(200)),
        exit = shrinkVertically(
            animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f),
            shrinkTowards = Alignment.Top,
        ) + fadeOut(tween(130)),
    ) { content() }
}

@Composable
private fun TaskTimePickerBody(
    expanded: Boolean,
    bringIntoViewRequester: BringIntoViewRequester,
    hour: Int,
    minute: Int,
    minimumMinutes: Int,
    enabled: Boolean,
    darkTheme: Boolean,
    showBottomDivider: Boolean,
    onTimeChange: (Int, Int) -> Unit,
) {
    val coui = isModuleCouiStyle()
    val dividerColor = MiuixTheme.colorScheme.outline.copy(alpha = if (darkTheme) 0.30f else 0.22f)
    TimePickerVisibility(expanded, bringIntoViewRequester) {
        Column(Modifier.fillMaxWidth()) {
            if (coui) CouiDivider(startIndent = 0.dp, endIndent = 0.dp)
            else HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            if (coui) {
                CouiClockTimePicker(
                    hour = hour,
                    minute = minute,
                    minMinutes = minimumMinutes,
                    enabled = enabled,
                    onTimeChange = onTimeChange,
                )
            } else {
                ClockTimePicker(
                    hour = hour,
                    minute = minute,
                    minMinutes = minimumMinutes,
                    enabled = enabled,
                    active = expanded,
                    darkTheme = darkTheme,
                    onTimeChange = onTimeChange,
                )
            }
            Text(
                text = stringResource(R.string.time_picker_beijing_schedule),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 12.dp),
                textAlign = TextAlign.Center,
                style = moduleFootnoteTextStyle(),
                color = moduleSecondaryTextColor(),
            )
            if (showBottomDivider) {
                if (coui) {
                    CouiDivider(startIndent = 0.dp, endIndent = 0.dp)
                } else {
                    HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun CouiClockTimePicker(
    hour: Int,
    minute: Int,
    minMinutes: Int,
    enabled: Boolean,
    onTimeChange: (Int, Int) -> Unit,
) {
    val hourLabel = stringResource(R.string.time_picker_hour)
    val minuteLabel = stringResource(R.string.time_picker_minute)
    val minHour = minMinutes / 60
    val hourRange = minHour..23
    val minuteMin = if (hour == minHour) minMinutes % 60 else 0
    val minuteRange = minuteMin..59
    val wrapHour = minMinutes == 0
    val wrapMinute = minuteMin == 0
    val headerColor = if (enabled) moduleSecondaryTextColor() else moduleDisabledTextColor()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            CouiText(
                text = hourLabel,
                modifier = Modifier.weight(1f),
                kind = CouiTextKind.ItemSummary,
                textAlign = TextAlign.Center,
                color = headerColor,
            )
            CouiText(
                text = minuteLabel,
                modifier = Modifier.weight(1f),
                kind = CouiTextKind.ItemSummary,
                textAlign = TextAlign.Center,
                color = headerColor,
            )
        }
        Spacer(Modifier.height(4.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .couiPickerSelectionLines(moduleDividerColor(), horizontalInset = 12.dp)
                    .padding(vertical = CouiPickerDefaults.padding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WheelPicker(
                    modifier = Modifier.weight(1f).height(180.dp),
                    value = hour.coerceIn(hourRange),
                    onValueChange = { nextHour ->
                        val nextMinMinute = if (nextHour == minHour) minMinutes % 60 else 0
                        onTimeChange(nextHour, minute.coerceAtLeast(nextMinMinute))
                    },
                    valueRange = hourRange,
                    label = hourLabel,
                    enabled = enabled,
                    wrap = wrapHour,
                    clockTypeface = true,
                    verticalFading = true,
                    formatter = { it.toString().padStart(2, '0') },
                    visualWidth = CouiPickerDefaults.columnWidth,
                    visualAlignment = Alignment.End,
                )
                WheelPicker(
                    modifier = Modifier.weight(1f).height(180.dp),
                    value = minute.coerceIn(minuteRange),
                    onValueChange = { nextMinute -> onTimeChange(hour, nextMinute) },
                    valueRange = minuteRange,
                    label = minuteLabel,
                    enabled = enabled,
                    wrap = wrapMinute,
                    repeatIntervalMillis = 100,
                    clockTypeface = true,
                    verticalFading = true,
                    formatter = { it.toString().padStart(2, '0') },
                    visualWidth = CouiPickerDefaults.columnWidth,
                    visualAlignment = Alignment.Start,
                )
            }
        }
    }
}

@Composable
private fun formatCountdownText(countdown: ClockWheelMath.NextRunCountdown): String = when {
    countdown.underOneMinute -> stringResource(R.string.time_picker_countdown_under_minute)
    countdown.hours > 0 && countdown.minutes > 0 ->
        stringResource(R.string.time_picker_countdown_hours_minutes, countdown.hours, countdown.minutes)
    countdown.hours > 0 -> stringResource(R.string.time_picker_countdown_hours, countdown.hours)
    else -> stringResource(R.string.time_picker_countdown_minutes, countdown.minutes)
}

@Composable
private fun TaskTimePickerHeader(
    label: String,
    summary: String?,
    formattedTime: String,
    expanded: Boolean,
    enabled: Boolean,
    insideMargin: PaddingValues,
    onToggle: () -> Unit,
) {
    val toggleStateDesc = stringResource(
        if (expanded) R.string.time_picker_state_expanded else R.string.time_picker_state_collapsed,
    )
    val coui = isModuleCouiStyle()
    val valueColor by animateColorAsState(
        targetValue = when {
            !enabled -> moduleDisabledTextColor()
            expanded -> moduleAccentColor()
            else -> moduleSecondaryTextColor()
        },
        animationSpec = tween(180),
        label = "clockTimeColor",
    )
    val chevronColor by animateColorAsState(
        targetValue = when {
            !enabled -> moduleDisabledTextColor()
            expanded -> moduleAccentColor()
            coui -> couiRowIndicatorColor(enabled)
            else -> moduleSecondaryTextColor()
        },
        animationSpec = tween(180),
        label = "clockChevronColor",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (coui) tween(220) else spring(dampingRatio = 0.84f, stiffness = 400f),
        label = "clockChevronRotation",
    )

    ModuleBasicRow(
        modifier = Modifier.semantics { stateDescription = toggleStateDesc },
        title = label,
        summary = summary,
        enabled = enabled,
        insideMargin = insideMargin,
        role = Role.Button,
        onClick = onToggle,
        endActions = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (coui) {
                    CouiText(
                        text = formattedTime,
                        kind = CouiTextKind.ItemValue,
                        color = valueColor,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(6.dp))
                    CouiIcon(
                        imageVector = CouiIcons.Outlined.Next,
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = 90f + chevronRotation },
                        tint = chevronColor,
                    )
                } else {
                    Text(
                        text = formattedTime,
                        style = MiuixTheme.textStyles.body2.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = valueColor,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    ExpandChevron(
                        color = chevronColor,
                        rotationDegrees = chevronRotation,
                    )
                }
            }
        },
    )
}

@Composable
private fun ExpandChevron(color: Color, rotationDegrees: Float) {
    Canvas(
        modifier = Modifier
            .size(14.dp)
            .graphicsLayer { rotationZ = rotationDegrees },
    ) {
        val strokePx = 1.6.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.20f, size.height * 0.36f)
            lineTo(size.width * 0.50f, size.height * 0.66f)
            lineTo(size.width * 0.80f, size.height * 0.36f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * Full-chain Compose port of Xiaomi Clock 18.33.0 `TimePicker` (`res/layout/time_picker.xml`
 * in 24-hour mode): dual equal-weight 5-row wheels with "时"/"分" headers and no colon separator.
 */
@Composable
private fun ClockTimePicker(
    hour: Int,
    minute: Int,
    minMinutes: Int,
    enabled: Boolean,
    active: Boolean,
    darkTheme: Boolean,
    onTimeChange: (Int, Int) -> Unit,
) {
    val hourLabel = stringResource(R.string.time_picker_hour)
    val minuteLabel = stringResource(R.string.time_picker_minute)
    val minHour = minMinutes / 60
    val hourRange = minHour..23
    val minuteMin = if (hour == minHour) minMinutes % 60 else 0
    val minuteRange = minuteMin..59
    val wrapHour = minMinutes == 0
    val wrapMinute = minuteMin == 0
    val headerColor = if (enabled) {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = hourLabel,
                modifier = Modifier.padding(bottom = 4.dp),
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = headerColor,
                textAlign = TextAlign.Center,
            )
            ClockNumberPicker(
                value = hour,
                range = hourRange,
                wrap = wrapHour,
                enabled = enabled,
                active = active,
                darkTheme = darkTheme,
                label = hourLabel,
                onValueChange = { onTimeChange(it, minute) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = minuteLabel,
                modifier = Modifier.padding(bottom = 4.dp),
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                color = headerColor,
                textAlign = TextAlign.Center,
            )
            ClockNumberPicker(
                value = minute,
                range = minuteRange,
                wrap = wrapMinute,
                enabled = enabled,
                active = active,
                darkTheme = darkTheme,
                label = minuteLabel,
                onValueChange = { onTimeChange(hour, it) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private class ClockWheelState(initialValue: Int, initialRange: IntRange, initialWrap: Boolean) {
    var currentValue by mutableIntStateOf(initialValue.coerceIn(initialRange))
    var offsetPx by mutableFloatStateOf(0f)
    var elementHeightPx: Float = 0f
    var activeRange: IntRange = initialRange
    var wrapWheel: Boolean = initialWrap
    var dragging: Boolean = false
    var animJob: Job? = null
    val scroller = ClockPhysicalScroller()

    fun syncExternal(value: Int, range: IntRange, wrap: Boolean) {
        val rangeChanged = activeRange != range || wrapWheel != wrap
        activeRange = range
        wrapWheel = wrap
        val clamped = value.coerceIn(range)
        if (rangeChanged) {
            stopAnimation()
            currentValue = clamped
            offsetPx = 0f
        } else if (!dragging && animJob?.isActive != true && currentValue != clamped) {
            currentValue = clamped
            offsetPx = 0f
        }
    }

    fun stopAnimation(): Boolean {
        val wasRunning = animJob?.isActive == true || !scroller.isFinished
        animJob?.cancel()
        animJob = null
        scroller.stop()
        return wasRunning
    }

    fun stopAndSnap() {
        stopAnimation()
        offsetPx = 0f
    }

    fun scrollBy(dy: Float, isDrag: Boolean, onTick: (Int) -> Unit) {
        val elemH = elementHeightPx
        if (elemH <= 1f) return
        val range = activeRange
        if (range.first >= range.last) {
            offsetPx = 0f
            return
        }
        val halfElem = elemH * 0.5f
        val maxOverscroll = elemH * 0.44f
        if (!wrapWheel && isDrag) {
            val atMinPullingDown = currentValue <= range.first && offsetPx + dy > 0f
            val atMaxPullingUp = currentValue >= range.last && offsetPx + dy < 0f
            if (atMinPullingDown) {
                offsetPx = (offsetPx + dy * 0.35f).coerceIn(0f, maxOverscroll)
                return
            }
            if (atMaxPullingUp) {
                offsetPx = (offsetPx + dy * 0.35f).coerceIn(-maxOverscroll, 0f)
                return
            }
        }
        offsetPx += dy
        while (offsetPx > halfElem) {
            if (!wrapWheel && currentValue <= range.first) {
                offsetPx = offsetPx.coerceAtMost(maxOverscroll)
                break
            }
            offsetPx -= elemH
            currentValue = stepIndex(currentValue, -1, range, wrapWheel)
            onTick(currentValue)
        }
        while (offsetPx < -halfElem) {
            if (!wrapWheel && currentValue >= range.last) {
                offsetPx = offsetPx.coerceAtLeast(-maxOverscroll)
                break
            }
            offsetPx += elemH
            currentValue = stepIndex(currentValue, 1, range, wrapWheel)
            onTick(currentValue)
        }
    }

    fun startScrollerLoop(scope: CoroutineScope, onTick: (Int) -> Unit) {
        animJob?.cancel()
        animJob = scope.launch {
            var prevPos = scroller.position
            var lastFrameNs = 0L
            while (!scroller.isFinished) {
                withFrameNanos { frameNs ->
                    val dtMs = if (lastFrameNs == 0L) 16.0 else (frameNs - lastFrameNs) / 1_000_000.0
                    lastFrameNs = frameNs
                    scroller.step(dtMs)
                    val curPos = scroller.position
                    val delta = (curPos - prevPos).toFloat()
                    prevPos = curPos
                    if (delta != 0f) {
                        scrollBy(delta, isDrag = false, onTick = onTick)
                    }
                }
            }
            snapResidual(onTick)
            animJob = null
        }
    }

    fun fling(scope: CoroutineScope, velocityY: Float, onTick: (Int) -> Unit) {
        val elemH = elementHeightPx.toDouble()
        val range = activeRange
        if (elemH <= 1.0 || range.first >= range.last) {
            offsetPx = 0f
            return
        }
        val minDeltaY = if (wrapWheel) -1e9 else -(range.last - currentValue) * elemH - offsetPx
        val maxDeltaY = if (wrapWheel) 1e9 else (currentValue - range.first) * elemH - offsetPx
        scroller.startFling(
            alignOffsetPx = -offsetPx.toDouble(),
            velocityPxPerSec = velocityY.toDouble(),
            elementHeightPx = elemH,
            minDeltaY = minDeltaY,
            maxDeltaY = maxDeltaY,
        )
        startScrollerLoop(scope, onTick)
    }

    fun springAdjust(scope: CoroutineScope, deltaY: Float, onTick: (Int) -> Unit) {
        if (abs(deltaY) < 0.5f) {
            snapResidual(onTick)
            return
        }
        scroller.startScroll(0.0, deltaY.toDouble())
        startScrollerLoop(scope, onTick)
    }

    private fun snapResidual(onTick: (Int) -> Unit) {
        val elemH = elementHeightPx
        if (elemH > 1f && abs(offsetPx) > 0.01f) {
            if (abs(offsetPx) > elemH * 0.5f) {
                scrollBy(-offsetPx, isDrag = false, onTick = onTick)
            }
            offsetPx = 0f
        }
    }

    private fun stepIndex(current: Int, delta: Int, range: IntRange, wrap: Boolean): Int =
        if (wrap) ClockWheelMath.wrapSelectorIndex(current + delta, range.first, range.last)
        else (current + delta).coerceIn(range)
}

/**
 * Full-chain Compose port of Xiaomi Clock 18.33.0 `NumberPicker`:
 * - 5 visible rows (`selector_wheel_item_count = 5`)
 * - Tabular digits (`tnum`), SemiBold center (`dist < 0.5f`) / Regular outer, exact baseline centering
 * - Linear size interpolation (`38sp -> 24sp`), 2-segment piecewise `0.85` color fade
 * - `PhysicalVerticalScroller` + `PhysicalScrollerHelper` fling/spring physics & 40ms tick haptics
 */
@Composable
private fun ClockNumberPicker(
    value: Int,
    range: IntRange,
    wrap: Boolean,
    enabled: Boolean,
    active: Boolean,
    darkTheme: Boolean,
    label: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val viewConfig = remember(context) { ViewConfiguration.get(context) }
    val touchSlop = remember(viewConfig) { viewConfig.scaledTouchSlop.toFloat() }
    val minFlingVelocity = remember(viewConfig) { viewConfig.scaledMinimumFlingVelocity.toFloat() }
    val maxFlingVelocity = remember(viewConfig) {
        (viewConfig.scaledMaximumFlingVelocity / ClockWheelMath.MAX_FLING_VELOCITY_DIVISOR).toFloat()
    }

    val state = remember { ClockWheelState(value, range, wrap) }
    SideEffect { state.syncExternal(value, range, wrap) }
    LaunchedEffect(active) {
        if (!active) state.stopAndSnap()
    }
    DisposableEffect(Unit) { onDispose { state.stopAnimation() } }

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentEnabled by rememberUpdatedState(enabled && active)
    val onTick: (Int) -> Unit = remember(view) {
        { next ->
            ClockWheelHaptics.performTick(view)
            currentOnValueChange(next)
        }
    }

    val highlightTypeface = remember { createClockTypeface(semiBold = true) }
    val hintTypeface = remember { createClockTypeface(semiBold = false) }
    val wheelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            fontFeatureSettings = "tnum"
        }
    }
    val baseHighlightColor = MiuixTheme.colorScheme.onBackground
    val highlightArgb = baseHighlightColor.toArgb()
    val hintArgb = baseHighlightColor.copy(alpha = if (darkTheme) 0.14f else 0.12f).toArgb()
    val alphaScale = if (enabled) 1f else 0.38f

    Canvas(
        modifier = modifier
            .height(WHEEL_HEIGHT)
            .clipToBounds()
            .onSizeChanged { size ->
                if (size.height > 0) {
                    state.elementHeightPx = size.height / ClockWheelMath.WHEEL_ITEM_COUNT.toFloat()
                }
            }
            .pickerAccessibility(value, range, enabled, label) { next ->
                state.stopAndSnap()
                state.currentValue = next
                currentOnValueChange(next)
            }
            .clockWheelGestures(
                state = state,
                scope = scope,
                enabledProvider = { currentEnabled },
                touchSlop = touchSlop,
                minFlingVelocity = minFlingVelocity,
                maxFlingVelocity = maxFlingVelocity,
                onTick = onTick,
            ),
    ) {
        drawClockWheel(
            state = state,
            paint = wheelPaint,
            highlightTypeface = highlightTypeface,
            hintTypeface = hintTypeface,
            highlightArgb = highlightArgb,
            hintArgb = hintArgb,
            alphaScale = alphaScale,
            highlightTextPx = with(density) { ClockWheelMath.HIGHLIGHT_TEXT_SIZE_SP.sp.toPx() },
            hintTextPx = with(density) { ClockWheelMath.HINT_TEXT_SIZE_SP.sp.toPx() },
        )
    }
}

private fun Modifier.clockWheelGestures(
    state: ClockWheelState,
    scope: CoroutineScope,
    enabledProvider: () -> Boolean,
    touchSlop: Float,
    minFlingVelocity: Float,
    maxFlingVelocity: Float,
    onTick: (Int) -> Unit,
): Modifier = pointerInput(state, touchSlop, minFlingVelocity, maxFlingVelocity) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!enabledProvider()) return@awaitEachGesture
        val wasAnimating = state.stopAnimation()
        val velocityTracker = VelocityTracker()
        velocityTracker.addPosition(down.uptimeMillis, down.position)
        var totalDx = 0f
        var totalDy = 0f
        var dragged = false
        var cancelled = false
        var lastPositionY = down.position.y

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
            if (change == null || !change.pressed) {
                cancelled = change == null
                break
            }
            val delta = change.positionChange()
            totalDx += delta.x
            totalDy += delta.y
            lastPositionY = change.position.y
            velocityTracker.addPosition(change.uptimeMillis, change.position)

            if (!dragged) {
                if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                    cancelled = true
                    break
                }
                if (abs(totalDy) >= touchSlop * 0.5f && abs(totalDy) >= abs(totalDx)) {
                    dragged = true
                    state.dragging = true
                    change.consume()
                    state.scrollBy(totalDy, isDrag = true, onTick = onTick)
                }
            } else {
                change.consume()
                if (delta.y != 0f) {
                    state.scrollBy(delta.y, isDrag = true, onTick = onTick)
                }
            }
        }

        state.dragging = false
        if (dragged) {
            val rawVelY = velocityTracker.calculateVelocity().y.coerceIn(-maxFlingVelocity, maxFlingVelocity)
            if (abs(rawVelY) > minFlingVelocity) {
                state.fling(scope, rawVelY, onTick)
            } else {
                state.springAdjust(scope, -state.offsetPx, onTick)
            }
        } else if (
            !cancelled && !wasAnimating && state.elementHeightPx > 1f &&
            state.activeRange.first < state.activeRange.last
        ) {
            val elemH = state.elementHeightPx
            val rowOffset = ((lastPositionY - size.height * 0.5f) / elemH).roundToInt()
                .coerceIn(-ClockWheelMath.MIDDLE_ITEM_INDEX, ClockWheelMath.MIDDLE_ITEM_INDEX)
            val step = if (state.wrapWheel) {
                rowOffset
            } else {
                (state.currentValue + rowOffset).coerceIn(state.activeRange) - state.currentValue
            }
            state.springAdjust(scope, -step * elemH - state.offsetPx, onTick)
        } else {
            state.springAdjust(scope, -state.offsetPx, onTick)
        }
    }
}

private fun DrawScope.drawClockWheel(
    state: ClockWheelState,
    paint: Paint,
    highlightTypeface: Typeface,
    hintTypeface: Typeface,
    highlightArgb: Int,
    hintArgb: Int,
    alphaScale: Float,
    highlightTextPx: Float,
    hintTextPx: Float,
) {
    val elemH = size.height / ClockWheelMath.WHEEL_ITEM_COUNT.toFloat()
    if (elemH <= 1f) return
    val centerX = size.width * 0.5f
    val centerY = size.height * 0.5f
    val highlightPx = highlightTextPx.coerceAtMost(elemH * 0.90f)
    val hintPx = hintTextPx.coerceAtMost(minOf(elemH * 0.58f, highlightPx * 0.72f))

    val curVal = state.currentValue
    val curOffset = state.offsetPx
    val activeRange = state.activeRange
    val wrapWheel = state.wrapWheel

    for (slot in -3..3) {
        val rawCandidate = curVal + slot
        val itemValue = if (wrapWheel) {
            ClockWheelMath.wrapSelectorIndex(rawCandidate, activeRange.first, activeRange.last)
        } else {
            if (rawCandidate !in activeRange) continue
            rawCandidate
        }
        val itemCenterY = centerY + slot * elemH + curOffset
        val dist = abs(centerY - itemCenterY) / elemH
        val edgeFade = if (dist <= 2f) 1f else (1f - ((dist - 2f) / 0.6f).coerceIn(0f, 1f))
        if (edgeFade <= 0.01f) continue

        paint.textSize = ClockWheelMath.evaluateClockTextSizePx(dist, highlightPx, hintPx)
        paint.color = ClockWheelMath.evaluateClockColorArgb(
            itemDistanceSlots = dist,
            highlightArgb = highlightArgb,
            hintArgb = hintArgb,
            alphaScale = alphaScale * edgeFade,
        )
        paint.typeface = if (dist < 0.5f) highlightTypeface else hintTypeface
        val fm = paint.fontMetricsInt
        val baselineY = itemCenterY - (fm.descent + fm.ascent) * 0.5f
        drawContext.canvas.nativeCanvas.drawText(
            ClockWheelMath.formatTwoDigits(itemValue),
            centerX,
            baselineY,
            paint,
        )
    }
}

private fun createClockTypeface(semiBold: Boolean): Typeface =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        Typeface.create(Typeface.DEFAULT, if (semiBold) 600 else 400, false)
    } else if (semiBold) {
        Typeface.DEFAULT_BOLD
    } else {
        Typeface.DEFAULT
    }

/** Supplies TalkBack SeekBar semantics and D-pad/keyboard adjustment for each wheel column. */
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
        stateDescription = ClockWheelMath.formatTwoDigits(value)
        progressBarRangeInfo = ProgressBarRangeInfo(
            current = value.toFloat(),
            range = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
        )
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
