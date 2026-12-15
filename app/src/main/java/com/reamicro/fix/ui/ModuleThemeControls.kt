package com.reamicro.fix.ui

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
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
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import kotlin.math.roundToInt

internal fun LazyListScope.themeInteractionPreferences(
    settings: ModuleStyleSettings,
    supported: Boolean,
    onUpdate: (ModuleStyleSettings) -> Unit,
) {
    modulePreferenceGroup("themeInteraction") {
        if (supported) row("squircle") {
            SwitchPreference(
                title = stringResource(R.string.pref_squircle_title),
                checked = settings.squircleEnabled,
                onCheckedChange = { onUpdate(settings.copy(squircleEnabled = it)) },
            )
        }
        row("scrollEndHaptic") {
            SwitchPreference(
                title = stringResource(R.string.pref_scroll_haptic_title),
                checked = settings.scrollEndHaptic,
                onCheckedChange = { onUpdate(settings.copy(scrollEndHaptic = it)) },
            )
        }
        row("pageUserScroll") {
            SwitchPreference(
                title = stringResource(R.string.pref_page_scroll_title),
                enabled = settings.showNavigation,
                summary = if (settings.showNavigation) null else stringResource(R.string.pref_tab_access_summary),
                checked = settings.pageUserScroll,
                onCheckedChange = { onUpdate(settings.copy(pageUserScroll = it)) },
            )
        }
        if (settings.pageUserScroll) row("pagerMode") {
            ModuleDropdownPreference(
                title = stringResource(R.string.pref_pager_gesture_title),
                items = listOf(stringResource(R.string.pager_gesture_default), stringResource(R.string.pager_gesture_cross)),
                selectedIndex = settings.pagerMode.ordinal,
                onSelectedIndexChange = { onUpdate(settings.copy(pagerMode = PagerInterceptionMode.entries[it])) },
            )
        }
        row("density") {
            ThemeScalePreference(settings.densityPercent) { onUpdate(settings.copy(densityPercent = it)) }
        }
    }
}

internal fun LazyListScope.themeNavigationPreferences(
    settings: ModuleStyleSettings,
    predictiveBack: Boolean,
    swipeBack: Boolean,
    onUpdate: (ModuleStyleSettings) -> Unit,
    onPredictiveBackChange: (Boolean) -> Unit,
    onSwipeBackChange: (Boolean) -> Unit,
) {
    modulePreferenceGroup("themeNavigation") {
        row("transitionStyle") {
            ModuleDropdownPreference(
                title = stringResource(R.string.pref_transition_style),
                items = listOf("Miuix", "AOSP", stringResource(R.string.transition_expansion)),
                selectedIndex = settings.transitionStyle.ordinal,
                onSelectedIndexChange = { onUpdate(settings.copy(transitionStyle = ModuleTransitionStyle.entries[it])) },
            )
        }
        row("cornerClip") {
            SwitchPreference(
                title = stringResource(R.string.pref_corner_clip_title),
                checked = settings.cornerClip,
                onCheckedChange = { onUpdate(settings.copy(cornerClip = it)) },
            )
        }
        row("dim") {
            SwitchPreference(
                title = stringResource(R.string.pref_transition_dim_title),
                checked = settings.dimBehind,
                onCheckedChange = { onUpdate(settings.copy(dimBehind = it)) },
            )
        }
        row("blockInput") {
            SwitchPreference(
                title = stringResource(R.string.pref_transition_input_title),
                checked = settings.blockInputDuringTransition,
                onCheckedChange = { onUpdate(settings.copy(blockInputDuringTransition = it)) },
            )
        }
        row("swipeBack") {
            SwitchPreference(
                title = stringResource(R.string.pref_swipe_back_title),
                checked = swipeBack,
                onCheckedChange = onSwipeBackChange,
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) row("predictiveBack") {
            SwitchPreference(
                title = stringResource(R.string.pref_predictive_back_title),
                checked = predictiveBack,
                onCheckedChange = onPredictiveBackChange,
            )
        }
    }
}

@Composable
internal fun ThemeScalePreference(percent: Int, onChange: (Int) -> Unit) {
    var draft by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    var show by rememberSaveable { mutableStateOf(false) }
    var pendingPercent by remember { mutableStateOf<Int?>(null) }
    val field = rememberTextFieldState()
    val label = stringResource(R.string.pref_scale_title)
    val valueLabel = stringResource(R.string.scale_percent, draft.roundToInt())
    ModuleArrowPreference(
        title = label,
        endActions = {
            ModuleRowValueText(text = valueLabel)
        },
        holdDownState = show,
        onClick = {
            field.setTextAndPlaceCursorAtEnd(percent.toString())
            show = true
        },
        bottomAction = {
            ModuleSlider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = { onChange(draft.roundToInt().coerceIn(80, 110)) },
                valueRange = 80f..110f,
                keyPoints = listOf(80f, 90f, 100f, 110f),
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
        if (!valid) {
            if (isModuleCouiStyle()) {
                CouiText(
                    text = stringResource(R.string.pref_scale_range),
                    kind = CouiTextKind.ItemSummary,
                    color = CouiDialogDefaults.colors(CouiTheme.isDark).destructive,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                Text(
                    stringResource(R.string.pref_scale_range),
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
