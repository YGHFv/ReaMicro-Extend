package com.reamicro.fix.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.Uri
import com.reamicro.fix.cloud.local.CourtyardCare
import com.reamicro.fix.cloud.local.LocalTaskRunner
import com.reamicro.fix.cloud.local.MerchantTransport
import com.reamicro.fix.cloud.local.TaskRetryNotice
import com.reamicro.fix.logging.ModuleAndroidLog

object CloudTaskNotifications {
    const val ACTION_OPEN_RECORDS = "com.reamicro.fix.OPEN_TASK_RECORDS"
    const val ACTION_OPEN_NOTIFICATION_RECORDS = "com.reamicro.fix.OPEN_NOTIFICATION_RECORDS"
    const val ACTION_POST = "com.reamicro.fix.CLOUD_TASK_NOTIFICATION"
    const val CHANNEL_ID = "reamicro_cloud_tasks"
    const val CHANNEL_NAME = "任务执行结果"
    const val EXTRA_ID = "notificationId"
    const val EXTRA_TITLE = "title"
    const val EXTRA_TEXT = "text"
    const val EXTRA_RESULT = "result"
    const val EXTRA_ITEMS = "items"
    const val EXTRA_ACCOUNT_ID = "accountId"
    const val EXTRA_ACCOUNT_LABEL = "accountLabel"
    const val EXTRA_ACCOUNT_GENERATION = "taskAccountGeneration"
    const val EXTRA_TASK_TYPE = "taskType"
    const val EXTRA_PHASE = "taskPhase"
    const val EXTRA_EVENT_AT = "taskEventAt"
    private const val PROGRESS_CHANNEL = "reamicro_task_progress"

    const val MODULE_PACKAGE_NAME = "com.reamicro.fix"
    const val RECEIVER_CLASS = "com.reamicro.fix.notification.CloudTaskNotificationReceiver"
    const val ACTIVITY_CLASS = "com.reamicro.fix.notification.CloudTaskNotificationActivity"

    private const val LOG_TAG = "ReaMicroNotify"

    // Android can silently drop rapid updates to existing IDs. New task results have unique IDs
    // and are delivered immediately so that only their own successful post creates a receipt.
    private const val UPDATE_INTERVAL_MS = 250L
    private val updateHandler by lazy { Handler(Looper.getMainLooper()) }
    private val pendingUpdates = linkedMapOf<String, () -> Unit>()
    private var nextUpdateAt = 0L
    private var drainScheduled = false

    @Synchronized
    internal fun postUpdate(key: String, send: () -> Unit) {
        val now = SystemClock.uptimeMillis()
        if (!drainScheduled && now >= nextUpdateAt) {
            nextUpdateAt = now + UPDATE_INTERVAL_MS
            send()
            return
        }
        pendingUpdates[key] = send
        if (!drainScheduled) drainScheduled = updateHandler.postAtTime(::drainUpdates, nextUpdateAt)
    }

    @Synchronized
    private fun drainUpdates() {
        drainScheduled = false
        val key = pendingUpdates.keys.firstOrNull() ?: return
        val send = pendingUpdates.remove(key) ?: return
        nextUpdateAt = SystemClock.uptimeMillis() + UPDATE_INTERVAL_MS
        try {
            send()
        } catch (error: Exception) {
            ModuleAndroidLog.error(LOG_TAG, "Notification update failed", error)
        }
        if (pendingUpdates.isNotEmpty()) drainScheduled = updateHandler.postAtTime(::drainUpdates, nextUpdateAt)
    }

    fun intent(messageId: String, title: String, text: String, result: String, itemsJson: String = "",
        accountId: String = "", accountLabel: String = "", taskType: String = "", accountGeneration: String = "",
        merchantTransportType: String = ""): Intent =
        Intent(ACTION_POST).apply {
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra(EXTRA_ID, messageId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_TEXT, text)
            putExtra(EXTRA_RESULT, result)
            putExtra(EXTRA_ITEMS, itemsJson)
            putExtra(EXTRA_ACCOUNT_ID, accountId)
            putExtra(EXTRA_ACCOUNT_LABEL, accountLabel)
            putExtra(EXTRA_ACCOUNT_GENERATION, accountGeneration)
            putExtra(EXTRA_TASK_TYPE, taskType)
            if (taskType == "traveling_merchant") putExtra(MerchantTransport.TYPE, merchantTransportType)
        }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun contentIntent(context: Context, accountId: String, hostResult: Boolean = false): PendingIntent {
        val intent = Intent(if (hostResult) ACTION_OPEN_NOTIFICATION_RECORDS else ACTION_OPEN_RECORDS).apply {
            component = ComponentName(MODULE_PACKAGE_NAME, "$MODULE_PACKAGE_NAME.ui.ModuleMainActivity")
            data = Uri.parse(taskRecordsUri(accountId))
            putExtra(EXTRA_ACCOUNT_ID, accountId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @Synchronized
    fun post(context: Context, intent: Intent, source: String): Boolean {
        if (context.packageName != MODULE_PACKAGE_NAME || intent.action != ACTION_POST) return false
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID).orEmpty()
        val messageId = intent.getStringExtra(EXTRA_ID).orEmpty()
        val originalTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "任务消息" }
        val taskType = notificationTaskType(intent.getStringExtra(EXTRA_TASK_TYPE).orEmpty(), originalTitle)
        if (accountId.isNotBlank() && (messageId.startsWith("ksu_") || messageId.startsWith("local_") ||
                source == "local-task-progress")) {
            val store = com.reamicro.fix.cloud.local.LocalTaskStore { context }
            if (store.get(accountId, taskType) == null ||
                store.accountGeneration(accountId) != intent.getStringExtra(EXTRA_ACCOUNT_GENERATION).orEmpty()
            ) return true
        }
        if (!intent.getStringExtra(EXTRA_PHASE).isNullOrBlank()) return postProgress(context, intent)
        if (messageId.isBlank()) return false
        val receipts = context.applicationContext.getSharedPreferences("reamicro_task_notification_receipts", Context.MODE_PRIVATE)
        val receiptKey = "delivered_$messageId"
        if (receipts.getBoolean(receiptKey, false)) return true
        val accountLabel = intent.getStringExtra(EXTRA_ACCOUNT_LABEL).orEmpty().ifBlank { accountId }
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty().ifBlank { "任务状态已更新" }
        val result = IslandStatusCopy.notificationResult(taskType, intent.getStringExtra(EXTRA_RESULT).orEmpty(), text)
        val taskTitle = taskResultTitle(taskType, text, result, originalTitle)
        val hostResult = messageId.startsWith("host_") && accountId.isBlank()
        val title = if (hostResult) "阅微 · $taskTitle" else taskNotificationTitle(taskTitle, accountId, accountLabel)
        val itemsJson = if (taskType == "yeshe_checkin" && (result != "success" || !IslandStatusCopy.dailyLoreClaimed(text))) ""
            else intent.getStringExtra(EXTRA_ITEMS).orEmpty()
        val displayText = cloudTaskNotificationText(text, itemsJson, taskType, LiveNotificationRenderer.isDarkMode(context), result)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (manager == null) {
            record(context, messageId, title, displayText, result, source, delivered = false, detail = "通知服务不可用")
            return false
        }
        return runCatching {
            val styleConfig = NotificationStyleStore.readForDelivery(context)
            val effectiveStyle = styleConfig.style
            val channelId = resultChannel(manager, effectiveStyle)
            if (!ModuleNotificationPermission.canPost(context, channelId)) {
                record(context, messageId, title, displayText, result, source, delivered = false, detail = "通知权限或通知类别未开启")
                return false
            }
            val tapIntent = contentIntent(context, accountId, hostResult)
            val builder = Notification.Builder(context, channelId)
                .setOnlyAlertOnce(true)
                .addExtras(Bundle().apply { putString(EXTRA_ACCOUNT_ID, accountId) })
            if (accountId.isNotBlank() && effectiveStyle != NotificationStyle.MI_ISLAND) {
                builder.setGroup("reamicro.tasks.$accountId")
            }
            applyResultStyle(
                context = context,
                builder = builder,
                style = effectiveStyle,
                config = styleConfig,
                title = title,
                subText = if (accountLabel.isNotBlank()) "自动任务 · $accountLabel" else "自动任务",
                tapIntent = tapIntent,
                taskType = taskType,
                result = result,
                text = text,
                displayText = displayText,
                itemsJson = itemsJson,
                merchantTransport = MerchantTransport.from(intent.getStringExtra(MerchantTransport.TYPE)),
            )

            manager.notify(messageId, BASE_NOTIFICATION_ID, builder.build())
            check(receipts.edit().putBoolean(receiptKey, true).commit()) { "通知投递回执保存失败" }
            ModuleAndroidLog.legacy(LOG_TAG, "cloud task notification posted source=$source id=$messageId")
            record(context, messageId, title, displayText, result, source, delivered = true,
                taskType = taskType, itemsJson = itemsJson, accountId = accountId, accountLabel = accountLabel)
            true
        }.getOrElse {
            ModuleAndroidLog.legacy(LOG_TAG, "cloud task notification failed source=$source id=$messageId", it)
            record(context, messageId, title, displayText, result, source, delivered = false, detail = it.message.orEmpty())
            false
        }
    }

    internal fun resultChannel(manager: NotificationManager, style: NotificationStyle): String {
        // Native result cards follow the user's task result channel settings, including mute.
        if (style == NotificationStyle.MI_ISLAND) {
            LiveNotificationRenderer.ensureLiveChannel(manager)
            return LiveNotificationRenderer.LIVE_CHANNEL_ID
        }
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT))
        return CHANNEL_ID
    }

    internal fun applyResultStyle(
        context: Context,
        builder: Notification.Builder,
        style: NotificationStyle,
        config: NotificationStyleConfig,
        title: String,
        subText: String,
        tapIntent: PendingIntent,
        taskType: String,
        result: String,
        text: String,
        displayText: CharSequence,
        itemsJson: String,
        merchantTransport: MerchantTransport = MerchantTransport.NONE,
    ) {
        val presented = IslandStatusCopy.presentTaskResult(taskType, result, text, itemsJson)
        val badgeKind = LiveNotificationRenderer.taskResultBadgeKind(result, taskType)
        val glyphMotion = IslandGlyphMotion.forTaskResult(
            taskType = taskType,
            deliveryResult = result,
            content = displayText.toString(),
            presented = presented,
            badgeKind = badgeKind,
            merchantTransport = merchantTransport,
        )
        val isDark = LiveNotificationRenderer.isDarkMode(context)
        val rewardAccent = LiveNotificationRenderer.resolveSemanticAccentColor(presented.accentHex, isDark)
        builder
            .setReaMicroSmallIcon()
            .setContentTitle(title)
            .setContentIntent(tapIntent)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        if (style == NotificationStyle.LIVE_ACTIVITY) {
            LiveNotificationRenderer.applyAndroid16TerminalLiveStyle(
                context = context,
                builder = builder,
                contentText = displayText,
                expandedText = displayText,
                summarySubText = subText,
                dynamicColor = config.liveActivityDynamicColor,
                accentColor = LiveNotificationRenderer.taskResultStatusColor(result, isDark) ?: rewardAccent,
                badgeKind = badgeKind,
                glyphMotion = glyphMotion,
                titleText = title,
            )
        } else {
            builder.setContentText(displayText).setSubText(subText)
            LiveNotificationRenderer.applyTaskResultAccentColor(
                context = context,
                builder = builder,
                result = result,
                badgeKind = badgeKind,
                rewardAccent = rewardAccent,
                glyphMotion = glyphMotion,
            )
            if (style == NotificationStyle.MI_ISLAND) {
                val payload = resultIslandPayload(
                    title = title,
                    content = displayText.toString(),
                    taskType = taskType,
                    result = result,
                    outerGlow = config.miIslandOuterGlow,
                    itemsJson = itemsJson,
                    merchantTransport = merchantTransport,
                )
                val bindings = payload.actions.map { HyperFocusProtocolV3.ActionBinding(it, tapIntent) }
                builder.addExtras(HyperFocusProtocolV3.buildExtrasBundle(context, payload, bindings))
                return
            }
            builder.setStyle(Notification.BigTextStyle().bigText(displayText).setSummaryText(subText))
        }
        builder.addAction(Notification.Action.Builder(null, "查看记录", tapIntent).build())
    }

    internal fun resultIslandPayload(
        title: String,
        content: String,
        taskType: String,
        result: String,
        outerGlow: Boolean,
        itemsJson: String = "",
        merchantTransport: MerchantTransport = MerchantTransport.NONE,
    ): HyperFocusProtocolV3.Payload {
        val presented = IslandStatusCopy.presentTaskResult(taskType, result, content, itemsJson)
        val deliveryResult = IslandStatusCopy.notificationResult(taskType, result, content)
        val badgeKind = LiveNotificationRenderer.taskResultBadgeKind(deliveryResult, taskType)
        val motion = IslandGlyphMotion.forTaskResult(
            taskType = taskType,
            deliveryResult = deliveryResult,
            content = content,
            presented = presented,
            badgeKind = badgeKind,
            merchantTransport = merchantTransport,
        )
        val compactTitle = IslandStatusCopy.compactTaskIslandTitle(title, taskType)
        return HyperFocusProtocolV3.Payload(
            template = HyperFocusProtocolV3.CardTemplate.HINT_ACTION,
            title = compactTitle,
            content = presented.content,
            subContent = presented.subContent,
            shortText = presented.shortText,
            islandLeftText = if (taskType == CourtyardCare.TASK_TYPE && CourtyardCare.hasSale(content)) "庭院售卖"
                else LiveNotificationRenderer.taskIslandLeftLabel(taskType),
            hintTitle = presented.hint.title,
            hintTag = presented.hint.tag,
            hintTagAccentHex = presented.hint.tagAccentHex,
            outerGlow = outerGlow,
            highlightShortText = true,
            accentHex = presented.accentHex,
            badgeKind = badgeKind,
            business = "reamicro_task",
            glyphMotion = motion,
            actions = listOf(
                HyperFocusProtocolV3.ActionSpec(
                    key = "miui.focus.action_task_records",
                    title = "查看记录",
                    highlighted = true,
                    accentHex = presented.accentHex,
                    useLauncherIcon = true,
                ),
            ),
        )
    }

    internal fun progressIslandPayload(
        taskType: String,
        phase: String,
        fullTitle: String,
        outerGlow: Boolean,
        merchantTransport: MerchantTransport = MerchantTransport.NONE,
        retry: TaskRetryNotice? = null,
    ): HyperFocusProtocolV3.Payload {
        val spec = LiveNotificationRenderer.taskProgressLiveSpec(phase)
        val compactTitle = IslandStatusCopy.compactTaskIslandTitle(fullTitle, taskType)
        return HyperFocusProtocolV3.Payload(
            template = HyperFocusProtocolV3.CardTemplate.MULTI_PROGRESS,
            title = compactTitle,
            content = retry?.prefix.orEmpty() + IslandStatusCopy.taskProgressContent(phase, taskType),
            shortText = retry?.shortText ?: spec.shortText,
            islandLeftText = LiveNotificationRenderer.taskIslandLeftLabel(taskType),
            ticker = compactTitle,
            progressTitle = retry?.title ?: IslandStatusCopy.taskProgressBarTitle(phase, taskType, spec.progressInTotal),
            progressPoints = 2,
            progress = spec.progressInTotal,
            isOngoing = true,
            islandFirstFloat = false,
            outerGlow = outerGlow,
            accentHex = LiveNotificationRenderer.taskProgressAccentHex(phase),
            badgeKind = spec.badgeKind,
            business = "reamicro_task",
            glyphMotion = IslandGlyphMotion.forTaskProgress(taskType, merchantTransport, spec.badgeKind),
        )
    }

    internal fun progress(context: Context, accountId: String, accountLabel: String, taskType: String, phase: String,
        merchantTransport: MerchantTransport = MerchantTransport.NONE, retryAttempt: Int = 0) {
        val prefix = TaskRetryNotice.forAttempt(retryAttempt)?.prefix.orEmpty()
        val update = intent("", "", prefix, "", accountId = accountId, accountLabel = accountLabel, taskType = taskType,
            merchantTransportType = merchantTransport.name)
            .putExtra(EXTRA_ACCOUNT_GENERATION, com.reamicro.fix.cloud.local.LocalTaskStore { context }.accountGeneration(accountId))
            .putExtra(EXTRA_PHASE, phase).putExtra(EXTRA_EVENT_AT, System.currentTimeMillis().toString())
        post(context, update, "local-task-progress")
    }

    @Synchronized
    internal fun cancelAccount(context: Context, accountId: String) {
        pendingUpdates.keys.removeAll { it.startsWith("task-progress:${accountId.length}:$accountId:") }
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.activeNotifications.filter {
                taskNotificationBelongsToAccount(it.tag, it.notification.group,
                    it.notification.extras.getString(EXTRA_ACCOUNT_ID), accountId)
            }.forEach { manager.cancel(it.tag, it.id) }
        }.onFailure { ModuleAndroidLog.error(LOG_TAG, "Failed to clear deleted account notifications", it) }
    }

    private fun postProgress(context: Context, intent: Intent): Boolean {
        val phase = intent.getStringExtra(EXTRA_PHASE).orEmpty()
        val rank = taskProgressPhaseRank(phase) ?: return false
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID).orEmpty().takeIf { it.isNotBlank() } ?: return false
        val taskType = intent.getStringExtra(EXTRA_TASK_TYPE).orEmpty().takeIf { it.isNotBlank() } ?: return false
        val at = intent.getStringExtra(EXTRA_EVENT_AT)?.toLongOrNull()?.takeIf { it > 0L } ?: return false
        val tag = taskProgressTag(accountId, taskType)
        val prefs = context.getSharedPreferences("reamicro_task_progress_order", Context.MODE_PRIVATE)
        val previousAt = prefs.getLong("$tag.at", 0L)
        val previousRank = prefs.getInt("$tag.phase", -1)
        if (!taskProgressEventAccepted(previousAt, previousRank, at, rank)) return true
        val runAt = taskProgressRunAt(prefs.getLong("$tag.run", 0L), previousAt, previousRank, at, rank)
        val dismissalToken = "$tag:$runAt"
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching {
            if (phase == "finished") {
                pendingUpdates.remove(tag)
                manager.cancel(tag, BASE_NOTIFICATION_ID)
            } else {
                val config = NotificationStyleStore.readForDelivery(context)
                val channelId = progressChannel(manager, config.style)
                if (!ModuleNotificationPermission.canPost(context, channelId)) return false
                val label = intent.getStringExtra(EXTRA_ACCOUNT_LABEL).orEmpty().ifBlank { accountId }
                val transport = MerchantTransport.from(intent.getStringExtra(MerchantTransport.TYPE))
                val retry = TaskRetryNotice.from(intent.getStringExtra(EXTRA_TEXT).orEmpty())
                fun send() {
                    if (NotificationDismissals.isDismissed(context, dismissalToken)) return
                    val notification = buildTaskProgress(
                        context, channelId, config, taskType, phase, dismissalToken,
                        accountId, label, transport, retry = retry,
                    )
                    manager.notify(tag, BASE_NOTIFICATION_ID, notification)
                }
                if (phase == "running" && previousRank in 0..1) {
                    postUpdate(tag, ::send)
                } else {
                    pendingUpdates.remove(tag)
                    send()
                }
            }
            check(prefs.edit().putLong("$tag.at", at).putInt("$tag.phase", rank).putLong("$tag.run", runAt).commit())
            true
        }.getOrDefault(false)
    }

    internal fun buildTaskProgress(
        context: Context,
        channelId: String,
        config: NotificationStyleConfig,
        taskType: String,
        phase: String,
        dismissalToken: String,
        accountId: String,
        label: String,
        merchantTransport: MerchantTransport,
        timeoutMs: Long = 15 * 60_000L,
        retry: TaskRetryNotice? = null,
    ): Notification {
        val progressSpec = LiveNotificationRenderer.taskProgressLiveSpec(phase)
        val progressGlyph = IslandGlyphMotion.forTaskProgress(taskType, merchantTransport, progressSpec.badgeKind)
        val progressBody = retry?.prefix.orEmpty() + IslandStatusCopy.taskProgressContent(phase, taskType)
        val title = LocalTaskRunner.localTaskTitle(taskType)
        val fullTitle = if (label.isBlank()) title else "$label · $title"
        val tapIntent = contentIntent(context, accountId)
        val subHeader = if (label.isNotBlank()) "自动任务 · $label" else "自动任务"
        val isDark = LiveNotificationRenderer.isDarkMode(context)
        val phaseAccent = if (phase == "waking" && config.style != NotificationStyle.LIVE_ACTIVITY) {
            LiveNotificationRenderer.resolveSemanticAccentColor(
                LiveNotificationRenderer.taskProgressAccentHex(phase),
                isDark,
            )
        } else null
        val builder = Notification.Builder(context, channelId).setReaMicroSmallIcon()
            .setContentTitle(fullTitle)
            .setContentText(progressBody)
            .setSubText(subHeader)
            .setContentIntent(tapIntent)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(timeoutMs)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        NotificationDismissals.attach(context, builder, dismissalToken)
        LiveNotificationRenderer.applyTaskResultAccentColor(
            context = context,
            builder = builder,
            result = "running",
            badgeKind = progressSpec.badgeKind,
            slot = if (config.style == NotificationStyle.LIVE_ACTIVITY) {
                NotificationIconSlot.LIVE_CARD_BADGE
            } else {
                NotificationIconSlot.STANDARD_LARGE_BADGE
            },
            rewardAccent = phaseAccent,
            glyphMotion = progressGlyph,
        )
        // Keep promoted Android 16+ Live Updates & Super Island ungrouped so SystemUI promotes to status chip.
        if (config.style == NotificationStyle.STANDARD) {
            builder
                .setGroup("reamicro.tasks.$accountId")
                .setStyle(Notification.BigTextStyle().bigText(progressBody).setSummaryText(subHeader))
                .setProgress(100, progressSpec.progressInTotal, progressSpec.isIndeterminate)
                .addAction(Notification.Action.Builder(null, "查看记录", tapIntent).build())
        }
        when (config.style) {
            NotificationStyle.LIVE_ACTIVITY -> {
                val liveChip = retry?.shortText ?: LiveNotificationRenderer.taskProgressLiveChipText(taskType, phase)
                builder
                    .setContentText(progressBody)
                    .addAction(Notification.Action.Builder(null, "查看记录", tapIntent).build())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    builder.setCategory(Notification.CATEGORY_PROGRESS)
                    LiveNotificationRenderer.applyAndroid16ProgressStyle(
                        context = context,
                        builder = builder,
                        segments = progressSpec.segments,
                        points = progressSpec.points,
                        progressInTotal = progressSpec.progressInTotal,
                        failedSegmentIndex = null,
                        shortText = liveChip,
                        isOngoing = true,
                        dynamicColor = config.liveActivityDynamicColor,
                        fallbackBrandColor = phaseAccent,
                        subText = subHeader,
                        titleText = fullTitle,
                        semanticTitleRole = if (phase == "waking") LiveSegmentRole.Tertiary else LiveSegmentRole.Primary,
                        isIndeterminate = progressSpec.isIndeterminate,
                        badgeKind = progressSpec.badgeKind,
                        glyphMotion = progressGlyph,
                    )
                }
            }
            NotificationStyle.MI_ISLAND -> {
                val payload = progressIslandPayload(taskType, phase, fullTitle, config.miIslandOuterGlow, merchantTransport, retry)
                builder.addExtras(HyperFocusProtocolV3.buildExtrasBundle(context, payload))
            }
            NotificationStyle.STANDARD -> Unit
        }
        return builder.build()
    }

    internal fun progressChannel(manager: NotificationManager, style: NotificationStyle): String {
        if (style != NotificationStyle.STANDARD) {
            LiveNotificationRenderer.ensureLiveChannel(manager)
            return LiveNotificationRenderer.LIVE_CHANNEL_ID
        }
        manager.createNotificationChannel(NotificationChannel(PROGRESS_CHANNEL, "任务运行状态", NotificationManager.IMPORTANCE_LOW))
        return PROGRESS_CHANNEL
    }

    private fun record(
        context: Context,
        messageId: String,
        title: String,
        text: CharSequence,
        result: String,
        source: String,
        delivered: Boolean,
        detail: String = "",
        taskType: String = "",
        itemsJson: String = "",
        accountId: String = "",
        accountLabel: String = "",
    ) {
        runCatching {
            NotificationRecordStore { context.applicationContext }.append(
                NotificationRecord(
                    at = System.currentTimeMillis(),
                    messageId = messageId,
                    title = title,
                    text = text.toString(),
                    result = result,
                    source = source,
                    delivered = delivered,
                    detail = detail,
                    taskType = taskType,
                    itemsJson = if (taskType == WishResultPreview.TASK_TYPE) itemsJson else "",
                    accountId = if (taskType == WishResultPreview.TASK_TYPE) accountId else "",
                    accountLabel = if (taskType == WishResultPreview.TASK_TYPE) accountLabel else "",
                ),
            )
        }
    }


    private const val BASE_NOTIFICATION_ID = 4400
}
