package com.reamicro.fix.hook

import com.reamicro.fix.reload.runOnModuleUiThread
import com.reamicro.fix.reload.TaskCancellation

import android.text.InputType
import android.widget.TextView
import com.reamicro.fix.cloud.api.ApiServerClient
import com.reamicro.fix.cloud.api.ApiServerSettingsStore
import com.reamicro.fix.cloud.api.CloudTask
import com.reamicro.fix.cloud.api.CloudTaskManager
import com.reamicro.fix.cloud.api.ReaMicroCredential
import com.reamicro.fix.cloud.api.mirrorToModule
import com.reamicro.fix.cloud.local.CloudTaskLocalRunner
import com.reamicro.fix.cloud.local.LocalTaskBook
import com.reamicro.fix.cloud.local.toTaskBooksJson
import com.reamicro.fix.hook.settings.*
import com.reamicro.fix.xposed.HookRuntime
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val BLESSING_NONE = ""

internal data class CloudAutomationTaskSpec(
    val taskType: String,
    val title: String,
    val description: String,
    val autoRead: Boolean = false,
    val rewardTriggered: Boolean = false,
    val merchant: Boolean = false,

    val blessingOptions: List<String> = emptyList(),
) {
    fun resolveBlessingChoice(value: String?): String {
        val normalized = value?.trim()?.uppercase()
        return blessingOptions.firstOrNull {
            it == normalized || CloudTaskLocalRunner.blessingLabel(it) == normalized?.removeSuffix("签")
        } ?: blessingOptions.firstOrNull().orEmpty()
    }
}

private const val CLOUD_AUTOMATION_LOG_PREFIX = "[ReaMicroFix/CloudAutomation]"

internal val CLOUD_AUTOMATION_TASKS = listOf(
    CloudAutomationTaskSpec(
        taskType = "yeshe_checkin",
        title = "每日轶闻",
        description = "获取每日轶闻，可领取时自动领奖；生成轶闻前按配置求运，也可选择不祈禳",
        blessingOptions = listOf(CloudTaskLocalRunner.BLESSING_LUCK, BLESSING_NONE),
    ),
    CloudAutomationTaskSpec(
        taskType = "yeshe_draw_card",
        title = "自动祈愿",
        description = "领取轶闻奖励后按配置自动祈愿",
        rewardTriggered = true,
    ),
    CloudAutomationTaskSpec(
        taskType = "cloud_auto_read",
        title = "自动阅读",
        description = "上报阅读时长，可使用最近阅读或指定图书",
        autoRead = true,
    ),
    CloudAutomationTaskSpec(
        taskType = "traveling_merchant",
        title = "自动行商",
        description = "有行商时按它的结束时间检查，完成/结算后通知事件与收益；可配求安/求财运签",
        merchant = true,
        blessingOptions = listOf(
            CloudTaskLocalRunner.BLESSING_SAFETY,
            CloudTaskLocalRunner.BLESSING_WEALTH,
            BLESSING_NONE,
        ),
    ),
    CloudAutomationTaskSpec(
        taskType = "pawn",
        title = "期物典当",
        description = "把当日可典当的期物换成铜钱；祈禳/传承/夺宝要用的消耗品会跳过",
    ),
)

internal val LOCAL_AUTOMATION_TASKS = CLOUD_AUTOMATION_TASKS + CloudAutomationTaskSpec(
    taskType = "courtyard_care",
    title = "庭院养护",
    description = "自动浇灌花圃、投食锦鲤，成熟后出售并续养",
)

internal fun ReaMicroSettingsHook.renderCloudAutomationSettingsContent(innerPaddings: Any, composer: Any) {
    val listContent = functionProxy("CloudAutomationList", FUNCTION1_CLASS) { args ->
        val lazyListScope = args?.getOrNull(0) ?: return@functionProxy targetUnit()
        cloudAutomationVersionValue()
        val currentCredential = ensureCloudAutomationLoaded()
        val owner = cloudAutomationServerCheck
        val serverCredential = currentCredential?.let(::cloudAutomationServerCredential)
        val accountRows = listOf(
            ActionRow(
                key = "cloud_automation_account",
                title = currentCredential?.label?.ifBlank { "当前阅微账号" } ?: "当前未登录阅微账号",
                subtitle = cloudAutomationAccountSubtitle(currentCredential, serverCredential),
                trailing = if (cloudAutomationLoading) "读取中" else "刷新",
                onClick = ::reloadCloudAutomationState,
            ),
        )
        val taskRows = CLOUD_AUTOMATION_TASKS.map { spec ->
            val task = serverCredential?.let { credential -> cloudAutomationTask(spec.taskType, credential.id) }
            ActionRow(
                key = "cloud_automation_${spec.taskType}",
                title = spec.title,
                subtitle = cloudAutomationTaskSubtitle(spec, task, currentCredential, serverCredential),
                onClick = {
                    if (!isCurrentCloudRow(owner, spec, task)) {
                        showToast("任务列表已更新，请重新选择任务")
                    } else if (cloudAutomationLoading && !cloudAutomationLoaded) {
                        showToast("正在读取云端任务，请稍候")
                    } else {
                        openCloudAutomationTaskDialog(spec, task)
                    }
                },
                trailingContent = { itemComposer ->
                    renderCloudAutomationTaskSwitch(spec, task, itemComposer)
                },
            )
        }
        addLazyItem(lazyListScope, "cloud_automation_account_card".hashCode()) { itemComposer ->
            renderHostActionCard(accountRows, itemComposer)
        }
        addLazyItem(lazyListScope, "cloud_automation_task_card".hashCode()) { itemComposer ->
            renderHostActionCard(taskRows, itemComposer)
        }
        targetUnit()
    }
    renderHostLazyColumn(innerPaddings, listContent, composer)
}

internal fun ReaMicroSettingsHook.resetCloudAutomationState() {
    cloudAutomationServerCheck = null
    cloudAutomationLoading = false
    cloudAutomationLoaded = false
    cloudAutomationError = ""
    cloudAutomationTasks = emptyList()
    cloudAutomationCredentials = emptyList()
    cloudAutomationUpdatingTaskTypes = emptySet()
}

// Different servers can use the same task and credential IDs.
private fun ReaMicroSettingsHook.isCurrentCloudRow(
    owner: (() -> Boolean)?,
    spec: CloudAutomationTaskSpec,
    task: CloudTask?,
): Boolean {
    if (owner !== cloudAutomationServerCheck) return false
    val credential = cloudAutomationCredentials.firstOrNull { it.accountId == cloudAutomationAccountId }
    return credential?.let { cloudAutomationTask(spec.taskType, it.id) } === task
}

private fun ReaMicroSettingsHook.checkCloudAutomationServer(): Boolean {
    if (cloudAutomationServerCheck?.invoke() != false) return true
    resetCloudAutomationState()
    bumpCloudAutomationVersion()
    showToast("API 服务器设置已变更，请重新选择任务")
    return false
}

private fun ReaMicroSettingsHook.reloadCloudAutomationState() {
    if (!cloudAutomationLoading && cloudAutomationUpdatingTaskTypes.isEmpty()) resetCloudAutomationState()
    bumpCloudAutomationVersion()
    ensureCloudAutomationLoaded()
}

private fun ReaMicroSettingsHook.ensureCloudAutomationLoaded(): AccountCompletionController.CurrentCloudCredential? {
    val activity = activityProvider() ?: return null
    val identity = AccountHostRuntime.snapshot(activity)
    val currentCredential = runCatching { accountController.currentCloudCredential() }.getOrNull()
        ?.takeIf { identity != null && it.accountId == identity.accountId.toString() && it.token == identity.token }
    val accountId = currentCredential?.accountId.orEmpty()
    if (cloudAutomationAccountId != accountId || cloudAutomationIdentity?.generation != identity?.generation ||
        cloudAutomationIdentity?.session !== identity?.session || cloudAutomationServerCheck?.invoke() == false) {
        cloudAutomationIdentity = identity
        cloudAutomationAccountId = accountId
        resetCloudAutomationState()
    }
    if (cloudAutomationLoaded || cloudAutomationLoading) return currentCredential
    if (currentCredential == null || identity == null) {
        cloudAutomationLoaded = true
        cloudAutomationError = "请先在阅微登录账号"
        return null
    }
    val store = ApiServerSettingsStore { activity.applicationContext }
    val server = store.taskSnapshot(accountId, bindAccount = true)
    if (!server.settings.enabled || server.settings.baseUrl.isBlank()) {
        cloudAutomationLoaded = true
        cloudAutomationError = "请先启用并配置 API 服务器"
        return currentCredential
    }
    if (server.accountBound) server.settings.mirrorToModule(activity.applicationContext)
    cloudAutomationServerCheck = server.isCurrent
    cloudAutomationLoading = true
    com.reamicro.fix.reload.ModuleResources.thread {
        fun isCurrent() = cloudAutomationServerCheck === server.isCurrent && server.isCurrent() &&
            AccountHostRuntime.isCurrent(identity, activity)
        val result = runCatching {
            TaskCancellation(::isCurrent).run {
                val manager = CloudTaskManager(ApiServerClient(store, server.settings))
                manager.credentials() to manager.list()
            }
        }
        activity.runOnModuleUiThread {
            // A newer page owns its loading state, even if the account switched back to the same ID.
            if (cloudAutomationServerCheck !== server.isCurrent) return@runOnModuleUiThread
            if (!isCurrent()) {
                resetCloudAutomationState()
                bumpCloudAutomationVersion()
                return@runOnModuleUiThread
            }
            result.onSuccess { (credentials, tasks) ->
                cloudAutomationCredentials = credentials
                cloudAutomationTasks = tasks
                cloudAutomationError = ""
            }.onFailure { error ->
                cloudAutomationError = error.message?.takeIf(String::isNotBlank) ?: "读取云端任务失败"
                HookRuntime.log("$CLOUD_AUTOMATION_LOG_PREFIX load failed: ${error.stackTraceToString()}")
            }
            cloudAutomationLoaded = true
            cloudAutomationLoading = false
            bumpCloudAutomationVersion()
        }
    }.apply {
        name = "ReaMicroCloudAutomationLoad"
        isDaemon = true
        start()
    }
    return currentCredential
}

private fun ReaMicroSettingsHook.cloudAutomationServerCredential(
    current: AccountCompletionController.CurrentCloudCredential,
): ReaMicroCredential? =
    cloudAutomationCredentials.firstOrNull { it.accountId == current.accountId }

private fun ReaMicroSettingsHook.cloudAutomationTask(taskType: String, credentialId: String): CloudTask? =
    cloudAutomationTasks.firstOrNull { it.taskType == taskType && it.credentialId == credentialId }

private fun ReaMicroSettingsHook.cloudAutomationAccountSubtitle(
    current: AccountCompletionController.CurrentCloudCredential?,
    serverCredential: ReaMicroCredential?,
): String = when {
    current == null -> "请先在阅微登录账号"
    cloudAutomationLoading && !cloudAutomationLoaded -> "正在读取账号凭据与任务"
    cloudAutomationError.isNotBlank() -> cloudAutomationError
    serverCredential == null -> "账号 ${current.accountId} · 尚未上传云端凭据"
    else -> "账号 ${current.accountId} · 云端凭据已同步"
}

private fun ReaMicroSettingsHook.cloudAutomationTaskSubtitle(
    spec: CloudAutomationTaskSpec,
    task: CloudTask?,
    current: AccountCompletionController.CurrentCloudCredential?,
    serverCredential: ReaMicroCredential?,
): String = when {
    current == null -> "请先登录阅微账号"
    cloudAutomationLoading && !cloudAutomationLoaded -> "正在读取配置"
    cloudAutomationError.isNotBlank() -> cloudAutomationError
    serverCredential == null || task == null -> "未配置 · ${spec.description}"
    else -> buildString {
        append(if (task.enabled) "已启用" else "已关闭")
        if (spec.merchant) {
            append(" · 每 4 小时检查")
            append(" · ")
            append(if (task.merchantAutoComplete) "自动完成行商" else "仅通知不自动完成")
        } else if (spec.rewardTriggered) {
            append(" · 签到奖励领取后触发")
            append(" · ")
            append(if (task.dailyDrawLimit == 0) "抽完全部彩筹" else "每日最多 ${task.dailyDrawLimit} 次")
        } else {
            append(" · 每天 ")
            append(task.timeOfDay.ifBlank { "00:05" })
        }
        if (spec.autoRead) {
            append(" · ")
            append(task.durationMinutes)
            append(" 分钟 · ")
            append(if (task.books.isEmpty()) "最近阅读" else "${task.books.size} 本指定图书")
        }
        if (!spec.rewardTriggered && task.enabled && task.nextRunAt > 0L) {
            append("\n下次执行 ")
            append(formatCloudAutomationTime(task.nextRunAt))
        }
        if (task.lastMessage.isNotBlank()) {
            append("\n")
            append(task.lastMessage)
        }
    }
}

private fun ReaMicroSettingsHook.renderCloudAutomationTaskSwitch(
    spec: CloudAutomationTaskSpec,
    task: CloudTask?,
    composer: Any,
) {
    val owner = cloudAutomationServerCheck
    val targetChecked = task?.enabled == true
    val state = rememberBooleanState(composer, targetChecked)
    fun updateChecked(value: Boolean) {
        setStateValue(state, value)
    }
    val rememberedChecked = state.method0("getValue") as? Boolean ?: targetChecked
    val checked = if (rememberedChecked != targetChecked && spec.taskType !in cloudAutomationUpdatingTaskTypes) {
        updateChecked(targetChecked)
        targetChecked
    } else {
        rememberedChecked
    }
    val onCheckedChange = functionProxy("CloudAutomationSwitch${spec.taskType}", FUNCTION1_CLASS) { args ->
        val enabled = args?.getOrNull(0) as? Boolean ?: return@functionProxy targetUnit()
        if (!isCurrentCloudRow(owner, spec, task)) {
            showToast("任务列表已更新，请重新选择任务")
            return@functionProxy targetUnit()
        }
        val applied = setCloudAutomationTaskEnabled(spec, task, enabled, ::updateChecked)
        updateChecked(applied)
        targetUnit()
    }
    nativeUi.settingsSwitch(checked, onCheckedChange, composer)
}

private fun ReaMicroSettingsHook.setCloudAutomationTaskEnabled(
    spec: CloudAutomationTaskSpec,
    task: CloudTask?,
    enabled: Boolean,
    updateChecked: (Boolean) -> Unit,
): Boolean {
    if (cloudAutomationLoading || spec.taskType in cloudAutomationUpdatingTaskTypes) {
        showToast("云端任务正在更新")
        return task?.enabled == true
    }
    if (task == null) {
        if (enabled) openCloudAutomationTaskDialog(spec, null, enableAfterSave = true)
        return false
    }
    val activity = activityProvider() ?: return task.enabled
    val identity = AccountHostRuntime.snapshot(activity)
    val accountId = cloudAutomationAccountId
    val current = runCatching { accountController.currentCloudCredential() }.getOrNull()
    if (identity == null || identity.accountId.toString() != accountId || current == null ||
        current.accountId != accountId || current.token != identity.token ||
        cloudAutomationServerCredential(current)?.id != task.credentialId) {
        reloadCloudAutomationState()
        showToast("账号已切换，请重新选择任务")
        return task.enabled
    }
    val store = ApiServerSettingsStore { activity.applicationContext }
    val server = store.taskSnapshot(accountId)
    val owner = cloudAutomationServerCheck
    if (!checkCloudAutomationServer()) return task.enabled
    if (!server.settings.enabled || server.settings.baseUrl.isBlank()) {
        showToast("请先启用并配置 API 服务器")
        return task.enabled
    }
    cloudAutomationUpdatingTaskTypes = cloudAutomationUpdatingTaskTypes + spec.taskType
    com.reamicro.fix.reload.ModuleResources.thread {
        val result = runCatching {
            val updated = TaskCancellation {
                owner === cloudAutomationServerCheck && AccountHostRuntime.isCurrent(identity, activity) && server.isCurrent()
            }.run {
                val manager = CloudTaskManager(ApiServerClient(store, server.settings))
                if (enabled) manager.resume(task.id) else manager.pause(task.id)
            }
            check(updated.taskType == spec.taskType && updated.credentialId == task.credentialId) {
                "云端返回的任务或账号不符，请刷新任务列表"
            }
            updated.copy(
                timeOfDay = updated.timeOfDay.ifBlank { task.timeOfDay },
                durationMinutes = task.durationMinutes,
                books = task.books,
            )
        }
        activity.runOnModuleUiThread {
            if (owner !== cloudAutomationServerCheck || cloudAutomationAccountId != accountId ||
                cloudAutomationIdentity?.generation != identity.generation) {
                return@runOnModuleUiThread
            }
            cloudAutomationUpdatingTaskTypes = cloudAutomationUpdatingTaskTypes - spec.taskType
            val accountIsCurrent = AccountHostRuntime.isCurrent(identity, activity)
            if (!accountIsCurrent || !server.isCurrent()) {
                updateChecked(task.enabled)
                resetCloudAutomationState()
                bumpCloudAutomationVersion()
                if (accountIsCurrent) showToast("API 服务器设置已变更，请重新选择任务")
                return@runOnModuleUiThread
            }
            result.onSuccess { updated ->
                cloudAutomationTasks = cloudAutomationTasks.map { current ->
                    if (current.id == updated.id) updated else current
                }

                if (updated.enabled) disableLocalAutomationTask(accountId, spec.taskType)
                updateChecked(updated.enabled)
                showToast(if (updated.enabled) "已启用${spec.title}" else "已停用${spec.title}")
            }.onFailure { error ->
                updateChecked(task.enabled)
                showToast(error.message ?: "更新${spec.title}失败")
                HookRuntime.log("$CLOUD_AUTOMATION_LOG_PREFIX toggle failed: ${error.stackTraceToString()}")
            }
            bumpCloudAutomationVersion()
        }
    }.apply {
        name = "ReaMicroCloudAutomationToggle"
        isDaemon = true
        start()
    }
    return enabled
}

private fun ReaMicroSettingsHook.openCloudAutomationTaskDialog(
    spec: CloudAutomationTaskSpec,
    task: CloudTask?,
    enableAfterSave: Boolean? = null,
) {
    val activity = activityProvider() ?: return
    val identity = AccountHostRuntime.snapshot(activity)
    val currentCredential = runCatching { accountController.currentCloudCredential() }.getOrNull()
    if (currentCredential == null || identity == null || currentCredential.accountId != identity.accountId.toString() ||
        currentCredential.token != identity.token) {
        showToast("请先在阅微登录账号")
        return
    }
    if (task != null && cloudAutomationServerCredential(currentCredential)?.id != task.credentialId) {
        reloadCloudAutomationState()
        showToast("账号已切换，请重新选择任务")
        return
    }
    val store = ApiServerSettingsStore { activity.applicationContext }
    val server = store.taskSnapshot(currentCredential.accountId)
    val owner = cloudAutomationServerCheck
    if (!checkCloudAutomationServer()) return
    if (!server.settings.enabled || server.settings.baseUrl.isBlank()) {
        showToast("请先启用并配置 API 服务器")
        return
    }
    activity.runOnModuleUiThread {
        if (!AccountHostRuntime.isCurrent(identity, activity)) return@runOnModuleUiThread
        val colors = SettingsDialogColors(activity)
        val dialog = settingsDialog(activity)
        val card = settingsDialogCard(activity, colors)
        card.addView(settingsDialogTitle(activity, spec.title, colors))
        val account = TextView(activity).apply {
            setTextColor(colors.body)
            text = "阅微账号：${currentCredential.label.ifBlank { "阅微账号" }}（${currentCredential.accountId}）"
            setPadding(24, 8, 24, 8)
        }
        val time = apiServerEdit(activity, colors, "每日执行时间，例如 00:05", task?.timeOfDay?.ifBlank { "00:05" } ?: "00:05")
        val duration = apiServerEdit(activity, colors, "云端阅读时长（分钟）", (task?.durationMinutes ?: 30).toString()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val drawLimit = apiServerEdit(
            activity,
            colors,
            "每日祈愿上限（0–20，0 表示用完全部彩筹）",
            (task?.dailyDrawLimit ?: 3).toString(),
        ).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val bookEntry = if (spec.autoRead) {
            HostReadingBookEntry(this, activity, currentCredential, task?.books.orEmpty().map { LocalTaskBook(it.bookId, it.name) })
        } else null
        val merchantAutoComplete = settingsDialogSwitchRow(activity, "自动完成行商", task?.merchantAutoComplete == true, colors)

        var blessingChoice = spec.resolveBlessingChoice(task?.blessingType)
        val blessingButton = spec.blessingOptions.takeIf { it.isNotEmpty() }?.let {
            settingsDialogButton(
                activity,
                "运签：${CloudTaskLocalRunner.blessingLabel(blessingChoice)}",
                colors,
                SettingsDialogButtonRole.Neutral,
            ).apply {
                setOnClickListener {
                    if (spec.blessingOptions.size <= 1) {
                        showToast("${spec.title}固定使用求运签")
                        return@setOnClickListener
                    }
                    val next = (spec.blessingOptions.indexOf(blessingChoice) + 1) % spec.blessingOptions.size
                    blessingChoice = spec.blessingOptions[next]
                    text = "运签：${CloudTaskLocalRunner.blessingLabel(blessingChoice)}"
                }
            }
        }
        val merchantCity = apiServerEdit(activity, colors, "新行商城池 cityCode（自动开新行商用）", task?.merchantCityCode.orEmpty())
        val merchantPrincipal = apiServerEdit(activity, colors, "新行商本金（铜）", (task?.merchantPrincipal?.takeIf { it > 0L })?.toString().orEmpty()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val merchantTransport = apiServerEdit(activity, colors, "车马 ID（填 0 不派车马，留空沿用上趟）", task?.merchantTransportId?.toString().orEmpty()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        card.addView(account, apiServerRowParams(activity))
        if (!spec.rewardTriggered && !spec.merchant) {
            card.addView(time, apiServerRowParams(activity))
        }
        if (spec.rewardTriggered) {
            card.addView(drawLimit, apiServerRowParams(activity))
        }
        if (bookEntry != null) {
            card.addView(duration, apiServerRowParams(activity))
            val form = HostForm(activity)
            bookEntry.attach(form)
            card.addView(form.body, apiServerRowParams(activity))
        }
        blessingButton?.let { card.addView(it, apiServerRowParams(activity)) }
        var merchantOptions: CloudTaskLocalRunner.MerchantOptionsFetch? = null
        if (spec.merchant) {
            card.addView(merchantAutoComplete, apiServerRowParams(activity))
            card.addView(merchantCity, apiServerRowParams(activity))
            card.addView(merchantPrincipal, apiServerRowParams(activity))
            card.addView(merchantTransport, apiServerRowParams(activity))
            bindMerchantPrincipal(activity, merchantTransport, merchantPrincipal, currentCredential.token, blankIsWalking = false) {
                merchantOptions = it
            }
        }
        val status = TextView(activity).apply {
            setTextColor(colors.body)
            text = when {
                spec.merchant -> "每 4 小时检查行商，进行中时暂停到完成时刻再通知；默认只通知不自动完成。开启自动完成后可填城池/本金/车马以自动开启新行商"
                spec.rewardTriggered -> "领取轶闻奖励后自动祈愿，达到每日上限或用完彩筹即停止。填 0 表示用完全部彩筹。"
                task == null -> "保存后即完成配置"
                else -> "保存会更新当前任务配置"
            }
            setPadding(24, 8, 24, 8)
        }
        card.addView(status, apiServerRowParams(activity))
        fun canSave(): Boolean {
            if (!AccountHostRuntime.isCurrent(identity, activity)) {
                status.text = "账号已切换，请关闭后重新打开任务配置"
                return false
            }
            if (!server.isCurrent()) {
                status.text = "API 服务器设置已变更，请重新打开任务配置"
                if (owner === cloudAutomationServerCheck) {
                    resetCloudAutomationState()
                    bumpCloudAutomationVersion()
                }
                return false
            }
            if (owner !== cloudAutomationServerCheck) {
                status.text = "任务列表已更新，请重新打开任务配置"
                return false
            }
            return true
        }
        val actions = settingsDialogActions(activity)
        val saveButton = settingsDialogButton(activity, "保存", colors, SettingsDialogButtonRole.Primary)
        saveButton.setOnClickListener {
            val normalizedTime = if (spec.rewardTriggered || spec.merchant) {
                "00:05"
            } else {
                runCatching { normalizeCloudAutomationTime(time.text.toString()) }
                    .onFailure { status.text = it.message ?: "执行时间无效" }
                    .getOrNull() ?: return@setOnClickListener
            }
            val durationMinutes = if (spec.autoRead) {
                duration.text.toString().toIntOrNull()?.takeIf { it in 1..720 }
                    ?: run {
                        status.text = "阅读时长应为 1 到 720 分钟"
                        return@setOnClickListener
                    }
            } else {
                30
            }
            val dailyDrawLimit = if (spec.rewardTriggered) {
                drawLimit.text.toString().toIntOrNull()?.takeIf { it in 0..20 }
                    ?: run {
                        status.text = "每日祈愿上限应为 0 到 20，0 表示用完全部彩筹"
                        return@setOnClickListener
                    }
            } else {
                3
            }
            if (!canSave()) return@setOnClickListener
            val request = JSONObject()
            if (spec.rewardTriggered) request.put("dailyLimit", dailyDrawLimit)
            if (bookEntry != null) {
                request.put("durationMinutes", durationMinutes)
                if (bookEntry.books.isNotEmpty()) {
                    request.put("books", bookEntry.books.toTaskBooksJson())
                    request.put("bookLimit", bookEntry.books.size)
                }
            }
            request.put("blessingType", blessingChoice)
            if (spec.merchant) {
                request.put("merchantAutoComplete", merchantAutoComplete.isChecked)
                merchantCity.text.toString().trim().takeIf(String::isNotBlank)?.let { request.put("merchantCityCode", it) }
                merchantPrincipal.text.toString().trim().toLongOrNull()?.takeIf { it > 0L }?.let { request.put("merchantPrincipal", it) }
                val text = merchantTransport.text.toString().trim()
                if (text.isNotEmpty()) {
                    val transport = text.toLongOrNull()?.takeIf { it >= 0 } ?: run {
                        status.text = "车马 ID 应为非负整数，留空沿用上趟"
                        return@setOnClickListener
                    }
                    request.put("merchantTransportId", transport)
                    merchantOptions?.transport(transport)?.let { request.put("merchantTransportRental", it.rentalUses != null) }
                }
            }
            saveButton.isEnabled = false
            status.text = "正在验证账号并保存任务……"
            com.reamicro.fix.reload.ModuleResources.thread {
                fun isCurrent() = owner === cloudAutomationServerCheck &&
                    AccountHostRuntime.isCurrent(identity, activity) && server.isCurrent()
                val result = runCatching {
                    // The account can change during list() or while the connection is opening.
                    val savedTask = TaskCancellation(::isCurrent).run {
                        val manager = CloudTaskManager(ApiServerClient(store, server.settings))
                        val credential = manager.uploadCredential(
                            currentCredential.token,
                            currentCredential.label.ifBlank { "阅微账号" },
                            currentCredential.accountId,
                        )
                        manager.saveAutomation(
                            taskType = spec.taskType,
                            enabled = enableAfterSave ?: task?.enabled ?: false,
                            credentialId = credential.id,
                            timeOfDay = normalizedTime,
                            request = request,
                        )
                    }
                    if (savedTask.enabled && isCurrent()) {
                        disableLocalAutomationTask(currentCredential.accountId, spec.taskType)
                    }
                    savedTask
                }
                activity.runOnModuleUiThread {
                    saveButton.isEnabled = true
                    if (!canSave()) return@runOnModuleUiThread
                    result.onSuccess {
                        dialog.dismiss()
                        showToast(if (enableAfterSave == true) "已配置并启用${spec.title}" else "${spec.title}配置已保存")
                        reloadCloudAutomationState()
                    }.onFailure { error ->
                        status.text = error.message?.takeIf(String::isNotBlank) ?: "云端任务配置失败"
                        HookRuntime.log("$CLOUD_AUTOMATION_LOG_PREFIX save failed: ${error.stackTraceToString()}")
                    }
                }
            }.apply {
                name = "ReaMicroCloudAutomationSave"
                isDaemon = true
                start()
            }
        }
        actions.addView(saveButton, settingsDialogButtonParams(activity))
        actions.addView(
            settingsDialogButton(activity, "关闭", colors, SettingsDialogButtonRole.Neutral).apply {
                setOnClickListener { dialog.dismiss() }
            },
            settingsDialogButtonParams(activity),
        )
        card.addView(actions)
        showSettingsDialog(dialog, settingsDialogScroll(activity, card), activity, dismissOnThemeChange = true)
    }
}

internal fun normalizeCloudAutomationTime(raw: String): String {
    val parts = raw.trim().split(':', limit = 2)
    require(parts.size == 2) { "执行时间格式应为 HH:mm" }
    val hour = parts[0].toIntOrNull()
    val minute = parts[1].toIntOrNull()
    require(hour != null && hour in 0..23 && minute != null && minute in 0..59) { "执行时间格式应为 HH:mm" }
    return String.format(Locale.ROOT, "%02d:%02d", hour, minute)
}

private fun formatCloudAutomationTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun ReaMicroSettingsHook.cloudAutomationVersionState(): Any {
    cloudAutomationVersionUiState?.let { return it }
    return mutableState(0).also { cloudAutomationVersionUiState = it }
}

private fun ReaMicroSettingsHook.cloudAutomationVersionValue(): Int =
    (cloudAutomationVersionState().method0("getValue") as? Number)?.toInt() ?: 0

private fun ReaMicroSettingsHook.bumpCloudAutomationVersion() {
    val state = cloudAutomationVersionState()
    val value = (state.method0("getValue") as? Number)?.toInt() ?: 0
    setStateValue(state, value + 1)
}
