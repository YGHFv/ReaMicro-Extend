package com.reamicro.fix.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

internal object OnlineCompletionNotificationActions {
    const val PAUSE = "com.reamicro.fix.ONLINE_COMPLETION_PAUSE"
    const val CANCEL = "com.reamicro.fix.ONLINE_COMPLETION_CANCEL"
    const val DISMISS_ONLY = "dismiss_only"

    fun addTo(builder: Notification.Builder, context: Context, id: Int, key: String) {
        builder.addAction(Notification.Action.Builder(null, "暂停", pauseIntent(context, id, key)).build())
        builder.addAction(Notification.Action.Builder(null, "取消", cancelIntent(context, id, key)).build())
    }

    fun pauseIntent(context: Context, id: Int, key: String): PendingIntent =
        pendingIntent(context, id, key, PAUSE, requestCode = id * 2)

    fun cancelIntent(context: Context, id: Int, key: String): PendingIntent =
        pendingIntent(context, id, key, CANCEL, requestCode = id * 2 + 1)

    private fun pendingIntent(
        context: Context,
        id: Int,
        key: String,
        action: String,
        requestCode: Int,
    ): PendingIntent =
        PendingIntent.getBroadcast(context, requestCode, Intent(action).apply {
            setClass(context, OnlineCompletionNotificationReceiver::class.java)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra("id", id)
            putExtra("key", key)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
