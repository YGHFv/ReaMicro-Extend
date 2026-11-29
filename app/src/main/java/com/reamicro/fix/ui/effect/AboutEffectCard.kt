package com.reamicro.fix.ui.effect

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.reamicro.fix.ui.LocalModuleThemeConfig
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalAboutBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

@Composable
internal fun AboutEffectCard(
    modifier: Modifier = Modifier,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val config = LocalModuleThemeConfig.current
    if (config.glassComponents) {
        GlassCard(modifier = modifier, insideMargin = insideMargin, content = content)
        return
    }
    Card(
        modifier = modifier,
        cornerRadius = 16.dp,
        insideMargin = insideMargin,
        colors = CardDefaults.defaultColors(
            color = MiuixTheme.colorScheme.surfaceContainer,
        ),
        content = content,
    )
}
