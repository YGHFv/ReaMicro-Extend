package com.reamicro.fix.cloud.root

internal class RootModuleLifecycle(
    private val inspect: () -> RootModuleStatus,
    private val manager: () -> RootModuleManager,
    private val execute: (String, Long) -> RootCommandResult,
    private val install: (RootModuleManager) -> Unit,
) {
    fun prepare(requiredVersion: Int, activate: Boolean): RootModuleInstallDecision {
        var state = checked()
        check(!state.safeMode) { "Android 处于安全模式，请正常重启后再安装或启用 Root 模块" }
        var provider: RootModuleManager? = null
        fun provider(): RootModuleManager = provider ?: manager().also { provider = it }
        check(maxOf(state.installedVersion, state.stagedVersion) <= requiredVersion ||
            state.copy(disabled = false, pendingRemoval = false).installDecision(requiredVersion) != RootModuleInstallDecision.INSTALL) {
            "已安装的模块比应用内置的版本新，请更新应用或在 Root 管理器中处理"
        }
        if (!activate) {
            check(!state.pendingRemoval && !state.stagedRemoval) { "模块正在卸载，请重启完成卸载，或明确启用后再安装" }
            check(!state.stagedDisabled) { "待生效模块已停用，请在管理器中确认状态" }
        }
        if (activate && (state.disabled || state.pendingRemoval)) {
            command(provider().reactivate(state.pendingRemoval))
            state = checked()
            check(!state.disabled && !state.pendingRemoval) { "管理器未确认恢复模块，请重新检测" }
        }
        val current = state.installDecision(requiredVersion)
        if (current != RootModuleInstallDecision.INSTALL) return current
        check(maxOf(state.installedVersion, state.stagedVersion) <= requiredVersion) {
            "已安装的模块比应用内置的版本新，请更新应用或在 Root 管理器中处理"
        }
        // Each manager clears the live disable flag while staging. Restore it before reboot.
        val keepDisabled = state.disabled && !activate
        val installer = provider()
        try {
            install(installer)
        } finally {
            if (keepDisabled) command(installer.disable())
        }
        state = checked()
        check(!keepDisabled || state.disabled) { "管理器未能保留模块停用状态，请检查模块管理" }

        val decision = state.installDecision(requiredVersion)
        check(decision != RootModuleInstallDecision.INSTALL) {
            "模块安装不完整，请查看 Root 管理器的安装日志后重新检测"
        }
        return decision
    }

    fun remove(): Boolean {
        val before = checked()
        val marked = if (before.installed && !before.pendingRemoval) {
            command(manager().uninstall(), 30)
            checked().also { check(!it.installed || it.pendingRemoval) { "管理器未确认卸载，已保留暂存模块" } }
        } else before
        val after = if (marked.pendingUpdate || marked.stagedPresent || marked.stagedVersion > 0) {
            command(RootModuleManager.cancelStaging())
            checked()
        } else marked
        check(!after.pendingUpdate && !after.stagedPresent && after.stagedVersion == 0 &&
            (!after.installed || after.pendingRemoval)) {
            "请在 Root 管理器中确认模块是否已卸载，并检查有无待生效的更新"
        }
        command(RootProcessCleanup.removeState())
        return after.installed
    }

    fun pause() {
        val before = checked()
        if (!before.installed) {
            check(!before.stagedPresent && before.stagedVersion == 0) {
                "模块正在等待重启。可以取消安装，也可以重启后再停用。"
            }
            return
        }
        command(manager().disable())
        val after = checked()
        check(after.disabled || after.pendingRemoval || !after.installed) { "管理器未确认停用模块" }
    }

    private fun checked(): RootModuleStatus = inspect().also {
        check(it.rootAvailable) { it.error.ifBlank { "请确认应用已取得 Root 权限" } }
        check(it.inspectionComplete) { it.error.ifBlank { "模块检测未完成，请重新检测" } }
    }
    private fun command(script: String, timeout: Long = 20) {
        val result = execute(script, timeout)
        check(result.exitCode == 0) { "模块管理失败 (exit=${result.exitCode}): ${result.diagnosticOutput.takeLast(500)}" }
    }
}
