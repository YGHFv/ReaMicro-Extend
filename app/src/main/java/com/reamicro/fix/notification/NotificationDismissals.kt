package com.reamicro.fix.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle

/** A dismissal hides this run's updates; it never requests a stop from the host. */
internal object NotificationDismissals {
    private const val PREFS = "reamicro_notification_dismissals"
    private const val EXTRA_TOKEN = "reamicro_dismissal_token"
    private const val ACTION = "com.reamicro.fix.DISMISS_NOTIFICATION_RUN"
    private const val MAX_DISMISSED_RUNS = 256

    fun downloadToken(id: Int, key: String): String = "download:$id:$key"

    fun isDismissed(context: Context, token: String): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(token)

    fun attach(context: Context, builder: Notification.Builder, token: String) {
        val intent = Intent(context, NotificationDismissalReceiver::class.java).apply {
            action = ACTION
            data = Uri.Builder().scheme("reamicro").authority("notification-dismissal").appendPath(token).build()
            putExtra(EXTRA_TOKEN, token)
        }
        builder.setDeleteIntent(PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        builder.addExtras(Bundle().apply { putString(EXTRA_TOKEN, token) })
    }

    @Synchronized
    fun receive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val token = intent.getStringExtra(EXTRA_TOKEN)?.takeIf { it.isNotBlank() } ?: return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.all
        val editor = prefs.edit()
        saved.entries.sortedBy { (it.value as? Long) ?: 0L }
            .take((saved.size - MAX_DISMISSED_RUNS + 1).coerceAtLeast(0)).forEach { editor.remove(it.key) }
        editor.putLong(token, System.currentTimeMillis()).commit()
    }

    /** Android still requires a notification when another task becomes the foreground owner. */
    fun forForeground(context: Context, notification: Notification, standardChannel: String): Notification {
        val token = notification.extras.getString(EXTRA_TOKEN) ?: return notification
        if (!isDismissed(context, token)) return notification
        val extras = Bundle(notification.extras).apply {
            remove(HyperFocusProtocolV3.EXTRA_PARAM)
            remove(HyperFocusProtocolV3.EXTRA_PICS)
            remove(HyperFocusProtocolV3.EXTRA_ACTIONS)
            remove(Notification.EXTRA_REQUEST_PROMOTED_ONGOING)
        }
        // recoverBuilder merges extras from its source notification; setExtras alone cannot remove them.
        val ordinary = notification.clone().apply { this.extras = extras }
        return Notification.Builder.recoverBuilder(context, ordinary)
            .setChannelId(standardChannel)
            .setStyle(Notification.BigTextStyle().bigText(extras.getCharSequence(Notification.EXTRA_TEXT)))
            .setOnlyAlertOnce(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) setRequestPromotedOngoing(false)
            }
            .build()
    }
}

class NotificationDismissalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        NotificationDismissals.receive(context, intent)
    }
}
