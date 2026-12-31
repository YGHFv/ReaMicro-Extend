package com.reamicro.fix.core

import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge

internal object HostHighlightUiQueries {
    private const val SCREEN = "app.zhendong.reamicro.ui.reader.compose.ReaderHighlightScreenKt"

    fun query(bridge: DexKitBridge, base: Map<String, String>): Map<String, String> = buildMap {
        fun type(role: String, logical: String) = requireNotNull(bridge.getClassData(base.getValue("class:$logical")))
            .also { put("class:$role", it.descriptor) }
        fun method(role: String, name: String) = requireNotNull(bridge.getMethodData(base.getValue("method:$SCREEN#$name")))
            .also { put("method:$role", it.descriptor) }
        val composer = type("composer", "androidx.compose.runtime.Composer")
        val function0 = type("function0", "kotlin.jvm.functions.Function0")
        val page = method("page", "HighlightPageContent")
        val preset = method("preset", "PresetDialogueRow")
        check(Modifier.isStatic(page.modifiers) && page.returnTypeName == "void" && page.paramTypeNames.first() == "java.util.List")
        check(Modifier.isStatic(preset.modifiers) && preset.returnTypeName == "void" && preset.paramCount == 7 &&
            preset.paramTypeNames.count { it == function0.name } == 2)
        val composerIndex = preset.paramTypeNames.indices.single { preset.paramTypeNames[it] == composer.name }
        put("value:preset.composer", composerIndex.toString())
        val callers = preset.callers.filter {
            !Modifier.isStatic(it.modifiers) && it.returnTypeName == "java.lang.Object" &&
                it.paramCount in 2..4 && it.paramTypeNames.all { p -> p == "java.lang.Object" }
        }.distinctBy { it.descriptor }
        check(callers.any { it.paramCount == 4 })
        put("value:preset.callers", callers.size.toString())
        callers.forEachIndexed { i, caller -> put("method:preset.caller.$i", caller.descriptor) }
    }
}
