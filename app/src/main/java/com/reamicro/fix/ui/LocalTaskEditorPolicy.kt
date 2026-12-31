package com.reamicro.fix.ui

import com.reamicro.fix.cloud.local.*
import com.reamicro.fix.hook.CloudAutomationTaskSpec
import java.util.Locale
import org.json.JSONArray

/** A truncated draft must never turn a confirmed selection into "follow recent". */
internal fun savedBookDraft(raw: String): List<LocalTaskBook>? {
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return null
    val books = array.taskBooks()
    return books.takeIf { it.size == array.length() && it.choiceIds().size == it.size }
}

/** Only activity state saved by the old text editor uses this format. */
internal fun legacyBookDraft(raw: String): List<LocalTaskBook>? = buildList {
    for (line in raw.lineSequence()) {
        if (line.isBlank()) continue
        val id = line.substringBefore('|').trim().toLongOrNull()?.takeIf { it > 0L } ?: return null
        add(LocalTaskBook(id, line.substringAfter('|', "").trim()))
    }
}

/** Only an explicit transport change resets a manually adjusted amount. */
internal fun selectMerchantTransport(
    fields: MutableMap<String, String>,
    options: CloudTaskLocalRunner.MerchantOptionsFetch,
    id: Long,
) {
    if (id == (fields["merchantTransportId"]?.toLongOrNull() ?: 0L)) return
    val vehicle = options.transport(id)
    if (id != 0L && vehicle?.available != true) return
    fields["merchantTransportId"] = id.toString()
    val capacity = options.capacityFor(id)
    if (capacity > 0L) fields["merchantPrincipal"] = capacity.toString()
    val city = options.cities.firstOrNull { it.code == fields["merchantCityCode"] }
    if (city != null && !CloudTaskLocalRunner.merchantCityAccepts(city, vehicle)) {
        fields["merchantCityCode"] = ""
    }
}

internal fun applyModuleTaskEdits(
    task: LocalTask,
    spec: CloudAutomationTaskSpec?,
    fields: Map<String, () -> String>,
    merchantOptions: List<CloudTaskLocalRunner.MerchantTransportOption>? = null,
    selectedBooks: List<LocalTaskBook> = task.books,
): LocalTask? {
    if (spec != null && spec.taskType != task.taskType) return null
    val text = { label: String -> fields[label]?.invoke()?.trim().orEmpty() }
    val drawAtCustomTime = if (task.taskType == "yeshe_draw_card") {
        if ("drawAtCustomTime" in fields) text("drawAtCustomTime").toBooleanStrictOrNull() ?: return null
        else task.drawAtCustomTime
    } else task.drawAtCustomTime
    val timeOfDay = if (spec?.merchant != true && (task.taskType != "yeshe_draw_card" || drawAtCustomTime)) {
        val parts = text("timeOfDay").split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()
        val minute = parts.getOrNull(1)?.toIntOrNull()
        if (parts.size != 2 || hour == null || minute == null || hour !in 0..23 || minute !in 0..59) return null
        String.format(Locale.ROOT, "%02d:%02d", hour, minute)
    } else task.timeOfDay
    if (task.taskType == CourtyardCare.TASK_TYPE &&
        AutoReadTimeLock.minutesOfDay(timeOfDay) < CourtyardCare.MIN_MINUTES) return null
    val randomDuration = if (spec?.autoRead == true && AutoReadDuration.RANDOM in fields) {
        text(AutoReadDuration.RANDOM).toBooleanStrictOrNull() ?: return null
    } else task.randomReadDuration
    val stopAtGoal = if (spec?.autoRead == true && AutoReadGoal.ENABLED in fields) {
        text(AutoReadGoal.ENABLED).toBooleanStrictOrNull() ?: return null
    } else task.stopAtReadGoal
    val goalMinutes = if (spec?.autoRead == true && AutoReadGoal.MINUTES in fields) {
        AutoReadGoal.parseMinutes(text(AutoReadGoal.MINUTES)) ?: if (stopAtGoal) return null else task.dailyReadGoalMinutes
    } else task.dailyReadGoalMinutes
    val duration = if (spec?.autoRead == true) {
        validateFixedDurationInput(text("durationMinutes"))
            ?: if (randomDuration) task.durationMinutes else return null
    } else task.durationMinutes
    val durationRange = if (spec?.autoRead == true) validateRandomDurationRange(
        if (AutoReadDuration.MIN in fields) text(AutoReadDuration.MIN) else task.minReadDurationMinutes.toString(),
        if (AutoReadDuration.MAX in fields) text(AutoReadDuration.MAX) else task.maxReadDurationMinutes.toString(),
    ) else null
    if (spec?.autoRead == true && randomDuration && durationRange == null) return null
    val drawLimit = if (spec?.rewardTriggered == true) {
        text("dailyDrawLimit").toIntOrNull()?.takeIf { it in 0..20 } ?: return null
    } else task.dailyDrawLimit
    val blessing = if (spec != null && spec.blessingOptions.isNotEmpty()) {
        spec.resolveBlessingChoice(text("blessingType"))
    } else task.blessingType
    val forbiddenPawnPropIds = if (spec?.taskType == "pawn") {
        CloudTaskLocalRunner.parseForbiddenPawnPropIds(text("forbiddenPawnPropIds"))
    } else task.forbiddenPawnPropIds
    fun nonnegative(value: String): Long? = if (value.isBlank()) 0L else value.toLongOrNull()?.takeIf { it >= 0L }
    val principal = if (spec?.merchant == true) nonnegative(text("merchantPrincipal")) ?: return null else task.merchantPrincipal
    val transport = if (spec?.merchant == true) nonnegative(text("merchantTransportId")) ?: return null else task.merchantTransportId
    val selectedTransport = merchantOptions?.firstOrNull { it.id == transport.toString() }
    fun courtyardOption(key: String, current: Boolean): Boolean? =
        if (task.taskType == CourtyardCare.TASK_TYPE && key in fields) text(key).toBooleanStrictOrNull() else current
    return task.copy(
        timeOfDay = if (spec?.autoRead == true && !randomDuration) AutoReadTimeLock.safeTime(timeOfDay, duration) else timeOfDay,
        durationMinutes = duration,
        randomReadDuration = randomDuration,
        minReadDurationMinutes = durationRange?.first ?: task.minReadDurationMinutes,
        maxReadDurationMinutes = durationRange?.last ?: task.maxReadDurationMinutes,
        stopAtReadGoal = stopAtGoal,
        dailyReadGoalMinutes = goalMinutes,
        dailyDrawLimit = drawLimit,
        drawAtCustomTime = drawAtCustomTime,
        books = if (spec?.autoRead == true) selectedBooks else task.books,
        forbiddenPawnPropIds = forbiddenPawnPropIds,
        blessingType = blessing,
        merchantCityCode = if (spec?.merchant == true) text("merchantCityCode") else task.merchantCityCode,
        merchantPrincipal = principal,
        merchantTransportId = transport,
        merchantTransportRental = selectedTransport?.let { it.rentalUses != null }
            ?: (transport == task.merchantTransportId && task.merchantTransportRental),
        merchantTransportType = when {
            spec?.merchant != true -> task.merchantTransportType
            transport <= 0L -> ""
            merchantOptions != null -> MerchantTransport.from(selectedTransport?.transportType).name
            transport == task.merchantTransportId -> task.merchantTransportType
            else -> ""
        },
        courtyardWateringEnabled = courtyardOption(LocalTaskStore.KEY_COURTYARD_WATERING, task.courtyardWateringEnabled) ?: return null,
        courtyardFeedingEnabled = courtyardOption(LocalTaskStore.KEY_COURTYARD_FEEDING, task.courtyardFeedingEnabled) ?: return null,
        courtyardRenewFlowers = courtyardOption(LocalTaskStore.KEY_COURTYARD_RENEW_FLOWERS, task.courtyardRenewFlowers) ?: return null,
        courtyardRenewFish = courtyardOption(LocalTaskStore.KEY_COURTYARD_RENEW_FISH, task.courtyardRenewFish) ?: return null,
    )
}
