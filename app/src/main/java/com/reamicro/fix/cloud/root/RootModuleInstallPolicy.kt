package com.reamicro.fix.cloud.root

internal enum class RootModuleInstallDecision { DISABLED, READY, INSTALL, REBOOT }

internal fun RootModuleStatus.installDecision(requiredVersion: Int): RootModuleInstallDecision = when {
    safeMode || pendingRemoval || stagedRemoval || stagedDisabled -> RootModuleInstallDecision.INSTALL
    stagedReady && stagedVersion >= requiredVersion -> RootModuleInstallDecision.REBOOT
    pendingUpdate || stagedPresent || stagedVersion > 0 -> RootModuleInstallDecision.INSTALL
    !installed || !ready || installedVersion < requiredVersion -> RootModuleInstallDecision.INSTALL
    disabled -> RootModuleInstallDecision.DISABLED
    else -> RootModuleInstallDecision.READY
}
