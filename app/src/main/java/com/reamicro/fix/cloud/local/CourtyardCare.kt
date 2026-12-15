package com.reamicro.fix.cloud.local

import com.reamicro.fix.association.network.HttpResponseException
import com.reamicro.fix.reload.TaskCancellation
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

internal object CourtyardCare {
    const val TASK_TYPE = "courtyard_care"
    const val PENDING = "courtyardPendingCare"
    const val RESULTS = "courtyardCareResults"
    const val SCHEDULE_VERSION_KEY = "courtyardScheduleVersion"
    const val SCHEDULE_VERSION = 1
    const val MIN_TIME = "06:00"
    const val MIN_MINUTES = 360
    private const val GET = "rest/courtyard/get-courtyard"
    private const val ACT = "rest/courtyard/act-courtyard"
    private val INTEGER_LITERAL = Regex("-?[0-9]+(?:[eE][+-]?[0-9]+)?")
    private val zone = ZoneId.of("Asia/Shanghai")

    fun safeTime(time: String): String =
        AutoReadTimeLock.formatTime(AutoReadTimeLock.minutesOfDay(time).coerceAtLeast(MIN_MINUTES))

    fun clampNextAt(candidate: Long, now: Long): Long {
        fun opening(at: Long): Long = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            .atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
        val next = maxOf(candidate, opening(candidate))
        val today = opening(now)
        return if (now < today) maxOf(next, today) else next
    }

    fun deferredOutcome(state: JSONObject, now: Long): CloudTaskLocalRunner.Outcome? {
        val opening = clampNextAt(now, now)
        if (now >= opening) return null
        return CloudTaskLocalRunner.Outcome("paused", "庭院养护需等到北京时间 $MIN_TIME",
            JSONObject(state.toString()).put("nextRunAtOverride", opening), notify = false)
    }

    fun run(
        task: JSONObject,
        request: JSONObject,
        credential: JSONObject,
        checkpoint: (JSONObject) -> Unit,
        clock: () -> Long,
        post: (String, JSONObject, () -> Unit) -> JSONObject = { endpoint, body, beforeSend ->
            CloudTaskLocalRunner.postReaMicro(
                credential.optString("baseUrl").ifBlank { CloudTaskLocalRunner.REAMICRO_BASE_URL },
                credential.optString("token"), body, endpoint, beforeSend,
            )
        },
    ): CloudTaskLocalRunner.Outcome {
        deferredOutcome(task, clock())?.let { return it }
        val state = JSONObject(task.toString()).put("nextRunAtOverride", 0L)
        val results = JSONArray(state.optJSONArray(RESULTS)?.toString() ?: "[]")
        val detail = JSONObject()
        val watering = request.opt(LocalTaskStore.KEY_COURTYARD_WATERING) == true
        val feeding = request.opt(LocalTaskStore.KEY_COURTYARD_FEEDING) == true
        fun selected(batch: JSONObject): Boolean = when (batch.optString("kind")) {
            "FLOWER" -> watering
            "FISH" -> feeding
            else -> false
        }
        fun save() { checkpoint(JSONObject(state.toString())) }
        fun finish(result: String, message: String, notify: Boolean = true): CloudTaskLocalRunner.Outcome {
            val completed = (0 until results.length()).map { results.getString(it) }
            if (completed.isNotEmpty()) detail.put("养护结果", completed.joinToString("\n"))
            // The engine commits this with the record/outbox; until then checkpoints retain the results.
            state.put(RESULTS, JSONArray())
            return CloudTaskLocalRunner.Outcome(result,
                (completed + message.takeIf(String::isNotBlank)).filterNotNull().joinToString("；"),
                state, notify || completed.isNotEmpty(), detail)
        }
        if (!watering && !feeding) return finish("success", "未启用自动浇水或喂食", notify = false)
        if (credential.optString("token").isBlank()) return finish("paused", "阅微登录凭据无效")
        try {
            val stored = state.optJSONObject(PENDING) ?: JSONObject()
            // Migrate the original single request. Keep unresolved requests for disabled kinds
            // while the other kind continues independently.
            val pendingByBatch = if (stored.has("request") && stored.has("before")) {
                JSONObject().put(stored.getJSONObject("before").getString("id"), stored)
            } else stored
            state.put(PENDING, pendingByBatch)
            var garden = parse(post(GET, JSONObject()) {})
            val processed = mutableSetOf<String>()
            fun confirmed(pending: JSONObject, after: JSONObject) {
                val before = pending.getJSONObject("before")
                results.put(resultText(before, after, pending.optJSONArray("items"), garden.items))
                pendingByBatch.remove(before.getString("id"))
                state.put(RESULTS, results)
                processed += before.getString("id")
                save()
            }
            fun send(pending: JSONObject): Boolean {
                val id = pending.getJSONObject("before").getString("id")
                val response = post(ACT, pending.getJSONObject("request")) {
                    pendingByBatch.put(id, pending)
                    save()
                }
                MerchantDeparture.explicitRejection(response)?.let {
                    pendingByBatch.remove(id)
                    save()
                    error("庭院养护未完成：$it")
                }
                garden = parse(response)
                val before = pending.getJSONObject("before")
                val after = garden.batches.firstOrNull { it.getString("id") == before.getString("id") }
                if (after == null || after.optInt("careCount") <= before.optInt("careCount")) return false
                confirmed(pending, after)
                return true
            }

            for (id in pendingByBatch.keys().asSequence().toList()) {
                val pending = pendingByBatch.getJSONObject(id)
                val before = pending.getJSONObject("before")
                val current = garden.batches.firstOrNull { it.getString("id") == before.getString("id") }
                when {
                    current == null -> {
                        results.put("上次养护的批次已变更，变异情况无法确认")
                        pendingByBatch.remove(id)
                        state.put(RESULTS, results)
                        save()
                    }
                    current.optInt("careCount") > before.optInt("careCount") -> confirmed(pending, current)
                    selected(before) -> {
                        // The host retries the same CourtyardAction, including its requestId and version.
                        deferredOutcome(state, clock())?.let { return it }
                        if (!send(pending)) return finish("failed", "庭院养护结果待确认，稍后重新查询")
                    }
                }
            }
            if (!garden.opened) return finish("success", "庭院尚未开通", notify = false)
            val candidates = garden.batches.map { it.getString("id") }
            for (id in candidates) {
                if (id in processed) continue
                val before = garden.batches.firstOrNull { it.getString("id") == id } ?: continue
                if (before.opt("canCare") != true || before.optBoolean("mature") || before.optInt("careCount") >= 7) continue
                if (!selected(before)) continue
                deferredOutcome(state, clock())?.let { return it }
                val action = JSONObject().put("requestId", UUID.randomUUID().toString())
                    .put("action", "CARE").put("batchId", id).put("version", garden.version)
                val record = JSONObject().put("request", action).put("before", JSONObject(before.toString()))
                    .put("items", JSONArray(garden.items.toString()))
                if (!send(record)) return finish("failed", "庭院养护结果待确认，稍后重新查询")
            }
            return finish("success", if (results.length() > 0) "" else "已启用的养护项目暂无可操作批次",
                notify = results.length() > 0)
        } catch (error: Exception) {
            TaskCancellation.rethrowIfCancelled(error)
            if (error is HttpResponseException && error.statusCode in setOf(401, 403, 429)) {
                return finish("paused", "阅微认证或限流 HTTP ${error.statusCode}，本次庭院养护已停止")
            }
            return finish("failed", error.message ?: "庭院养护失败")
        }
    }

    private data class Garden(
        val opened: Boolean,
        val version: Long,
        val serverTime: Long,
        val batches: List<JSONObject>,
        val items: JSONArray,
    )

    private fun parse(response: JSONObject): Garden {
        val data = CloudTaskLocalRunner.automationData(response)
        check(!data.has("opened") || data.opt("opened") is Boolean) { "庭院开通状态无效" }
        val version = number(data, "version")
        val serverTime = epochMillis(number(data, "serverTime"))
        check(!data.has("batches") || data.opt("batches") is JSONArray) { "庭院批次响应无效" }
        val array = data.optJSONArray("batches") ?: JSONArray()
        val batches = (0 until array.length()).map { index ->
            val batch = array.optJSONObject(index) ?: error("庭院批次响应无效")
            check(batch.opt("id") is String && batch.getString("id").isNotBlank() && batch.opt("kind") is String) {
                "庭院批次标识无效"
            }
            for (key in listOf("canCare", "mature")) {
                check(!batch.has(key) || batch.opt(key) is Boolean) { "庭院养护状态无效" }
            }
            val careCount = number(batch, "careCount")
            check(careCount in 0L..7L) { "庭院养护次数无效" }
            // Keep later comparisons/checkpoints independent of JSONObject's coercion rules.
            JSONObject(batch.toString()).put("careCount", careCount)
                .put("nextCareAt", number(batch, "nextCareAt"))
        }
        check(batches.map { it.getString("id") }.distinct().size == batches.size) { "庭院批次标识重复" }
        return Garden(data.optBoolean("opened"), version, serverTime, batches, data.optJSONArray("items") ?: JSONArray())
    }

    private fun number(value: JSONObject, key: String): Long {
        if (!value.has(key)) return 0L
        // Host kotlin.Long decoding accepts quoted integers and integral exponents. JSONObject
        // may represent the latter as floating point, so never truncate or accept lost precision.
        val raw = value.opt(key)
        val literal = when (raw) {
            is String -> raw.takeIf(INTEGER_LITERAL::matches)
            is Double -> raw.takeIf { it in 0.0..9_007_199_254_740_991.0 }?.toString()
            is Float -> raw.takeIf { it in 0f..16_777_215f }?.toString()
            is Number -> raw.toString()
            else -> null
        }
        return literal?.toBigDecimalOrNull()?.let { runCatching { it.longValueExact() }.getOrNull() }
            ?.takeIf { it >= 0L }
            ?: error("庭院 $key 响应无效")
    }

    private fun epochMillis(value: Long): Long = if (value in 1L until 100_000_000_000L) value * 1000L else value

    private fun resultText(before: JSONObject, after: JSONObject, oldItems: JSONArray?, newItems: JSONArray): String {
        val action = if (before.optString("kind") == "FISH") "喂食" else "浇水"
        val count = after.optInt("careCount")
        fun ids(batch: JSONObject): List<Int>? {
            val values = batch.optJSONArray("itemIds") ?: return null
            if (values.length() == 0) return null
            return (0 until values.length()).map {
                (values.opt(it) as? Number)?.toString()?.toIntOrNull()?.takeIf { id -> id > 0 } ?: return null
            }
        }
        val previous = ids(before)
        val current = ids(after)
        if (count != before.optInt("careCount") + 1 || previous == null || current == null || previous.size != current.size) {
            return "$action 已确认（$count/7 次），变异情况未确认"
        }
        val names = mutableMapOf<Int, String>()
        for (items in listOfNotNull(oldItems, newItems)) for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            val name = item.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: continue
            names[item.optInt("id")] = name
        }
        fun describe(values: List<Int>): String = values.groupingBy { it }.eachCount().entries.joinToString("、") { (id, n) ->
            (names[id] ?: "品种 #$id") + if (n > 1) " ×$n" else ""
        }
        // The host identifies flowers by position (第 N 棵); opposite mutations can preserve the totals.
        val changed = previous.indices.filter { previous[it] != current[it] }
        if (changed.isEmpty()) return "$action：未变异（${describe(current)}，$count/7 次）"
        val changes = if (before.optString("kind") == "FLOWER") changed.joinToString("；") {
            "第${it + 1}棵：${describe(listOf(previous[it]))} → ${describe(listOf(current[it]))}"
        } else "${describe(previous)} → ${describe(current)}"
        return "$action：发生变异（$changes，$count/7 次）"
    }
}

internal fun ensureCourtyardTask(account: JSONObject) {
    val tasks = account.optJSONObject("tasks") ?: JSONObject().also { account.put("tasks", it) }
    if (!tasks.has(CourtyardCare.TASK_TYPE)) tasks.put(CourtyardCare.TASK_TYPE, JSONObject()
        .put("taskType", CourtyardCare.TASK_TYPE).put("enabled", false).put("timeOfDay", CourtyardCare.MIN_TIME)
        .put(LocalTaskStore.KEY_COURTYARD_WATERING, false).put(LocalTaskStore.KEY_COURTYARD_FEEDING, false))
}
