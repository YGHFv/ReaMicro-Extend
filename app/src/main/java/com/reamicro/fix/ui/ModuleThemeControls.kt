package com.reamicro.fix.ui

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.reamicro.fix.R
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import kotlin.math.roundToInt

@Composable
internal fun ThemeInteractionCard(
    settings: ModuleStyleSettings,
    supported: Boolean,
    onUpdate: (ModuleStyleSettings) -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
        SwitchPreference(
            title = stringResource(R.string.pref_squircle_title),
            checked = settings.squircleEnabled,
            enabled = supported,
            onCheckedChange = { onUpdate(settings.copy(squircleEnabled = it)) },
        )
        SwitchPreference(
            title = stringResource(R.string.pref_scroll_haptic_title),
            checked = settings.scrollEndHaptic,
            onCheckedChange = { onUpdate(settings.copy(scrollEndHaptic = it)) },
        )
        SwitchPreference(
            title = stringResource(R.string.pref_page_scroll_title),
            checked = settings.pageUserScroll,
            onCheckedChange = { onUpdate(settings.copy(pageUserScroll = it)) },
        )
        ModuleDropdownPreference(
            title = stringResource(R.string.pref_pager_gesture_title),
            enabled = settings.pageUserScroll,
            items = listOf(stringResource(R.string.pager_gesture_default), stringResource(R.string.pager_gesture_cross)),
            selectedIndex = settings.pagerMode.ordinal,
            onSelectedIndexChange = { onUpdate(settings.copy(pagerMode = PagerInterceptionMode.entries[it])) },
        )
        ThemeScalePreference(settings.densityPercent) { onUpdate(settings.copy(densityPercent = it)) }
    }
}

@Composable
internal fun ThemeNavigationCard(
    settings: ModuleStyleSettings,
    predictiveBack: Boolean,
    swipeBack: Boolean,
    onUpdate: (ModuleStyleSettings) -> Unit,
    onPredictiveBackChange: (Boolean) -> Unit,
    onSwipeBackChange: (Boolean) -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
        ModuleDropdownPreference(
            title = stringResource(R.string.pref_transition_style),
            items = listOf("Miuix", "AOSP", stringResource(R.string.transition_expansion)),
            selectedIndex = settings.transitionStyle.ordinal,
            onSelectedIndexChange = { onUpdate(settings.copy(transitionStyle = ModuleTransitionStyle.entries[it])) },
        )
        SwitchPreference(
            title = stringResource(R.string.pref_corner_clip_title),
            checked = settings.cornerClip,
            onCheckedChange = { onUpdate(settings.copy(cornerClip = it)) },
        )
        SwitchPreference(
            title = stringResource(R.string.pref_transition_dim_title),
            checked = settings.dimBehind,
            onCheckedChange = { onUpdate(settings.copy(dimBehind = it)) },
        )
        SwitchPreference(
            title = stringResource(R.string.pref_transition_input_title),
            checked = settings.blockInputDuringTransition,
            onCheckedChange = { onUpdate(settings.copy(blockInputDuringTransition = it)) },
        )
        SwitchPreference(
            title = stringResource(R.string.pref_swipe_back_title),
            checked = swipeBack,
            onCheckedChange = onSwipeBackChange,
        )
        SwitchPreference(
            title = stringResource(R.string.pref_predictive_back_title),
            enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            checked = predictiveBack,
            onCheckedChange = onPredictiveBackChange,
        )
    }
}

@Composable
private fun ThemeScalePreference(percent: Int, onChange: (Int) -> Unit) {
    var draft by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    var show by rememberSaveable { mutableStateOf(false) }
    var pendingPercent by remember { mutableStateOf<Int?>(null) }
    val field = rememberTextFieldState()
    val label = stringResource(R.string.pref_scale_title)
    val valueLabel = stringResource(R.string.scale_percent, draft.roundToInt())
    ArrowPreference(
        title = label,
        endActions = {
            Text(
                valueLabel,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        },
        holdDownState = show,
        onClick = {
            field.setTextAndPlaceCursorAtEnd(percent.toString())
            show = true
        },
        bottomAction = {
            Slider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = { onChange(draft.roundToInt().coerceIn(80, 110)) },
                valueRange = 80f..110f,
                showKeyPoints = true,
                keyPoints = listOf(80f, 90f, 100f, 110f),
                magnetThreshold = 0.01f,
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = label
                    stateDescription = valueLabel
                },
            )
        },
    )
    val entered = field.text.toString().toIntOrNull()
    val valid = entered != null && entered in 80..110
    AppWindowDialog(
        show = show,
        title = label,
        onClose = { show = false },
        primaryLabel = stringResource(R.string.action_done),
        primaryEnabled = valid,
        onPrimary = { if (valid) { pendingPercent = entered; show = false } },
        onDismissFinished = {
            // Compose recreates a Dialog when density changes. Apply after its exit so a new,
            // already-hidden host cannot be left covering the page and consuming input.
            pendingPercent?.let(onChange)
            pendingPercent = null
        },
    ) {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(show) {
            if (show) { focus.requestFocus(); keyboard?.show() }
        }
        ModuleDialogTextField(
            state = field,
            label = stringResource(R.string.pref_scale_range),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            inputTransformation = InputTransformation {
                if (length > 3 || !asCharSequence().all { it in '0'..'9' }) revertAllChanges()
            },
        )
        if (!valid) Text(stringResource(R.string.pref_scale_range), color = MiuixTheme.colorScheme.error,
            modifier = Modifier.padding(top = 8.dp))
    }
}
