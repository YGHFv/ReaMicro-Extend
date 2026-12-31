package com.reamicro.fix.core

import com.reamicro.fix.xposed.HookRuntime
import java.lang.reflect.Modifier

internal object HostHighlightUiBindings {
    const val KEY = "reader.highlightUi"
    @Volatile var current: Contract? = null; private set
    @Volatile var initializationAttempted = false; private set

    fun boundDescriptors() = current?.values

    fun initialize(loader: ClassLoader, apk: String, dataDir: String) {
        initializationAttempted = true
        current = null
        runCatching {
            HostQuerySession.use(loader, apk, dataDir) { session ->
                current = query(session, HostAutoScanner.queriedDescriptors().orEmpty(), false).binding
            }
        }.onFailure { HookRuntime.logError("ReaMicro highlight UI query unavailable", it) }
    }

    fun rescan(session: HostQuerySession.Session, base: Map<String, String>) = query(session, base, true).values

    private fun query(session: HostQuerySession.Session, base: Map<String, String>, force: Boolean) =
        session.query(KEY, force, validate = { restore(it, session.loader) },
            find = { HostHighlightUiQueries.query(it, base) })

    class Contract internal constructor(val values: Map<String, String>, loader: ClassLoader) {
        private val members = HostRuntimeBindings.Members(values, loader)
        fun type(role: String) = members.type(role)
        fun method(role: String) = members.method(role)
        fun index(role: String) = values.getValue("value:$role").toInt()
    }

    private fun restore(values: Map<String, String>, loader: ClassLoader): Contract {
        val s = Contract(values, loader)
        val count = s.index("preset.callers")
        check(count in 1..16 && values.size == 6 + count)
        val composer = s.type("composer")
        check(s.method("page").let { Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
            it.parameterTypes.first() == List::class.java && composer in it.parameterTypes })
        check(s.method("preset").let { Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE && it.parameterCount == 7 &&
            it.parameterTypes.count { p -> p == s.type("function0") } == 2 && it.parameterTypes[s.index("preset.composer")] == composer })
        val callers = List(count) { s.method("preset.caller.$it") }
        check(callers.any { it.parameterCount == 4 })
        check(callers.all {
            !Modifier.isStatic(it.modifiers) && it.returnType == Any::class.java && it.parameterCount in 2..4 &&
                it.parameterTypes.all { p -> p == Any::class.java }
        })
        return s
    }
}
