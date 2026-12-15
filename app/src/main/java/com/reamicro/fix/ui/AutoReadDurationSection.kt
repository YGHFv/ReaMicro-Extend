package com.reamicro.fix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.LocalTaskBook
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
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

    fun sliderRange(min: Int, max: Int, next: ClosedFloatingPointRange<Float>): IntRange {
        val startMoved = abs(next.start - fractionFor(min)) > 1e-4f
        val endMoved = abs(next.endInclusive - fractionFor(max)) > 1e-4f
        // A precise value typed directly can be between two slider steps.
        val lower = if (startMoved) minutesFor(next.start) else min
        val upper = if (endMoved) minutesFor(next.endInclusive) else max
        return if (startMoved) lower.coerceAtMost(upper)..upper else lower..upper.coerceAtLeast(lower)
    }
}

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
) {
    val parsedBooks by derivedStateOf { parseAutoReadBooks(booksState.text.toString()) }
    val fixedMinutes: Int? get() = validateFixedDurationInput(fixedState.text.toString())
    val minMinutes: Int? get() = validateFixedDurationInput(minState.text.toString())
    val maxMinutes: Int? get() = validateFixedDurationInput(maxState.text.toString())

    fun validDuration(randomRead: Boolean): Boolean = if (randomRead) {
        validateRandomDurationRange(minState.text.toString(), maxState.text.toString()) != null
    } else {
        fixedMinutes != null
    }
}

@Composable
internal fun AutoReadTaskEditor(
    randomRead: Boolean,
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
            fallbackFixedMinutes = fallbackFixedMinutes,
            drafts = drafts,
            enabled = enabled,
            inputTransformation = inputTransformation,
            onRandomChange = onRandomChange,
        )
        if (coui) Spacer(Modifier.height(CouiTaskFieldSpacing))
        TaskTimePicker(
            label = stringResource(R.string.field_time),
            value = timeOfDay,
            enabled = enabled,
            onValueChange = onTimeChange,
            minMinutes = if (randomRead) 0 else drafts.fixedMinutes ?: 0,
            showBottomDivider = coui,
        )
        if (coui) Spacer(Modifier.height(CouiTaskFieldSpacing))
        AutoReadBooksField(drafts.booksState, drafts.parsedBooks.firstInvalidLine, enabled, inputTransformation)
    }
}

@Composable
private fun AutoReadDurationSectionBody(
    randomRead: Boolean,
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
            Column(Modifier.fillMaxWidth()) {
                AutoReadBoundRow(
                    label = stringResource(R.string.field_min_read_duration),
                    minutes = safeMin,
                    enabled = enabled,
                ) { next ->
                    drafts.minState.setTextAndPlaceCursorAtEnd(next.toString())
                    if (next > safeMax) drafts.maxState.setTextAndPlaceCursorAtEnd(next.toString())
                }
                AutoReadBoundRow(
                    label = stringResource(R.string.field_max_read_duration),
                    minutes = safeMax,
                    enabled = enabled,
                    modifier = Modifier.padding(top = 4.dp),
                ) { next ->
                    drafts.maxState.setTextAndPlaceCursorAtEnd(next.toString())
                    if (next < safeMin) drafts.minState.setTextAndPlaceCursorAtEnd(next.toString())
                }
            }
        } else {
            val fraction = AutoReadDurationScale.fractionFor(effectiveFixed)
            ModuleSlider(
                value = fraction,
                onValueChange = { nextFraction ->
                    if (!enabled) return@ModuleSlider
                    val nextMinutes = AutoReadDurationScale.minutesFor(nextFraction)
                    if (fixedRaw != nextMinutes) {
                        drafts.fixedState.setTextAndPlaceCursorAtEnd(nextMinutes.toString())
                    }
                },
                valueRange = 0f..1f,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    AutoReadScaleCaption()

    val valid = drafts.validDuration(randomRead)
    val hint = when {
        randomRead && !valid -> R.string.error_read_duration_range
        !valid -> R.string.error_fixed_read_duration
        randomRead -> R.string.auto_read_random_short_hint
        else -> R.string.auto_read_fixed_short_hint
    }
    Text(
        text = stringResource(hint),
        style = moduleFieldHintTextStyle(),
        color = if (valid) moduleSecondaryTextColor() else moduleDangerColor(),
        modifier = Modifier.padding(top = 6.dp, bottom = if (isModuleCouiStyle()) 0.dp else 2.dp),
    )
}

/** One bound of the random range: caption, live minute value, and a full-scale slider. */
@Composable
private fun AutoReadBoundRow(
    label: String,
    minutes: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onValueChange: (Int) -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = moduleFieldHintTextStyle(),
                color = if (enabled) moduleSecondaryTextColor() else moduleDisabledTextColor(),
            )
            Text(
                text = stringResource(R.string.auto_read_bound_value, minutes),
                style = moduleFieldValueTextStyle(),
                color = if (enabled) moduleAccentColor() else moduleDisabledTextColor(),
            )
        }
        AutoReadBoundSlider(
            value = minutes,
            enabled = enabled,
            onValueChange = onValueChange,
        )
    }
}

/** Scale endpoints under the slider so the piecewise 1–720 mapping is legible. */
@Composable
private fun AutoReadScaleCaption() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.auto_read_scale_min),
            style = moduleFootnoteTextStyle(),
            color = moduleSecondaryTextColor(),
        )
        Text(
            text = stringResource(R.string.auto_read_scale_max),
            style = moduleFootnoteTextStyle(),
            color = moduleSecondaryTextColor(),
        )
    }
}

@Composable
private fun AutoReadDurationReadout(
    randomRead: Boolean,
    drafts: AutoReadEditorDrafts,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
    onDone: () -> Unit,
) {
    val secondary = if (enabled) moduleSecondaryTextColor() else moduleDisabledTextColor()
    Text(
        text = stringResource(
            if (randomRead) R.string.auto_read_readout_random else R.string.auto_read_readout_fixed,
        ),
        style = moduleFieldHintTextStyle(),
        color = secondary,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        textAlign = TextAlign.Center,
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DurationNumber(
            state = if (randomRead) drafts.minState else drafts.fixedState,
            label = stringResource(if (randomRead) R.string.field_min_read_duration else R.string.field_fixed_read_duration),
            enabled = enabled,
            inputTransformation = inputTransformation,
            onDone = if (randomRead) null else onDone,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (randomRead) {
            Text(
                text = "–",
                style = if (isModuleCouiStyle()) rememberCouiTextStyle(CouiTextKind.TopBar)
                    else MiuixTheme.textStyles.title3,
                color = secondary,
            )
            DurationNumber(
                state = drafts.maxState,
                label = stringResource(R.string.field_max_read_duration),
                enabled = enabled,
                inputTransformation = inputTransformation,
                onDone = onDone,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Text(
            text = stringResource(R.string.auto_read_unit_per_book),
            style = moduleFieldHintTextStyle(),
            color = secondary,
            maxLines = 1,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/** A single bound slider for random mode; COUI gets its native slider, Miuix keeps RangeSlider-free fallback. */
@Composable
private fun AutoReadBoundSlider(
    value: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onValueChange: (Int) -> Unit,
) {
    val fraction = AutoReadDurationScale.fractionFor(value)
    ModuleSlider(
        value = fraction,
        onValueChange = { next ->
            if (!enabled) return@ModuleSlider
            val nextMinutes = AutoReadDurationScale.minutesFor(next)
            if (nextMinutes != value) onValueChange(nextMinutes)
        },
        valueRange = 0f..1f,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun DurationNumber(
    state: TextFieldState,
    label: String,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
    onDone: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = moduleAccentColor()
    // A compact readout, not a hero title: keep it below the dialog title scale on both styles.
    val baseNumberStyle = if (isModuleCouiStyle()) {
        rememberCouiTextStyle(CouiTextKind.TopBar)
    } else {
        MiuixTheme.textStyles.title3
    }
    val numberStyle = baseNumberStyle.copy(
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
        textAlign = TextAlign.Center,
        color = if (enabled) accent else moduleDisabledTextColor(),
    )
    // Reserve three digits so editing either bound keeps the other bound in place.
    val width = with(LocalDensity.current) { numberStyle.fontSize.toDp() * 2.4f }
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
            if (onDone == null) performDefaultAction() else onDone()
        },
        modifier = modifier
            .width(width)
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                if (focused || state.text.isEmpty()) {
                    val y = size.height - 1.dp.toPx()
                    drawLine(accent, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                }
            }
            .padding(vertical = 5.dp),
    )
}

@Composable
private fun AutoReadBooksField(
    booksState: TextFieldState,
    invalidLine: Int?,
    enabled: Boolean,
    inputTransformation: InputTransformation?,
) {
    val haptic = LocalHapticFeedback.current
    val empty = booksState.text.isEmpty()
    ModuleDialogTextField(
        state = booksState,
        label = stringResource(R.string.auto_read_books_custom_input_label),
        useLabelAsPlaceholder = true,
        enabled = enabled,
        inputTransformation = inputTransformation,
        lineLimits = TextFieldLineLimits.MultiLine(),
        modifier = Modifier.fillMaxWidth(),
        trailingIcon = if (empty) null else {
            {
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
        },
    )
    if (empty || invalidLine != null) {
        Text(
            text = if (invalidLine != null) stringResource(R.string.auto_read_books_error_line, invalidLine)
                else stringResource(R.string.auto_read_books_custom_empty_note),
            style = moduleFieldHintTextStyle(),
            color = if (invalidLine != null) moduleDangerColor() else moduleSecondaryTextColor(),
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
