package com.reamicro.fix.ui

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.textfield.UnderlinedTextField as CouiUnderlinedTextField
import top.yukonga.miuix.kmp.glass.GlassTextField

/** Upstream dialogs always use [GlassTextField]; it stays opaque when no backdrop is sampled. */
@Composable
internal fun ModuleDialogTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    useLabelAsPlaceholder: Boolean = false,
    couiTitle: String? = if (useLabelAsPlaceholder) null else label,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    if (isModuleCouiStyle()) {
        val (minLines, maxLines) = when (lineLimits) {
            TextFieldLineLimits.SingleLine -> 1 to 1
            is TextFieldLineLimits.MultiLine -> lineLimits.minHeightInLines to lineLimits.maxHeightInLines
            else -> 1 to 4
        }
        CouiUnderlinedTextField(
            modifier = modifier.defaultMinSize(minHeight = CouiPageDefaults.rowMinHeight),
            contentPadding = CouiDialogRowPadding,
            state = state,
            enabled = enabled,
            clearable = trailingIcon == null,
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            inputTransformation = inputTransformation,
            title = couiTitle,
            placeholder = label,
            trailing = trailingIcon,
        )
        return
    }
    GlassTextField(
        state = state,
        label = label,
        useLabelAsPlaceholder = useLabelAsPlaceholder,
        modifier = modifier,
        enabled = enabled,
        lineLimits = lineLimits,
        inputTransformation = inputTransformation,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        trailingIcon = trailingIcon,
    )
}
