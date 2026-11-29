package com.reamicro.fix.ui

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A process-owned queue: closing a screen cancels its observer, not a requested icon change. */
internal class LauncherIconWriter(
    private val controller: LauncherIconController,
    private val scope: CoroutineScope,
    private val quietPeriodMillis: Long = 120,
) {
    private val mutex = Mutex()
    private val version = AtomicLong()
    private var pending: Deferred<LauncherIconResult?>? = null

    @Synchronized
    fun restore(): Deferred<LauncherIconResult?> =
        pending?.takeIf { it.isActive } ?: enqueue(null)

    @Synchronized
    fun setChoice(choice: LauncherIconChoice): Deferred<LauncherIconResult?> = enqueue(choice)

    private fun enqueue(choice: LauncherIconChoice?): Deferred<LauncherIconResult?> {
        val requested = version.incrementAndGet()
        return scope.async {
            if (choice != null) delay(quietPeriodMillis)
            mutex.withLock {
                if (version.get() != requested) return@withLock null
                val result = if (choice == null) controller.restore() else controller.setChoice(choice)
                result.takeIf { version.get() == requested }
            }
        }.also { pending = it }
    }
}
