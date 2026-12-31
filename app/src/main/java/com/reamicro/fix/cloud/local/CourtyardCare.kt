package com.reamicro.fix.cloud.local

import com.reamicro.fix.association.network.HttpResponseException
import com.reamicro.fix.reload.TaskCancellation
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal val LocalTask.renewsCourtyard: Boolean
    get() = taskType == CourtyardCare.TASK_TYPE && (courtyardRenewFlowers || courtyardRenewFish)

internal object CourtyardCare {
    const val TASK_TYPE = "courtyard_care"
    const val PENDING = "courtyardPendingCare"
    const val PENDING_RENEWAL = "courtyardPendingRenewal"
    const val FLOWER_MATURE_AT = "courtyardFlowerMatureAt"
    const val FISH_MATURE_AT = "courtyardFishMatureAt"
    const val CLOCK_OFFSET = "courtyardClockOffset"
    const val MATURITY_CHECK_AT = "courtyardMaturityCheckAt"
    const val RENEWAL_ONLY = "courtyardRenewalOnly"
    const val AT_LAUNCH = "courtyardAtLaunch"
    const val RESULTS = "courtyardCareResults"
    const val SCHEDULE_VERSION_KEY = "courtyardScheduleVersion"
    const val SCHEDULE_VERSION = 3
    const val MIN_TIME = "06:00"
    const val MIN_MINUTES = 360
    private const val DAY_MS = 86_400_000L
    const val WATER_FLOWERS = "浇灌花圃"
    const val FEED_KOI = "投食锦鲤"
    private const val BATCH_CHANGED = "上次养护的批次已变更"
    private const val GET = "rest/courtyard/get-courtyard"
    private const val ACT = "rest/courtyard/act-courtyard"
    private val zone = ZoneId.of("Asia/Shanghai")
    private val dateTime = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss", Locale.ROOT).withZone(zone)
    private val shortDateTime = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT).withZone(zone)
    private const val MATURITY_LABEL = "成熟时间："
    private const val LEGACY_MATURITY_LABEL = "成熟时间（北京时间）："

    fun formatBeijingTime(at: Long): String = dateTime.format(Instant.ofEpochMilli(at))

    fun formatBeijingMinute(at: Long): String = shortDateTime.format(Instant.ofEpochMilli(at))

    fun hasSale(message: String): Boolean =
        message.contains("已出售整批花卉") || message.contains("已出售整批锦鲤")

    // Checkpoints may contain care results written before the host labels changed.
    fun careResultLabel(line: String): String? = when {
        line.startsWith(WATER_FLOWERS) || line.startsWith("浇水") -> WATER_FLOWERS
        line.startsWith(FEED_KOI) || line.startsWith("喂食") -> FEED_KOI
        line.startsWith(BATCH_CHANGED) -> "上次批次"
        else -> null
    }

    /** Keep the full task record, but give a confirmed sale its own notification when care ran too. */
    fun notificationMessages(message: String, detail: JSONObject?): List<String> {
        if (!hasSale(message)) return listOf(message)
        val actions = detail?.optString("养护结果").orEmpty().lines().filter(String::isNotBlank)
        val (care, sale) = actions.partition { careResultLabel(it) != null }
        val summary = message.substringBefore(MATURITY_LABEL).substringBefore(LEGACY_MATURITY_LABEL).trimEnd('；')
        if (care.isEmpty() || sale.isEmpty() || !summary.startsWith(actions.joinToString("；"))) return listOf(summary)
        val notes = summary.removePrefix(actions.joinToString("；"))
        return listOf(care.joinToString("；"), sale.joinToString("；") + notes)
    }

    fun lastAction(task: LocalTask): String {
        val message = task.lastMessage.replace(LEGACY_MATURITY_LABEL, MATURITY_LABEL)
        if (task.courtyardFlowerMatureAt <= 0L && task.courtyardFishMatureAt <= 0L) {
            return message
        }
        val status = message.substringAfter(MATURITY_LABEL, "").split('，')
            .filter { it.endsWith("已成熟") }.map { it.substringBefore(' ') + "已成熟" }
        val action = message.substringBefore(MATURITY_LABEL).trimEnd('；')
        return (listOf(action) + status).filter { it.isNotBlank() }.joinToString("；")
    }

    fun hasPendingWork(state: JSONObject): Boolean =
        (state.optJSONObject(PENDING)?.length() ?: 0) > 0 || (state.optJSONObject(PENDING_RENEWAL)?.length() ?: 0) > 0

    fun hasPendingRenewal(task: LocalTask, state: JSONObject): Boolean {
        val pending = state.optJSONObject(PENDING_RENEWAL) ?: return false
        return (task.courtyardRenewFlowers && pending.has(Kind.FLOWER.name)) ||
            (task.courtyardRenewFish && pending.has(Kind.FISH.name))
    }

    /** Only the standalone scheduler calls this. An initial lookup has a fixed deadline even across restarts. */
    fun planMaturity(task: LocalTask, state: JSONObject, scheduled: Long, now: Long): JSONObject? {
        val oldCheck = state.optLong(MATURITY_CHECK_AT)
        val offset = state.optLong(CLOCK_OFFSET)
        val changedAt = maxOf(task.configUpdatedAt, task.lastRunAt)
        val lookup = changedAt.coerceAtMost(Long.MAX_VALUE - 60_000L) + 60_000L
        fun checkAt(at: Long): Long {
            if (at <= 0L) return lookup
            // Keep the earlier reset check across restarts until a fresh snapshot replaces the old 168-hour estimate.
            val reset = lastReset(at) + offset
            val local = if (state.optInt(SCHEDULE_VERSION_KEY) < SCHEDULE_VERSION || oldCheck == reset) reset else at + offset
            return if (local > changedAt) local else lookup
        }
        val earliest = minOf(
            if (task.courtyardRenewFlowers) checkAt(task.courtyardFlowerMatureAt) else Long.MAX_VALUE,
            if (task.courtyardRenewFish) checkAt(task.courtyardFishMatureAt) else Long.MAX_VALUE,
        )
        val daily = if (scheduled == oldCheck) nextDailyRunAt(task.timeOfDay, now) else scheduled
        val check = earliest.takeIf { it < daily } ?: 0L
        val next = if (check > 0L) check else daily
        if (oldCheck == check && next == scheduled) return null
        return JSONObject().put(LocalTaskStore.KEY_NEXT_RUN_AT, next).put(MATURITY_CHECK_AT, check)
            .put(SCHEDULE_VERSION_KEY, SCHEDULE_VERSION)
    }

    fun safeTime(time: String): String =
        AutoReadTimeLock.formatTime(AutoReadTimeLock.minutesOfDay(time).coerceAtLeast(MIN_MINUTES))

    fun dailyCareAt(task: LocalTask, now: Long): Long =
        nextDailyRunAt(task.timeOfDay, careOpening(now) - 1L)

    fun scheduledAt(task: LocalTask, state: JSONObject, candidate: Long, now: Long): Long {
        if (task.renewsCourtyard && state.optLong(MATURITY_CHECK_AT) > 0L) return candidate
        val scheduled = clampCareAt(candidate, now)
        return if (task.renewsCourtyard) scheduled else maxOf(scheduled, dailyCareAt(task, now))
    }

    fun renewalOnly(task: LocalTask, state: JSONObject, now: Long): Boolean {
        val daily = dailyCareAt(task, now)
        val maturity = state.optLong(MATURITY_CHECK_AT)
        // A delayed morning check can include today's care. An extra check set after it cannot.
        return now < daily || (maturity > daily && maturity <= now)
    }

    private fun careOpening(at: Long): Long = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        .atTime(6, 0).atZone(zone).toInstant().toEpochMilli()

    private fun lastReset(at: Long): Long {
        val opening = careOpening(at)
        return if (at < opening) opening - DAY_MS else opening
    }

    private fun maturityTime(batch: JSONObject): Long {
        val reported = epochMillis(number(batch, "matureAt"))
        if (reported > 0L) return reported
        val start = epochMillis(number(batch, "startedAt"))
        if (start <= 0L) return 0L
        // A start before 06:00 counts today's refresh as the first of seven.
        return lastReset(start) + 7L * DAY_MS
    }

    fun clampCareAt(candidate: Long, now: Long): Long {
        val next = maxOf(candidate, careOpening(candidate))
        val today = careOpening(now)
        return if (now < today) maxOf(next, today) else next
    }

    fun deferredOutcome(state: JSONObject, now: Long): CloudTaskLocalRunner.Outcome? {
        val opening = careOpening(now)
        if (now >= opening) return null
        return CloudTaskLocalRunner.Outcome("paused", "庭院养护需等到北京时间 $MIN_TIME",
            JSONObject(state.toString()).put("nextRunAtOverride", opening), notify = false, retry = false)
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
        val renew = Kind.entries.filter { request.opt(it.option) == true }
        val startedAt = clock()
        if (renew.isEmpty()) deferredOutcome(task, startedAt)?.let { return it }
        val state = JSONObject(task.toString()).put("nextRunAtOverride", 0L)
        val results = JSONArray(state.optJSONArray(RESULTS)?.toString() ?: "[]")
        val detail = JSONObject()
        // START can return a new batch with canCare=true. The whole check, including retries,
        // follows the original schedule even if a sale finishes after the daily care time.
        val careOpen = !request.optBoolean(RENEWAL_ONLY) && startedAt >= careOpening(startedAt)
        val watering = careOpen && request.opt(LocalTaskStore.KEY_COURTYARD_WATERING) == true
        val feeding = careOpen && request.opt(LocalTaskStore.KEY_COURTYARD_FEEDING) == true
        fun selected(batch: JSONObject): Boolean {
            // SELL and START follow batch maturity. Only CARE waits for the daily reset.
            val now = clock()
            if (now < careOpening(now)) return false
            return when (batch.optString("kind")) {
                "FLOWER" -> watering
                "FISH" -> feeding
                else -> false
            }
        }
        fun save() {
            state.put(RESULTS, results)
            checkpoint(JSONObject(state.toString()))
        }
        fun finish(result: String, message: String, retry: Boolean = result != "success"): CloudTaskLocalRunner.Outcome {
            val completed = (0 until results.length()).map { results.getString(it) }
            if (completed.isNotEmpty()) detail.put("养护结果", completed.joinToString("\n"))
            // Silent probes can run repeatedly while waiting for a batch to mature.
            val probe = request.optBoolean(AT_LAUNCH) || request.optBoolean(RENEWAL_ONLY)
            // The engine commits this with the record/outbox; until then checkpoints retain the results.
            state.put(RESULTS, JSONArray())
            return CloudTaskLocalRunner.Outcome(result,
                (completed + message.takeIf(String::isNotBlank)).filterNotNull().joinToString("；"),
                state, notify = !probe || result != "success" || completed.isNotEmpty(), detail = detail, retry = retry)
        }
        if (!watering && !feeding && renew.isEmpty()) return finish("success", "未选择庭院操作")
        if (credential.optString("token").isBlank()) return finish("paused", "阅微登录凭据无效")
        try {
            val stored = state.optJSONObject(PENDING) ?: JSONObject()
            // Migrate the original single request. Keep unresolved requests for disabled kinds
            // while the other kind continues independently.
            val pendingByBatch = if (stored.has("request") && stored.has("before")) {
                JSONObject().put(stored.getJSONObject("before").getString("id"), stored)
            } else stored
            state.put(PENDING, pendingByBatch)
            fun observe(garden: Garden) {
                // A successful snapshot also clears the old time of a sold or empty slot.
                state.put(FLOWER_MATURE_AT, garden.matureAt(Kind.FLOWER))
                    .put(FISH_MATURE_AT, garden.matureAt(Kind.FISH))
                    .put(CLOCK_OFFSET, if (garden.serverTime > 0L) clock() - garden.serverTime else 0L)
            }
            val initial = parse(post(GET, JSONObject()) {})
            observe(initial)
            var garden = initial
            if (!garden.opened) {
                if (request.optBoolean(AT_LAUNCH)) state.put("nextRunAtOverride", lastReset(clock()) + DAY_MS)
                return finish("success", "庭院尚未开通")
            }
            val processed = mutableSetOf<String>()
            fun confirmed(pending: JSONObject, after: JSONObject) {
                val before = pending.getJSONObject("before")
                results.put(resultText(before, after, pending.optJSONArray("items"), garden.items))
                pendingByBatch.remove(before.getString("id"))
                processed += before.getString("id")
                save()
            }
            fun send(pending: JSONObject): Boolean {
                val id = pending.getJSONObject("before").getString("id")
                val action = pending.getJSONObject("request")
                check(action.optString("action") == "CARE" && action.optString("batchId") == id) { "待确认的庭院养护请求无效" }
                val response = post(ACT, action) {
                    pendingByBatch.put(id, pending)
                    save()
                }
                MerchantDeparture.explicitRejection(response)?.let {
                    pendingByBatch.remove(id)
                    save()
                    error("庭院养护未完成：$it")
                }
                garden = parse(response)
                check(garden.opened) { "庭院养护响应缺少已开通的庭院" }
                observe(garden)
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
                    current == null || current.getString("kind") != before.getString("kind") -> {
                        results.put("$BATCH_CHANGED，变异情况无法确认")
                        pendingByBatch.remove(id)
                        save()
                    }
                    current.optInt("careCount") > before.optInt("careCount") -> confirmed(pending, current)
                    garden.mature(current) || current.optInt("careCount") >= 7 -> {
                        pendingByBatch.remove(id)
                        save()
                    }
                    selected(before) -> {
                        // The host retries the same CourtyardAction, including its requestId and version.
                        if (!send(pending)) return finish("failed", "庭院养护结果待确认")
                    }
                }
            }
            val notes = mutableListOf<String>()
            if (renew.isNotEmpty()) {
                val renewals = Renewals(state, results, post, ::save, ::observe)
                // Both sales can contribute to the balance available for the next batches.
                for (kind in renew) garden = renewals.sell(kind, garden, notes)
                for (kind in renew) garden = renewals.start(kind, garden, notes)
            }
            val candidates = if (watering || feeding) garden.batches.map { it.getString("id") } else emptyList()
            for (id in candidates) {
                if (id in processed) continue
                val before = garden.batches.firstOrNull { it.getString("id") == id } ?: continue
                if (!garden.canCare(before)) continue
                if (!selected(before)) continue
                val action = JSONObject().put("requestId", UUID.randomUUID().toString())
                    .put("action", "CARE").put("batchId", id).put("version", garden.version)
                val record = JSONObject().put("request", action).put("before", JSONObject(before.toString()))
                    .put("items", JSONArray(garden.items.toString()))
                if (!send(record)) return finish("failed", "庭院养护结果待确认")
            }
            if (results.length() == 0 && notes.isEmpty()) notes += "已启用的庭院项目暂无可操作批次"
            val maturity = garden.maturityText()
            if (maturity.isNotEmpty()) {
                detail.put("成熟时间", maturity)
                notes += MATURITY_LABEL + maturity
            }
            val now = clock()
            val offset = state.getLong(CLOCK_OFFSET)
            val check = NextCheck(now)
            garden.planMaturity(renew, initial, offset, check)
            if (request.optBoolean(AT_LAUNCH)) {
                garden.planCare(request, state, offset, check)
            }
            if (check.at < Long.MAX_VALUE) state.put("nextRunAtOverride", check.at)
            return finish("success", notes.joinToString("；"), retry = check.retry)
        } catch (error: Exception) {
            TaskCancellation.rethrowIfCancelled(error)
            if (error is HttpResponseException && LocalTaskRequests.pausesAccount(error)) {
                return finish("paused", "阅微认证或限流 HTTP ${error.statusCode}，本次庭院养护已停止")
                    .copy(pauseAccount = true)
            }
            return finish("failed", error.message ?: "庭院养护失败")
        }
    }

    // Defaults in the host CourtyardResponse serializer, used only for omitted cost fields.
    private enum class Kind(val label: String, val option: String, val costKey: String, val defaultCost: Long, val start: String) {
        FLOWER("花卉", LocalTaskStore.KEY_COURTYARD_RENEW_FLOWERS, "flowerCost", 100L, "补种花卉"),
        FISH("锦鲤", LocalTaskStore.KEY_COURTYARD_RENEW_FISH, "fishCost", 120L, "购买鱼苗"),
    }

    // A known maturity or care time is a new event, even if it falls in exactly five minutes.
    private class NextCheck(val now: Long) {
        private var scheduled = Long.MAX_VALUE
        private var retryAt = Long.MAX_VALUE
        val at get() = minOf(scheduled, retryAt)
        val retry get() = retryAt < scheduled

        fun schedule(time: Long) {
            scheduled = minOf(scheduled, time)
        }

        fun retryLater() {
            retryAt = now + CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS
        }
    }

    private class Garden(
        val opened: Boolean,
        val version: Long,
        val serverTime: Long,
        val batches: List<JSONObject>,
        val items: JSONArray,
        private val data: JSONObject,
    ) {
        fun tradeVersion(): Long {
            check(opened && data.has("version")) { "庭院版本缺失，暂缓出售和购买" }
            return version
        }

        fun balance(): Long = number(data, "coin")

        fun cost(kind: Kind): Long = if (data.has(kind.costKey)) number(data, kind.costKey) else kind.defaultCost

        fun batch(kind: Kind): JSONObject? {
            val matching = batches.filter { it.getString("kind") == kind.name }
            check(matching.size <= 1) { "${kind.label}批次不唯一，暂缓出售和购买" }
            return matching.singleOrNull()
        }

        fun mature(batch: JSONObject): Boolean = batch.optBoolean("mature") || batch.getLong("matureAt") in 1L..serverTime

        fun canCare(batch: JSONObject): Boolean = !mature(batch) && batch.optInt("careCount") < 7 &&
            (batch.optBoolean("canCare") || batch.getLong("nextCareAt") in 1L..serverTime)

        // A cold start can skip a known wait, but a missing slot or unconfirmed action can change sooner.
        fun planCare(request: JSONObject, state: JSONObject, offset: Long, check: NextCheck) {
            check.schedule(lastReset(check.now) + DAY_MS)
            if (hasPendingWork(state)) check.retryLater()
            for (kind in Kind.entries) {
                val care = if (kind == Kind.FLOWER) LocalTaskStore.KEY_COURTYARD_WATERING else LocalTaskStore.KEY_COURTYARD_FEEDING
                val selected = request.optBoolean(care)
                if (!selected && !request.optBoolean(kind.option)) continue
                val batch = batches.singleOrNull { it.getString("kind") == kind.name }
                if (batch == null || mature(batch)) {
                    check.retryLater()
                } else if (selected && batch.optInt("careCount") < 7) {
                    val at = batch.getLong("nextCareAt") + offset
                    if (serverTime > 0 && !canCare(batch) && at > check.now) check.schedule(at) else check.retryLater()
                }
            }
        }

        fun matureAt(kind: Kind): Long {
            if (!opened) return 0L
            return batches.singleOrNull { it.getString("kind") == kind.name }?.getLong("matureAt") ?: 0L
        }

        fun maturityText(): String = batches.mapNotNull { batch ->
            val kind = Kind.entries.firstOrNull { it.name == batch.getString("kind") } ?: return@mapNotNull null
            val at = batch.getLong("matureAt")
            val time = when {
                at <= 0L -> if (mature(batch)) "已成熟" else return@mapNotNull null
                mature(batch) -> formatBeijingTime(at) + " 已成熟"
                else -> formatBeijingTime(at)
            }
            "${kind.label} $time"
        }.joinToString("，")

        fun planMaturity(renew: List<Kind>, initial: Garden, offset: Long, check: NextCheck) {
            for (kind in renew) {
                val batch = batch(kind) ?: continue
                if (mature(batch)) {
                    if (!batch.optBoolean("priceLocked")) {
                        check.retryLater()
                        continue
                    }
                    // A later action can reveal maturity or a locked price after this slot's turn to sell.
                    val before = initial.batch(kind) ?: continue
                    if (before.getString("id") == batch.getString("id") && (!initial.mature(before) || !before.optBoolean("priceLocked"))) {
                        check.schedule(check.now + 1_000L)
                    }
                    continue
                }
                val at = batch.getLong("matureAt")
                if (at <= 0L || (serverTime == 0L && at <= check.now)) continue
                val local = at + offset
                if (local > 0L) check.schedule(if (local > check.now) local else check.now + 1_000L)
            }
        }
    }

    /** Each slot is either selling its original batch or waiting to replace a confirmed sale. */
    private class Renewals(
        state: JSONObject,
        private val results: JSONArray,
        private val post: (String, JSONObject, () -> Unit) -> JSONObject,
        private val save: () -> Unit,
        private val observe: (Garden) -> Unit,
    ) {
        private val pending = state.optJSONObject(PENDING_RENEWAL) ?: JSONObject().also { state.put(PENDING_RENEWAL, it) }

        fun sell(kind: Kind, garden: Garden, notes: MutableList<String>): Garden {
            val previous = pending.optJSONObject(kind.name)
            if (previous?.has("soldVersion") == true) return garden
            val batch = garden.batch(kind)
            if (previous == null && (batch == null || !garden.mature(batch))) return garden
            if (previous != null) check(previous.optJSONObject("request") != null) { "待确认的出售记录无效" }
            val id = previous?.getString("batchId") ?: requireNotNull(batch).getString("id")
            if (batch != null && batch.getString("id") == id && !batch.optBoolean("priceLocked")) {
                notes += "${kind.label}等待服务端锁定售价"
                return garden
            }
            val record = previous ?: JSONObject().put("batchId", id)
            val request = action(garden, kind, record, "SELL")
            val after = if (batch != null && batch.getString("id") == id) {
                check(garden.mature(batch)) { "出售批次的成熟状态待确认" }
                submit(kind, record, request)
            } else garden // A fresh query can confirm a sale whose response was lost.
            check(after.tradeVersion() > request.getLong("version") && after.version >= garden.version &&
                after.batches.none { it.getString("id") == id }) { "${kind.label}出售结果待确认" }
            results.put("已出售整批${kind.label}")
            pending.put(kind.name, JSONObject().put("batchId", id).put("soldVersion", after.version))
            observe(after)
            save()
            return after
        }

        fun start(kind: Kind, garden: Garden, notes: MutableList<String>): Garden {
            val record = pending.optJSONObject(kind.name) ?: return garden
            if (!record.has("soldVersion")) return garden
            val id = record.getString("batchId")
            val soldVersion = number(record, "soldVersion")
            check(id.isNotBlank() && soldVersion > 0L && garden.tradeVersion() >= soldVersion &&
                garden.batches.none { it.getString("id") == id }) { "${kind.label}出售状态待确认" }
            if (garden.batch(kind) != null) {
                check(garden.version > soldVersion || !record.has("request")) { "新批次版本待确认" }
                complete(kind, "${kind.label}已有新批次")
                return garden
            }
            val cost = garden.cost(kind)
            val balance = garden.balance()
            if (balance < cost) {
                notes += "铜钱不足（$balance/$cost），待${kind.start}"
                return garden
            }
            val request = action(garden, kind, record, "START")
            val after = submit(kind, record, request)
            val next = after.batch(kind)
            check(after.tradeVersion() > request.getLong("version") && after.version >= garden.version &&
                next != null && next.getString("id") != id) { "${kind.start}结果待确认" }
            observe(after)
            complete(kind, "已${kind.start}（$cost 铜钱）")
            return after
        }

        private fun complete(kind: Kind, message: String) {
            pending.remove(kind.name)
            results.put(message)
            save()
        }

        private fun action(garden: Garden, kind: Kind, record: JSONObject, operation: String): JSONObject {
            val key = if (operation == "SELL") "batchId" else "kind"
            val target = if (operation == "SELL") record.getString("batchId") else kind.name
            val currentVersion = garden.tradeVersion()
            val retry = record.optJSONObject("request")
            val version = if (retry == null) currentVersion else number(retry, "version")
            if (retry != null) {
                check(retry.optString("action") == operation && retry.optString(key) == target && target.isNotBlank() &&
                    retry.has("version") && version <= currentVersion && retry.optString("requestId").isNotBlank()) {
                    "待确认的庭院操作无效"
                }
            }
            return JSONObject().put("requestId", retry?.getString("requestId") ?: UUID.randomUUID().toString())
                .put("action", operation).put(key, target).put("version", version)
        }

        private fun submit(kind: Kind, record: JSONObject, request: JSONObject): Garden {
            val response = post(ACT, request) {
                pending.put(kind.name, record.put("request", request))
                save()
            }
            MerchantDeparture.explicitRejection(response)?.let { reason ->
                if (record.has("soldVersion")) record.remove("request") else pending.remove(kind.name)
                save()
                val operation = if (record.has("soldVersion")) kind.start else "出售${kind.label}"
                error("${operation}未完成：$reason")
            }
            return parse(response)
        }
    }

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
            for (key in listOf("canCare", "mature", "priceLocked")) {
                check(!batch.has(key) || batch.opt(key) is Boolean) { "庭院养护状态无效" }
            }
            val careCount = number(batch, "careCount")
            check(careCount in 0L..7L) { "庭院养护次数无效" }
            // Keep later comparisons/checkpoints independent of JSONObject's coercion rules.
            JSONObject(batch.toString()).put("careCount", careCount)
                .put("matureAt", maturityTime(batch))
                .put("nextCareAt", epochMillis(number(batch, "nextCareAt")))
        }
        check(batches.map { it.getString("id") }.distinct().size == batches.size) { "庭院批次标识重复" }
        return Garden(data.optBoolean("opened"), version, serverTime, batches, data.optJSONArray("items") ?: JSONArray(), data)
    }

    private fun number(value: JSONObject, key: String): Long {
        if (!value.has(key)) return 0L
        return value.nonNegativeLongOrNull(key) ?: error("庭院 $key 响应无效")
    }

    private fun epochMillis(value: Long): Long = if (value in 1L until 100_000_000_000L) value * 1000L else value

    private fun resultText(before: JSONObject, after: JSONObject, oldItems: JSONArray?, newItems: JSONArray): String {
        val action = if (before.optString("kind") == "FISH") FEED_KOI else WATER_FLOWERS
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
        .put(LocalTaskStore.KEY_COURTYARD_WATERING, false).put(LocalTaskStore.KEY_COURTYARD_FEEDING, false)
        .put(LocalTaskStore.KEY_COURTYARD_RENEW_FLOWERS, false).put(LocalTaskStore.KEY_COURTYARD_RENEW_FISH, false))
}
