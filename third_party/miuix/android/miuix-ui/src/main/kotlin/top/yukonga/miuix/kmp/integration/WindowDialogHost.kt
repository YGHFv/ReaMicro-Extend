// Copyright 2026, ReaMicro Extend contributors
// SPDX-License-Identifier: Apache-2.0

package top.yukonga.miuix.kmp.integration

import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.window.WindowComponentHost

/** Supply the focused window; upstream owns its input and inset handling. */
@Composable
fun WindowDialogHost(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    WindowComponentHost(onDismissRequest, content)
}
