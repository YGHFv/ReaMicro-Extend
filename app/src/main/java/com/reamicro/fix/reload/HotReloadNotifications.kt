package com.reamicro.fix.reload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import com.reamicro.fix.notification.HyperFocusProtocolV3
import com.reamicro.fix.notification.LiveNotificationRenderer
import com.reamicro.fix.notification.LiveSegmentRole
import com.reamicro.fix.notification.NotificationBadgeIcons
import com.reamicro.fix.notification.NotificationBadgeKind
import com.reamicro.fix.notification.NotificationDismissals
import com.reamicro.fix.notification.NotificationStyle
import com.reamicro.fix.notification.NotificationStyleStore
import com.reamicro.fix.notification.setReaMicroSmallIcon

/** 系统禁止后台拉起时，让用户通过通知显式返回；不申请后台启动特权。 */
internal object HotReloadNotifications {
    private const val CHANNEL = "module_hot_reload"
    private const val ID = 10273

    fun dismiss(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }

    fun show(context: Context, pkg: String, message: String, finished: Boolean, runId: String, failed: Boolean = false) {
        if (context.packageName != com.reamicro.fix.notification.CloudTaskNotifications.MODULE_PACKAGE_NAME) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val styleConfig = NotificationStyleStore.read(context)
        val effectiveStyle = NotificationStyleStore.resolveEffectiveStyle(context, styleConfig)
        val useLiveChannel = effectiveStyle != NotificationStyle.STANDARD
        val channelId = if (useLiveChannel) {
            LiveNotificationRenderer.ensureLiveChannel(manager)
            LiveNotificationRenderer.LIVE_CHANNEL_ID
        } else {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "模块热重载", NotificationManager.IMPORTANCE_DEFAULT))
            CHANNEL
        }
        if (!com.reamicro.fix.notification.ModuleNotificationPermission.canPost(context, channelId)) {
            if (finished) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            return
        }
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val action = launch?.let {
            PendingIntent.getActivity(context, ID, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val moduleTap = LiveNotificationRenderer.openModuleIntent(context, requestCode = ID + 1)
        val failedResult = finished && failed
        val payload = islandPayload(finished, canReturnToHost = action != null, outerGlow = styleConfig.miIslandOuterGlow,
            failed = failedResult, message = message)
        val userMessage = message.trim().ifBlank { payload.content }
        val waitingConfirm = !finished && payload.badgeKind == NotificationBadgeKind.PAUSED
        val isDark = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val accentArgb = LiveNotificationRenderer.resolveSemanticAccentColor(payload.accentHex, isDark)
        val notification = Notification.Builder(context, channelId)
            .setReaMicroSmallIcon()
            .setContentTitle(payload.title)
            .setContentText(userMessage)
            .setSubText("模块热重载")
            .setColor(accentArgb)
            .setLargeIcon(
                NotificationBadgeIcons.renderLargeBadgeIcon(
                    kind = payload.badgeKind,
                    accentColor = accentArgb,
                    isDark = isDark,
                    slot = if (effectiveStyle == NotificationStyle.LIVE_ACTIVITY) {
                        com.reamicro.fix.notification.NotificationIconSlot.LIVE_CARD_BADGE
                    } else {
                        com.reamicro.fix.notification.NotificationIconSlot.STANDARD_LARGE_BADGE
                    },
                    context = context,
                    glyphMotion = payload.glyphMotion,
                ),
            )
            .setContentIntent(if (finished && action != null) action else moduleTap)
            .setShowWhen(true)
            .setOngoing(!finished)
            .setAutoCancel(finished)
            .setOnlyAlertOnce(true)
        val dismissalToken = "reload:$pkg:$runId"
        NotificationDismissals.attach(context, notification, dismissalToken)
        if (finished && action != null) {
            val nextIcon = NotificationBadgeIcons.renderHintActionIcon(
                iconKind = HyperFocusProtocolV3.ActionIconKind.OPEN,
                tintColor = android.graphics.Color.WHITE,
            )
            notification.addAction(Notification.Action.Builder(nextIcon, "返回阅微", action).build())
        } else if (finished) {
            notification.addAction(Notification.Action.Builder(null, "进入模块", moduleTap).build())
        }
        when (effectiveStyle) {
            NotificationStyle.STANDARD -> {
                notification.setStyle(Notification.BigTextStyle().bigText(userMessage).setSummaryText("模块热重载"))
                payload.progress?.let { notification.setProgress(100, it, false) }
            }
            NotificationStyle.LIVE_ACTIVITY -> {
                val role = when {
                    failedResult -> LiveSegmentRole.Error
                    waitingConfirm -> LiveSegmentRole.Paused
                    finished -> LiveSegmentRole.Success
                    else -> LiveSegmentRole.Primary
                }
                val spec = LiveNotificationRenderer.hotReloadLiveSpec(finished && !failedResult).let {
                    if (failedResult || waitingConfirm) it.copy(
                        segments = it.segments.map { segment -> segment.copy(role = role) },
                        points = it.points.map { point -> point.copy(role = role) },
                        shortText = payload.shortText,
                        badgeKind = payload.badgeKind,
                    ) else it
                }
                val liveChip = if (waitingConfirm || failedResult) payload.shortText else {
                    LiveNotificationRenderer.hotReloadLiveChipText(finished, spec.progressInTotal)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    notification.setCategory(Notification.CATEGORY_PROGRESS)
                    LiveNotificationRenderer.applyAndroid16ProgressStyle(
                        context = context,
                        builder = notification,
                        segments = spec.segments,
                        points = spec.points,
                        progressInTotal = spec.progressInTotal,
                        failedSegmentIndex = if (failedResult) spec.segments.lastIndex else null,
                        shortText = liveChip,
                        isOngoing = !finished,
                        dynamicColor = styleConfig.liveActivityDynamicColor,
                        fallbackBrandColor = if (finished || failedResult || waitingConfirm) accentArgb else null,
                        subText = "模块热重载",
                        titleText = payload.title,
                        semanticTitleRole = role,
                        isIndeterminate = spec.isIndeterminate,
                        badgeKind = spec.badgeKind,
                        glyphMotion = payload.glyphMotion,
                    )
                } else {
                    notification.setStyle(Notification.BigTextStyle().bigText(userMessage).setSummaryText("模块热重载"))
                }
            }
            NotificationStyle.MI_ISLAND -> {
                val bindings = payload.actions.map { HyperFocusProtocolV3.ActionBinding(it, action ?: moduleTap) }
                notification.addExtras(HyperFocusProtocolV3.buildExtrasBundle(context, payload, bindings))
            }
        }
        if (!NotificationDismissals.isDismissed(context, dismissalToken)) {
            runCatching { manager.notify(ID, notification.build()) }.onFailure {
                if (finished) Toast.makeText(context, userMessage, Toast.LENGTH_LONG).show()
            }
        }
    }

    internal fun islandPayload(
        finished: Boolean,
        canReturnToHost: Boolean,
        outerGlow: Boolean,
        failed: Boolean = false,
        message: String = "",
    ): HyperFocusProtocolV3.Payload {
        val spec = LiveNotificationRenderer.hotReloadLiveSpec(finished)
        val failedResult = finished && failed
        val waitingConfirm = !finished && (message.contains("中断") || message.contains("尚未确认"))
        val islandContent = when {
            failedResult -> message.ifBlank { "热重载未完成，请查看原因" }
            waitingConfirm -> "框架连接中断，恢复后将核对结果"
            else -> LiveNotificationRenderer.hotReloadIslandContent(finished, canReturnToHost)
        }
        if (finished) {
            val accentHex = if (failedResult) "#D93025" else "#1A9862"
            return HyperFocusProtocolV3.Payload(
                template = HyperFocusProtocolV3.CardTemplate.HINT_ACTION,
                title = if (failedResult) "阅微模块 · 热重载失败" else "阅微模块 · 热重载完成",
                content = islandContent,
                // Keep the expanded body as one sentence; a subContent here only adds a redundant `|...` suffix.
                subContent = "",
                shortText = if (failedResult) "重载失败" else spec.shortText,
                ticker = if (failedResult) message.ifBlank { "热重载未完成，请查看原因" } else "阅微模块 · 热重载完成",
                islandLeftText = "热重载",
                hintTitle = if (failedResult) "请查看失败原因" else "更新已生效",
                hintTag = if (failedResult) "未完成" else "已重载",
                hintTagAccentHex = accentHex,
                outerGlow = outerGlow,
                highlightShortText = true,
                accentHex = accentHex,
                badgeKind = if (failedResult) NotificationBadgeKind.ERROR else spec.badgeKind,
                business = "reamicro_hot_reload",
                actions = listOf(
                    HyperFocusProtocolV3.ActionSpec(
                        key = "miui.focus.action_hot_reload_return",
                        title = if (canReturnToHost) "返回阅微" else "进入模块",
                        highlighted = true,
                        accentHex = accentHex,
                        iconKind = HyperFocusProtocolV3.ActionIconKind.OPEN,
                        useLauncherIcon = !canReturnToHost,
                    ),
                ),
            )
        }
        return HyperFocusProtocolV3.Payload(
            template = HyperFocusProtocolV3.CardTemplate.MULTI_PROGRESS,
            title = if (waitingConfirm) "阅微模块 · 等待确认" else "阅微模块 · 正在热重载",
            content = islandContent,
            subContent = "",
            shortText = if (waitingConfirm) "待确认" else "${spec.progressInTotal}%",
            islandLeftText = "热重载",
            progressTitle = if (waitingConfirm) "等待确认 · ${spec.progressInTotal}%" else "加载新版本 · ${spec.progressInTotal}%",
            progressPoints = 2,
            progress = spec.progressInTotal,
            isOngoing = true,
            islandFirstFloat = false,
            outerGlow = outerGlow,
            accentHex = if (waitingConfirm) "#D47614" else "#006EFF",
            badgeKind = if (waitingConfirm) NotificationBadgeKind.PAUSED else spec.badgeKind,
            business = "reamicro_hot_reload",
        )
    }
}
