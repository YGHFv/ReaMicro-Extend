package com.reamicro.fix.hook

import com.reamicro.fix.cloud.local.LocalTask

/** Host launch tasks have no scheduled-time constraint; their runner applies the reading time lock. */
internal fun applyHostReadDuration(
    task: LocalTask,
    random: Boolean,
    fixedText: String,
    minText: String,
    maxText: String,
): LocalTask? {
    fun minutes(text: String) = text.trim().toIntOrNull()?.takeIf { it in 1..720 }
    val fixed = minutes(fixedText)
    val min = minutes(minText)
    val max = minutes(maxText)
    val validRange = min != null && max != null && min <= max
    if (random && !validRange || !random && fixed == null) return null
    return task.copy(
        durationMinutes = fixed ?: task.durationMinutes,
        randomReadDuration = random,
        minReadDurationMinutes = if (validRange) requireNotNull(min) else task.minReadDurationMinutes,
        maxReadDurationMinutes = if (validRange) requireNotNull(max) else task.maxReadDurationMinutes,
    )
}

internal fun hostReadDurationSummary(task: LocalTask): String = if (task.randomReadDuration) {
    "随机每本 ${task.minReadDurationMinutes}–${task.maxReadDurationMinutes} 分钟"
} else "每本 ${task.durationMinutes} 分钟"
