package com.reamicro.fix.cloud.local

import com.reamicro.fix.cloud.local.CloudTaskLocalRunner.MerchantTrip
import org.json.JSONObject

/**
 * A checkpoint for the optional prayer and the following departure, not a user preference.
 * Neither host request has an idempotency key. Once a request may have reached the server,
 * recovery must read its result before sending another request which could consume resources.
 */
internal class MerchantDeparture(
    private val state: JSONObject,
    previousTripId: Long,
    config: CloudTaskLocalRunner.MerchantConfig,
    blessingType: String,
    private val checkpoint: (JSONObject) -> Unit,
) {
    private val context = JSONObject()
        .put("previousTripId", previousTripId)
        .put("cityCode", config.cityCode)
        .put("transportId", config.transportId)
        .put("principal", config.principal)
        .put("blessingType", blessingType)

    private var record = state.optJSONObject(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE)
        ?.let { JSONObject(it.toString()) } ?: JSONObject()

    init {
        if (record.length() > 0) {
            require(record.optInt("schema") == 1 && record.optJSONObject("context") != null) {
                "行商出发记录无法恢复，请先确认宿主行程与运签"
            }
        }
        // 出发前可以修改行程。已发出的祈禳仍算本趟的一次尝试，改配置也不能重发。
        if (!sameContext() && !startUnconfirmed(state)) {
            record = if (mustConfirmPrayer) {
                record.put("context", context)
            } else JSONObject().put("schema", 1).put("context", context)
        }
    }

    // 旧版 skipped 也记录了保留求运和查询失败。只沿用明确拒绝的结果，签况每次重新查。
    val prayerRejection: String? get() = when (record.optString("prayer")) {
        MATERIALS_UNAVAILABLE -> "祈福材料不足"
        PRAYER_REJECTED -> record.optString("prayerSkipReason").ifBlank { "祈禳失败" }
        "skipped" -> record.optString("prayerSkipReason").takeIf { it.startsWith("祈禳") && it.contains("失败：") }
        else -> null
    }
    val mustConfirmPrayer: Boolean get() = when (record.optString("prayer")) {
        PRAYER_PENDING, PRAYER_READY -> true
        else -> record.optBoolean("keepPrayer") || record.optString("start") == START_RETRY
    }

    fun prayerPending() = update("prayer", PRAYER_PENDING)
    fun prayerReady() = update("prayer", PRAYER_READY)
    fun prayerRejected(reason: String) {
        record.put("prayerSkipReason", reason)
        update("prayer", PRAYER_REJECTED)
    }

    fun startPending(now: Long) {
        // 出发重试被明确拒绝或限流后，仍要保护最初沿用的运签。
        if (record.optString("start") == START_RETRY) record.put("keepPrayer", true)
        record.put("requestedAt", now)
        record.remove("emptySince")
        update("start", START_PENDING)
    }

    fun startAccepted() = update("start", START_ACCEPTED)
    fun startRejected() = update("start", "")

    fun complete() = clear(state, checkpoint)

    private fun sameContext(): Boolean {
        val saved = record.optJSONObject("context") ?: return false
        return saved.optLong("previousTripId") == context.optLong("previousTripId") &&
            saved.optLong("transportId") == context.optLong("transportId") &&
            saved.optLong("principal") == context.optLong("principal") &&
            saved.optString("cityCode") == context.optString("cityCode") &&
            saved.optString("blessingType") == context.optString("blessingType")
    }

    private fun update(key: String, value: String) {
        if (record.optString(key) == value &&
            state.optJSONObject(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE)?.toString() == record.toString()
        ) return
        record.put(key, value)
        state.put(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE, JSONObject(record.toString()))
        try {
            checkpoint(state)
        } catch (error: Exception) {
            com.reamicro.fix.reload.TaskCancellation.rethrowIfCancelled(error)
            throw CheckpointFailure(error)
        }
    }

    class CheckpointFailure(cause: Exception) : IllegalStateException("行商进度未保存，未继续请求", cause)

    companion object {
        private const val PRAYER_PENDING = "pending"
        private const val PRAYER_READY = "ready"
        private const val PRAYER_REJECTED = "rejected"
        private const val MATERIALS_UNAVAILABLE = "materials_unavailable"
        private const val START_PENDING = "pending"
        private const val START_ACCEPTED = "accepted"
        private const val START_RETRY = "retry"

        fun startUnconfirmed(state: JSONObject): Boolean {
            val record = state.optJSONObject(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE) ?: return false
            return record.optString("start") in setOf(START_PENDING, START_ACCEPTED)
        }

        fun startWasAccepted(state: JSONObject): Boolean =
            state.optJSONObject(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE)?.optString("start") == START_ACCEPTED

        // 旧记录没有请求时间。以首次查空为准，手动连点不能缩短或推迟确认期。
        fun reconcileEmptyTrip(
            state: JSONObject,
            now: Long,
            recentTrips: () -> List<MerchantTrip>,
        ): MerchantTrip? {
            val record = state.getJSONObject(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE)
            val previousId = record.optJSONObject("context")?.nonNegativeLongOrNull("previousTripId")
            check(record.optInt("schema") == 1 && previousId == state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP)) {
                "上次出发记录与已结算行程不符，请核对阅微行程"
            }
            val firstEmpty = record.nonNegativeLongOrNull("emptySince")
            if (firstEmpty == null || firstEmpty > now) {
                record.put("emptySince", now)
                return null
            }
            val retryAt = firstEmpty + CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS
            if (now < retryAt) {
                state.put("nextRunAtOverride", retryAt)
                return null
            }

            // 断线期间可能已经走完一趟。用出发时间辨认新行程，不能把历史中任意不同的 ID 当成新行程。
            val history = recentTrips()
            val active = history.firstOrNull { it.status.equals("TRAVELING", ignoreCase = true) }
            if (active != null) {
                check(active.tripId != previousId) { "行商历史与已结算行程冲突" }
                return active
            }
            val latest = history.maxByOrNull { it.startTimeMs }
            if (latest != null && latest.tripId != previousId) {
                val previous = history.firstOrNull { it.tripId == previousId }
                val requestedAt = record.optLong("requestedAt", firstEmpty)
                val afterPrevious = previous != null && latest.startTimeMs > previous.startTimeMs
                val afterRequest = latest.startTimeMs / 1000 >= requestedAt / 1000
                if (afterPrevious || afterRequest) return latest
            }
            // 旧版可能沿用了已有运签，未记录 prayer。重试出发只查签，不补求。
            if (startWasAccepted(state)) {
                if (!record.has("requestedAt")) record.put("requestedAt", firstEmpty)
                record.put("emptySince", now)
            } else {
                record.put("start", START_RETRY)
                record.remove("emptySince")
            }
            return null
        }

        fun observeTrip(state: JSONObject, tripId: Long, checkpoint: (JSONObject) -> Unit) {
            if (tripId <= 0L) return
            val changed = tripId != state.optLong(LocalTaskStore.KEY_MERCHANT_ACTIVE_TRIP)
            if (changed) state.put(LocalTaskStore.KEY_MERCHANT_ACTIVE_TRIP, tripId)
            val previous = state.optJSONObject(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE)
                ?.optJSONObject("context")?.optLong("previousTripId")
            // 同一次持久化接管新行程并清除待确认记录，避免进程中断时留下两份进度。
            if (previous != null && tripId != previous) {
                if (previous > 0L && startUnconfirmed(state)) state.put(LocalTaskStore.KEY_MERCHANT_RESTART_AFTER, previous)
                clear(state, checkpoint)
            } else if (changed) checkpoint(state)
        }

        private fun clear(state: JSONObject, checkpoint: (JSONObject) -> Unit) {
            if (state.optJSONObject(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE)?.length() == 0) return
            // Runtime patching copies present keys; removing a key would retain an old checkpoint.
            state.put(CloudTaskLocalRunner.KEY_MERCHANT_DEPARTURE, JSONObject())
            checkpoint(state)
        }

        fun explicitRejection(body: JSONObject): String? {
            val code = body.opt("code")
            if (code != null && code != JSONObject.NULL) {
                if (code !is Number) return null
                val numericCode = code.toString().toLongOrNull() ?: return null
                if (numericCode in 500L..599L || numericCode in setOf(401L, 403L, 429L)) return null
                if (numericCode != 0L && numericCode != 200L) return message(body).ifBlank { "业务码 $code" }
            }
            val data = body.optJSONObject("data") ?: if (body.has("data")) return null else body
            return if (data.opt("success") == false) message(data).ifBlank { "服务端未接受操作" } else null
        }

        private fun message(body: JSONObject): String =
            (body.opt("message") as? String).orEmpty().trim()
    }
}
