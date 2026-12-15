package com.reamicro.fix.ui

import com.reamicro.fix.cloud.local.*
import com.reamicro.fix.hook.CloudAutomationTaskSpec
import java.util.Locale

internal fun applyModuleTaskEdits(
    task: LocalTask,
    spec: CloudAutomationTaskSpec?,
    fields: Map<String, () -> String>,
    merchantOptions: List<CloudTaskLocalRunner.MerchantTransportOption>? = null,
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
    val duration = if (spec?.autoRead == true) {
        validateFixedDurationInput(text("durationMinutes"))
            ?: if (randomDuration) task.durationMinutes else return null
    } else task.durationMinutes
    val minDraft = if (AutoReadDuration.MIN in fields) text(AutoReadDuration.MIN).toIntOrNull() else task.minReadDurationMinutes
    val maxDraft = if (AutoReadDuration.MAX in fields) text(AutoReadDuration.MAX).toIntOrNull() else task.maxReadDurationMinutes
    val validRange = minDraft != null && maxDraft != null && minDraft in 1..720 && maxDraft in minDraft..720
    if (spec?.autoRead == true && randomDuration && !validRange) return null
    val minDuration = if (spec?.autoRead == true && validRange) minDraft else task.minReadDurationMinutes
    val maxDuration = if (spec?.autoRead == true && validRange) maxDraft else task.maxReadDurationMinutes
    if (spec?.autoRead == true && !randomDuration && AutoReadTimeLock.minutesOfDay(timeOfDay) < duration) return null
    val drawLimit = if (spec?.rewardTriggered == true) {
        text("dailyDrawLimit").toIntOrNull()?.takeIf { it in 0..20 } ?: return null
    } else task.dailyDrawLimit
    val books = if (spec?.autoRead == true) {
        parseAutoReadBooks(text("books")).takeIf { it.isValid }?.books ?: return null
    } else task.books
    val blessing = if (spec != null && spec.blessingOptions.isNotEmpty()) {
        spec.resolveBlessingChoice(text("blessingType"))
    } else task.blessingType
    val forbiddenPawnPropIds = if (spec?.taskType == "pawn") {
        CloudTaskLocalRunner.parseForbiddenPawnPropIds(text("forbiddenPawnPropIds"))
    } else task.forbiddenPawnPropIds
    fun nonnegative(value: String): Long? = if (value.isBlank()) 0L else value.toLongOrNull()?.takeIf { it >= 0L }
    val principal = if (spec?.merchant == true) nonnegative(text("merchantPrincipal")) ?: return null else task.merchantPrincipal
    val transport = if (spec?.merchant == true) nonnegative(text("merchantTransportId")) ?: return null else task.merchantTransportId
    val watering = if (task.taskType == CourtyardCare.TASK_TYPE && LocalTaskStore.KEY_COURTYARD_WATERING in fields) {
        text(LocalTaskStore.KEY_COURTYARD_WATERING).toBooleanStrictOrNull() ?: return null
    } else task.courtyardWateringEnabled
    val feeding = if (task.taskType == CourtyardCare.TASK_TYPE && LocalTaskStore.KEY_COURTYARD_FEEDING in fields) {
        text(LocalTaskStore.KEY_COURTYARD_FEEDING).toBooleanStrictOrNull() ?: return null
    } else task.courtyardFeedingEnabled
    return task.copy(
        timeOfDay = timeOfDay,
        durationMinutes = duration,
        randomReadDuration = randomDuration,
        minReadDurationMinutes = minDuration,
        maxReadDurationMinutes = maxDuration,
        dailyDrawLimit = drawLimit,
        drawAtCustomTime = drawAtCustomTime,
        books = books,
        forbiddenPawnPropIds = forbiddenPawnPropIds,
        blessingType = blessing,
        merchantCityCode = if (spec?.merchant == true) text("merchantCityCode") else task.merchantCityCode,
        merchantPrincipal = principal,
        merchantTransportId = transport,
        merchantTransportType = when {
            spec?.merchant != true -> task.merchantTransportType
            transport <= 0L -> ""
            merchantOptions != null -> MerchantTransport.from(
                merchantOptions.firstOrNull { it.owned && it.id == transport.toString() }?.transportType,
            ).name
            transport == task.merchantTransportId -> task.merchantTransportType
            else -> ""
        },
        courtyardWateringEnabled = watering,
        courtyardFeedingEnabled = feeding,
    )
}
