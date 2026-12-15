package com.reamicro.fix.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.reamicro.fix.BuildConfig
import com.reamicro.fix.logging.ModuleAndroidLog
import com.reamicro.fix.logging.ModuleLogState

internal object BookshelfUpdateNotifications {
    const val EXTRA_REPORT = "bookshelf_update_report"
    private const val EXTRA_TITLE = "bookshelf_report_title"
    private const val EXTRA_SUMMARY = "bookshelf_report_summary"
    private const val EXTRA_DETAILS = "bookshelf_report_details"
    private const val CHANNEL = "reamicro_bookshelf_update_report"
    private const val NOTIFICATION_ID = 0x524d5342

    fun send(context: Context, report: BookshelfUpdateReport, conciseLogEnabled: Boolean) {
        // 使用模块通知权限，不经过单书下载服务及其完成后自动消失逻辑。
        val intent = Intent("com.reamicro.fix.ONLINE_COMPLETION_NOTIFICATION").apply {
            setClassName(BuildConfig.APPLICATION_ID, OnlineCompletionNotificationReceiver::class.java.name)
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra(EXTRA_REPORT, true)
            putExtra(EXTRA_TITLE, report.title)
            putExtra(EXTRA_SUMMARY, report.summary)
            putExtra(EXTRA_DETAILS, report.details.take(30_000))
            putExtra(ModuleLogState.EXTRA_CONCISE_LOG_ENABLED, conciseLogEnabled)
        }
        context.sendBroadcast(intent)
    }

    fun receive(context: Context, intent: Intent) {
        if (context.packageName != BuildConfig.APPLICATION_ID) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val title = intent.getStringExtra(EXTRA_TITLE)?.take(100) ?: return
        val summary = intent.getStringExtra(EXTRA_SUMMARY)?.take(500) ?: return
        val details = intent.getStringExtra(EXTRA_DETAILS)?.take(30_000) ?: return
        val styleConfig = NotificationStyleStore.read(context)
        val effectiveStyle = NotificationStyleStore.resolveEffectiveStyle(context, styleConfig)
        val useIsland = effectiveStyle == NotificationStyle.MI_ISLAND
        val useLiveActivity = effectiveStyle == NotificationStyle.LIVE_ACTIVITY
        // 原生进度通知已提示任务结束，详情沿用独立渠道的提醒设置。
        val channelId = if (useIsland) {
            LiveNotificationRenderer.ensureLiveChannel(manager)
            LiveNotificationRenderer.LIVE_CHANNEL_ID
        } else {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "书架更新详情", NotificationManager.IMPORTANCE_LOW))
            CHANNEL
        }
        if (!ModuleNotificationPermission.canPost(context, channelId)) return
        val tapIntent = LiveNotificationRenderer.openModuleIntent(context, requestCode = 4501)
        val payload = islandPayload(title, summary, styleConfig.miIslandOuterGlow)
        val isDark = LiveNotificationRenderer.isDarkMode(context)
        val accentArgb = LiveNotificationRenderer.resolveSemanticAccentColor(payload.accentHex, isDark)
        val builder = Notification.Builder(context, channelId)
            .setReaMicroSmallIcon()
            .setContentTitle(title)
            .setContentIntent(tapIntent)
            .setShowWhen(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
        if (useLiveActivity) {
            LiveNotificationRenderer.applyAndroid16TerminalLiveStyle(
                context = context,
                builder = builder,
                contentText = summary,
                expandedText = details,
                summarySubText = "书架更新",
                dynamicColor = styleConfig.liveActivityDynamicColor,
                accentColor = accentArgb,
                badgeKind = payload.badgeKind,
                glyphMotion = payload.glyphMotion,
                titleText = title,
            )
        } else {
            builder
                .setContentText(summary)
                .setSubText("书架更新")
                .setColor(accentArgb)
                .setLargeIcon(
                    NotificationBadgeIcons.renderLargeBadgeIcon(
                        kind = payload.badgeKind,
                        accentColor = accentArgb,
                        isDark = isDark,
                        context = context,
                        glyphMotion = payload.glyphMotion,
                    ),
                )
            if (useIsland) {
                val bindings = payload.actions.map { HyperFocusProtocolV3.ActionBinding(it, tapIntent) }
                builder.addExtras(HyperFocusProtocolV3.buildExtrasBundle(context, payload, bindings))
            } else {
                builder.setStyle(Notification.BigTextStyle().bigText(details).setSummaryText(summary))
            }
        }
        if (!useIsland) {
            builder.addAction(Notification.Action.Builder(null, "进入模块", tapIntent).build())
        }
        // 固定ID替换上次汇总；保留到用户清除，不设置完成后自动取消计时。
        manager.notify(NOTIFICATION_ID, builder.build())
        ModuleAndroidLog.legacy("ReaMicroNotify", "bookshelf report posted: $summary")
    }

    internal fun islandPayload(
        title: String,
        summary: String,
        outerGlow: Boolean,
        openActionKey: String = "miui.focus.action_bookshelf_open",
    ): HyperFocusProtocolV3.Payload {
        val (badgeKind, accentHex) = when {
            title.contains("未完成") -> NotificationBadgeKind.ERROR to IslandStatusCopy.HEX_ERROR
            title.contains("停止") -> NotificationBadgeKind.PAUSED to IslandStatusCopy.HEX_SLATE
            title.contains("暂停") || title.contains("待下载") -> NotificationBadgeKind.PAUSED to IslandStatusCopy.HEX_PAUSED
            else -> NotificationBadgeKind.BOOKSHELF to IslandStatusCopy.HEX_BOOKSHELF
        }
        val presentation = LiveNotificationRenderer.bookshelfIslandPresentation(title, summary)
        val checkedPattern = Regex("已检查\\s*([\\d/]+)\\s*本")
        val checked = checkedPattern.find(summary)?.groupValues?.getOrNull(1)
        val subContent = checked?.let { "已检查 $it 本" }
            ?.takeUnless { checkedPattern.containsMatchIn(presentation.content) }.orEmpty()
        return HyperFocusProtocolV3.Payload(
            template = HyperFocusProtocolV3.CardTemplate.HINT_ACTION,
            title = title,
            content = presentation.content,
            subContent = subContent,
            shortText = LiveNotificationRenderer.bookshelfReportShortText(title, summary),
            islandLeftText = "书架更新",
            hintTitle = presentation.hintTitle,
            hintTag = presentation.hintTag,
            hintTagAccentHex = accentHex,
            outerGlow = outerGlow,
            highlightShortText = true,
            accentHex = accentHex,
            badgeKind = badgeKind,
            business = "reamicro_bookshelf",
            actions = listOf(
                HyperFocusProtocolV3.ActionSpec(
                    key = openActionKey,
                    title = "进入模块",
                    highlighted = true,
                    accentHex = accentHex,
                    useLauncherIcon = true,
                ),
            ),
        )
    }
}
