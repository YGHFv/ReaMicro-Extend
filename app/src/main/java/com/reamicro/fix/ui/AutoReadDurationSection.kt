package com.reamicro.fix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.slider.CouiSliderDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.AutoReadGoal
import com.reamicro.fix.cloud.local.LocalTaskBook
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.RangeSlider
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Piecewise scale mapping 1–720 minutes onto 0f..1f so common reading durations (15–120 min)
 * get generous thumb travel while still allowing quick access up to 12 hours.
 */
internal object AutoReadDurationScale {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 720
    const val GOAL_MAGNET_THRESHOLD = 0.015f
    val ANCHORS = intArrayOf(1, 15, 30, 60, 120, 360, 720)
    val KEY_POINT_FRACTIONS: List<Float> = List(ANCHORS.size) { index ->
        index.toFloat() / (ANCHORS.size - 1)
    }

    fun fractionFor(minutes: Int): Float {
        val clamped = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)
        val segments = ANCHORS.size - 1
        for (i in 0 until segments) {
            val lo = ANCHORS[i]
            val hi = ANCHORS[i + 1]
            if (clamped <= hi) {
                val local = (clamped - lo).toFloat() / (hi - lo).toFloat()
                return ((i + local) / segments).coerceIn(0f, 1f)
            }
        }
        return 1f
    }

    fun minutesFor(fraction: Float): Int {
        val clamped = fraction.coerceIn(0f, 1f)
        val segments = ANCHORS.size - 1
        val scaled = clamped * segments
        val nearestAnchor = scaled.roundToInt().coerceIn(0, segments)
        if (abs(scaled - nearestAnchor) < 0.08f) return ANCHORS[nearestAnchor]
        val index = scaled.toInt().coerceIn(0, segments - 1)
        val lo = ANCHORS[index]
        val hi = ANCHORS[index + 1]
        val raw = lo + (hi - lo) * (scaled - index)
        val step = when {
            raw <= 30f -> 1
            raw <= 120f -> 5
            else -> 15
        }
        val snapped = (raw / step).roundToInt() * step
        return snapped.coerceIn(MIN_MINUTES, MAX_MINUTES)
    }

    fun sliderMinutes(current: Int, next: Float, goalMinutes: Int?): Int = when {
        sameFraction(next, fractionFor(current)) -> current
        goalMinutes != null && abs(next - fractionFor(goalMinutes)) <= GOAL_MAGNET_THRESHOLD -> goalMinutes
        else -> minutesFor(next)
    }

    fun sliderRange(min: Int, max: Int, next: ClosedFloatingPointRange<Float>, goalMinutes: Int?): IntRange {
        val startMoved = !sameFraction(next.start, fractionFor(min))
        val endMoved = !sameFraction(next.endInclusive, fractionFor(max))
        val touching = sameFraction(next.start, next.endInclusive)
        // A precise value typed directly can be between two slider steps.
        val lower = if (touching && !endMoved) max else sliderMinutes(min, next.start, goalMinutes)
        val upper = if (touching && !startMoved) min else sliderMinutes(max, next.endInclusive, goalMinutes)
        return if (startMoved) lower.coerceAtMost(upper)..upper else lower..upper.coerceAtLeast(lower)
    }

    private fun sameFraction(first: Float, second: Float): Boolean = abs(first - second) <= 1e-4f
}

private val CouiSliderEdge = 14.dp

internal data class AutoReadBooksParseResult(
    val books: List<LocalTaskBook>,
    val firstInvalidLine: Int? = null,
) {
    val isValid: Boolean get() = firstInvalidLine == null
}

internal fun parseAutoReadBooks(raw: String): AutoReadBooksParseResult {
    val parsed = ArrayList<LocalTaskBook>()
    var firstInvalidLine: Int? = null
    raw.lineSequence().forEachIndexed { index, line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@forEachIndexed
        val id = trimmed.substringBefore('|').trim().toLongOrNull()
        if (id == null || id <= 0L) {
            if (firstInvalidLine == null) firstInvalidLine = index + 1
            return@forEachIndexed
        }
        parsed += LocalTaskBook(id, trimmed.substringAfter('|', "").trim())
    }
    return AutoReadBooksParseResult(parsed, firstInvalidLine)
}

internal fun validateFixedDurationInput(raw: String): Int? =
    raw.trim().toIntOrNull()?.takeIf {
        it in AutoReadDurationScale.MIN_MINUTES..AutoReadDurationScale.MAX_MINUTES
    }

internal fun validateRandomDurationRange(minRaw: String, maxRaw: String): IntRange? {
    val min = validateFixedDurationInput(minRaw) ?: return null
    val max = validateFixedDurationInput(maxRaw) ?: return null
    return if (min <= max) min..max else null
}

internal class AutoReadEditorDrafts(
    val fixedState: TextFieldState,
    val minState: TextFieldState,
    val maxState: TextFieldState,
    val booksState: TextFieldState,
    val goalState: TextFieldState = TextFieldState(AutoReadGoal.DEFAULT_MINUTES.toString()),
) {
    val parsedBooks by derivedStateOf { parseAutoReadBooks(booksState.text.toString()) }
    val fixedMinutes: Int? get() = validateFixedDurationInput(fixedState.text.toString())
    val minMinutes: Int? get() = validateFixedDurationInput(minState.text.toString())
    val maxMinutes: Int? get() = validateFixedDurationInput(maxState.text.toString())
    val goalMinutes: Int? get() = AutoReadGoal.parseMinutes(goalState.text.toString())

    fun validDuration(randomRead: Boolean): Boolean = if (randomRead) {
        validateRandomDurationRange(minState.text.toString(), maxState.text.toString()) != null
    } else {
        fixedMinutes != null
    }
}

@Composable
internal fun AutoReadTaskEditor(
    randomRead: Boolean,
    stopAtGoal: Boolean,
    onStopAtGoalChange: (Boolean) -> Unit,
    fallbackFixedMinutes: Int,
    timeOfDay: String,
    drafts: AutoReadEditorDrafts,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
    onRandomChange: (Boolean) -> Unit,
    onTimeChange: (String) -> Unit,
) {
    val coui = isModuleCouiStyle()
    Column(modifier = Modifier.fillMaxWidth()) {
        AutoReadDurationSectionBody(
            randomRead = randomRead,
            stopAtGoal = stopAtGoal,
            onStopAtGoalChange = onStopAtGoalChange,
            fallbackFixedMinutes = fallbackFixedMinutes,
            drafts = drafts,
            enabled = enabled,
            inputTransformation = inputTransformation,
            onRandomChange = onRandomChange,
        )
        Spacer(Modifier.height(if (coui) CouiTaskFieldSpacing else 12.dp))
        TaskTimePicker(
            label = stringResource(R.string.field_time),
            value = timeOfDay,
            enabled = enabled,
            onValueChange = onTimeChange,
            minMinutes = if (randomRead) 0 else drafts.fixedMinutes ?: 0,
            insideMargin = if (coui) CouiDialogRowPadding else PaddingValues(vertical = 12.dp),
            showBottomDivider = coui,
            showSummary = true,
            syncMinimumToValue = false,
        )
        Spacer(Modifier.height(if (coui) CouiTaskFieldSpacing else 12.dp))
        AutoReadBooksField(
            booksState = drafts.booksState,
            invalidLine = drafts.parsedBooks.firstInvalidLine,
            enabled = enabled,
            inputTransformation = inputTransformation,
        )
        Spacer(Modifier.height(if (coui) 8.dp else 12.dp))
    }
}

@Composable
private fun AutoReadDurationSectionBody(
    randomRead: Boolean,
    stopAtGoal: Boolean,
    onStopAtGoalChange: (Boolean) -> Unit,
    fallbackFixedMinutes: Int,
    drafts: AutoReadEditorDrafts,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
    onRandomChange: (Boolean) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val finishInput: () -> Unit = {
        focusManager.clearFocus()
        keyboard?.hide()
    }
    val goalMinutes = drafts.goalMinutes
    val sliderGoal = goalMinutes?.takeIf { stopAtGoal && it <= AutoReadDurationScale.MAX_MINUTES }
    val currentRandomRead by rememberUpdatedState(randomRead)

    ModuleSegmentedTabRow(
        tabs = listOf(
            stringResource(R.string.auto_read_mode_fixed),
            stringResource(R.string.auto_read_mode_random),
        ),
        selectedIndex = if (randomRead) 1 else 0,
        enabled = enabled,
        onSelect = { index ->
            finishInput()
            onRandomChange(index == 1)
        },
        modifier = Modifier.fillMaxWidth(),
    )

    AutoReadDurationReadout(
        randomRead = randomRead,
        drafts = drafts,
        enabled = enabled,
        inputTransformation = inputTransformation,
        onDone = finishInput,
    )

    val fixedRaw = drafts.fixedMinutes
    val effectiveFixed = (fixedRaw ?: fallbackFixedMinutes).coerceIn(
        AutoReadDurationScale.MIN_MINUTES, AutoReadDurationScale.MAX_MINUTES,
    )
    AnimatedContent(
        targetState = randomRead,
        transitionSpec = {
            (fadeIn(tween(150)) togetherWith fadeOut(tween(90)))
                .using(SizeTransform(clip = false))
        },
        label = "autoReadDurationSlider",
    ) { isRandom ->
        if (isRandom) {
            val minRaw = drafts.minMinutes
            val maxRaw = drafts.maxMinutes
            val safeMin = minRaw ?: effectiveFixed
            val safeMax = (maxRaw ?: safeMin).coerceAtLeast(safeMin)
            AutoReadRangeSlider(
                minMinutes = safeMin,
                maxMinutes = safeMax,
                goalMinutes = sliderGoal,
                enabled = enabled,
                onRangeChange = { nextRange ->
                    if (!currentRandomRead) return@AutoReadRangeSlider
                    if (minRaw != nextRange.first) {
                        drafts.minState.setTextAndPlaceCursorAtEnd(nextRange.first.toString())
                    }
                    if (maxRaw != nextRange.last) {
                        drafts.maxState.setTextAndPlaceCursorAtEnd(nextRange.last.toString())
                    }
                },
            )
        } else {
            AutoReadFixedSlider(
                minutes = effectiveFixed,
                goalMinutes = sliderGoal,
                enabled = enabled,
                onMinutesChange = { nextMinutes ->
                    if (currentRandomRead) return@AutoReadFixedSlider
                    if (fixedRaw != nextMinutes) {
                        drafts.fixedState.setTextAndPlaceCursorAtEnd(nextMinutes.toString())
                    }
                },
            )
        }
    }

    AutoReadGoalStrip(
        stopAtGoal = stopAtGoal,
        onStopAtGoalChange = onStopAtGoalChange,
        goalState = drafts.goalState,
        goalMinutes = goalMinutes,
        enabled = enabled,
        inputTransformation = inputTransformation,
        onDone = finishInput,
    )

    val valid = drafts.validDuration(randomRead) && (!stopAtGoal || goalMinutes != null)
    val hint = when {
        stopAtGoal && goalMinutes == null -> stringResource(R.string.error_auto_read_goal)
        randomRead && !drafts.validDuration(true) -> stringResource(R.string.error_read_duration_range)
        !randomRead && !drafts.validDuration(false) -> stringResource(R.string.error_fixed_read_duration)
        randomRead -> {
            val min = drafts.minMinutes
            val max = drafts.maxMinutes
            if (min != null && max != null && max > 60) {
                stringResource(
                    R.string.auto_read_duration_summary_random,
                    formatAutoReadDuration(min),
                    formatAutoReadDuration(max),
                )
            } else {
                stringResource(R.string.auto_read_random_short_hint)
            }
        }
        else -> {
            val fixed = drafts.fixedMinutes
            if (fixed != null && fixed > 60) {
                stringResource(R.string.auto_read_duration_summary_fixed, formatAutoReadDuration(fixed))
            } else {
                stringResource(R.string.auto_read_fixed_short_hint)
            }
        }
    }
    Text(
        text = hint,
        style = moduleFieldHintTextStyle(),
        color = if (valid) moduleSecondaryTextColor() else moduleDangerColor(),
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun formatAutoReadDuration(minutes: Int): String = when {
    minutes <= 60 -> stringResource(R.string.duration_minutes, minutes)
    minutes % 60 == 0 -> stringResource(R.string.duration_hours, (minutes / 60).toString())
    else -> stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
}

@Composable
private fun AutoReadDurationReadout(
    randomRead: Boolean,
    drafts: AutoReadEditorDrafts,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
    onDone: () -> Unit,
) {
    val coui = isModuleCouiStyle()
    val secondary = if (enabled) moduleSecondaryTextColor() else moduleDisabledTextColor()
    val valueStyle = if (coui) {
        rememberCouiTextStyle(CouiTextKind.ItemValue)
    } else {
        MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum")
    }
    val showPerBookUnit = if (randomRead) {
        val min = drafts.minMinutes
        val max = drafts.maxMinutes
        (min == null || min <= 60) && (max == null || max <= 60)
    } else {
        val fixed = drafts.fixedMinutes
        fixed == null || fixed <= 60
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(if (coui) CouiDialogRowPadding else PaddingValues(top = 12.dp, bottom = 6.dp)),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(
                if (randomRead) R.string.auto_read_readout_random else R.string.auto_read_readout_fixed,
            ),
            style = moduleTitleTextStyle(),
            color = if (coui && !enabled) moduleDisabledTextColor() else moduleOnSurfaceColor(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            DurationValueField(
                state = if (randomRead) drafts.minState else drafts.fixedState,
                label = stringResource(if (randomRead) R.string.field_min_read_duration else R.string.field_fixed_read_duration),
                enabled = enabled,
                inputTransformation = inputTransformation,
                onDone = if (randomRead) null else onDone,
                maxMinutes = AutoReadDurationScale.MAX_MINUTES,
            )
            if (randomRead) {
                Text(
                    text = "–",
                    style = valueStyle,
                    color = secondary,
                    modifier = Modifier.padding(horizontal = 3.dp),
                )
                DurationValueField(
                    state = drafts.maxState,
                    label = stringResource(R.string.field_max_read_duration),
                    enabled = enabled,
                    inputTransformation = inputTransformation,
                    onDone = onDone,
                    maxMinutes = AutoReadDurationScale.MAX_MINUTES,
                )
            }
            if (showPerBookUnit) {
                Text(
                    text = stringResource(R.string.auto_read_unit_per_book),
                    style = valueStyle,
                    color = secondary,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun DurationValueField(
    state: TextFieldState,
    label: String,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
    onDone: (() -> Unit)?,
    maxMinutes: Int,
    modifier: Modifier = Modifier,
    invalid: Boolean = false,
) {
    var editing by remember(state) { mutableStateOf(false) }
    var focused by remember(state) { mutableStateOf(false) }
    val focusRequester = remember(state) { FocusRequester() }
    val coui = isModuleCouiStyle()
    val accent = if (invalid) moduleDangerColor() else moduleAccentColor()
    val underline = if (focused || invalid || state.text.isEmpty()) accent else moduleDividerColor()
    val parsed = state.text.toString().trim().toIntOrNull()?.takeIf { it in 1..maxMinutes }
    val showFormatted = !editing && !focused && parsed != null && parsed > 60
    val baseStyle = if (coui) {
        rememberCouiTextStyle(CouiTextKind.ItemValue)
    } else {
        MiuixTheme.textStyles.body2
    }
    val textColor = when {
        !enabled -> moduleDisabledTextColor()
        invalid -> moduleDangerColor()
        else -> moduleAccentColor()
    }
    val numberStyle = baseStyle.copy(
        fontFeatureSettings = "tnum",
        textAlign = TextAlign.Center,
        color = textColor,
    )
    LaunchedEffect(editing, enabled) {
        if (editing && enabled) focusRequester.requestFocus()
    }
    if (showFormatted) {
        val formatted = formatAutoReadDuration(parsed)
        val interaction = remember { MutableInteractionSource() }
        Text(
            text = formatted,
            style = numberStyle,
            color = textColor,
            maxLines = 1,
            modifier = modifier
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) editing = true }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                ) { editing = true }
                .semantics { contentDescription = label }
                .drawBehind {
                    val y = size.height - 1.dp.toPx()
                    drawLine(underline, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.75.dp.toPx())
                }
                .padding(vertical = 2.dp, horizontal = 2.dp),
        )
        return
    }
    val width = with(LocalDensity.current) { numberStyle.fontSize.toDp() * 3.0f }
    BasicTextField(
        state = state,
        enabled = enabled,
        textStyle = numberStyle,
        cursorBrush = SolidColor(accent),
        inputTransformation = inputTransformation,
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done,
        ),
        onKeyboardAction = { performDefaultAction ->
            editing = false
            if (onDone == null) performDefaultAction() else onDone()
        },
        modifier = modifier
            .width(width)
            .focusRequester(focusRequester)
            .semantics { contentDescription = label }
            .onFocusChanged {
                if (focused && !it.isFocused) editing = false
                focused = it.isFocused
            }
            .drawBehind {
                val y = size.height - 1.dp.toPx()
                val stroke = if (focused || invalid || state.text.isEmpty()) 1.5.dp.toPx() else 0.75.dp.toPx()
                drawLine(underline, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
            }
            .padding(vertical = 2.dp),
    )
}

@Composable
private fun AutoReadGoalStrip(
    stopAtGoal: Boolean,
    onStopAtGoalChange: (Boolean) -> Unit,
    goalState: TextFieldState,
    goalMinutes: Int?,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
    onDone: () -> Unit,
) {
    val coui = isModuleCouiStyle()
    val goalValid = goalMinutes != null
    val secondary = if (enabled) moduleSecondaryTextColor() else moduleDisabledTextColor()
    val valueStyle = if (coui) {
        rememberCouiTextStyle(CouiTextKind.ItemValue)
    } else {
        MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum")
    }
    val toggleSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .toggleable(
                    value = stopAtGoal,
                    interactionSource = toggleSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = onStopAtGoalChange,
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModuleCheckbox(
                checked = stopAtGoal,
                onCheckedChange = null,
                enabled = enabled,
                modifier = if (coui) Modifier.size(20.dp) else Modifier,
            )
            Text(
                text = stringResource(R.string.auto_read_stop_at_goal),
                style = valueStyle,
                color = when {
                    !enabled -> moduleDisabledTextColor()
                    stopAtGoal -> moduleOnSurfaceColor()
                    else -> secondary
                },
            )
        }
        if (stopAtGoal) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DurationValueField(
                    state = goalState,
                    label = stringResource(R.string.auto_read_goal_minutes),
                    enabled = enabled,
                    inputTransformation = inputTransformation,
                    onDone = onDone,
                    maxMinutes = AutoReadGoal.RANGE.last,
                    invalid = !goalValid,
                )
                if (goalMinutes == null || goalMinutes <= 60) {
                    Text(
                        text = stringResource(R.string.auto_read_unit_minutes),
                        style = valueStyle,
                        color = secondary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        } else {
            Text(
                text = stringResource(R.string.auto_read_scale_min) + " – " + stringResource(R.string.auto_read_scale_max),
                style = valueStyle,
                color = secondary,
            )
        }
    }
}

@Composable
private fun AutoReadFixedSlider(
    minutes: Int,
    goalMinutes: Int?,
    enabled: Boolean,
    onMinutesChange: (Int) -> Unit,
) {
    val fraction = AutoReadDurationScale.fractionFor(minutes)
    val goalFraction = goalMinutes?.let(AutoReadDurationScale::fractionFor)
    val keyPoints = remember(goalFraction) {
        if (goalFraction != null) listOf(goalFraction) else null
    }
    val onFractionChange: (Float) -> Unit = { next ->
        if (enabled) onMinutesChange(AutoReadDurationScale.sliderMinutes(minutes, next, goalMinutes))
    }
    if (!isModuleCouiStyle()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = fraction,
                onValueChange = onFractionChange,
                valueRange = 0f..1f,
                enabled = enabled,
                showKeyPoints = keyPoints != null,
                keyPoints = keyPoints,
                magnetThreshold = AutoReadDurationScale.GOAL_MAGNET_THRESHOLD,
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }
    CouiGoalMarkerOverlay(
        goalFraction = goalFraction,
        enabled = enabled,
    ) {
        ModuleSlider(
            value = fraction,
            onValueChange = onFractionChange,
            valueRange = 0f..1f,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AutoReadRangeSlider(
    minMinutes: Int,
    maxMinutes: Int,
    goalMinutes: Int?,
    enabled: Boolean,
    onRangeChange: (IntRange) -> Unit,
) {
    val startFraction = AutoReadDurationScale.fractionFor(minMinutes)
    val endFraction = AutoReadDurationScale.fractionFor(maxMinutes)
    val range = startFraction..endFraction
    val goalFraction = goalMinutes?.let(AutoReadDurationScale::fractionFor)
    val keyPoints = remember(goalFraction) {
        if (goalFraction != null) listOf(goalFraction) else null
    }
    val onFractionChange: (ClosedFloatingPointRange<Float>) -> Unit = { next ->
        if (enabled) onRangeChange(AutoReadDurationScale.sliderRange(minMinutes, maxMinutes, next, goalMinutes))
    }
    if (!isModuleCouiStyle()) {
        RangeSlider(
            value = range,
            onValueChange = onFractionChange,
            valueRange = 0f..1f,
            enabled = enabled,
            showKeyPoints = keyPoints != null,
            keyPoints = keyPoints,
            magnetThreshold = AutoReadDurationScale.GOAL_MAGNET_THRESHOLD,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    Box {
        CouiRangeSlider(
            startFraction = startFraction,
            endFraction = endFraction,
            goalFraction = goalFraction,
            enabled = enabled,
            onRangeChange = onFractionChange,
        )
        val minLabel = stringResource(R.string.field_min_read_duration)
        val maxLabel = stringResource(R.string.field_max_read_duration)
        Row(Modifier.matchParentSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().durationBoundSemantics(
                minLabel, minMinutes, AutoReadDurationScale.MIN_MINUTES..maxMinutes, enabled,
            ) { onRangeChange(it..maxMinutes) })
            Box(Modifier.weight(1f).fillMaxHeight().durationBoundSemantics(
                maxLabel, maxMinutes, minMinutes..AutoReadDurationScale.MAX_MINUTES, enabled,
            ) { onRangeChange(minMinutes..it) })
        }
    }
}

private fun Modifier.durationBoundSemantics(
    label: String,
    minutes: Int,
    allowed: IntRange,
    enabled: Boolean,
    onChange: (Int) -> Unit,
): Modifier = semantics {
    contentDescription = label
    progressBarRangeInfo = ProgressBarRangeInfo(minutes.toFloat(), allowed.first.toFloat()..allowed.last.toFloat())
    if (enabled && allowed.first < allowed.last) {
        setProgress { target ->
            if (!target.isFinite()) return@setProgress false
            val next = target.roundToInt().coerceIn(allowed)
            if (next != minutes) onChange(next)
            next != minutes
        }
    } else {
        disabled()
    }
}

@Composable
private fun CouiGoalMarkerOverlay(
    goalFraction: Float?,
    enabled: Boolean,
    slider: @Composable () -> Unit,
) {
    val dark = CouiTheme.isDark
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dotColor = if (enabled) CouiTheme.colorScheme.onSurface else CouiPageDefaults.themeColors(dark).disabled
    val haloColor = CouiTheme.colorScheme.surface
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        slider()
        if (goalFraction != null) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
            ) {
                val edge = CouiSliderEdge.toPx()
                val usable = (size.width - edge * 2f).coerceAtLeast(0f)
                val x = edge + usable * (if (rtl) 1f - goalFraction else goalFraction)
                val y = size.height / 2f
                drawCircle(color = haloColor.copy(alpha = 0.85f), radius = 4.5.dp.toPx(), center = Offset(x, y))
                drawCircle(color = dotColor, radius = 3.dp.toPx(), center = Offset(x, y))
            }
        }
    }
}

internal fun useLowerReadDurationThumb(
    range: ClosedFloatingPointRange<Float>,
    down: Float,
    target: Float,
    dragging: Boolean,
): Boolean = if (range.start == range.endInclusive) {
    target < (if (dragging) down else range.start)
} else {
    abs(down - range.start) <= abs(down - range.endInclusive)
}

@Composable
private fun CouiRangeSlider(
    startFraction: Float,
    endFraction: Float,
    goalFraction: Float?,
    enabled: Boolean,
    onRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiSliderDefaults.colors(CouiTheme.colorSchemeFor(dark).controlAccent, dark, enabled)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val currentRange by rememberUpdatedState(startFraction..endFraction)
    val currentOnChange by rememberUpdatedState(onRangeChange)
    val goalDotColor = if (enabled) colors.activeTick else colors.inactiveTick
    val outsideGoalColor = if (enabled) CouiTheme.colorScheme.onSurface.copy(alpha = 0.55f) else colors.inactiveTick
    val dragModifier = if (!enabled) Modifier else Modifier.pointerInput(isRtl) {
        val edge = CouiSliderEdge.toPx()
        awaitEachGesture {
            val down = awaitFirstDown()
            val usable = size.width - edge * 2f
            if (usable <= 0f) return@awaitEachGesture
            fun toFraction(x: Float): Float {
                val raw = (x - edge) / usable
                return if (isRtl) 1f - raw else raw
            }
            var change = down
            while (change.pressed) {
                change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (change.isConsumed) return@awaitEachGesture
                val deltaX = abs(change.position.x - down.position.x)
                val deltaY = abs(change.position.y - down.position.y)
                val slop = viewConfiguration.touchSlop
                if (deltaX >= slop && deltaX >= deltaY) break
                if (deltaY >= slop) return@awaitEachGesture
            }
            val dragging = change.pressed
            val position = change.position
            if (!dragging && (position.x !in 0f..size.width.toFloat() ||
                    position.y !in 0f..size.height.toFloat())) return@awaitEachGesture

            val pressed = toFraction(down.position.x)
            val target = toFraction(position.x)
            val initialRange = currentRange
            val lowerThumb = useLowerReadDurationThumb(initialRange, pressed, target, dragging)
            val thumb = if (lowerThumb) initialRange.start else initialRange.endInclusive
            val grabOffset = if (dragging && abs(pressed - thumb) * usable <= 12.dp.toPx()) pressed - thumb else 0f
            fun update(next: Float) {
                val range = currentRange
                val moved = (next - grabOffset).coerceIn(0f, 1f)
                val nextRange = if (lowerThumb) {
                    moved.coerceAtMost(range.endInclusive)..range.endInclusive
                } else {
                    range.start..moved.coerceAtLeast(range.start)
                }
                if (nextRange != range) currentOnChange(nextRange)
            }
            change.consume()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            update(target)
            if (dragging) {
                horizontalDrag(down.id) { drag ->
                    drag.consume()
                    update(toFraction(drag.position.x))
                }
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(dragModifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
        ) {
            val edge = CouiSliderEdge.toPx()
            val usable = (size.width - edge * 2f).coerceAtLeast(0f)
            val trackHeight = 20.dp.toPx()
            val radius = trackHeight / 2f
            val centerY = size.height / 2f
            val s = startFraction.coerceIn(0f, 1f)
            val e = endFraction.coerceIn(s, 1f)
            val startX = edge + usable * if (isRtl) 1f - s else s
            val endX = edge + usable * if (isRtl) 1f - e else e
            val leftX = minOf(startX, endX)
            val rightX = maxOf(startX, endX)

            drawRoundRect(
                color = colors.inactiveTrack,
                topLeft = Offset(edge - radius, centerY - radius),
                size = Size(usable + trackHeight, trackHeight),
                cornerRadius = CornerRadius(radius, radius),
            )
            drawRoundRect(
                color = colors.activeTrack,
                topLeft = Offset(leftX - radius, centerY - radius),
                size = Size((rightX - leftX) + trackHeight, trackHeight),
                cornerRadius = CornerRadius(radius, radius),
            )
            if (goalFraction != null) {
                val g = goalFraction.coerceIn(0f, 1f)
                val gx = edge + usable * if (isRtl) 1f - g else g
                val inside = g in s..e
                drawCircle(
                    color = if (inside) goalDotColor else outsideGoalColor,
                    radius = 3.dp.toPx(),
                    center = Offset(gx, centerY),
                )
            }
            val thumbRadius = 6.dp.toPx()
            if (enabled) {
                val shadowColor = colors.thumbShadow
                drawCircle(shadowColor, thumbRadius + 1.dp.toPx(), Offset(startX, centerY + 1.dp.toPx()))
                drawCircle(shadowColor, thumbRadius + 1.dp.toPx(), Offset(endX, centerY + 1.dp.toPx()))
            }
            drawCircle(color = colors.thumb, radius = thumbRadius, center = Offset(startX, centerY))
            drawCircle(color = colors.thumb, radius = thumbRadius, center = Offset(endX, centerY))
        }
    }
}

@Composable
private fun AutoReadBooksField(
    booksState: TextFieldState,
    invalidLine: Int?,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
) {
    val coui = isModuleCouiStyle()
    val haptic = LocalHapticFeedback.current
    val empty = booksState.text.isEmpty()
    val clearAction: (@Composable () -> Unit)? = if (empty) null else {
        {
            if (coui) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = enabled, role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            booksState.setTextAndPlaceCursorAtEnd("")
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    CouiIcon(
                        imageVector = CouiIcons.Outlined.Close,
                        contentDescription = stringResource(R.string.auto_read_books_clear),
                        tint = if (enabled) moduleSecondaryTextColor() else moduleDisabledTextColor(),
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                IconButton(
                    enabled = enabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        booksState.setTextAndPlaceCursorAtEnd("")
                    },
                ) {
                    Icon(
                        painter = rememberSymbolPainter(ModuleActionIcon.Close.symbol),
                        contentDescription = stringResource(R.string.auto_read_books_clear),
                        tint = moduleSecondaryTextColor(),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
    ModuleDialogTextField(
        state = booksState,
        label = stringResource(R.string.auto_read_books_custom_input_label),
        couiTitle = stringResource(R.string.field_books),
        useLabelAsPlaceholder = true,
        enabled = enabled,
        inputTransformation = inputTransformation,
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 3),
        modifier = Modifier.fillMaxWidth(),
        trailingIcon = clearAction,
    )
    if (empty || invalidLine != null) {
        Text(
            text = if (invalidLine != null) stringResource(R.string.auto_read_books_error_line, invalidLine)
                else stringResource(R.string.auto_read_books_custom_empty_note),
            style = moduleFieldHintTextStyle(),
            color = if (invalidLine != null) moduleDangerColor() else moduleSecondaryTextColor(),
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
