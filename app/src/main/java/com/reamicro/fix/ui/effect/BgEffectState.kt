// Adapted from KernelSU manager (GPL-3.0); see assets/licenses/KernelSU-effect-LICENSE.txt.

package com.reamicro.fix.ui.effect

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Own the prepared material and its clock independently of a retained pager page. */
@Stable
internal class BgEffectState {
    var painter by mutableStateOf<BgEffectPainter?>(null)
    val colorStage = Animatable(0f)
    var animationTimeSeconds = 0f
}

/** Prepare the About background while its pager page is still off-screen. */
@Composable
internal fun PrepareBgEffect(state: BgEffectState, enabled: Boolean) {
    LaunchedEffect(state, enabled) {
        if (!enabled || state.painter != null) return@LaunchedEffect
        state.painter = withContext(Dispatchers.Default) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                null
            } else {
                runCatching { BgEffectPainter() }.getOrNull()
            }
        }
    }
}
