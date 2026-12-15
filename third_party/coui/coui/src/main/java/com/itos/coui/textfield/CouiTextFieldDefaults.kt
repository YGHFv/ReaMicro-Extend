package com.itos.coui.textfield

import android.graphics.Typeface
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.couiLineSpacing
import com.itos.coui.text.couiTextStyle
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt

/**
 * 带焦点下划线输入框的配色角色。
 * 省略颜色覆盖时由 [CouiTextFieldDefaults.underlinedColors] 按当前主题解析；
 * 需要单独调整强调线、占位提示或错误计数颜色时可在返回值上 `copy`。
 */
@Immutable
data class CouiUnderlinedTextFieldColors(
    /** 启用时的输入正文。 */
    val text: Color,
    /** 启用时的占位提示。 */
    val placeholder: Color,
    /** 光标。 */
    val cursor: Color,
    /** 禁用时的正文、占位提示与计数。 */
    val disabled: Color,
    /** 未聚焦时的底部基线。 */
    val indicator: Color,
    /** 聚焦时从起始侧展开的底部强调线。 */
    val focusedIndicator: Color,
    /** 尾部清除按钮的圆形底色。 */
    val clearIcon: Color,
    /** 正常状态的计数文案。 */
    val counter: Color,
    /** 错误态（`counterIsError = true`）的计数文案。 */
    val errorCounter: Color,
)

/** 下划线输入框的留白、排版和配色。 */
object CouiTextFieldDefaults {
    /** 下划线输入框默认内边距；水平对齐分组卡片行边距（16dp），垂直对齐原厂 COUIInputView 无标题留白（15dp）。 */
    val underlinedContentPadding = PaddingValues(
        horizontal = CouiPageDefaults.rowPadding,
        vertical = 15.dp,
    )

    /** 带顶部小标题时的默认内边距；水平对齐分组卡片行边距（16dp），垂直对齐原厂 COUIInputPreference（上 10dp、下 11dp）。 */
    val titledContentPadding = PaddingValues(
        start = CouiPageDefaults.rowPadding,
        top = 10.dp,
        end = CouiPageDefaults.rowPadding,
        bottom = 11.dp,
    )

    internal val titleBottomSpacing = 4.dp

    /** [UnderlinedTextField] 的默认主题配色；底部基线随主题 `outlineVariant` 变化，占位与计数对齐原厂 `couiColorHintNeutral`。 */
    @Composable
    fun underlinedColors(dark: Boolean = CouiTheme.isDark): CouiUnderlinedTextFieldColors {
        val theme = CouiTheme.colorSchemeFor(dark)
        val hint = theme.onSurface.copy(alpha = if (dark) 0x4D / 255f else 0x42 / 255f)
        return CouiUnderlinedTextFieldColors(
            text = theme.onSurface,
            placeholder = hint,
            cursor = theme.accent,
            disabled = theme.onSurface.copy(alpha = .3f),
            indicator = theme.outlineVariant,
            focusedIndicator = theme.accent,
            clearIcon = theme.onSurfaceVariant,
            counter = hint,
            errorCounter = if (dark) Color(0xFFFF6C61) else Color(0xFFDB382C),
        )
    }

    /** 原厂 `Widget.COUI.Input`（`couiTextBodyL`）的 15sp 输入排版。 */
    @Composable
    internal fun inputTextStyle(): TextStyle = resolveTextStyle(
        sizeSp = 15f,
        weight = 400,
        fallbackFamily = "sans-serif",
        lineSpacingKind = CouiTextKind.Search,
    )

    /**
     * 顶部小标题排版：16sp、中等字重（500）、列表主文字行距，字体族跟随当前主题（对应原厂 COUIInputTitleStyle）。
     */
    @Composable
    fun titleStyle(): TextStyle = resolveTextStyle(
        sizeSp = 16f,
        weight = 500,
        fallbackFamily = "sans-serif-medium",
        lineSpacingKind = CouiTextKind.ItemTitle,
    )

    @Composable
    private fun resolveTextStyle(
        sizeSp: Float,
        weight: Int,
        fallbackFamily: String,
        lineSpacingKind: CouiTextKind,
    ): TextStyle {
        val configuration = LocalConfiguration.current
        val density = LocalDensity.current
        val family = CouiTheme.typography.body.fontFamily
        val fontWeight = FontWeight(weight)
        val themedTypeface = family?.let {
            LocalFontFamilyResolver.current.resolve(
                fontFamily = it,
                fontWeight = fontWeight,
                fontSynthesis = FontSynthesis.None,
            ).value as? Typeface
        }
        return remember(configuration, density, family, themedTypeface, sizeSp, weight, fallbackFamily, lineSpacingKind) {
            val typeface = themedTypeface ?: Typeface.create(
                Typeface.create(fallbackFamily, Typeface.NORMAL),
                weight,
                false,
            )
            val pixels = with(density) { sizeSp.sp.toPx().roundToInt().toFloat() }
            couiTextStyle(
                typeface, weight, pixels, couiLineSpacing(lineSpacingKind),
                includeFontPadding = true, density = density,
            ).copy(fontFamily = family ?: FontFamily.SansSerif)
        }
    }
}
