package com.reamicro.fix.cloud.local

import com.reamicro.fix.association.network.HttpClient
import com.reamicro.fix.association.network.HttpResponseException
import com.reamicro.fix.cloud.root.RootDirectNetwork
import com.reamicro.fix.cloud.root.RootTaskLog
import com.reamicro.fix.notification.cloudTaskItemsSummary
import com.reamicro.fix.notification.cloudTaskQualityPriority
import com.reamicro.fix.notification.merchantPrizeTag
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.ZoneId

object CloudTaskLocalRunner {

    internal fun fetchAccountNickname(accountId: String, token: String): String {
        require(accountId.toLongOrNull()?.let { it > 0L && it.toString() == accountId } == true && token.isNotBlank()) {
            "账号凭据无效"
        }
        val response = postReaMicro(REAMICRO_BASE_URL, token, JSONObject(), "rest/user/get-user-info")
        check(operationError(response) == null) { "读取账号昵称失败" }
        val profile = response.optJSONObject("data") ?: error("账号资料响应无效")
        check(profile.opt("id")?.toString() == accountId) { "账号资料与当前账号不一致" }
        return profileNickname(profile).also { check(it.isNotBlank()) { "账号资料中没有昵称" } }
    }

    internal fun runTask(taskType: String, task: JSONObject, request: JSONObject, credential: JSONObject,
        clock: () -> Long = System::currentTimeMillis,
        merchantRunning: (MerchantTransport) -> Unit = {},
        checkpoint: (JSONObject) -> Unit = {}): Outcome =
        when (taskType) {
            "yeshe_checkin" -> runCheckin(task, request, credential, checkpoint, clock)
            "yeshe_draw_card" -> runDrawCard(task, request, credential, checkpoint, clock)
            "cloud_auto_read" -> runAutoRead(task, request, credential, checkpoint, clock)
            "traveling_merchant" -> runMerchantNotify(task, request, credential, checkpoint, clock, merchantRunning)
            "pawn" -> runPawn(task, request, credential, checkpoint, clock)
            CourtyardCare.TASK_TYPE -> CourtyardCare.run(task, request, credential, checkpoint, clock)
            else -> Outcome("failed", "模块暂不支持此任务类型")
        }

    internal fun runMerchantNotify(task: JSONObject, request: JSONObject, credential: JSONObject,
        checkpoint: (JSONObject) -> Unit = {}, clock: () -> Long = System::currentTimeMillis,
        merchantRunning: (MerchantTransport) -> Unit = {}): Outcome {
        val state = JSONObject(task.toString())
        return try {
            runMerchant(task, request, credential, state, checkpoint, clock, merchantRunning)
        } catch (error: HttpResponseException) {
            if (!LocalTaskRequests.pausesAccount(error)) throw error
            Outcome("paused", "阅微认证或限流 HTTP ${error.statusCode}，本次行商已停止",
                state.put("nextRunAtOverride", 0L), pauseAccount = true)
        }
    }

    private fun runMerchant(task: JSONObject, request: JSONObject, credential: JSONObject, state: JSONObject,
        checkpoint: (JSONObject) -> Unit, clock: () -> Long, merchantRunning: (MerchantTransport) -> Unit): Outcome {
        val now = clock()
        state.put("nextRunAtOverride", now + TASK_RETRY_INTERVAL_MS)
        val baseUrl = credential.optString("baseUrl").ifBlank { REAMICRO_BASE_URL }
        val token = credential.optString("token").ifBlank { return Outcome("paused", "阅微登录凭据无效") }
        val queryEndpoint = request.optString("endpoint").ifBlank { MERCHANT_QUERY_ENDPOINT }
        val body = postReaMicro(baseUrl, token, request.optJSONObject("body") ?: JSONObject(), queryEndpoint)
        val tripData = automationData(body)
        if ((!tripData.has("activeTrip") && !tripData.has("trip") &&
                tripData.optJSONArray("cities") == null && tripData.optJSONArray("transports") == null) ||
            (!tripData.isNull("activeTrip") && tripData.optJSONObject("activeTrip") == null) ||
            (!tripData.isNull("trip") && tripData.optJSONObject("trip") == null)
        ) return Outcome("failed", "行商状态响应无效，未开启新行商", state)
        var trip = parseMerchantTrip(body)
        val observedId = state.optLong(LocalTaskStore.KEY_MERCHANT_ACTIVE_TRIP)
        val settledId = state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP)
        if (trip.hasTrip && trip.tripId <= 0L) return Outcome("failed", "行商响应缺少 tripId", state)
        val autoComplete = request.optBoolean("merchantAutoComplete", false)
        var options = merchantOptions(tripData)
        val firstPage by lazy { merchantHistoryPage(baseUrl, token, 1) }
        val history = merchantHistory { page ->
            if (page == 1) firstPage else merchantHistoryPage(baseUrl, token, page)
        }.iterator()
        val scanned = linkedSetOf<MerchantConfig>()
        val previousEnd = state.optLong(LocalTaskStore.KEY_MERCHANT_END_TIME)
        val awaitingObserved = previousEnd > now || (observedId > 0L && observedId != settledId)
        val noNewTrip = !trip.hasTrip || (trip.tripId == settledId && trip.status.equals("SETTLED", true))
        if (noNewTrip && !awaitingObserved && autoComplete && MerchantDeparture.startUnconfirmed(state)) {
            val recovered = MerchantDeparture.reconcileEmptyTrip(state, now) {
                recentMerchantTrips(firstPage, tripData.optJSONArray("transports"), settledId)
            }
            if (recovered != null) trip = recovered
        }
        // 当前查询与历史页都可能暂时回退到已领取的行程。到期后只按已知 ID 找回结算。
        val staleTrip = trip.hasTrip && observedId != trip.tripId &&
            ((observedId > 0L && trip.tripId == settledId) || trip.tripId == state.optLong(LocalTaskStore.KEY_MERCHANT_RESTART_AFTER))
        if (staleTrip || (!trip.hasTrip && awaitingObserved)) {
            // Settlement can change which of the already scanned routes are usable.
            val canLookup = previousEnd <= now && observedId > 0L && observedId != settledId
            val matched = if (!canLookup) null else history.asSequence().firstOrNull { item ->
                MerchantTransport.savedConfig(item)?.let(scanned::add)
                item.opt("id")?.toString()?.toLongOrNull() == observedId
            }
            if (matched == null) {
                val reason = if (staleTrip) "暂时只查到旧行程，等待当前行程确认" else "上次行程暂未查到，等待确认"
                if (previousEnd > now) state.put("nextRunAtOverride", previousEnd + TRAVELING_MERCHANT_ARRIVE_GRACE_MS)
                return Outcome("success", "$reason，不求签或出发", state, notify = false, retry = previousEnd <= now)
            }
            trip = parseMerchantTrip(JSONObject().put("trip", matched), tripData.optJSONArray("transports"))
        }
        if (trip.tripId > 0L) MerchantTransport.remember(state, trip)
        MerchantDeparture.observeTrip(state, trip.tripId, checkpoint)
        val last = MerchantTransport.lastTrip(task)
        MerchantTransport.rememberPermanent(state, last, options)
        val remembered = trip.config() ?: last
        if (remembered != last) {
            MerchantTransport.rememberPermanent(state, remembered, options)
            rememberMerchantConfig(state, remembered)
        }
        state.put(LocalTaskStore.KEY_MERCHANT_END_TIME, trip.endTimeMs)
        val preference = resolveStartConfig(request, remembered)
        val active = options.transport(trip.transportId)
        fun updateRental(): Boolean {
            val selected = options.transport(preference.transportId)
            (selected ?: active?.takeIf { preference.transportId == 0L })?.let { MerchantTransport.rememberRental(state, it) }
            return MerchantTransport.rental(state, preference.transportId)?.optLong("rentalUses", -1L) == 0L
        }
        fun beforeRental(nextTrip: Boolean): MerchantConfig? = try {
            val routes = scanned.asSequence() + history.asSequence().mapNotNull { MerchantTransport.savedConfig(it) }
            MerchantTransport.beforeRental(state, options, routes)
        } catch (error: Exception) {
            // A confirmed trip can retry the history lookup at settlement.
            if (!nextTrip) throw error
            rethrowTaskStop(error)
            null
        }
        var exhausted = updateRental()
        val phase = merchantPhase(trip, now)
        merchantRunning(when {
            trip.hasTrip && (phase != MerchantPhase.SETTLED || trip.tripId != state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP)) -> trip.transport
            autoComplete -> {
                val planned = if (exhausted) MerchantTransport.beforeRental(state, options) else preference
                MerchantTransport.from(planned?.let { options.transport(it.transportId) }?.transportType)
            }
            else -> MerchantTransport.NONE
        })
        if (trip.hasTrip && phase == MerchantPhase.IN_TRANSIT) {
            val restore = if (autoComplete && exhausted) beforeRental(nextTrip = true) else null
            val detail = merchantDetail(trip)
            var message = "行商进行中，预计 ${formatMerchantEpoch(trip.endTimeMs)} 完成" + active?.rentalNote().orEmpty()
            if (restore != null) {
                MerchantTransport.stageRestore(state, restore, options)
                val fallback = options.restoreMessage(restore, nextTrip = true)
                detail.put("车马回退", fallback)
                message += "，$fallback"
            }
            state.put("nextRunAtOverride", merchantNextRunAt(trip, now))
            return Outcome("success", message, state, notify = false, detail = detail, retry = trip.endTimeMs <= 0L)
        }
        if (trip.hasTrip && phase == MerchantPhase.ARRIVED) {
            state.put("nextRunAtOverride", now + TRAVELING_MERCHANT_ARRIVE_GRACE_MS)
            return Outcome("success", "行商已到预计结束时间，等待服务端生成结算结果", state, notify = false, retry = true)
        }
        val action = merchantAction(
            trip.hasTrip, phase, trip.tripId,
            state.optLong(KEY_MERCHANT_NOTIFIED_TRIP), state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP),
            autoComplete,
        )
        var message = if (trip.hasTrip) {
            merchantSettlementText(trip) + "，奖励待领取"
        } else "当前没有进行中的行商"
        var detail = if (trip.hasTrip) merchantDetail(trip) else JSONObject()
        if (action.settle) {
            val settled = runCatching {
                postReaMicro(
                    baseUrl, token, JSONObject().put("tripId", trip.tripId),
                    request.optString("settleEndpoint").ifBlank { "rest/community/settle-traveling-merchant" },
                )
            }.getOrElse {
                rethrowTaskStop(it)
                return Outcome("failed", "$message（领取行商奖励失败：${it.message}）", state, detail = detail)
            }
            val settleData = settled.optJSONObject("data")
            val settleError = operationError(settled)
            // A lost reply can be followed by an explicit already-claimed response.
            val alreadyClaimed = settleError != null && rewardAlreadyClaimed(settled, settleError)
            if (settleError != null && !alreadyClaimed) {
                return Outcome("failed", "$message（领取行商奖励失败：$settleError）", state, detail = detail)
            }
            if (!alreadyClaimed) automationData(settled)
            val catalog = settleData?.optJSONArray("transports") ?: tripData.optJSONArray("transports")
            val settledTrip = parseMerchantTrip(settled, catalog)
            if (!alreadyClaimed && settleData?.opt("success") != true) {
                return Outcome("failed", "$message（领取行商奖励响应缺少成功状态）", state, detail = detail)
            }
            if (settledTrip.hasTrip && settledTrip.tripId != trip.tripId) {
                return Outcome("failed", "$message（领取响应的行程不一致）", state, detail = detail)
            }
            state.put(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP, trip.tripId)
            state.put(LocalTaskStore.KEY_MERCHANT_END_TIME, 0L)
            checkpoint(state)
            if (settledTrip.hasTrip) {
                trip = settledTrip.copy(
                    cityName = trip.cityName.ifBlank { settledTrip.cityName },
                    transportLabel = trip.transportLabel.ifBlank { settledTrip.transportLabel },
                    eventTitle = settledTrip.eventTitle.ifBlank { trip.eventTitle },
                    rewardData = JSONObject(trip.rewardData?.toString() ?: "{}").apply {
                        for (key in listOf("eventTitle", "rewardTransportId", "rewardTreasure", "rewardMaterial")) {
                            if (settledTrip.rewardData?.isNull(key) == false) put(key, settledTrip.rewardData.get(key))
                        }
                    },
                    rewards = settledTrip.rewards.ifEmpty { trip.rewards },
                )
                detail = merchantDetail(trip)
            }
            if (settleData != null && !alreadyClaimed) {
                options = options.updated(settleData)
                exhausted = updateRental()
                val acquired = merchantRewardLabels(trip.rewardData, catalog, settleData)
                if (acquired.isNotEmpty()) {
                    trip = trip.copy(rewards = acquired)
                    detail.put("奖励", acquired.joinToString("、"))
                }
            }
            detail.put("领取奖励", "已领取")
            message = merchantSettlementText(trip) + "，已领取行商奖励"
        } else if (trip.hasTrip && state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP) == trip.tripId) {
            message = "行商奖励已领取"
            detail.put("领取奖励", "已领取")
            state.put(LocalTaskStore.KEY_MERCHANT_END_TIME, 0L)
        }
        fun completed(message: String, notify: Boolean = action.notify || action.settle, retry: Boolean = false): Outcome {
            // Commit the notification marker with the result, after departure checkpoints.
            if (action.notify) state.put(KEY_MERCHANT_NOTIFIED_TRIP, trip.tripId)
            return Outcome("success", message, state, notify = notify, detail = detail, retry = retry)
        }
        val canStart = autoComplete && (!trip.hasTrip ||
            (state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP) == trip.tripId &&
                state.optLong(LocalTaskStore.KEY_MERCHANT_RESTART_AFTER) != trip.tripId))
        if (canStart) {
            if (MerchantDeparture.startUnconfirmed(state)) {
                val status = if (MerchantDeparture.startWasAccepted(state)) "阅微已接受出发请求，等待新行程" else "上次出发结果待确认"
                return completed("$message（$status，未重复出发）", retry = true)
            }
            val config = if (exhausted) {
                beforeRental(nextTrip = false)
                    ?: return Outcome("failed", "$message（租借次数已耗尽，未找到可用的非租借行程，请重新选择车马、城池和本金）", state, detail = detail)
            } else {
                options.departureError(preference)?.let { reason ->
                    return Outcome("failed", "$message（$reason，未求签或出发）", state, detail = detail)
                }
                preference
            }
            val blessingType = request.optString("blessingType").trim().uppercase()
            val previousTripId = trip.tripId.takeIf { trip.hasTrip } ?: state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP)
            val departure = MerchantDeparture(state, previousTripId, config, blessingType, checkpoint)
            if (exhausted) {
                val fallback = options.restoreMessage(config)
                message += "，$fallback"
                detail.put("车马回退", fallback)
                MerchantTransport.stageRestore(state, config, options)
            }
            val blessing = ensureTaoistBlessing(baseUrl, token, request, blessingType,
                setOf(BLESSING_SAFETY, BLESSING_WEALTH), departure)
            if (blessing.skippedReason.isNotBlank()) detail.put("本次祈禳", blessingSkipNote(blessing))
            val blessingNote = blessingNote(blessing)
            val started = runCatching {
                val response = postReaMicro(
                    baseUrl, token,
                    JSONObject().put("cityCode", config.cityCode).put("principal", config.principal).put("transportId", config.transportId),
                    request.optString("startEndpoint").ifBlank { "rest/community/start-traveling-merchant" },
                    beforeSend = { departure.startPending(clock()) },
                )
                operationError(response)?.let {
                    if (MerchantDeparture.explicitRejection(response) != null) departure.startRejected()
                    return Outcome("failed", "$message（未能开启新行商：$it）$blessingNote", state, detail = detail)
                }
                response
            }.getOrElse {
                if (LocalTaskRequests.pausesAccount(it)) departure.startRejected()
                rethrowTaskStop(it)
                if (!MerchantDeparture.startUnconfirmed(state)) {
                    return Outcome("failed", "$message（出发请求未发出：${it.message}）$blessingNote", state, detail = detail)
                }
                return Outcome(
                    "failed", "$message（开启请求结果待确认：${it.message}，未重复开启）$blessingNote",
                    state, detail = detail,
                )
            }
            val startData = automationData(started)
            var nextData = startData
            val accepted = startData.opt("success") == true
            val restartedAfter = state.optLong(LocalTaskStore.KEY_MERCHANT_RESTART_AFTER)
            fun isNewTrip(id: Long) = id > 0L && id != previousTripId && id != restartedAfter
            var nextTrip = if (accepted) parseMerchantTrip(started, tripData.optJSONArray("transports")) else MerchantTrip(hasTrip = false)
            if (!isNewTrip(nextTrip.tripId)) {
                // The follow-up query can fail independently of an acknowledged departure.
                if (accepted) departure.startAccepted()
                val refreshed = runCatching {
                    postReaMicro(baseUrl, token, JSONObject(), queryEndpoint)
                }.onFailure(::rethrowTaskStop).getOrNull()
                if (refreshed != null) {
                    nextData = automationData(refreshed)
                    nextTrip = parseMerchantTrip(refreshed, tripData.optJSONArray("transports"))
                }
            }
            if (!isNewTrip(nextTrip.tripId)) {
                if (accepted) {
                    return completed("$message（开启请求已接受，等待服务端返回新行程）$blessingNote", notify = true, retry = true)
                }
                return Outcome("failed", "$message（开启请求结果待确认，等待服务端返回新行程）$blessingNote", state, detail = detail)
            }
            state.put(LocalTaskStore.KEY_MERCHANT_ACTIVE_TRIP, nextTrip.tripId)
            // StartTravelingMerchantRes omits the transport list. Count once after confirming a new trip ID.
            val usedId = nextTrip.reportedTransportId ?: config.transportId
            val used = options.transport(usedId)
            options = options.updated(nextData)
            val fresh = if (nextData.optJSONArray("transports") != null) options.transport(usedId) else null
            nextTrip = nextTrip.copy(transportId = usedId, transport = MerchantTransport.from((fresh ?: used)?.transportType))
            MerchantTransport.remember(state, nextTrip)
            val rentalAfter = fresh ?: used?.rentalUses?.let { used.copy(rentalUses = (it - 1L).coerceAtLeast(0L)) }
            if (rentalAfter?.rentalUses != null) {
                MerchantTransport.rememberRental(state, rentalAfter)
                detail.put("租借车马", rentalAfter.rentalNote().removePrefix("，"))
            }
            if (previousTripId > 0L) state.put(LocalTaskStore.KEY_MERCHANT_RESTART_AFTER, previousTripId)
            val startedConfig = nextTrip.config() ?: config.copy(transportId = usedId)
            rememberMerchantConfig(state, startedConfig)
            MerchantTransport.rememberPermanent(state, startedConfig, options)
            state.put(LocalTaskStore.KEY_MERCHANT_END_TIME, nextTrip.endTimeMs)
            state.put("nextRunAtOverride", merchantNextRunAt(nextTrip, now))
            departure.complete()
            message += "，已开启新行商$blessingNote" + rentalAfter?.rentalNote().orEmpty()
            if (rentalAfter?.rentalUses == 0L && usedId == preference.transportId) {
                val restore = beforeRental(nextTrip = true)
                if (restore != null) {
                    MerchantTransport.stageRestore(state, restore, options)
                    val fallback = options.restoreMessage(restore, nextTrip = true)
                    message += "，$fallback"
                    detail.put("车马回退", fallback)
                }
            }
            detail.put(MerchantTransport.TYPE, nextTrip.transport.name)
            detail.put("新行商", "预计 ${formatMerchantEpoch(nextTrip.endTimeMs)} 完成")
            val blessEffect = blessing.detail.optString("效果").trim()

            if (nextTrip.endTimeMs > 0L) {
                val endText = formatMerchantEpoch(nextTrip.endTimeMs)
                message += "，结束时间 $endText"
                detail.put("新行商结束时间", endText)
            }
            if (blessEffect.isNotBlank()) message += "，运签效果：$blessEffect"
            if (blessing.detail.optString("运签").isNotBlank()) {
                detail.put("新行商运签", blessing.detail.optString("运签"))
                if (blessEffect.isNotBlank()) detail.put("新行商运签效果", blessEffect)
            }
            return completed(message, notify = true, retry = nextTrip.endTimeMs <= 0L)
        }
        state.put("nextRunAtOverride", now + TRAVELING_MERCHANT_POLL_MS)
        return completed(message)
    }

    private fun addActiveBlessing(detail: JSONObject, active: JSONObject) {
        if (active.length() <= 0) return
        detail.put("运签", active.optString("运签"))
        detail.put("运签效果", active.optString("效果"))
    }

    private fun merchantDetail(trip: MerchantTrip): JSONObject = JSONObject()
        .put(
            "事件",
            trip.eventTitle.ifBlank {

                if (trip.status.equals("TRAVELING", ignoreCase = true)) "待结算（事件在抵达后才生成）" else "无"
            },
        )
        .apply { if (trip.eventContent.isNotBlank()) put("事件详情", trip.eventContent) }
        .put("行程", "${formatMerchantEpoch(trip.startTimeMs)} → ${formatMerchantEpoch(trip.endTimeMs)}")
        .put("城池", trip.cityName.ifBlank { trip.cityCode })
        .put(MerchantTransport.TYPE, trip.transport.name)
        .apply { if (trip.transportLabel.isNotBlank()) put("车马", trip.transportLabel) }
        .apply {

            if (trip.blessingName.isNotBlank()) {
                val effect = blessingEffectText(trip.blessingEffectType, trip.blessingEffectValue)
                put("运签", listOf(trip.blessingName, effect).filter { it.isNotBlank() }.joinToString(" · "))
            }
        }
        .put("本金", "${trip.principal} 铜")
        .apply { if (trip.rewards.isNotEmpty()) put("奖励", trip.rewards.joinToString("、")) }
        .put("结算", "${trip.settlementAmount} 铜")
        .put("状态", trip.status.ifBlank { "—" })

    internal fun resolveStartConfig(request: JSONObject, remembered: MerchantConfig): MerchantConfig = MerchantConfig(
        cityCode = (request.opt("merchantCityCode") as? String).orEmpty().trim().ifBlank { remembered.cityCode },
        transportId = request.optLong("merchantTransportId", 0L),
        principal = request.optLong("merchantPrincipal", 0L).takeIf { it > 0L } ?: remembered.principal,
    )

    private fun merchantStartHint(config: MerchantConfig): String = when {
        config.cityCode.isBlank() -> "缺少城池，请选择地图或手动填写 cityCode"
        config.transportId < 0L -> "车马配置无效"
        config.principal <= 0L -> "缺少本金，请先跑一趟行商或手动填写本金"
        else -> "参数不完整"
    }

    private fun merchantNextRunAt(trip: MerchantTrip, now: Long): Long =
        trip.endTimeMs.takeIf { it > now }?.plus(TRAVELING_MERCHANT_ARRIVE_GRACE_MS) ?: (now + TASK_RETRY_INTERVAL_MS)

    private fun rememberMerchantConfig(state: JSONObject, config: MerchantConfig) {
        state.put(LocalTaskStore.KEY_MERCHANT_LAST_CITY, config.cityCode)
        state.put(LocalTaskStore.KEY_MERCHANT_LAST_TRANSPORT, config.transportId)
        state.put(LocalTaskStore.KEY_MERCHANT_LAST_PRINCIPAL, config.principal)
    }

    internal data class MerchantConfig(val cityCode: String, val transportId: Long, val principal: Long) {
        val isComplete: Boolean get() = cityCode.isNotBlank() && transportId >= 0L && principal > 0L
    }

    private fun runCheckin(task: JSONObject, request: JSONObject, credential: JSONObject,
        checkpoint: (JSONObject) -> Unit, clock: () -> Long): Outcome {
        val baseUrl = credential.optString("baseUrl").ifBlank { return Outcome("failed", "阅微服务器地址为空") }
        val token = credential.optString("token").ifBlank { return Outcome("paused", "阅微登录凭据无效") }
        val now = clock()
        val day = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate()
        val today = day.toString()
        val state = JSONObject(task.toString())
            .put("nextRunAtOverride", now + TASK_RETRY_INTERVAL_MS)
            .put("claimJustCompleted", false)
        fun dayChangedOutcome(): Outcome? {
            val current = clock()
            if (AutoReadTimeLock.recordDate(current) == today) return null
            return Outcome("paused", "已跨北京时间日期，轶闻与祈禳将按新一天重新检查",
                JSONObject(state.toString()).put("nextRunAtOverride", current + 60_000L), notify = false, retry = false)
        }
        fun checkpointPrayerPhase() {
            check(dayChangedOutcome() == null) { "已跨北京时间日期，未提交旧日期的轶闻或祈禳请求" }
            if (state.optString(KEY_LORE_PRAYER_ATTEMPT_DATE) == today) return
            val previous = state.opt(KEY_LORE_PRAYER_ATTEMPT_DATE)
            state.put(KEY_LORE_PRAYER_ATTEMPT_DATE, today)
            try {
                checkpoint(state)
            } catch (error: Throwable) {
                // Do not treat a failed storage write as a persisted guard for the next request.
                if (previous == null) state.remove(KEY_LORE_PRAYER_ATTEMPT_DATE)
                else state.put(KEY_LORE_PRAYER_ATTEMPT_DATE, previous)
                throw error
            }
        }
        val blessingType = request.optString("blessingType").trim().uppercase()
        fun savedDate(key: String) = runCatching { java.time.LocalDate.parse(task.optString(key)) }
            .getOrNull()?.takeIf { it <= day }?.toString().orEmpty()
        val lastDate = savedDate("lastCheckinDate")
        val previousId = task.optLong("claimLoreId")
        val completedDate = savedDate("claimCompletedDate")
        val attemptDate = task.optString(KEY_LORE_PRAYER_ATTEMPT_DATE)
        val newDay = previousId > 0L && lastDate.isNotEmpty() && lastDate < today &&
            completedDate == lastDate && (attemptDate.isBlank() || attemptDate < today)
        fun authPause(error: Throwable): Outcome? =
            if (error is HttpResponseException && LocalTaskRequests.pausesAccount(error)) {
                Outcome("paused", "阅微认证或限流 HTTP ${error.statusCode}，本次轶闻已停止",
                    state.put("nextRunAtOverride", 0L), pauseAccount = true)
            } else null
        val blessing = if (newDay) try {
            ensureTaoistBlessing(
                baseUrl, token, request, blessingType, setOf(BLESSING_LUCK),
                beforePrayer = ::checkpointPrayerPhase,
            )
        } catch (error: HttpResponseException) {
            return authPause(error) ?: throw error
        } else if (blessingType.isNotBlank() && lastDate != today) {
            skippedPrayer("先同步轶闻状态，本次不求运")
        } else BlessingCheck()
        dayChangedOutcome()?.let { return it }
        val body = runCatching {
            postReaMicro(baseUrl, token, request.optJSONObject("body") ?: JSONObject(),
                request.optString("endpoint").ifBlank { "rest/community/get-daily-lore" }, beforeSend = {
                    // Lore creation may consume an existing LUCK blessing. If its reply is lost,
                    // recovering the lore must not pray again simply because that blessing is gone.
                    checkpointPrayerPhase()
                })
        }.getOrElse {
            com.reamicro.fix.reload.TaskCancellation.rethrowIfCancelled(it)
            authPause(it)?.let { outcome -> return outcome }
            dayChangedOutcome()?.let { outcome -> return outcome }
            return Outcome("failed", "获取每日轶闻失败：${it.message}", state)
        }
        dayChangedOutcome()?.let { return it }
        val data = runCatching { automationData(body) }.getOrElse {
            authPause(it)?.let { outcome -> return outcome }
            return Outcome("failed", "获取每日轶闻失败：${it.message}", state)
        }
        val loreId = data.opt("id")?.toString()?.toLongOrNull() ?: 0L
        if (loreId <= 0L) return Outcome("failed", "阅微每日轶闻响应缺少 userLoreId", state)
        if (data.opt("claimed") !is Boolean || (data.has("isFinish") && data.opt("isFinish") !is Boolean)) {
            return Outcome("failed", "阅微每日轶闻领取状态无效", state)
        }
        val sameLore = previousId == loreId
        val previouslyClaimed = sameLore && completedDate.isNotBlank()
        var claimed = data.getBoolean("claimed") || previouslyClaimed
        val startedDate = epochMillis(data.optLong("startTime")).takeIf { it > 0L }?.let(AutoReadTimeLock::recordDate)
        fun serverCompletionDate() = epochMillis(data.optLong("completeTime")).takeIf { it > 0L }
            ?.let(AutoReadTimeLock::recordDate)
        // A previous day's lore may be returned without startTime, including after a lost claim reply.
        fun rewardDate(): String {
            if (startedDate != null) return startedDate
            val known = if (sameLore) minOf(lastDate.ifEmpty { today }, completedDate.ifEmpty { today }) else today
            return if (claimed) minOf(known, serverCompletionDate() ?: today) else known
        }
        var loreDate = rewardDate()
        fun completionDate() = when {
            !claimed -> ""
            previouslyClaimed -> completedDate
            else -> serverCompletionDate() ?: loreDate
        }
        var completedAt = localTaskClaimCompletedAt(task, previouslyClaimed, claimed, epochMillis(data.optLong("completeTime")), clock())
        var claimDueAt = epochMillis(data.optLong("endTime", 0L))
            .takeIf { it > 0L } ?: if (sameLore) task.optLong("claimDueAt", 0L) else 0L
        if (data.opt("isFinish") == true && claimDueAt > now) claimDueAt = now
        state.put("lastCheckinDate", loreDate)
            .put("lastCheckinAt", if (sameLore) task.optLong("lastCheckinAt", now) else now)
            .put("claimLoreId", loreId)
            .put("claimDueAt", claimDueAt)
            .put("claimCompletedDate", completionDate())
            .put("claimCompletedAt", completedAt)
        checkpoint(state)
        fun checkinOutcome(result: String, message: String): Outcome {
            val retry = result == "failed" || if (claimed) loreDate != today else claimDueAt <= now
            // GetDailyLoreRes lists the prospective rewards even before the claim succeeds.
            val rewards = if (claimed) dailyLoreRewardItems(data) else JSONArray()
            val detail = JSONObject()
                .put("轶闻", data.optString("title"))
                .put("奖励", if (claimed) "已领取" else "待领取")
                .put(KEY_REWARD_ITEMS, rewards)
                .put(DAILY_LORE_DETAIL_KEY, dailyLoreSnapshot(data, claimed))
            val summary = cloudTaskItemsSummary(rewards.toString())
            if (summary.isNotBlank()) detail.put("获得", summary)
            addActiveBlessing(detail, blessing.detail)
            if (blessing.skippedReason.isNotBlank()) detail.put("本次祈禳", blessingSkipNote(blessing))

            val rewardNote = if (summary.isBlank()) "" else "（$summary）"
            return Outcome(result, message + rewardNote, state, detail = detail, retry = retry)
        }
        val ready = if (data.has("isFinish")) data.optBoolean("isFinish") else claimDueAt in 1..now
        if (!claimed && ready) {
            dayChangedOutcome()?.let { return it }
            val claim = runCatching {
                postReaMicro(baseUrl, token, JSONObject().put("userLoreId", loreId),
                    request.optString("completeEndpoint").ifBlank { "rest/community/complete-daily-lore" }) {
                    check(dayChangedOutcome() == null) { "已跨日，需重新检查轶闻" }
                }
            }.getOrElse {
                com.reamicro.fix.reload.TaskCancellation.rethrowIfCancelled(it)
                authPause(it)?.let { outcome -> return outcome }
                dayChangedOutcome()?.let { outcome -> return outcome }
                return checkinOutcome("failed", "轶闻奖励领取失败：${it.message}")
            }
            val error = try { operationError(claim) } catch (failure: HttpResponseException) {
                return authPause(failure) ?: throw failure
            }
            val claimData = claim.optJSONObject("data") ?: claim
            if (listOf(claim, claimData).any { it.has("userLoreId") && it.nonNegativeLongOrNull("userLoreId") != loreId }) {
                return checkinOutcome("failed", "领奖回执与当前轶闻不符")
            }
            if (error != null) {
                if (rewardAlreadyClaimed(claim, error)) {
                    claimed = true
                    if (claimData.optLong("completeTime") > 0L) data.put("completeTime", claimData.get("completeTime"))
                } else if (listOf("未达到领取", "尚未解锁", "未到领取", "暂不可领取").any(error::contains)) {
                    return checkinOutcome("success", "轶闻奖励尚未解锁")
                } else return checkinOutcome("failed", "轶闻奖励领取失败：$error")
            } else {
                val confirmed = claimData.opt("claimed")
                if ((!claim.isNull("data") && claim.opt("data") !is JSONObject) ||
                    (claimData.opt("success") != true && confirmed != true) ||
                    (confirmed != null && confirmed !is Boolean) ||
                    listOf(claim, claimData).any { it.has("success") && it.opt("success") != true }) {
                    return checkinOutcome("failed", "服务端未确认奖励已领取")
                }
                claimed = confirmed != false
                epochMillis(claimData.optLong("endTime", 0L)).takeIf { it > 0L }?.let { claimDueAt = it }
                for (key in listOf("endTime", "completeTime", "exp", "yueli", "coin", "gem", "propId", "propName", "propQuality")) {
                    if (claimData.has(key) && !claimData.isNull(key)) data.put(key, claimData.get(key))
                }
            }
            loreDate = rewardDate()
        }
        val nextRunAt = when {
            claimed && loreDate != AutoReadTimeLock.recordDate(clock()) -> clock() + CLAIM_RETRY_INTERVAL_MS
            claimed -> 0L
            claimDueAt > now -> claimDueAt
            ready || claimDueAt > 0L -> now + TASK_RETRY_INTERVAL_MS
            else -> now + CLAIM_RETRY_INTERVAL_MS
        }
        if (claimed && completedAt <= 0L && !previouslyClaimed) {
            completedAt = localTaskClaimCompletedAt(task, previouslyClaimed, true, epochMillis(data.optLong("completeTime")), clock())
        }
        state.put("lastCheckinDate", loreDate)
            .put("claimDueAt", claimDueAt)
            .put("nextRunAtOverride", nextRunAt)
            .put("claimCompletedDate", completionDate())
            .put("claimCompletedAt", completedAt)
            .put("claimJustCompleted", claimed && !previouslyClaimed && completionDate() == loreDate &&
                loreDate == AutoReadTimeLock.recordDate(clock()))
        checkpoint(state)
        val message = when {
            claimed && loreDate != today -> "已领取 $loreDate 的轶闻奖励，尚未查到今日轶闻"
            claimed -> "轶闻奖励已领取"
            claimDueAt > now -> "轶闻奖励 ${formatMerchantEpoch(claimDueAt)} 解锁"
            else -> "轶闻奖励待领取，解锁时间待确认"
        }

        return checkinOutcome("success", message + blessingNote(blessing))
    }

    private fun epochMillis(raw: Long): Long =
        if (raw in 1 until 100_000_000_000L) raw * 1_000L else raw

    // 旧接口的错误文案仍沿用彩筹的旧称。
    private fun wishText(message: String): String = message.replace("宝石", "彩筹")

    private fun wishBalanceExhausted(message: String): Boolean {
        val text = wishText(message)
        return listOf("彩筹不足", "彩筹不够", "没有足够彩筹", "没有足够的彩筹", "彩签不足", "余额不足", "insufficient balance")
            .any { text.contains(it, ignoreCase = true) }
    }

    internal fun runDrawCard(task: JSONObject, request: JSONObject, credential: JSONObject,
        checkpoint: (JSONObject) -> Unit, clock: () -> Long,
        post: ((String, String, JSONObject, String) -> JSONObject)? = null,
    ): Outcome {
        val baseUrl = credential.optString("baseUrl").ifBlank { return Outcome("failed", "阅微服务器地址为空") }
        val token = credential.optString("token").ifBlank { return Outcome("paused", "阅微登录凭据无效") }
        val configuredLimit = request.optInt("dailyLimit", 3).coerceIn(0, 20)
        val rewardDate = request.optString("drawRewardDate")
        var counterDate = AutoReadTimeLock.recordDate(clock())
        if (task.optString(KEY_WISH_PENDING_DATE) == counterDate && !request.optBoolean("manualDraw")) {
            return Outcome("failed", "上次祈愿结果待确认，请核对后手动重试", JSONObject(task.toString()))
        }
        var pendingDate = ""
        fun send(body: JSONObject, endpoint: String, wish: Boolean = false): JSONObject {
            fun beforeSend() {
                val date = AutoReadTimeLock.recordDate(clock())
                check(rewardDate.isBlank() || rewardDate == date) { "已跨日，剩余祈愿等待新一天的轶闻奖励" }
                if (wish) {
                    // A lost reply may still have spent the balance. Only confirmed draws count.
                    checkpoint(JSONObject().put(KEY_WISH_PENDING_DATE, date))
                    pendingDate = date
                }
            }
            if (post == null) return postReaMicro(baseUrl, token, body, endpoint, ::beforeSend)
            beforeSend()
            return post(baseUrl, token, body, endpoint)
        }
        var usedToday = if (task.optString("dailyCounterDate") == counterDate) task.optInt("dailyCounter", 0).coerceAtLeast(0) else 0
        if (configuredLimit > 0 && usedToday >= configuredLimit) {
            return Outcome("success", "今日已达到 $configuredLimit 抽上限", JSONObject(task.toString()))
        }
        val info = send(JSONObject(), request.optString("userInfoEndpoint").ifBlank { "rest/user/get-user-info" })
        operationError(info)?.let { return Outcome("failed", "读取彩筹余额失败：${wishText(it)}", JSONObject(task.toString())) }
        val balance = info.optJSONObject("data")?.opt("gem")?.toString()?.trim()?.toIntOrNull()?.takeIf { it >= 0 }
            ?: return Outcome("failed", "读取彩筹余额失败：响应未返回有效余额", JSONObject(task.toString()))
        if (balance == 0) return Outcome("success", "彩筹余额为 0", JSONObject(task.toString()))
        val remaining = if (configuredLimit == 0) balance else configuredLimit - usedToday
        val target = minOf(remaining, balance)
        val endpoint = request.optString("endpoint").ifBlank { "rest/community/wish" }
        val items = mutableListOf<JSONObject>()
        var consumed = 0
        var singleOnly = false
        var insufficient = target < remaining
        fun state(): JSONObject = drawState(items, usedToday, counterDate, clock()).put(KEY_WISH_PENDING_DATE, pendingDate)
        fun drawOutcome(failure: String? = null): Outcome {
            val summary = cloudTaskItemsSummary(JSONArray(items).toString())
            val receipt = summary.ifBlank { "未返回奖励明细" }
            val partial = if (consumed > 0) "；本次已祈愿 $consumed 次，${if (summary.isBlank()) receipt else "获得 $summary"}" else ""
            val message = when {
                pendingDate.isNotEmpty() -> "祈愿结果待确认，请核对后手动重试" + partial
                failure != null -> wishText(failure) + partial
                insufficient -> "彩筹不足以完成本次祈愿$partial"
                else -> summary.ifBlank { "本次已祈愿 $consumed 次，未返回奖励明细" }
            }
            val detail = JSONObject().put("本次祈愿", "$consumed 次").put("获得", if (consumed > 0) receipt else "无")
                .put(KEY_REWARD_ITEMS, JSONArray(items))
            return Outcome(if (failure == null) "success" else "failed", message,
                state(), detail = detail)
        }
        while (consumed < target) {
            if (rewardDate.isNotBlank() && rewardDate != AutoReadTimeLock.recordDate(clock())) {
                return drawOutcome("已跨日，剩余祈愿等待新一天的轶闻奖励").copy(result = "paused", retry = false)
            }
            val count = if (!singleOnly && target - consumed >= 9) 9 else 1
            val wishBody = (request.optJSONObject("body") ?: JSONObject()).put("count", count)
            val wish = try {
                send(wishBody, endpoint, wish = true)
            } catch (failure: Throwable) {
                com.reamicro.fix.reload.TaskCancellation.rethrowIfCancelled(failure)
                val pause = LocalTaskRequests.pausesAccount(failure)
                val errorBody = (failure as? HttpResponseException)?.responseBody.orEmpty()
                val message = runCatching { JSONObject(errorBody).toString() }.getOrDefault(errorBody)
                if (failure is java.net.UnknownHostException || failure is java.net.ConnectException ||
                    failure is java.net.NoRouteToHostException || failure is javax.net.ssl.SSLHandshakeException ||
                    (failure is HttpResponseException && failure.statusCode in 400..499)) pendingDate = ""
                if (pause || !wishBalanceExhausted(message)) {
                    val failed = drawOutcome("祈愿请求失败：${failure.message}")
                    return if (pause) failed.copy(result = "paused", pauseAccount = true) else failed
                }
                null
            }
            val error = wish?.let(::operationError)
            val receipt = wish?.optJSONObject("data") ?: wish
            if (error != null || receipt?.opt("success") != true) {
                if (wish != null && !wishBalanceExhausted(wish.toString())) {
                    if (MerchantDeparture.explicitRejection(wish) != null) pendingDate = ""
                    return drawOutcome(if (error != null) "祈愿失败：$error" else "服务端未确认祈愿成功")
                }
                pendingDate = ""
                checkpoint(JSONObject().put(KEY_WISH_PENDING_DATE, ""))
                // The balance can change between the lookup and the draw. Fall back at most once.
                if (count == 9) {
                    singleOnly = true
                    continue
                }
                insufficient = true
                break
            }
            pendingDate = ""
            val result = receipt.optJSONArray("props") ?: JSONArray()
            for (index in 0 until result.length()) {
                val item = result.optJSONObject(index) ?: continue
                fun value(key: String): String = (item.opt(key) as? String)?.trim().orEmpty()
                val name = value("name").ifBlank { value("propName") }
                if (name.isBlank()) continue
                items += JSONObject()
                    .put("name", name)
                    .put("quality", value("quality").ifBlank { value("propQuality") }.ifBlank { value("rarity") })
                    .put("count", item.optInt("count", item.optInt("quantity", 1)).coerceAtLeast(1))
            }
            consumed += count
            val completedDate = AutoReadTimeLock.recordDate(clock())
            if (completedDate != counterDate) {
                counterDate = completedDate
                usedToday = 0
            }
            usedToday += count
            checkpoint(state())
        }
        return drawOutcome()
    }

    private fun drawState(items: List<JSONObject>, consumed: Int, date: String, now: Long): JSONObject = JSONObject()
        .put("dailyCounterDate", date)
        .put("dailyCounter", consumed)
        .put("lastDrawItems", JSONArray(items))
        .put("lastDrawResult", items.joinToString("、") { it.optString("name") })
        .put("lastDrawAt", now)

    internal fun fetchRecentBooks(token: String, baseUrl: String = REAMICRO_BASE_URL): List<LocalTaskBook> {
        require(token.isNotBlank()) { "阅微登录凭据无效" }
        val response = postReaMicro(baseUrl, token, recentBookRequest(RECENT_BOOK_COUNT), RECENT_BOOK_ENDPOINT)
        operationError(response)?.let { error(it) }
        val records = (response.optJSONObject("data") ?: response).optJSONArray("list")
            ?: error("阅读记录响应无效")
        return records.taskBooks(RECENT_BOOK_COUNT)
    }

    internal fun runAutoRead(
        task: JSONObject, request: JSONObject, credential: JSONObject,
        checkpoint: (JSONObject) -> Unit = {},
        clock: () -> Long = System::currentTimeMillis,
        chooseDuration: (IntRange) -> Int = { it.random() },
        post: (String, JSONObject, () -> Unit) -> JSONObject = { endpoint, body, beforeSend ->
            postReaMicro(credential.optString("baseUrl"), credential.optString("token"), body, endpoint, beforeSend)
        },
    ): Outcome {
        val now = clock()
        val dailyLimit = request.optInt("dailyLimitMinutes", 720).coerceIn(1, 1_440)
        val today = AutoReadTimeLock.recordDate(now)
        val oncePerDay = request.optBoolean("hostReadOncePerDay")
        if (oncePerDay && hostReadAlreadyAttempted(task, now)) {
            return Outcome("success", "今日自动阅读已执行，本次跳过", JSONObject(task.toString()), notify = false)
        }
        var usedToday = AutoReadTimeLock.usedSeconds(task, now)
        val dailyLimitSeconds = dailyLimit * 60
        if (usedToday >= dailyLimitSeconds) return Outcome("success", "今日已达到 ${dailyLimit} 分钟上限", JSONObject(task.toString()))
        val state = JSONObject(task.toString())
        val goalMinutes = if (request.optBoolean(AutoReadGoal.ENABLED)) {
            AutoReadGoal.parseMinutes(request.optString(AutoReadGoal.MINUTES))
                ?: return Outcome("failed", "每日阅读目标应为 1–1440 分钟", state)
        } else null
        val goalSeconds = goalMinutes?.times(60)
        val savedBatch = state.optJSONObject(KEY_READ_PENDING_BATCH)?.takeIf { it.optString("date") == today }
        // Server statistics can lag behind successful uploads. Keep that lower bound per account and day.
        var observed = if (task.optString("dailyReadDate") == today) {
            maxOf(usedToday, task.optInt(AutoReadGoal.OBSERVED_SECONDS).coerceIn(0, 86_400))
        } else 0
        fun recordSeconds(total: Int) {
            state.put("dailyReadDate", today).put("dailyReadMinutes", total / 60)
                .put(AutoReadTimeLock.EXTRA_SECONDS, total % 60).put(AutoReadGoal.OBSERVED_SECONDS, observed)
        }
        fun goalReached() = goalSeconds != null && observed >= goalSeconds
        fun clearBatch() {
            state.put(KEY_READ_PENDING_BATCH, JSONObject()).put(AutoReadDuration.SELECTION, JSONObject())
        }
        fun skipAtGoal() = AutoReadGoal.reached(state, observed, requireNotNull(goalMinutes))
        if (goalReached()) return skipAtGoal()
        val durationMinutes = try { AutoReadDuration.select(state, request, now, chooseDuration) }
            catch (error: IllegalArgumentException) { return Outcome("failed", error.message.orEmpty(), state) }
        val randomDuration = request.optBoolean(AutoReadDuration.RANDOM)
        val durationContext = if (randomDuration) AutoReadDuration.context(request) else ""
        // Keep the draw stable through time locks, failed lookups and process restarts.
        if (randomDuration) checkpoint(JSONObject(state.toString()))
        AutoReadTimeLock.deferredOutcome(durationMinutes, state, now, dailyLimit)?.let { return it }
        if (credential.optString("baseUrl").isBlank()) return Outcome("failed", "阅微服务器地址为空", state)
        if (credential.optString("token").isBlank()) return Outcome("paused", "阅微登录凭据无效", state)
        var goalCheckedAt: Long? = null
        fun refreshGoal(): String? {
            // Confirmed uploads advance observed immediately. Recheck slower batches for other devices.
            val lastCheck = goalCheckedAt
            if (lastCheck != null && clock() - lastCheck in 0L until 5_000L) return null
            val seconds = runCatching { AutoReadGoal.querySeconds(today, post) }.getOrElse {
                rethrowTaskStop(it)
                return "查询今日阅读时长失败：${it.message}"
            }
            observed = maxOf(observed, seconds)
            goalCheckedAt = clock()
            return null
        }
        var confirmedPreviousUpload = false
        recordSeconds(usedToday)
        if (goalSeconds != null) {
            val previous = observed
            refreshGoal()?.let { return Outcome("failed", it, state) }
            if (savedBatch != null && savedBatch.has(AutoReadGoal.UNCONFIRMED_SECONDS)) {
                val pending = savedBatch.optInt(AutoReadGoal.UNCONFIRMED_SECONDS)
                // The server may have accepted an upload even when its response was lost.
                if (pending !in 1..(dailyLimitSeconds - usedToday) || observed < previous + pending) {
                    return Outcome("paused", "上次上传结果待确认，阅微统计尚未更新", state, notify = false)
                }
                savedBatch.remove(AutoReadGoal.UNCONFIRMED_SECONDS)
                confirmedPreviousUpload = true
                usedToday += pending
                recordSeconds(usedToday)
                val remaining = savedBatch.optJSONArray("remainingBooks")?.length() ?: 0
                if (!goalReached() && (usedToday >= dailyLimitSeconds || remaining == 0)) {
                    clearBatch()
                    return Outcome("success", "阅微统计已更新，上一批阅读已完成", state)
                }
            } else {
                state.put(AutoReadGoal.OBSERVED_SECONDS, observed)
            }
            if (goalReached()) return skipAtGoal()
        }
        val configuredBooks = request.optJSONArray("books") ?: JSONArray()
        val usesRecentBooks = configuredBooks.length() == 0
        val bookLimit = request.optInt("bookLimit", 10).coerceIn(1, 10)
        val resumesBatch = savedBatch != null &&
            savedBatch.optString("durationContext") == durationContext &&
            savedBatch.optInt("durationMinutes") == durationMinutes && savedBatch.optInt("dailyLimit") == dailyLimit &&
            savedBatch.optInt("bookLimit") == bookLimit && savedBatch.optString("configuredBooks") == configuredBooks.toString() &&
            (savedBatch.optJSONArray("remainingBooks")?.length() ?: 0) > 0
        val books = if (resumesBatch) {
            savedBatch.getJSONArray("remainingBooks")
        } else if (!usesRecentBooks) {
            configuredBooks
        } else {
            val endpoint = request.optString("recentEndpoint").ifBlank { RECENT_BOOK_ENDPOINT }
            val recentLimit = request.optInt("recentLimit", 1).coerceIn(1, 10)
            val recent = runCatching { post(endpoint, recentBookRequest(recentLimit, endpoint), {}) }.getOrElse {
                rethrowTaskStop(it)
                return Outcome("failed", "读取最近阅读记录失败：${it.message}", state)
            }
            operationError(recent)?.let { return Outcome("failed", "读取最近阅读记录失败：$it", state) }
            val records = recent.optJSONObject("data")?.optJSONArray("list") ?: recent.optJSONArray("list")
                ?: return Outcome("failed", "阅读记录响应无效", state)
            records.taskBooks(recentLimit).toTaskBooksJson()
        }
        val rotation = task.optInt("bookRotation", 0).coerceAtLeast(0).let {
            if (resumesBatch) it else it % books.length().coerceAtLeast(1)
        }
        val batchBooks = if (resumesBatch) books else JSONArray().apply {
            for (offset in 0 until minOf(books.length(), bookLimit)) {
                books.optJSONObject((rotation + offset) % books.length())?.let { put(JSONObject(it.toString())) }
            }
        }
        val batch = JSONObject().put("date", today).put("durationMinutes", durationMinutes).put("dailyLimit", dailyLimit)
            .put("durationContext", durationContext)
            .put("bookLimit", bookLimit).put("configuredBooks", configuredBooks.toString()).put("remainingBooks", batchBooks)
        var completedBooks = 0
        var completedSeconds = 0
        state.put("bookRotation", rotation).put(KEY_READ_PENDING_BATCH, batch)
        val names = mutableListOf<String>()
        fun rejectedUpload() {
            // An explicit refusal did not use the host's single daily batch. Keep this book queued.
            if (oncePerDay && completedBooks == 0) state.put(HOST_READ_ATTEMPT_DATE, "")
        }
        fun readingOutcome(failure: String? = null): Outcome {
            val elapsed = AutoReadTimeLock.formatDuration(completedSeconds)
            val progress = "${names.joinToString("、")} · $elapsed"
            val message = if (failure != null) {
                failure + if (completedBooks > 0) "；本次已上报 $progress" else ""
            } else progress
            val detail = JSONObject().put("图书", names.joinToString("、")).put("时长", elapsed)
                .put("今日累计", AutoReadTimeLock.formatDuration(if (goalSeconds == null) usedToday + completedSeconds else observed))
            if (goalMinutes != null) detail.put("每日目标", "$goalMinutes 分钟" + if (goalReached()) "（已达标）" else "")
            if (randomDuration) detail.put("随机时长", "每本 $durationMinutes 分钟")
            return Outcome(if (failure == null) "success" else "failed",
                if (randomDuration) "随机每本 $durationMinutes 分钟；$message" else message, state, detail = detail)
        }
        for (offset in 0 until batchBooks.length()) {
            val book = batchBooks.optJSONObject(offset) ?: continue
            val bookId = book.nonNegativeLongOrNull("bookId")
                ?: if (usesRecentBooks) null else book.nonNegativeLongOrNull("cloudBookId")
            if (bookId == null || bookId <= 0L) continue
            if (goalSeconds != null) {
                refreshGoal()?.let { return readingOutcome(it) }
                state.put(AutoReadGoal.OBSERVED_SECONDS, observed)
                if (goalReached() && completedBooks == 0) return skipAtGoal()
                if (goalReached()) break
            }
            val duration = minOf(durationMinutes * 60, dailyLimitSeconds - usedToday - completedSeconds,
                goalSeconds?.minus(observed) ?: Int.MAX_VALUE)
            val beforeSubmit = clock()
            val wait = if (AutoReadTimeLock.recordDate(beforeSubmit) != today) {
                state.put("nextRunAtOverride", beforeSubmit + 60_000L)
                Outcome("paused", "已跨日期，自动阅读将按新一天的真实时间重新检查", state, notify = false, retry = false)
            } else AutoReadTimeLock.deferredOutcome(durationMinutes, state, beforeSubmit, dailyLimit)
            if (wait != null) {
                // A completed retry belongs to the confirmed book, even if the next one must wait.
                val progress = when {
                    completedBooks > 0 -> readingOutcome()
                    confirmedPreviousUpload -> Outcome("success", "阅微统计已确认上次上报", state)
                    else -> return wait
                }
                val reason = if (oncePerDay) "每天仅运行一批，下次从剩余图书继续" else wait.message
                return progress.copy(message = "${progress.message}。$reason", state = wait.state)
            }
            val payload = JSONObject().put("list", JSONArray().put(
                JSONObject()
                    .put("bookId", bookId)
                    .put("date", today)
                    .put("duration", duration)
                    .put("verify", ""),
            ))
            val remaining = JSONArray()
            for (index in offset + 1 until batchBooks.length()) remaining.put(batchBooks.get(index))
            val nextBatch = JSONObject(batch.toString()).put("remainingBooks", remaining)
            val nextRotation = rotation + offset + 1
            var submitted = state
            val result = runCatching { post(
                request.optString("timeEndpoint").ifBlank { "rest/reader/update-read-time-by-date" },
                payload,
                {
                    check(AutoReadTimeLock.recordDate(clock()) == today) { "已跨日，阅读时长需重新确认" }
                    val firstAttempt = oncePerDay && state.optString(HOST_READ_ATTEMPT_DATE) != today
                    if (firstAttempt || randomDuration || goalSeconds != null) {
                        val attempt = JSONObject(state.toString())
                        if (firstAttempt) attempt.put(HOST_READ_ATTEMPT_DATE, today)
                        if (goalSeconds != null) {
                            attempt.put("bookRotation", nextRotation)
                                .put(KEY_READ_PENDING_BATCH, JSONObject(nextBatch.toString())
                                    .put(AutoReadGoal.UNCONFIRMED_SECONDS, duration))
                        }
                        checkpoint(attempt)
                        submitted = attempt
                        if (firstAttempt) state.put(HOST_READ_ATTEMPT_DATE, today)
                    }
                }) }
                .getOrElse {
                    if (LocalTaskRequests.pausesAccount(it)) {
                        rejectedUpload()
                        return readingOutcome("阅微认证或限流 ${it.message}，阅读上报已暂停")
                            .copy(result = "paused", pauseAccount = true)
                    }
                    rethrowTaskStop(it)
                    return readingOutcome("上报阅读时长失败：${it.message}").copy(state = submitted)
                }
            val code = responseCode(result)
            if (code == null || code in 500..599 || (!result.isNull("data") && result.optJSONObject("data") == null)) {
                return readingOutcome("上报阅读时长结果待确认").copy(state = submitted)
            }
            operationError(result, code)?.let {
                if (MerchantDeparture.explicitRejection(result) == null) {
                    return readingOutcome("上报阅读时长结果待确认").copy(state = submitted)
                }
                rejectedUpload()
                return readingOutcome("上报阅读时长失败：$it")
            }
            completedBooks++
            completedSeconds += duration
            observed += duration
            val total = usedToday + completedSeconds
            recordSeconds(total)
            state.put("bookRotation", nextRotation)
            val finished = offset == batchBooks.length() - 1 || total >= dailyLimitSeconds || goalReached()
            if (finished) {
                clearBatch()
            } else {
                state.put(KEY_READ_PENDING_BATCH, nextBatch)
            }
            checkpoint(state)
            names += book.optString("name").ifBlank { book.optString("bookName").ifBlank { "图书 $bookId" } }
            if (finished) break
        }
        if (completedBooks == 0) return Outcome("failed", "没有找到可阅读的图书", state)
        clearBatch()
        return readingOutcome()
    }

    private fun currentTaoistBlessing(baseUrl: String, token: String, endpoint: String): JSONObject? {
        val response = postReaMicro(baseUrl, token, JSONObject(), endpoint)
        // 2.3.6 道观允许成功的 Envelope 省略 data，空签况也会省略 blessing。
        if (response.isNull("data") && response.opt("message") is String) response.put("data", JSONObject())
        val data = automationData(response)
        if (data.has("freePrayAvailable")) check(data.opt("freePrayAvailable") is Boolean) { "免费祈禳状态无效" }
        if (data.has("todayPrayCount")) {
            val count = (data.opt("todayPrayCount") as? Number)?.toString()?.toIntOrNull()
            check(count != null && count >= 0) { "今日祈禳次数无效" }
        }
        if (data.isNull("blessing")) return null
        val blessing = data.optJSONObject("blessing") ?: error("查询运签响应无效")
        val type = blessing.opt("blessingType") as? String
        check(!type.isNullOrBlank()) { "查询运签响应无效" }
        return blessing
    }

    private fun ensureTaoistBlessing(
        baseUrl: String,
        token: String,
        request: JSONObject,
        blessingType: String,
        acceptedTypes: Set<String>,
        departure: MerchantDeparture? = null,
        beforePrayer: () -> Unit = {},
    ): BlessingCheck = try {
        checkTaoistBlessing(baseUrl, token, request, blessingType, acceptedTypes, departure, beforePrayer)
    } catch (error: Exception) {
        rethrowTaskStop(error)
        skippedPrayer("查询或祈禳运签失败：${error.message}")
    }

    private fun checkTaoistBlessing(
        baseUrl: String,
        token: String,
        request: JSONObject,
        blessingType: String,
        acceptedTypes: Set<String>,
        departure: MerchantDeparture?,
        beforePrayer: () -> Unit,
    ): BlessingCheck {
        val type = blessingType.trim().uppercase()
        if (type.isBlank()) return BlessingCheck()
        if (type !in acceptedTypes) {
            return skippedPrayer("此任务不支持的运签配置：$type")
        }
        val endpoint = request.optString("blessingEndpoint").ifBlank { "rest/community/get-taoist-blessing" }
        val blessing = currentTaoistBlessing(baseUrl, token, endpoint)
        if (blessing != null) {
            val activeType = blessing.getString("blessingType").trim().uppercase()
            if (activeType !in acceptedTypes) {
                val purpose = when (activeType) {
                    BLESSING_LUCK -> "轶闻"
                    BLESSING_SAFETY, BLESSING_WEALTH -> "行商"
                    else -> "对应机缘"
                }
                return skippedPrayer("道观已有${blessingLabel(activeType)}，保留供${purpose}使用")
            }
            if (departure?.mustConfirmPrayer == true) departure.prayerReady()
            return BlessingCheck(blessingDetail(blessing, "沿用已有"), activeType = activeType)
        }
        departure?.prayerRejection?.let { return skippedPrayer(it) }
        if (departure?.mustConfirmPrayer == true) {
            return skippedPrayer("本趟已处理过运签，道观当前无签")
        }
        // 今日祈禳次数由轶闻和行商共用，同次请求的防重由各自任务记录负责。
        val pray = postReaMicro(
            baseUrl,
            token,
            JSONObject().put("blessingType", type),
            request.optString("prayEndpoint").ifBlank { "rest/community/pray-taoist-blessing" },
            beforeSend = {
                departure?.prayerPending()
                beforePrayer()
            },
        )
        operationError(pray)?.let {
            val reason = "祈禳${blessingLabel(type)}失败：$it"
            if (MerchantDeparture.explicitRejection(pray) != null) departure?.prayerRejected(reason)
            return skippedPrayer(reason)
        }
        val prayData = automationData(pray)
        if (prayData.opt("success") != true) return skippedPrayer("服务端未确认本次祈禳成功")
        val prayed = prayData.optJSONObject("blessing") ?: currentTaoistBlessing(baseUrl, token, endpoint)
        val actualType = (prayed?.opt("blessingType") as? String).orEmpty().trim().uppercase()
        if (actualType != type) {
            val reason = if (actualType.isBlank()) "服务端未返回生效运签" else "服务端返回${blessingLabel(actualType)}，与配置不符"
            return skippedPrayer("祈禳${blessingLabel(type)}失败：$reason")
        }
        departure?.prayerReady()
        return BlessingCheck(
            blessingDetail(prayed!!, "本次祈禳"),
            prayed = true,
            activeType = actualType,
        )
    }

    // Envelope.code is required. A valid empty data object and a missing receipt are different outcomes.
    private fun responseCode(body: JSONObject): Int? = (body.opt("code") as? Number)?.toString()?.toIntOrNull()

    private fun operationError(body: JSONObject, code: Int? = responseCode(body)): String? {
        if (code == null) return "响应状态码无效"
        if (code in LocalTaskRequests.pauseCodes) throw HttpResponseException(code, "")
        if (code != 0 && code != 200) {
            return body.optString("message").ifBlank { body.optString("msg") }.ifBlank { "业务码 $code" }
        }
        fun rejection(value: JSONObject): String? {
            if (!value.has("success") || value.opt("success") == true) return null
            return value.optString("message").ifBlank { value.optString("msg") }.ifBlank { "服务端未确认操作成功" }
        }
        return rejection(body) ?: body.optJSONObject("data")?.let(::rejection)
    }

    internal fun automationData(body: JSONObject): JSONObject {
        operationError(body)?.let { error(it) }
        return body.optJSONObject("data") ?: error("响应内容无效")
    }

    private fun rewardAlreadyClaimed(body: JSONObject, message: String) =
        MerchantDeparture.explicitRejection(body) != null &&
            listOf("已领取", "已经领取", "已领过", "already claimed", "already received").any { message.contains(it, ignoreCase = true) }

    private const val MERCHANT_HISTORY_PAGE_SIZE = 20

    private fun merchantHistoryPage(baseUrl: String, token: String, page: Int): JSONObject =
        automationData(postReaMicro(baseUrl, token, JSONObject().put("page", page).put("size", MERCHANT_HISTORY_PAGE_SIZE),
            "rest/community/get-traveling-merchant-history"))

    // A malformed history page must never be mistaken for evidence that a departure failed.
    private fun recentMerchantTrips(page: JSONObject, transports: JSONArray?, settledId: Long): List<MerchantTrip> {
        val error = "行商历史响应无效，行程待确认"
        // 宿主会同时省略默认的 items=[] 和 total=0。仅首次行商可据此确认空历史。
        if (page.length() == 0 && settledId == 0L) return emptyList()
        val total = if (page.has("total")) checkNotNull(page.nonNegativeLongOrNull("total")) { error } else null
        if (!page.has("items") && total == 0L) return emptyList()
        val items = checkNotNull(page.optJSONArray("items")) { error }
        if (total != null) {
            check(total >= items.length() && (total == 0L || items.length() > 0)) { error }
        }
        return (0 until items.length()).map { index ->
            val item = checkNotNull(items.optJSONObject(index)) { error }
            val trip = parseMerchantTrip(JSONObject().put("trip", item), transports)
            check(trip.tripId > 0L && trip.startTimeMs > 0L &&
                (trip.status.equals("SETTLED", true) || trip.status.equals("TRAVELING", true))) {
                "行商历史记录无效，行程待确认"
            }
            trip
        }
    }

    private fun merchantHistory(fetchPage: (Int) -> JSONObject): Sequence<JSONObject> = sequence {
        val seen = mutableSetOf<String>()
        var page = 1
        while (true) {
            val history = fetchPage(page)
            val items = history.optJSONArray("items") ?: break
            val trips = (0 until items.length()).mapNotNull(items::optJSONObject)
                .filter { seen.add(it.optString("id").ifBlank { it.toString() }) }
            if (trips.isEmpty()) break
            yieldAll(trips.filter { it.optString("status").trim().equals("SETTLED", ignoreCase = true) }
                .sortedByDescending { epochMillis(it.optLong("startTime")) })
            val total = history.optLong("total", -1L)
            val hasMore = if (total >= 0L) seen.size < total else items.length() >= MERCHANT_HISTORY_PAGE_SIZE
            if (!hasMore) break
            page++
        }
    }

    private fun rethrowTaskStop(error: Throwable) {
        com.reamicro.fix.reload.TaskCancellation.rethrowIfCancelled(error)
        if (LocalTaskRequests.pausesAccount(error) || error is MerchantDeparture.CheckpointFailure) throw error
    }

    private fun skippedPrayer(reason: String) = BlessingCheck(skippedReason = reason)

    private fun blessingSkipNote(check: BlessingCheck) = "${check.skippedReason}，本次跳过祈禳，继续任务"

    private fun blessingDetail(blessing: JSONObject, source: String): JSONObject {
        val type = blessing.optString("blessingType")
        return JSONObject()
            .put("运签", "$source · ${blessingLabel(type)} ${blessing.optString("name")}".trim())
            .put("效果", blessing.optString("description"))
    }

    private data class BlessingCheck(
        val detail: JSONObject = JSONObject(),
        val prayed: Boolean = false,
        val activeType: String = "",
        val skippedReason: String = "",
    )

    private fun blessingNote(check: BlessingCheck): String = when {
        check.skippedReason.isNotBlank() -> " · ${blessingSkipNote(check)}"
        check.prayed -> " · 已祈禳：${blessingLabel(check.activeType)}"
        check.activeType.isNotBlank() -> " · 沿用祈禳：${blessingLabel(check.activeType)}"
        else -> ""
    }

    internal fun blessingLabel(type: String): String = when (type.trim().uppercase()) {

        "" -> "不祈禳"
        BLESSING_LUCK -> "求运"
        BLESSING_SAFETY -> "求安"
        BLESSING_WEALTH -> "求财"
        else -> "运签"
    }

    private fun runPawn(task: JSONObject, request: JSONObject, credential: JSONObject,
        checkpoint: (JSONObject) -> Unit, clock: () -> Long): Outcome {
        val baseUrl = credential.optString("baseUrl").ifBlank { return Outcome("failed", "阅微服务器地址为空") }
        val token = credential.optString("token").ifBlank { return Outcome("paused", "阅微登录凭据无效") }
        val startedAt = clock()
        val today = AutoReadTimeLock.recordDate(startedAt)
        val info = postReaMicro(
            baseUrl,
            token,
            JSONObject(),
            request.optString("pawnCountEndpoint").ifBlank { "rest/community/get-pawn-count" },
        )
        operationError(info)?.let { return Outcome("failed", "获取期物典当信息失败：$it") }
        val data = info.optJSONObject("data") ?: info
        fun count(key: String) = data.opt(key)?.toString()?.toIntOrNull()?.takeIf { it >= 0 }
        val remaining = count("remaining")
        val maxPerDay = count("maxPerDay")
        val usedToday = count("usedToday")
        if (remaining == null || maxPerDay == null || usedToday == null || remaining != maxPerDay - usedToday) {
            return Outcome("failed", "今日典当次数响应无效")
        }
        val propId = data.opt("specialPropId")?.toString().orEmpty().trim()
        val propName = data.optString("specialPropName").ifBlank { "期物" }

        var catalog = mergePawnPropCatalog(
            pawnPropCatalog(task),
            listOf(PawnPropChoice(propId, data.optString("specialPropName").trim(), data.optString("specialPropQuality"))),
        )
        if (remaining == 0) {
            return Outcome("success", "今日可典当次数已用完（$usedToday/$maxPerDay）",
                pawnCatalogState(catalog).put(LocalTaskRequests.PAWN_EXHAUSTED_DATE, today))
        }
        if (propId.isBlank() || propId == "0") return Outcome("failed", "今日期物标识无效")
        val forbidden = forbiddenPawnPropIds(request)
        fun protectedItem(message: String) = Outcome("success", message,
            pawnCatalogState(catalog).put(LocalTaskRequests.HOST_CHECK_AT, nextDailyRunAt("00:00", startedAt)))
        if (propId in forbidden) {
            val hint = PROHIBITED_PAWN_PROP_HINTS[propId]
            val why = if (hint.isNullOrBlank()) "在禁当清单里" else "是$hint"
            return protectedItem("今日期物「$propName」$why，跳过典当")
        }
        if ("name:$propName" in forbidden) {
            val hint = PROHIBITED_PAWN_PROP_HINTS["name:$propName"]
            return protectedItem("今日期物「$propName」是$hint，跳过典当")
        }

        if (data.optString("specialPropQuality").trim().equals("RED", ignoreCase = true)) {
            return protectedItem("今日期物「$propName」是红色品质，不自动典当")
        }
        val materials = postReaMicro(
            baseUrl,
            token,
            JSONObject(),
            request.optString("materialsEndpoint").ifBlank { "rest/community/get-user-materials" },
        )
        operationError(materials)?.let { return Outcome("failed", "读取背包失败：$it", pawnCatalogState(catalog)) }
        val list = materials.optJSONObject("data")?.optJSONArray("materials")
            ?: materials.optJSONArray("materials")
            ?: JSONArray()

        catalog = mergePawnPropCatalog(catalog, bagPawnPropChoices(list))
        var target: JSONObject? = null
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            if (item.opt("propId")?.toString()?.trim() == propId) {
                target = item
                break
            }
        }
        if (target == null) {
            return Outcome("success", "背包里没有期物「$propName」，跳过典当", pawnCatalogState(catalog))
        }
        val quantity = target.optInt("quantity", 0).coerceAtLeast(0)
        if (quantity <= 0) {
            return Outcome("success", "期物「$propName」持有数量为 0，跳过典当", pawnCatalogState(catalog))
        }
        val userPropId = target.opt("userPropId")?.toString()?.trim().orEmpty()
            .takeIf { it.isNotBlank() }
            ?: return Outcome("failed", "期物「$propName」缺少 userPropId，无法典当", pawnCatalogState(catalog))
        var successCount = 0
        var coin = 0L
        var failure: String? = null
        var pauseAccount = false
        val state = JSONObject().put("lastPawnDate", today).put("pawnUsedToday", usedToday).put("pawnLastCoin", 0L)
            .put(KEY_PAWN_PROP_CATALOG, catalog)
        while (successCount < minOf(remaining, quantity)) {
            val pawn = try {
                postReaMicro(
                    baseUrl,
                    token,
                    JSONObject().put("userPropId", userPropId.toLongOrNull() ?: userPropId),
                    request.optString("pawnEndpoint").ifBlank { "rest/community/pawn" },
                    beforeSend = { check(AutoReadTimeLock.recordDate(clock()) == today) { "已跨日，需重新查询期物" } },
                )
            } catch (error: Exception) {
                com.reamicro.fix.reload.TaskCancellation.rethrowIfCancelled(error)
                pauseAccount = LocalTaskRequests.pausesAccount(error)
                failure = error.message ?: "典当请求失败"
                break
            }
            val error = operationError(pawn)
            if (error != null) {
                failure = error
                break
            }
            val receipt = pawn.optJSONObject("data") ?: pawn
            val confirmedCoin = receipt.opt("coin")?.toString()?.toLongOrNull()
            if (receipt.opt("success") != true || confirmedCoin == null || confirmedCoin < 0L) {
                failure = "典当回执未确认成功与金额，已停止本轮"
                break
            }
            coin += confirmedCoin
            successCount++
            state.put("pawnUsedToday", usedToday + successCount).put("pawnLastCoin", coin)
            if (successCount == remaining) state.put(LocalTaskRequests.PAWN_EXHAUSTED_DATE, today)
            checkpoint(state)
        }
        val result = when {
            pauseAccount -> "paused"
            failure != null -> "failed"
            else -> "success"
        }
        if (successCount == 0) {
            return Outcome(result, "典当失败：${failure ?: "未知原因"}", state, pauseAccount = pauseAccount)
        }
        val tail = if (failure != null) "（第 ${successCount + 1} 次中断：$failure）" else ""
        val detail = JSONObject()
            .put("期物", propName)
            .put("典当数量", "$successCount 件")
            .put("获得铜钱", "$coin 文")
            .put("今日次数", "${usedToday + successCount}/$maxPerDay")
        return Outcome(result, "典当「$propName」$successCount 件，获得铜钱 $coin 文$tail", state,
            detail = detail, pauseAccount = pauseAccount)
    }

    internal fun postReaMicro(
        baseUrl: String, token: String, body: JSONObject, endpoint: String, beforeSend: () -> Unit = {},
    ): JSONObject {
        val network = LocalTaskRequests.awaitTurn(beforeSend)
        val url = baseUrl.trimEnd('/') + "/" + endpoint.trimStart('/')
        val started = System.nanoTime()
        val raw = try {
            HttpClient.postBytes(
                url,
                body.toString().toByteArray(Charsets.UTF_8),
                "application/json",
                mapOf("Authorization" to "Bearer $token", "platform" to "android", "Accept" to "application/json"),
                45_000,
                45_000,
                network = network,
            )
        } catch (error: Exception) {
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            val failure = if (endpoint == MERCHANT_QUERY_ENDPOINT && network != null && error is IOException) {
                RootDirectNetwork.merchantQueryFailure(network, error)
            } else error
            runCatching {
                RootTaskLog.requestFailure(url, error, elapsedMs, network?.networkHandle)
            }
            throw failure
        }
        val response = JSONObject(raw)
        val code = response.opt("code")?.toString()?.toIntOrNull()
        if (code != null && code in LocalTaskRequests.pauseCodes) throw HttpResponseException(code, "")
        return response
    }

    internal fun parseMerchantTrip(body: JSONObject, fallbackTransports: JSONArray? = null): MerchantTrip {
        val data = body.optJSONObject("data") ?: body
        val trip = data.optJSONObject("activeTrip") ?: data.optJSONObject("trip") ?: return MerchantTrip(hasTrip = false)
        val catalog = data.optJSONArray("transports") ?: fallbackTransports
        val reportedTransport = MerchantTransport.reportedId(trip)
        val endTimeRaw = trip.optLong("endTime", 0L)
        val endTimeMs = if (endTimeRaw in 1 until 100_000_000_000L) endTimeRaw * 1_000L else endTimeRaw
        val startTimeRaw = trip.optLong("startTime", 0L)
        val startTimeMs = if (startTimeRaw in 1 until 100_000_000_000L) startTimeRaw * 1_000L else startTimeRaw
        return MerchantTrip(
            hasTrip = true,
            tripId = trip.opt("id")?.toString()?.toLongOrNull() ?: 0L,
            status = trip.optString("status").trim(),
            startTimeMs = startTimeMs,
            endTimeMs = endTimeMs,
            settlementAmount = trip.optLong("settlementAmount", 0L),
            principal = trip.opt("principal")?.toString()?.trim()?.toLongOrNull() ?: 0L,
            eventTitle = (trip.opt("eventTitle") as? String).orEmpty(),
            eventContent = (trip.opt("eventContent") as? String).orEmpty().ifBlank { trip.optString("content") },

            cityCode = (trip.opt("cityCode") as? String).orEmpty().trim(),
            transportId = reportedTransport ?: 0L,

            cityName = lookupName(data.optJSONArray("cities"), "code", trip.optString("cityCode"), "name"),
            transportLabel = transportLabel(reportedTransport ?: 0L, catalog),
            transport = MerchantTransport.match(reportedTransport ?: 0L, catalog),
            reportedTransportId = reportedTransport,
            rewardData = trip,
            rewards = merchantRewardLabels(trip, catalog),
            blessingName = trip.optString("blessingName"),
            blessingEffectType = trip.optString("blessingEffectType"),
            blessingEffectValue = trip.optString("blessingEffectValue"),
        )
    }

    internal fun merchantAction(
        hasTrip: Boolean,
        phase: MerchantPhase,
        tripId: Long,
        lastNotifiedTripId: Long,
        settledTripId: Long,
        autoComplete: Boolean,
    ): MerchantAction = MerchantAction(
        notify = hasTrip && phase == MerchantPhase.SETTLED &&
            tripId > 0L && tripId != lastNotifiedTripId,
        settle = autoComplete && hasTrip && phase == MerchantPhase.SETTLED &&
            tripId > 0L && tripId != settledTripId,
    )

    internal data class MerchantAction(val notify: Boolean, val settle: Boolean)

    internal fun merchantPhase(trip: MerchantTrip, now: Long): MerchantPhase = when {
        !trip.hasTrip -> MerchantPhase.SETTLED
        trip.status.equals("SETTLED", ignoreCase = true) -> MerchantPhase.SETTLED
        trip.endTimeMs <= 0L -> MerchantPhase.IN_TRANSIT
        now < trip.endTimeMs -> MerchantPhase.IN_TRANSIT
        else -> MerchantPhase.ARRIVED
    }

    internal fun merchantProfitText(eventTitle: String, settlementAmount: Long, principal: Long): String {
        val title = eventTitle.ifBlank { "行商" }
        return "$title · ${merchantDeltaText(settlementAmount - principal)}"
    }

    private fun merchantDeltaText(delta: Long): String = if (delta >= 0L) "收益 +$delta" else "亏损 $delta"

    internal fun merchantSettlementText(trip: MerchantTrip): String {
        if (trip.rewards.isEmpty()) return merchantProfitText(trip.eventTitle, trip.settlementAmount, trip.principal)
        val event = trip.eventTitle.ifBlank { "行商" }
        val heading = event.takeUnless { it.startsWith("【获得") && trip.rewards.any { reward -> reward.startsWith("【获得") } }
        val profit = if (trip.settlementAmount != trip.principal) {
            merchantDeltaText(trip.settlementAmount - trip.principal)
        } else null
        return (listOfNotNull(heading, profit) + trip.rewards).joinToString(" · ")
    }

    private fun merchantRewardLabels(trip: JSONObject?, catalog: JSONArray?, receipt: JSONObject? = null): List<String> = buildList {
        val vehicle = receipt?.optJSONObject("acquiredTransport")
        val rewardId = vehicle?.optLong("id")?.takeIf { it > 0L } ?: trip?.optLong("rewardTransportId") ?: 0L
        if (vehicle != null || rewardId > 0L) {
            val entry = catalog?.let { list ->
                (0 until list.length()).asSequence().mapNotNull(list::optJSONObject)
                    .firstOrNull { rewardId > 0L && it.optLong("id") == rewardId }
            }
            val type = MerchantTransport.from(vehicle?.optString("transportType")).takeUnless { it == MerchantTransport.NONE }
                ?: MerchantTransport.from(entry?.optString("transportType"))
            val label = when (type) {
                MerchantTransport.HORSE -> "马"
                MerchantTransport.SHIP -> "船"
                MerchantTransport.NONE -> merchantPrizeTag.find(trip?.optString("eventTitle").orEmpty())
                    ?.groupValues?.get(1)?.takeIf { it == "马" || it == "船" } ?: "奖励"
            }
            val name = (vehicle?.opt("name") as? String)?.takeIf { it.isNotBlank() } ?: entry?.opt("name") as? String
            val eventName = trip?.optString("eventTitle")?.substringAfter("【获得$label】", "").orEmpty()
            add("【获得$label】" + name.orEmpty().ifBlank { eventName })
        }
        val treasure = receipt?.optJSONObject("acquiredTreasure") ?: trip?.optJSONObject("rewardTreasure")
        val treasureName = treasure?.opt("name") as? String
        if (!treasureName.isNullOrBlank()) add("【获得宝物】$treasureName")
        val material = receipt?.optJSONObject("acquiredMaterial") ?: trip?.optJSONObject("rewardMaterial")
        val materialName = material?.opt("name") as? String
        val count = material?.optLong("quantity") ?: 0L
        if (!materialName.isNullOrBlank() && count > 0L) add("$materialName×$count")
    }

    private fun formatMerchantEpoch(epochMs: Long): String =
        if (epochMs <= 0L) "未知" else MERCHANT_TIME_FORMAT.format(java.util.Date(epochMs))

    internal enum class MerchantPhase { IN_TRANSIT, ARRIVED, SETTLED }

    private fun lookupName(array: JSONArray?, matchKey: String, value: String, nameKey: String): String {
        if (array == null || value.isBlank()) return value
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            if (item.optString(matchKey) == value) return item.optString(nameKey).ifBlank { value }
        }
        return value
    }

    private fun transportLabel(transportId: Long, transports: JSONArray?): String {
        if (transports == null || transportId <= 0L) return ""
        for (index in 0 until transports.length()) {
            val item = transports.optJSONObject(index) ?: continue
            if (item.optLong("id", 0L) != transportId) continue
            val name = item.optString("name").ifBlank { "车马 $transportId" }
            val speed = item.optLong("speedPercent", 0L)
            val trait = item.optString("traitName")
            return listOfNotNull(
                name,
                speed.takeIf { it != 0L }?.let { "速度 ${if (it > 0) "+" else ""}$it%" },
                trait.takeIf { it.isNotBlank() },
                "剩余 ${item.optLong("rentalUses").coerceAtLeast(0L)} 次".takeIf { item.optString("traitCode") == "RENTAL" },
            ).joinToString(" · ")
        }
        return "车马 $transportId"
    }

    internal fun blessingEffectText(effectType: String, effectValue: String): String = when (effectType.trim().uppercase()) {

        "MERCHANT_DISASTER_REDUCTION" -> "行商灾害概率降低 $effectValue%"
        "MERCHANT_PROFIT_BONUS" -> "商事盈利收益率提升 $effectValue%"
        "MERCHANT_LOSS_REDUCTION" -> "商事亏损降低 $effectValue%"
        "MERCHANT_DURATION_REDUCTION" -> "行商耗时缩短 $effectValue%"
        "MERCHANT_ENCOUNTER_BONUS" -> "行商奇遇概率提升 $effectValue%"

        "LORE_THRESHOLD_BONUS" -> "下一次每日轶闻：绿色及以上概率提升 $effectValue 个百分点"
        "" -> ""
        else -> "$effectType +$effectValue"
    }

    internal data class MerchantTrip(
        val hasTrip: Boolean,
        val tripId: Long = 0L,
        val status: String = "",
        val startTimeMs: Long = 0L,
        val endTimeMs: Long = 0L,
        val settlementAmount: Long = 0L,
        val principal: Long = 0L,
        val eventTitle: String = "",
        val eventContent: String = "",
        val cityCode: String = "",
        val cityName: String = "",
        val transportId: Long = 0L,

        val transportLabel: String = "",
        val transport: MerchantTransport = MerchantTransport.NONE,
        val reportedTransportId: Long? = null,
        val rewardData: JSONObject? = null,
        val rewards: List<String> = emptyList(),
        val blessingName: String = "",
        val blessingEffectType: String = "",
        val blessingEffectValue: String = "",
    ) {
        fun config(): MerchantConfig? = MerchantConfig(cityCode, reportedTransportId ?: -1L, principal)
            .takeIf { it.isComplete }
    }

    internal data class Outcome(
        val result: String,
        val message: String,
        val state: JSONObject = JSONObject(),
        val notify: Boolean = true,

        val detail: JSONObject = JSONObject(),
        val pauseAccount: Boolean = false,
        val retry: Boolean = result != "success",
    )

    internal const val REAMICRO_BASE_URL = "https://api.reamicro.zhendong.ltd/"

    internal const val BLESSING_LUCK = "LUCK"
    internal const val BLESSING_SAFETY = "SAFETY"
    internal const val BLESSING_WEALTH = "WEALTH"
    internal const val KEY_LORE_PRAYER_ATTEMPT_DATE = "lorePrayerAttemptDate"
    internal const val KEY_WISH_PENDING_DATE = "wishPendingDate"

    internal val PROHIBITED_PAWN_PROP_HINTS = mapOf(
        // TempleWay.materials: LUCK 1/15/3, SAFETY 12/14/4, WEALTH 12/10/2.
        "1" to "祈禳消耗物品",
        "2" to "祈禳消耗物品",
        "3" to "祈禳消耗物品",
        "4" to "祈禳消耗物品",
        "10" to "祈禳消耗物品",
        "11" to "传承消耗物品（清酒）",
        "12" to "祈禳消耗物品（剡藤）",
        "13" to "传承消耗物品（檀香）",
        "14" to "祈禳消耗物品（青瓷）",
        "15" to "祈禳消耗物品（徽墨）",
        "16" to "备选消耗物品（端砚）",
        "17" to "夺宝消耗物品（琬琰）",
        "18" to "传承消耗物品（欹器）",
        "name:青圭" to "招募消耗物品（青圭）",
    )

    private val PROHIBITED_PAWN_PROP_QUALITIES = mapOf(

        "17" to "RED",
        "18" to "RED",
        "name:青圭" to "RED",
    )

    internal const val KEY_PAWN_PROP_CATALOG = "pawnPropCatalog"

    internal data class PawnPropChoice(
        val propId: String,
        val name: String,
        val quality: String,
        val hint: String = "",
    ) {

        val label: String get() = if (hint.isBlank()) name else "$name（$hint）"
    }

    internal fun pawnPropCatalog(state: JSONObject): JSONObject =
        state.optJSONObject(KEY_PAWN_PROP_CATALOG) ?: JSONObject()

    internal fun mergePawnPropCatalog(catalog: JSONObject, seen: List<PawnPropChoice>): JSONObject {
        val merged = JSONObject(catalog.toString())
        for (choice in seen) {
            val propId = choice.propId.trim()
            val name = choice.name.trim()

            if (propId.isEmpty() || propId == "0" || name.isEmpty()) continue
            val previous = merged.optJSONObject(propId)
            merged.put(
                propId,
                JSONObject()
                    .put("name", name)
                    .put("quality", choice.quality.trim().ifBlank { previous?.optString("quality").orEmpty() }),
            )
        }
        return merged
    }

    internal fun bagPawnPropChoices(materials: JSONArray): List<PawnPropChoice> =
        (0 until materials.length()).mapNotNull { index ->
            val item = materials.optJSONObject(index) ?: return@mapNotNull null
            PawnPropChoice(
                propId = item.opt("propId")?.toString().orEmpty().trim(),
                name = item.optString("name").ifBlank { item.optString("propName") }.trim(),
                quality = item.optString("quality").ifBlank { item.optString("propQuality") }.trim(),
            )
        }

    internal fun pawnPropChoices(state: JSONObject): List<PawnPropChoice> {
        val catalog = pawnPropCatalog(state)
        val nameKeyedDefaults = PROHIBITED_PAWN_PROP_HINTS.keys
            .filter { it.startsWith("name:") }
            .map { it.removePrefix("name:") }
            .toSet()
        val entries = LinkedHashMap<String, PawnPropChoice>()
        for ((key, hint) in PROHIBITED_PAWN_PROP_HINTS) {

            entries[key] = PawnPropChoice(
                propId = key,
                name = hint.substringAfter('（', "期物 #$key").substringBefore('）'),
                quality = PROHIBITED_PAWN_PROP_QUALITIES[key].orEmpty(),
                hint = hint.substringBefore('（'),
            )
        }
        catalog.keys().forEach { propId ->
            val item = catalog.optJSONObject(propId) ?: return@forEach
            val name = item.optString("name").trim()
            if (name.isEmpty() || name in nameKeyedDefaults) return@forEach
            entries[propId] = PawnPropChoice(
                propId = propId,
                name = name,
                quality = item.optString("quality").trim(),
                hint = PROHIBITED_PAWN_PROP_HINTS[propId]?.substringBefore('（').orEmpty(),
            )
        }
        return entries.values.sortedWith(
            compareByDescending<PawnPropChoice> { cloudTaskQualityPriority(it.quality) }
                .thenBy { it.name }
                .thenBy { it.propId.toLongOrNull() ?: Long.MAX_VALUE },
        )
    }

    private fun pawnCatalogState(catalog: JSONObject): JSONObject =
        JSONObject().put(KEY_PAWN_PROP_CATALOG, catalog)

    internal data class PawnCatalogFetch(val catalog: JSONObject, val error: String?)

    internal fun fetchPawnPropCatalog(
        token: String,
        baseUrl: String = REAMICRO_BASE_URL,
        request: JSONObject = JSONObject(),
        known: JSONObject = JSONObject(),
    ): PawnCatalogFetch {
        if (token.isBlank()) throw IllegalStateException("阅微登录凭据无效")
        val errors = mutableListOf<String>()
        var catalog = known
        runCatching {
            val info = postReaMicro(
                baseUrl,
                token,
                JSONObject(),
                request.optString("pawnCountEndpoint").ifBlank { "rest/community/get-pawn-count" },
            )
            operationError(info)?.let { throw IllegalStateException(it) }
            val data = info.optJSONObject("data") ?: info
            catalog = mergePawnPropCatalog(
                catalog,
                listOf(
                    PawnPropChoice(
                        propId = data.opt("specialPropId")?.toString().orEmpty().trim(),

                        name = data.optString("specialPropName").trim(),
                        quality = data.optString("specialPropQuality").trim(),
                    ),
                ),
            )
        }.onFailure {
            rethrowTaskStop(it)
            errors += "当日期物：${it.message ?: "读取失败"}"
        }
        runCatching {
            val materials = postReaMicro(
                baseUrl,
                token,
                JSONObject(),
                request.optString("materialsEndpoint").ifBlank { "rest/community/get-user-materials" },
            )
            operationError(materials)?.let { throw IllegalStateException(it) }
            val list = materials.optJSONObject("data")?.optJSONArray("materials")
                ?: materials.optJSONArray("materials")
                ?: JSONArray()
            catalog = mergePawnPropCatalog(catalog, bagPawnPropChoices(list))
        }.onFailure {
            rethrowTaskStop(it)
            errors += "背包：${it.message ?: "读取失败"}"
        }
        return PawnCatalogFetch(catalog, errors.takeIf { it.isNotEmpty() }?.joinToString("；"))
    }

    internal data class MerchantCityOption(
        val code: String,
        val label: String,

        val requiredTransportType: String,

        val routeType: String,

        val baseDurationMinutes: Long,
    )

    internal fun hostExpectedTransportType(routeType: String): String =
        if (routeType.trim().equals("LAND", ignoreCase = true)) "HORSE" else "SHIP"

    internal fun merchantCityAccepts(
        city: MerchantCityOption,
        transport: MerchantTransportOption?,
    ): Boolean {
        val requiresTransport = city.requiredTransportType.isNotBlank()
        if (transport == null) return !requiresTransport
        return transport.transportType == hostExpectedTransportType(city.routeType)
    }

    internal data class MerchantTransportOption(
        val id: String,
        val label: String,
        val owned: Boolean,
        val transportType: String,
        val carryingCapacity: Long,
        val speedPercent: Long,
        val rentalUses: Long? = null,
    ) {
        val available: Boolean get() = owned && rentalUses != 0L
        fun rentalNote(): String = rentalUses?.let { "，租借「$label」剩余 $it 次" }.orEmpty()
    }

    internal fun selectableMerchantTransports(
        transports: List<MerchantTransportOption>,
    ): List<MerchantTransportOption> = transports.filter { it.available }

    internal fun merchantTransportChoices(
        transports: List<MerchantTransportOption>,
        selectedCity: MerchantCityOption?,
    ): List<MerchantTransportOption> =
        selectableMerchantTransports(transports).sortedByDescending { transport ->
            selectedCity != null && merchantCityAccepts(selectedCity, transport)
        }

    internal data class MerchantOptionsFetch(
        val cities: List<MerchantCityOption>,
        val transports: List<MerchantTransportOption>,
        val activeCityCode: String,
        val activeTransportId: Long,

        val noTransportCapacity: Long,
        val error: String?,
    ) {
        fun transport(id: Long): MerchantTransportOption? = transports.firstOrNull { it.id == id.toString() }

        fun updated(data: JSONObject): MerchantOptionsFetch {
            if (!data.has("cities") && !data.has("transports") && !data.has("noTransportCapacity")) return this
            val fresh = merchantOptions(data)
            return copy(
                cities = if (data.optJSONArray("cities") != null) fresh.cities else cities,
                transports = if (data.optJSONArray("transports") != null) fresh.transports else transports,
                noTransportCapacity = data.optLong("noTransportCapacity", noTransportCapacity),
            )
        }

        fun capacityFor(id: Long): Long = if (id == 0L) noTransportCapacity
            else transport(id)?.takeIf { it.available }?.carryingCapacity ?: 0L

        fun departureError(config: MerchantConfig): String? {
            val city = cities.firstOrNull { it.code == config.cityCode }
            val vehicle = transport(config.transportId)
            return when {
                !config.isComplete -> merchantStartHint(config)
                city == null || city.routeType.isBlank() -> "未查到城池路线，请刷新城池"
                config.transportId > 0L && vehicle?.available != true -> "所选车马不可用，请刷新车马"
                !merchantCityAccepts(city, vehicle) -> "所选车马与路线不匹配"
                config.principal < MerchantTransport.MIN_PRINCIPAL -> "本金或运力不足 10 铜"
                config.principal > (vehicle?.carryingCapacity ?: noTransportCapacity) -> "本金超过当前运力"
                else -> null
            }
        }

        fun restoreMessage(config: MerchantConfig, nextTrip: Boolean = false): String {
            val vehicle = transport(config.transportId)?.label ?: "徒步"
            val city = cities.firstOrNull { it.code == config.cityCode }?.label ?: config.cityCode
            val action = if (nextTrip) "下一趟改用" else "改用"
            return "租借次数已耗尽，$action$vehicle，城池 $city，本金 ${config.principal} 铜"
        }
    }

    internal fun fetchMerchantOptions(
        token: String,
        baseUrl: String = REAMICRO_BASE_URL,
    ): MerchantOptionsFetch {
        if (token.isBlank()) throw IllegalStateException("阅微登录凭据无效")
        val info = postReaMicro(baseUrl, token, JSONObject(), MERCHANT_QUERY_ENDPOINT)
        operationError(info)?.let { throw IllegalStateException(it) }
        return merchantOptions(info.optJSONObject("data") ?: info)
    }

    internal fun merchantOptions(data: JSONObject): MerchantOptionsFetch {
        val cities = data.optJSONArray("cities") ?: JSONArray()
        val transports = data.optJSONArray("transports") ?: JSONArray()
        val trip = data.optJSONObject("activeTrip")
        return MerchantOptionsFetch(
            cities = (0 until cities.length()).mapNotNull { index ->
                cities.optJSONObject(index)?.let { city ->
                    val code = city.optString("code").trim()

                    MerchantCityOption(
                        code = code,
                        label = city.optString("name").trim().ifBlank { code },
                        requiredTransportType = (city.opt("requiredTransportType") as? String).orEmpty().trim().uppercase(),
                        routeType = (city.opt("routeType") as? String).orEmpty().trim().uppercase(),
                        baseDurationMinutes = city.optLong("baseDurationMinutes", 0L),
                    )
                }
            },
            transports = (0 until transports.length()).mapNotNull { index ->
                transports.optJSONObject(index)?.let { transport ->
                    val id = transport.opt("id")?.toString()?.toLongOrNull()?.takeIf { it > 0L }?.toString()
                        ?: return@mapNotNull null
                    MerchantTransportOption(
                        id = id,
                        label = transport.optString("name").trim().ifBlank { id },
                        owned = transport.opt("owned") == true,
                        transportType = transport.optString("transportType").trim().uppercase(),
                        carryingCapacity = transport.optLong("carryingCapacity", 0L),
                        speedPercent = transport.optLong("speedPercent", 0L),
                        rentalUses = if (transport.optString("traitCode").trim().equals("RENTAL", ignoreCase = true)) {
                            transport.opt("rentalUses")?.toString()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                        } else null,
                    )
                }
            },
            activeCityCode = trip?.optString("cityCode").orEmpty().trim(),
            activeTransportId = trip?.optLong("transportId", 0L) ?: 0L,
            noTransportCapacity = data.optLong("noTransportCapacity", MerchantTransport.DEFAULT_CAPACITY),
            error = null,
        )
    }

    private fun forbiddenPawnPropIds(request: JSONObject): Set<String> =
        request.optJSONArray("forbiddenPawnPropIds")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).trim().takeIf { it.isNotEmpty() }
            }.toSet()
        } ?: PROHIBITED_PAWN_PROP_HINTS.keys

    internal fun parseForbiddenPawnPropIds(text: String): Set<String> =
        text.split(',').map(String::trim).filter(String::isNotEmpty).toSet()

    private const val TRAVELING_MERCHANT_POLL_MS = 4L * 3_600_000L
    private const val MERCHANT_QUERY_ENDPOINT = "rest/community/get-traveling-merchant"
    private const val TRAVELING_MERCHANT_ARRIVE_GRACE_MS = 60_000L
    internal const val TASK_RETRY_INTERVAL_MS = 5 * 60_000L
    internal const val KEY_READ_PENDING_BATCH = "readPendingBatch"

    private const val CLAIM_RETRY_INTERVAL_MS = 3_600_000L

    internal const val KEY_MERCHANT_NOTIFIED_TRIP = "merchantLastNotifiedTripId"
    internal const val KEY_MERCHANT_DEPARTURE = "merchantDeparture"

    internal const val KEY_REWARD_ITEMS = "奖励物品"

    private val MERCHANT_TIME_FORMAT = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
}
