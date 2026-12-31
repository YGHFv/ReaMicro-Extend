package com.reamicro.fix.cloud.local

import android.content.Context
import android.os.Looper
import android.widget.Toast
import com.reamicro.fix.cloud.api.CloudTaskNotificationPoller
import com.reamicro.fix.core.HostPackages
import com.reamicro.fix.notification.CloudTaskNotifications
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.reload.TaskCancellation
import com.reamicro.fix.xposed.HookRuntime
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** One batch per host launch; activity recreation and resume never create a second batch. */
internal object HostLocalTaskRunner {
    private val started = AtomicBoolean()
    @Volatile private var cancellation: TaskCancellation? = null

    fun start(context: Context, accountId: String, token: String, isCurrent: () -> Boolean) {
        if (!HostPackages.contains(context.packageName) || accountId.isBlank() || token.isBlank() ||
            !runCatching(isCurrent).getOrDefault(false)) return
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        val active = TaskCancellation()
        cancellation = active
        try {
            ModuleResources.maintenanceThread({
                try {
                    TaskCancellation.current()?.register(active::cancel).use {
                        active.run {
                            if (!isCurrent()) return@run
                            // Host hot reload creates a new class loader, but must not run a second batch.
                            val prefs = app.getSharedPreferences("reamicro_host_task_launch", Context.MODE_PRIVATE)
                            val boot = runCatching { android.provider.Settings.Global.getInt(app.contentResolver, "boot_count", -1) }
                                .getOrDefault(-1)
                            val launch = "$boot:${android.os.Process.myPid()}:${android.os.Process.getStartUptimeMillis()}"
                            val gate = HostTaskLaunchGate({ prefs.getString("launch", null) }, { prefs.edit().putString("launch", it).commit() })
                            if (!gate.claim(launch)) return@run
                            val store = LocalTaskStore { app }
                            store.refreshToken(accountId, token)
                            val current = { !active.isCancelled && isCurrent() }
                            val scoped = hostTaskRepository(store, accountId, current)
                            runHostTaskBatch(LocalTaskEngine(scoped), current) {
                                ModuleResources.handler(Looper.getMainLooper()).post {
                                    runCatching {
                                        if (current()) Toast.makeText(app,
                                            "自动任务已完成，详情请查看任务记录。", Toast.LENGTH_LONG).show()
                                    }.onFailure { HookRuntime.logError("ReaMicro host task completion toast failed", it) }
                                }
                            }
                            deliverResults(app, store, accountId, current)
                        }
                    }
                } catch (_: java.util.concurrent.CancellationException) {
                    // Account switching and hot reload cancel this batch without starting another.
                } catch (error: Exception) {
                    HookRuntime.logError("ReaMicro host task batch failed", error)
                }
            }, "ReaMicro-HostTasks", onFinished = { cancellation = null }).start()
        } catch (error: Exception) {
            cancellation = null
            started.set(false)
            HookRuntime.logError("ReaMicro host task batch could not start", error)
        }
    }

    fun cancel() { cancellation?.cancel() }

    private fun deliverResults(app: Context, store: LocalTaskStore, accountId: String, current: () -> Boolean) {
        if (!current()) return
        val generation = store.accountGeneration(accountId)
        for (item in store.pendingNotifications(accountId)) {
            if (!current()) return
            val id = item.optString("id")
            val type = item.optString("taskType")
            if (id.isBlank() || type !in LocalTaskCredentials.taskTypes || item.optString("accountId") != accountId ||
                item.optString("accountGeneration") != generation) continue
            val result = item.optString("result")
            val title = LocalTaskRunner.localTaskTitle(type) + if (result == "success") "" else "异常"
            val messageId = "host_$id"
            val intent = CloudTaskNotifications.intent(messageId, title, item.optString("message"), result,
                item.optString("items"), accountLabel = item.optString("accountLabel"), taskType = type,
                merchantTransportType = item.optString(MerchantTransport.TYPE))
            if (!CloudTaskNotificationPoller.confirmModuleDelivery(app, intent, messageId)) return
            store.acknowledgeNotifications(accountId, setOf(id))
        }
    }
}

internal class HostTaskLaunchGate(private val read: () -> String?, private val write: (String) -> Boolean) {
    @Synchronized fun claim(launch: String): Boolean {
        require(launch.isNotBlank())
        if (read() == launch) return false
        check(write(launch)) { "宿主任务启动状态保存失败" }
        return true
    }
}

internal fun runHostTaskBatch(
    engine: LocalTaskEngine, isCurrent: () -> Boolean, onCompleted: () -> Unit,
): List<LocalTaskRecord> {
    val records = engine.runDue(maxTasks = LocalTaskCredentials.taskTypes.size, hostBatch = true)
    if (records.isNotEmpty() && !Thread.currentThread().isInterrupted &&
        TaskCancellation.current()?.isCancelled != true && isCurrent()) onCompleted()
    return records
}

/** Cold starts have no timer. A wish still belongs to one confirmed reward on this account. */
internal fun readyAtHostLaunch(task: LocalTask, state: JSONObject, checkin: JSONObject, now: Long): Boolean {
    if (!task.enabled || task.taskType !in LocalTaskCredentials.taskTypes || task.requestPausedUntil > now) return false
    if (LocalTaskRetry.stopped(state) &&
        (task.taskType == "traveling_merchant" || task.nextRunAt <= 0L || task.nextRunAt > now)) return false
    if (task.taskType == "yeshe_draw_card") {
        val loreId = claimedLoreIdToday(checkin, now)
        return loreId > 0L && state.optBoolean("drawPending") && state.optLong("drawRewardLoreId") == loreId &&
            task.nextRunAt <= now
    }
    // The host has no daily timer. A newly enabled task can have a future standalone schedule.
    if (task.lastRunAt in 1L..now && task.configUpdatedAt <= task.lastRunAt &&
        state.optLong(LocalTaskRequests.HOST_CHECK_AT) > now) return false
    if (confirmedTaskWait(task, state, now) != null) return false
    return when (task.taskType) {
        AutoReadTimeLock.TASK_TYPE -> !task.hostReadOncePerDay || !hostReadAlreadyAttempted(state, now)
        CourtyardCare.TASK_TYPE -> task.renewsCourtyard || CourtyardCare.deferredOutcome(state, now) == null
        else -> true
    }
}

internal fun hostTaskCheckAt(task: LocalTask, outcome: CloudTaskLocalRunner.Outcome, candidate: Long, now: Long): Long {
    if (outcome.result != "success") return candidate
    val state = outcome.state
    val override = state.optLong("nextRunAtOverride")
    val recheck = now + CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS
    return when (task.taskType) {
        "yeshe_checkin" -> minOf(override, nextDailyRunAt("00:00", now))
        "traveling_merchant" -> {
            val end = state.optLong(LocalTaskStore.KEY_MERCHANT_END_TIME)
            minOf(override, recheck, end.takeIf { it > now } ?: Long.MAX_VALUE)
        }
        "pawn" -> minOf(state.optLong(LocalTaskRequests.HOST_CHECK_AT, recheck), nextDailyRunAt("00:00", now))
        AutoReadTimeLock.TASK_TYPE -> if (override > 0L) candidate else 0L
        CourtyardCare.TASK_TYPE -> override.takeIf { it > 0L } ?: recheck
        else -> 0L
    }
}

/** Only the current host account owns this outbox. The module receives display text and a receipt ID. */
internal fun hostTaskRepository(
    store: LocalTaskRepository, accountId: String, isCurrent: () -> Boolean,
): LocalTaskRepository = object : LocalTaskRepository by store {
    override fun accountIds(): List<String> = listOf(accountId)
    override fun executionEnabled(): Boolean = isCurrent()
}
