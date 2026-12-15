package com.reamicro.fix.hook

internal class ReaderBottomBarComposeScope {
    private val depth = ThreadLocal.withInitial { 0 }
    val active: Boolean get() = (depth.get() ?: 0) > 0

    fun enter() { depth.set((depth.get() ?: 0) + 1) }

    fun exit() {
        val next = (depth.get() ?: 0) - 1
        if (next > 0) depth.set(next) else depth.remove()
    }
}
