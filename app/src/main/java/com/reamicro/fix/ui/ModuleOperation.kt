package com.reamicro.fix.ui

import kotlinx.coroutines.CancellationException

/** Always release the caller's busy state, including failure and lifecycle cancellation. */
internal suspend fun <T> runModuleOperation(
    work: suspend () -> T,
    onSuccess: (T) -> Unit,
    onFailure: (Exception) -> Unit,
    onFinish: () -> Unit = {},
) {
    try {
        val value = try {
            work()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            onFailure(error)
            return
        }
        onSuccess(value)
    } finally {
        onFinish()
    }
}
