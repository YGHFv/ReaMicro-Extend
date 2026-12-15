package com.itos.coui.icons

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import com.itos.coui.theme.CouiTheme

@Composable
internal fun couiIconResource(id: Int): ImageVector {
    val configuredContext = couiIconContext()
    return remember(configuredContext, id) {
        ImageVector.vectorResource(configuredContext.theme, configuredContext.resources, id)
    }
}

@Composable
private fun couiIconContext(): Context {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val dark = CouiTheme.isDark
    return remember(context, configuration, dark) {
        val iconConfiguration = Configuration(configuration)
        iconConfiguration.uiMode = (iconConfiguration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        context.createConfigurationContext(iconConfiguration)
    }
}
