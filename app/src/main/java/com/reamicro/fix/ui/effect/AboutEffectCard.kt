package com.reamicro.fix.ui.effect

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reamicro.fix.ui.ModuleCard
import com.reamicro.fix.ui.isModuleCouiStyle
import com.reamicro.fix.ui.moduleOnSurfaceColor
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard

internal val LocalAboutBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

@Composable
internal fun AboutEffectBrandText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 35.sp,
    fontWeight: FontWeight? = FontWeight.Bold,
    textAlign: TextAlign? = TextAlign.Center,
) {
    val backdrop = LocalAboutBackdrop.current
    if (backdrop == null || isModuleCouiStyle()) {
        Text(
            text = text,
            modifier = modifier,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textAlign = textAlign,
            color = moduleOnSurfaceColor(),
        )
    } else {
        // Keep the blurred title in its own node subtree, matching AboutEffectLogo, so toggling
        // blur back on does not reuse the previous Text node's cached layer or stale coordinates.
        key(backdrop) {
            Box(modifier = modifier) {
                Text(
                    text = text,
                    modifier = aboutBrandTexture(blurRadius = 100f, cornerRadius = 16.dp),
                    fontSize = fontSize,
                    fontWeight = fontWeight,
                    textAlign = textAlign,
                    color = Color.White,
                )
            }
        }
    }
}

/** Uses [ModuleCard] under COUI style and upstream [GlassCard] under Miuix. */
@Composable
internal fun AboutEffectCard(
    modifier: Modifier = Modifier,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (isModuleCouiStyle()) {
        ModuleCard(modifier = modifier, insideMargin = insideMargin, content = content)
    } else {
        GlassCard(modifier = modifier, insideMargin = insideMargin, content = content)
    }
}
