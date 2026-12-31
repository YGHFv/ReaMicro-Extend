package com.reamicro.fix.cloud.root

import android.os.Build
import android.os.Process
import android.os.SystemClock
import com.reamicro.fix.BuildConfig
import com.reamicro.fix.association.network.HttpResponseException
import com.reamicro.fix.cloud.local.LocalTaskRecord
import com.reamicro.fix.cloud.local.LocalTaskRetry
import com.reamicro.fix.cloud.local.TaskRetryNotice
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale

internal object RootTaskLog {
    private val directory = File(RootTaskRepository.STATE_DIRECTORY)
    private val log = File(directory, "root.log")
    private var startedAt = 0L
    private var failureProbed = false
    @Volatile private var enabled = false

    fun begin() {
        enabled = Process.myUid() == 0
        startedAt = SystemClock.elapsedRealtime()
        failureProbed = false
        capture("TASK", "run_start", JSONObject()
            .put("manufacturer", Build.MANUFACTURER).put("brand", Build.BRAND).put("model", Build.MODEL)
            .put("sdkInt", Build.VERSION.SDK_INT).put("appVersionCode", BuildConfig.VERSION_CODE)
            .put("appBuildTimeMs", BuildConfig.BUILD_TIME)
            .put("networkPolicy", RootVendorNetworkPolicy.forDevice(Build.MANUFACTURER, Build.BRAND).id))
    }

    fun finish(records: List<LocalTaskRecord>) {
        for (record in records) {
            val result = JSONObject().put("type", record.taskType).put("result", record.result)
            TaskRetryNotice.from(record.message)?.let { retry ->
                result.put("retryAttempt", retry.number).put("retryLimit", LocalTaskRetry.LIMIT).put("retryStopped", retry.stopped)
            }
            capture("TASK", "result", result)
        }
        capture("TASK", "run_end", JSONObject().put("attemptedCount", records.size)
            .put("successCount", records.count { it.result == "success" })
            .put("failedCount", records.count { it.result == "failed" })
            .put("pausedCount", records.count { it.result == "paused" }))
        enabled = false
    }

    fun abort(error: Throwable) {
        capture("TASK", "run_aborted", JSONObject().put("errorType", error.javaClass.name))
        enabled = false
    }

    fun networkPreparation(event: RootNetworkEvent) {
        capture("NETWORK", event.name, stateJson(event.state)
            .put("preparationElapsedMs", event.elapsedMs).put("vendor", event.vendor)
            .put("dnsReady", event.dns?.ready ?: JSONObject.NULL)
            .put("dnsError", event.dns?.errorType.orEmpty())
            .put("dnsElapsedMs", event.dnsElapsedMs ?: JSONObject.NULL)
            .put("gaiError", event.dns?.gaiError ?: JSONObject.NULL)
            .put("errno", event.dns?.errno ?: JSONObject.NULL)
            .put("dnsNetworkHandle", event.dns?.networkHandle ?: JSONObject.NULL)
            .put("dnsFallbackFromHandle", event.dns?.fallbackFromHandle)
            .put("dnsVpnPresent", event.dns?.vpnPresent ?: JSONObject.NULL)
            .put("dnsIpv4Count", event.dns?.ipv4Count ?: JSONObject.NULL)
            .put("dnsIpv6Count", event.dns?.ipv6Count ?: JSONObject.NULL)
            .put("dnsRoute", if (event.dns != null) "direct" else JSONObject.NULL)
            .put("motionAccepted", event.motionAccepted ?: JSONObject.NULL)
            .put("idleExitAccepted", event.idleExitAccepted ?: JSONObject.NULL)
            .put("idleExitError", event.idleExitError)
            .put("vendorWakeAccepted", event.vendorWakeAccepted ?: JSONObject.NULL)
            .put("uidNetworkRestore", event.uidNetworkRestore?.let {
                JSONObject(it.fields()).put("accepted", it.accepted)
            } ?: JSONObject.NULL))
    }

    fun networkChanged(previousHandle: Long, preferredHandle: Long?) {
        if (!enabled) return
        capture("NETWORK", "network_changed", JSONObject()
            .put("previousNetworkHandle", previousHandle)
            .put("preferredNetworkHandle", preferredHandle ?: "none"))
    }

    fun requestFailure(url: String, error: Throwable, elapsedMs: Long, networkHandle: Long?) {
        if (!enabled) return
        val uri = runCatching { URI(url) }.getOrNull()
        val detail = JSONObject().put("host", uri?.host.orEmpty())
            .put("requestElapsedMs", elapsedMs).put("exceptionChain", exceptionChain(error))
            .put("requestNetworkHandle", networkHandle)
            .put("requestRoute", "direct")
        if (error is HttpResponseException) detail.put("httpStatus", error.statusCode)
        when (val operation = uri?.path?.substringAfterLast('/')) {
            "get-traveling-merchant", "get-traveling-merchant-history", "settle-traveling-merchant",
            "start-traveling-merchant", "get-taoist-blessing", "pray-taoist-blessing" -> detail.put("operation", operation)
        }
        // 每轮最多补采一次真实失败时状态，避免诊断把多个失败拖成额外长等待。
        if (!failureProbed && error !is InterruptedException && !Thread.currentThread().isInterrupted) {
            failureProbed = true
            val state = try {
                RootTaskNetwork.probe(3_000L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                RootNetworkState(probeError = "InterruptedException")
            } catch (failure: Exception) {
                RootNetworkState(probeError = failure.javaClass.simpleName)
            }
            detail.put("failureNetwork", stateJson(state))
        }
        capture("NETWORK", "request_failure", detail)
    }

    internal fun exceptionChain(error: Throwable): JSONArray {
        val result = JSONArray()
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        fun append(current: Throwable, relation: String) {
            if (result.length() >= 16 || !visited.add(current)) return
            result.put(JSONObject().put("relation", relation).put("type", current.javaClass.name).apply {
                if (current is android.system.ErrnoException) put("errno", current.errno)
                rootGaiError(current)?.let { put("gaiError", it) }
            })
            current.cause?.let { append(it, "cause") }
            current.suppressed.take(4).forEach { append(it, "suppressed") }
        }
        append(error, "root")
        return result
    }

    private fun stateJson(state: RootNetworkState): JSONObject = JSONObject()
        .put("deep", state.deep).put("light", state.light)
        .put("network", state.network ?: JSONObject.NULL).put("defaultNetwork", state.defaultNetwork)
        .put("probeError", state.probeError).put("screen", state.screen ?: JSONObject.NULL)
        .put("airplaneMode", state.airplaneMode ?: JSONObject.NULL)
        .put("oplusDeepSleep", state.oplusDeepSleep ?: JSONObject.NULL)
        .put("oplusNetworkDisabled", state.oplusNetworkDisabled ?: JSONObject.NULL)
        .put("oplusNetworkType", state.oplusNetworkType ?: JSONObject.NULL)
        .put("oplusDisNetType", state.oplusDisNetType ?: JSONObject.NULL)
        .put("oplusUidDisconnected", state.oplusUidDisconnected ?: JSONObject.NULL)
        .put("oplusNetworkRestricted", state.oplusNetworkRestricted)
        .put("xiaomiSleep", state.xiaomiSleep ?: JSONObject.NULL)

    private fun capture(tag: String, event: String, detail: JSONObject) {
        if (!enabled) return
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        val fields = detail.keys().asSequence().filter { !detail.isNull(it) && detail.opt(it) != "" }
            .joinToString(" ") { "$it=${detail.opt(it)}" }
        write(tag, "$event +${elapsed}ms $fields")
    }

    fun notification(message: String) = write("NOTIFY", message)

    @Synchronized
    private fun write(tag: String, message: String) {
        if (Process.myUid() != 0) return
        try {
            if (!directory.isDirectory || Files.isSymbolicLink(directory.toPath()) ||
                Files.isSymbolicLink(log.toPath())) return
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val line = message.replace('\n', ' ').replace('\r', ' ')
            val label = "[$tag]".padEnd(9)
            log.appendText("$stamp $label $line\n", Charsets.UTF_8)
            android.system.Os.chmod(log.path, android.system.OsConstants.S_IRUSR or android.system.OsConstants.S_IWUSR)
        } catch (_: Exception) {
            // Logging must not turn a completed task into a retry.
        }
    }
}
