package top.yukonga.scripta.editor.find

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import top.yukonga.scripta.editor.EditorColors
import top.yukonga.scripta.editor.editorNoFontPaddingStyle

private val BAR_CHIP_SHAPE = RoundedCornerShape(4.dp)
private val LINE_KEYBOARD = KeyboardOptions(imeAction = ImeAction.Search, keyboardType = KeyboardType.Number)

private object DigitsOnly : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        for (i in length - 1 downTo 0) {
            if (!charAt(i).isDigit()) delete(i, i + 1)
        }
    }
}

@Composable
internal fun LineNumberField(
    state: TextFieldState,
    colors: EditorColors,
    controlTextStyle: TextStyle,
    modifier: Modifier = Modifier,
    onImeSearch: () -> Unit,
) {
    val inputStyle = remember(controlTextStyle, colors.foreground) {
        controlTextStyle.copy(
            color = colors.foreground,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            platformStyle = editorNoFontPaddingStyle(),
        )
    }
    val placeholderStyle = remember(inputStyle, colors.symbolBarForeground) {
        inputStyle.copy(color = colors.symbolBarForeground.copy(alpha = .45f))
    }
    BasicTextField(
        state = state,
        modifier = modifier
            .widthIn(min = 72.dp)
            .clip(BAR_CHIP_SHAPE)
            .background(colors.background.copy(alpha = 0.6f)),
        textStyle = inputStyle,
        cursorBrush = SolidColor(colors.cursor),
        lineLimits = TextFieldLineLimits.SingleLine,
        inputTransformation = DigitsOnly,
        keyboardOptions = LINE_KEYBOARD,
        onKeyboardAction = { onImeSearch() },
        decorator = { innerTextField ->
            Box(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) BasicText("跳转到行", style = placeholderStyle)
                innerTextField()
            }
        },
    )
}

@Composable
internal fun ActionChip(label: String, colors: EditorColors, controlTextStyle: TextStyle, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val textStyle = remember(controlTextStyle, colors.symbolBarForeground) {
        controlTextStyle.copy(color = colors.symbolBarForeground)
    }
    Box(
        Modifier
            .clip(BAR_CHIP_SHAPE)
            .drawBehind { if (pressed) drawRect(colors.symbolBarPressed) }
            .pointerInput(label) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() },
                )
            }
            .defaultMinSize(minWidth = 28.dp, minHeight = 28.dp)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = label, style = textStyle)
    }
}
