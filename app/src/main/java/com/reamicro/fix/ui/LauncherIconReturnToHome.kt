package com.reamicro.fix.ui

/** Main-thread coordination of the persisted choice and its visible transition. */
internal class LauncherIconReturnToHome {
    class Request internal constructor(val key: String) {
        internal var applied = false
        internal var animated = false
    }

    private var pending: Request? = null

    fun begin(key: String): Request = Request(key).also { pending = it }

    fun applied(request: Request): Boolean {
        request.applied = true
        return consume(request)
    }

    fun animated(request: Request): Boolean {
        request.animated = true
        return consume(request)
    }

    fun cancel() {
        pending = null
    }

    private fun consume(request: Request): Boolean {
        if (pending !== request || !request.applied || !request.animated) return false
        pending = null
        return true
    }
}
