package com.reamicro.fix.hook

import com.reamicro.fix.core.HostHighlightUiBindings
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.settings.ReaderHighlightBookContext
import com.reamicro.fix.xposed.HookCallback
import com.reamicro.fix.xposed.HookRuntime

internal fun ReaderHook.installReaderHighlightScreenEntry() {
    val host = requireNotNull(HostHighlightUiBindings.current) { "Highlight UI contract unavailable" }
    val composerIndex = host.index("preset.composer")
    val composerType = host.type("composer")
    val openPlan = this::openReaderCompletionPlanPage
    val entry = object : HookCallback() {
        override fun before(param: Call) {
            val composer = param.args?.getOrNull(composerIndex) ?: return
            if (!composerType.isInstance(composer) || renderingHighlightScreenEntry.get() == true) return
            renderingHighlightScreenEntry.set(true)
            try {
                ReaMicroSettingsHook.renderReaderHighlightScreenEntryCard(
                    bookKey = ReaderHighlightBookContext.bookKey,
                    composer = composer,
                    onClick = openPlan,
                )
            } finally {
                renderingHighlightScreenEntry.remove()
            }
        }
    }
    HookRuntime.installBatch {
        method(host.method("preset"), entry)
        HookRuntime.deoptimize(host.method("page"))
        for (i in 0 until host.index("preset.callers")) {
            HookRuntime.deoptimize(host.method("preset.caller.$i"))
        }
    }
    ModuleResources.cleanup { renderingHighlightScreenEntry.remove() }
}
