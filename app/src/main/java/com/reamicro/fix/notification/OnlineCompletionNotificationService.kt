package com.reamicro.fix.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.reamicro.fix.logging.ModuleAndroidLog
import com.reamicro.fix.logging.ModuleLogState

class OnlineCompletionNotificationService : Service() {
    private data class DownloadProgress(
        val key: String,
        val issuedAt: Long,
        val cancellable: Boolean,
        val title: String,
        val text: String,
        val progress: Int,
    )

    private var foregroundId: Int = 0
    private val activeNotifications = linkedMapOf<Int, DownloadProgress>()
    private val liveness = OnlineNotificationLiveness()
    private var latestStartId = 0
    private var acknowledgementRegistered = false
    private val acknowledgement = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            liveness.acknowledge(intent.getIntExtra(EXTRA_ID, 0),
                intent.getStringExtra(EXTRA_KEY).orEmpty(), SystemClock.elapsedRealtime())
        }
    }
    private var wakeLock: PowerManager.WakeLock? = null
    private val wakeLockHandler = com.reamicro.fix.reload.ModuleResources.handler(Looper.getMainLooper())
    private val wakeLockRenewal = object : Runnable {
        override fun run() {
            if (foregroundId == 0) return
            acquireOrRenewWakeLock()
            wakeLockHandler.postDelayed(this, WAKE_LOCK_RENEW_INTERVAL_MS)
        }
    }
    private val hostHeartbeat = object : Runnable {
        override fun run() {
            if (foregroundId == 0) return
            liveness.expired(SystemClock.elapsedRealtime()).forEach { id ->
                ModuleAndroidLog.legacy(LOG_TAG, "host task heartbeat expired id=$id")
                cancelHostTask(id, activeNotifications[id]?.key.orEmpty())
                removeActiveNotification(id, latestStartId)
            }
            if (foregroundId == 0) return
            sendHostHeartbeat()
            wakeLockHandler.postDelayed(this, HOST_HEARTBEAT_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(this, acknowledgement, IntentFilter(ACTION_ONLINE_COMPLETION_HEARTBEAT_ACK),
            ContextCompat.RECEIVER_EXPORTED)
        acknowledgementRegistered = true
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        ModuleLogState.applyFromIntent(intent)
        val id = intent?.getIntExtra(EXTRA_ID, 0)?.takeIf { it > 0 } ?: FALLBACK_NOTIFICATION_ID
        val key = intent?.getStringExtra(EXTRA_KEY).orEmpty()
        val issuedAt = intent?.getLongExtra(OnlineNotificationEventOrder.EXTRA_ISSUED_AT, 0L) ?: 0L
        runCatching {
            if (intent?.action == ACTION_ONLINE_COMPLETION_CANCEL) {
                if (OnlineNotificationEventOrder.matches(id, key) && OnlineNotificationEventOrder.accept(id, issuedAt, key)) {
                    removeActiveNotification(id, startId)
                } else if (activeNotifications.isEmpty()) {
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }
            if (intent?.action != ACTION_ONLINE_COMPLETION_NOTIFICATION) {
                ModuleAndroidLog.legacy(LOG_TAG, "module foreground service ignored unexpected action=${intent?.action}")
                stopForegroundNow(removeNotification = true)
                stopSelf(startId)
                return START_NOT_STICKY
            }
            if (!OnlineNotificationEventOrder.accept(id, issuedAt, key)) {
                if (activeNotifications.isEmpty()) stopSelf(startId)
                return START_NOT_STICKY
            }
            if (intent.getBooleanExtra(EXTRA_DONE, false)) {
                val dismissed = NotificationDismissals.isDismissed(this, NotificationDismissals.downloadToken(id, key))
                removeActiveNotification(id, startId, removeNotification = dismissed)
                return START_NOT_STICKY
            }
            // The receiver already posted this update. Only a new foreground owner needs a notification here.
            val task = DownloadProgress(
                key = key,
                issuedAt = issuedAt,
                cancellable = intent.getBooleanExtra(EXTRA_CANCELLABLE, false),
                title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { ONLINE_COMPLETION_TITLE },
                text = intent.getStringExtra(EXTRA_TEXT).orEmpty(),
                progress = intent.getIntExtra(EXTRA_PROGRESS, 0).coerceIn(0, 100),
            )
            activeNotifications[id] = task
            liveness.track(id, key, SystemClock.elapsedRealtime())
            if (foregroundId == 0) {
                startForegroundCompat(id, task)
                startWakeLockRenewal()
            }
        }.onFailure {
            ModuleAndroidLog.legacy(LOG_TAG, "module foreground notification failed", it)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        foregroundId = 0
        activeNotifications.clear()
        liveness.clear()
        if (acknowledgementRegistered) {
            unregisterReceiver(acknowledgement)
            acknowledgementRegistered = false
        }
        stopWakeLockRenewal()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // The OS data-sync budget is exhausted. Release the lock and ask the host to stop work.
        activeNotifications.toMap().forEach { (id, task) ->
            cancelHostTask(id, task.key)
            notificationManager()?.cancel(id)
        }
        activeNotifications.clear()
        liveness.clear()
        foregroundId = 0
        stopWakeLockRenewal()
        stopForegroundNow(removeNotification = true)
        stopSelf()
    }

    private fun cancelHostTask(id: Int, key: String) {
        HOST_PACKAGES.forEach { packageName ->
            runCatching {
                sendBroadcast(Intent(ACTION_ONLINE_COMPLETION_CANCEL).apply {
                    setPackage(packageName)
                    addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    putExtra(EXTRA_ID, id)
                    putExtra(EXTRA_KEY, key)
                })
            }.onFailure { ModuleAndroidLog.legacy(LOG_TAG, "host task cancellation failed id=$id", it) }
        }
    }

    private fun removeActiveNotification(id: Int, startId: Int, removeNotification: Boolean = true) {
        activeNotifications.remove(id)
        liveness.remove(id)
        if (id == foregroundId) {
            // Detach a published result before changing IDs, otherwise Android removes the previous notification.
            stopForegroundNow(removeNotification)
            foregroundId = 0
            val replacement = activeNotifications.entries.firstOrNull { (otherId, task) ->
                // A newer progress or result may already be visible while its service command is queued.
                task.issuedAt >= (OnlineNotificationEventOrder.version(otherId) ?: 0L)
            }
            if (replacement != null) {
                startForegroundCompat(replacement.key, replacement.value)
            } else {
                stopWakeLockRenewal()
            }
        } else if (removeNotification) {
            notificationManager()?.cancel(id)
        }
        if (foregroundId == 0) stopSelf(startId)
        ModuleAndroidLog.legacy(
            LOG_TAG,
            "module service task finished id=$id removed=$removeNotification active=${activeNotifications.size}",
        )
    }

    private fun startWakeLockRenewal() {
        wakeLockHandler.removeCallbacks(wakeLockRenewal)
        wakeLockHandler.removeCallbacks(hostHeartbeat)
        acquireOrRenewWakeLock()
        sendHostHeartbeat()
        wakeLockHandler.postDelayed(wakeLockRenewal, WAKE_LOCK_RENEW_INTERVAL_MS)
        wakeLockHandler.postDelayed(hostHeartbeat, HOST_HEARTBEAT_INTERVAL_MS)
    }

    private fun acquireOrRenewWakeLock() {
        val lock = wakeLock ?: (
            (getSystemService(POWER_SERVICE) as? PowerManager)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                ?.also {
                    it.setReferenceCounted(false)
                    wakeLock = it
                }
                ?: return
            )
        runCatching {
            if (lock.isHeld) lock.release()
            lock.acquire(WAKE_LOCK_TIMEOUT_MS)
        }.onFailure {
            ModuleAndroidLog.legacy(LOG_TAG, "module download wake lock acquire failed", it)
        }
    }

    private fun sendHostHeartbeat() {
        activeNotifications.toMap().forEach { (id, task) ->
            HOST_PACKAGES.forEach { packageName ->
                runCatching {
                    val heartbeat = Intent(ACTION_ONLINE_COMPLETION_HEARTBEAT).apply {
                        setPackage(packageName)
                        addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        putExtra(EXTRA_ID, id)
                        putExtra(EXTRA_KEY, task.key)
                    }
                    sendBroadcast(heartbeat)
                }.onFailure {
                    ModuleAndroidLog.legacy(LOG_TAG, "module download heartbeat failed package=$packageName", it)
                }
            }
        }
    }

    private fun stopWakeLockRenewal() {
        wakeLockHandler.removeCallbacks(wakeLockRenewal)
        wakeLockHandler.removeCallbacks(hostHeartbeat)
        runCatching {
            wakeLock?.takeIf { it.isHeld }?.release()
        }.onFailure {
            ModuleAndroidLog.legacy(LOG_TAG, "module download wake lock release failed", it)
        }
        wakeLock = null
    }

    private fun startForegroundCompat(id: Int, task: DownloadProgress) {
        val notification = buildNotification(id, task)
        val foregroundNotification = NotificationDismissals.forForeground(this, notification, ONLINE_COMPLETION_NOTIFICATION_CHANNEL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                startForeground(id, foregroundNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            }.getOrElse {
                startForeground(id, foregroundNotification)
            }
        } else {
            startForeground(id, foregroundNotification)
        }
        foregroundId = id
    }

    private fun stopForegroundNow(removeNotification: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(
                if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH,
            )
        } else {
            @Suppress("DEPRECATION")
            stopForeground(removeNotification)
        }
    }

    private fun buildNotification(id: Int, task: DownloadProgress): Notification {
        ensureChannel()
        val manager = notificationManager()
        if (manager != null) {
            return LiveNotificationRenderer.buildOnlineCompletionNotification(
                context = this,
                manager = manager,
                standardChannelId = ONLINE_COMPLETION_NOTIFICATION_CHANNEL,
                id = id,
                key = task.key,
                cancellable = task.cancellable,
                bookName = task.title,
                status = task.text,
                progress = task.progress,
                done = false,
                isForegroundService = true,
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, ONLINE_COMPLETION_NOTIFICATION_CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        builder
            .setReaMicroSmallIcon()
            .setContentTitle(onlineCompletionDownloadTitle(task.progress, task.text))
            .setContentText(onlineCompletionDownloadText(task.title, task.text))
            .setStyle(Notification.BigTextStyle().bigText(onlineCompletionDownloadBigText(task.title, task.text, task.progress)))
            .setContentIntent(LiveNotificationRenderer.openModuleIntent(this, requestCode = 4300 + (id and 0xFF)))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, task.progress, false)
        if (task.cancellable) {
            OnlineCompletionNotificationActions.addTo(builder, this, id, task.key)
        }
        NotificationDismissals.attach(this, builder, NotificationDismissals.downloadToken(id, task.key))
        return builder.build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        notificationManager()?.createNotificationChannel(
            NotificationChannel(
                ONLINE_COMPLETION_NOTIFICATION_CHANNEL,
                ONLINE_COMPLETION_TITLE,
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun notificationManager(): NotificationManager? =
        getSystemService(NOTIFICATION_SERVICE) as? NotificationManager

    private companion object {
        const val LOG_TAG = "ReaMicroNotify"
        const val ACTION_ONLINE_COMPLETION_NOTIFICATION = "com.reamicro.fix.ONLINE_COMPLETION_NOTIFICATION"
        const val ACTION_ONLINE_COMPLETION_CANCEL = "com.reamicro.fix.ONLINE_COMPLETION_CANCEL"
        const val ACTION_ONLINE_COMPLETION_HEARTBEAT = "com.reamicro.fix.ONLINE_COMPLETION_HEARTBEAT"
        const val ACTION_ONLINE_COMPLETION_HEARTBEAT_ACK = "com.reamicro.fix.ONLINE_COMPLETION_HEARTBEAT_ACK"
        const val EXTRA_ID = "id"
        const val EXTRA_KEY = "key"
        const val EXTRA_CANCELLABLE = "cancellable"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_DONE = "done"
        const val ONLINE_COMPLETION_TITLE = "\u5728\u7ebf\u8865\u5168"
        const val ONLINE_COMPLETION_NOTIFICATION_CHANNEL = "reamicro_online_completion_download"
        const val FALLBACK_NOTIFICATION_ID = 4300
        const val WAKE_LOCK_TAG = "ReaMicro:OnlineCompletion"
        const val WAKE_LOCK_TIMEOUT_MS = 15 * 60 * 1_000L
        const val WAKE_LOCK_RENEW_INTERVAL_MS = 10 * 60 * 1_000L
        const val HOST_HEARTBEAT_INTERVAL_MS = 30_000L
        val HOST_PACKAGES = com.reamicro.fix.core.HostPackages.all
    }
}
