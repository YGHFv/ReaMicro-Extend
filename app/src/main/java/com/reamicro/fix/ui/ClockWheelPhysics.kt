package com.reamicro.fix.ui

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Math and physics adapted from Xiaomi Clock 18.33.0
 * (`com.android.deskclock.widget.PhysicalScrollerHelper`,
 *  `com.android.deskclock.widget.PhysicalVerticalScroller`,
 *  `com.android.deskclock.widget.NumberPicker`,
 *  `com.android.deskclock.alarm.SetAlarmController`).
 */
internal object ClockWheelMath {
    const val WHEEL_ITEM_COUNT = 5
    const val MIDDLE_ITEM_INDEX = WHEEL_ITEM_COUNT / 2

    const val DEFAULT_FRICTION = 1.0 / 3.0
    const val DECELERATION_RATE = 4.2
    const val MIN_VISIBLE_VELOCITY = 70.0
    const val USE_PHY_MIN_VELOCITY = 1000.0
    const val INVALID_FRICTION = -1.0

    // Critically damped spring: damping = 1.0, response = 0.3s, mass = 1.0
    const val SPRING_MEDIAN_DAMPING = 41.88790038338829
    const val SPRING_TENSION = 438.6490844928603 // (2 * PI / 0.3)^2
    const val MAX_DELTA_TIME_MS = 33.0
    const val HAPTIC_THROTTLE_MS = 40L
    const val MAX_FLING_VELOCITY_DIVISOR = 4

    // Xiaomi Clock 18.33.0 alarm picker palette (`numberpicker_highlight_text` & `numberpicker_hint_text_dialog`)
    const val LIGHT_HIGHLIGHT_ARGB: Int = 0xFF000000.toInt()
    const val LIGHT_HINT_ARGB: Int = 0x1F000000
    const val HIGHLIGHT_TEXT_SIZE_SP = 38f
    const val HINT_TEXT_SIZE_SP = 24f

    val BEIJING_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    data class NextRunCountdown(
        val hours: Int,
        val minutes: Int,
        val underOneMinute: Boolean,
        val triggerAtMillis: Long,
    )

    /**
     * Exact 2-segment piecewise interpolation factor from `NumberPicker.evaluate`:
     * `t in [0, 0.5)` ramps steeply `0 -> 0.85`; `t in [0.5, 1]` eases `0.85 -> 1.0`.
     */
    fun evaluateClockColorFactor(normalizedDistance: Float): Float {
        val clamped = normalizedDistance.coerceIn(0f, 1f).toDouble()
        return if (clamped < 0.5) {
            ((clamped / 0.5) * 0.85).toFloat()
        } else {
            (0.85 + ((clamped - 0.5) / 0.5) * 0.15).toFloat()
        }
    }

    /** Exact ARGB channel lerp using [evaluateClockColorFactor] as in `NumberPicker.evaluate`. */
    fun evaluateClockColorArgb(
        itemDistanceSlots: Float,
        highlightArgb: Int,
        hintArgb: Int,
        alphaScale: Float = 1f,
    ): Int {
        val factor = evaluateClockColorFactor(itemDistanceSlots / MIDDLE_ITEM_INDEX.toFloat())
        val a0 = (highlightArgb ushr 24) and 0xFF
        val r0 = (highlightArgb ushr 16) and 0xFF
        val g0 = (highlightArgb ushr 8) and 0xFF
        val b0 = highlightArgb and 0xFF
        val a1 = (hintArgb ushr 24) and 0xFF
        val r1 = (hintArgb ushr 16) and 0xFF
        val g1 = (hintArgb ushr 8) and 0xFF
        val b1 = hintArgb and 0xFF
        val a = ((a0 + ((a1 - a0) * factor).toInt()) * alphaScale).roundToInt().coerceIn(0, 255)
        val r = (r0 + ((r1 - r0) * factor).toInt()).coerceIn(0, 255)
        val g = (g0 + ((g1 - g0) * factor).toInt()).coerceIn(0, 255)
        val b = (b0 + ((b1 - b0) * factor).toInt()).coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Exact linear text-size interpolation from `NumberPicker.getTextSize`. */
    fun evaluateClockTextSizePx(
        itemDistanceSlots: Float,
        highlightPx: Float,
        hintPx: Float,
    ): Float {
        val clamped = itemDistanceSlots.coerceIn(0f, MIDDLE_ITEM_INDEX.toFloat())
        return highlightPx - (clamped / MIDDLE_ITEM_INDEX.toFloat()) * (highlightPx - hintPx)
    }

    /** Exact fling destination prediction from `PhysicalScrollerHelper.getEndPosition`. */
    fun predictFlingEndPosition(
        startPos: Double,
        velocityPxPerSec: Double,
        minVisibleVelocity: Double = MIN_VISIBLE_VELOCITY,
        friction: Double = DEFAULT_FRICTION,
    ): Double {
        if (abs(velocityPxPerSec) < USE_PHY_MIN_VELOCITY) return startPos
        val signedMinVel = if (velocityPxPerSec * minVisibleVelocity < 0.0) -minVisibleVelocity else minVisibleVelocity
        return startPos + (velocityPxPerSec - signedMinVel) / (friction * DECELERATION_RATE)
    }

    /** Exact grid-snapped fling destination from `PhysicalVerticalScroller.adjustEndScrollY`. */
    fun adjustEndScrollY(
        alignOffsetPx: Double,
        predictedEndPx: Double,
        elementHeightPx: Double,
    ): Double {
        if (elementHeightPx <= 0.0) return alignOffsetPx
        val steps = (predictedEndPx / elementHeightPx).toInt()
        return steps * elementHeightPx + alignOffsetPx
    }

    /** Exact friction solver from `PhysicalScrollerHelper.getFriction`. */
    fun solveFlingFriction(
        startPos: Double,
        endPos: Double,
        velocityPxPerSec: Double,
        minVisibleVelocity: Double = MIN_VISIBLE_VELOCITY,
    ): Double {
        if (abs(velocityPxPerSec) < USE_PHY_MIN_VELOCITY) return INVALID_FRICTION
        val signedMinVel = if (velocityPxPerSec * minVisibleVelocity < 0.0) -minVisibleVelocity else minVisibleVelocity
        val distance = endPos - startPos
        if (velocityPxPerSec * distance <= 0.0) return INVALID_FRICTION
        return (velocityPxPerSec - signedMinVel) / (distance * DECELERATION_RATE)
    }

    /** Exact modular index wrapping for circular wheel columns. */
    fun wrapSelectorIndex(value: Int, minValue: Int, maxValue: Int): Int {
        if (minValue >= maxValue) return minValue
        val count = maxValue - minValue + 1
        val mod = (value - minValue) % count
        return minValue + if (mod < 0) mod + count else mod
    }

    fun formatTwoDigits(value: Int): String = value.coerceAtLeast(0).toString().padStart(2, '0')

    fun formatClockTime(hour: Int, minute: Int): String =
        "${formatTwoDigits(hour.coerceIn(0, 23))}:${formatTwoDigits(minute.coerceIn(0, 59))}"

    /**
     * Computes countdown until next daily execution in Beijing time (`Asia/Shanghai`),
     * aligned with `LocalTaskRunner.nextDailyRunAt` and Xiaomi Clock `SetAlarmController.getAlarmInFuture`
     * + `Util.formatToast`.
     */
    fun computeNextDailyCountdown(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        zone: ZoneId = BEIJING_ZONE,
    ): NextRunCountdown {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val localNow = Instant.ofEpochMilli(nowMillis).atZone(zone)
        var candidate = localNow.toLocalDate().atTime(safeHour, safeMinute).atZone(zone)
        if (candidate.toInstant().toEpochMilli() <= nowMillis) {
            candidate = candidate.plusDays(1)
        }
        val triggerAt = candidate.toInstant().toEpochMilli()
        val diffMs = (triggerAt - nowMillis).coerceAtLeast(0L)
        val totalHours = (diffMs / 3_600_000L).toInt()
        val minutes = ((diffMs / 60_000L) % 60L).toInt()
        val underOneMinute = totalHours == 0 && minutes == 0
        return NextRunCountdown(
            hours = totalHours,
            minutes = minutes,
            underOneMinute = underOneMinute,
            triggerAtMillis = triggerAt,
        )
    }
}

internal class ClockWheelHapticGate {
    private var lastFeedbackAtMs = Long.MIN_VALUE

    fun shouldPerform(nowMs: Long): Boolean {
        if (lastFeedbackAtMs != Long.MIN_VALUE && nowMs - lastFeedbackAtMs <= ClockWheelMath.HAPTIC_THROTTLE_MS) return false
        lastFeedbackAtMs = nowMs
        return true
    }
}

/**
 * Frame-stepped port of Xiaomi Clock `PhysicalScrollerHelper` + `PhysicalVerticalScroller`.
 * Drives either exponential friction deceleration (`FLING_STATE`) landing dead-center on a
 * wheel slot, or critically damped spring settling (`SPRING_STATE`, response = 0.3s, zeta = 1.0).
 */
internal class ClockPhysicalScroller {
    private enum class Mode { IDLE, FLING, SPRING }

    private var mode: Mode = Mode.IDLE
    private var currentPos: Double = 0.0
    private var currentVel: Double = 0.0
    private var endPos: Double = 0.0
    private var minEndPos: Double = -1e9
    private var maxEndPos: Double = 1e9
    private var friction: Double = ClockWheelMath.INVALID_FRICTION

    val isFinished: Boolean
        get() = mode == Mode.IDLE

    val position: Double
        get() = currentPos

    val finalPosition: Double
        get() = endPos

    fun startScroll(startPosition: Double, deltaY: Double) {
        val target = startPosition + deltaY
        startAnim(
            startPosition = startPosition,
            velocityPxPerSec = 0.0,
            endPosition = target,
            minPosition = target,
            maxPosition = target,
        )
    }

    fun startFling(
        alignOffsetPx: Double,
        velocityPxPerSec: Double,
        elementHeightPx: Double,
        minDeltaY: Double,
        maxDeltaY: Double,
    ) {
        val predicted = ClockWheelMath.predictFlingEndPosition(0.0, velocityPxPerSec)
        val snapped = ClockWheelMath.adjustEndScrollY(alignOffsetPx, predicted, elementHeightPx)
            .coerceIn(minDeltaY, maxDeltaY)
        startAnim(
            startPosition = 0.0,
            velocityPxPerSec = velocityPxPerSec,
            endPosition = snapped,
            minPosition = minDeltaY,
            maxPosition = maxDeltaY,
        )
    }

    fun startAnim(
        startPosition: Double,
        velocityPxPerSec: Double,
        endPosition: Double,
        minPosition: Double,
        maxPosition: Double,
    ) {
        currentPos = startPosition
        currentVel = velocityPxPerSec
        endPos = endPosition
        minEndPos = min(minPosition, maxPosition)
        maxEndPos = maxOf(minPosition, maxPosition)
        val solved = ClockWheelMath.solveFlingFriction(startPosition, endPosition, velocityPxPerSec)
        if (solved == ClockWheelMath.INVALID_FRICTION) {
            friction = ClockWheelMath.INVALID_FRICTION
            mode = Mode.SPRING
        } else {
            friction = solved
            mode = Mode.FLING
        }
        if (mode == Mode.SPRING && abs(currentPos - endPos) < 0.5 && abs(currentVel) < 60.0) {
            currentPos = endPos
            mode = Mode.IDLE
        }
    }

    fun stop() {
        currentVel = 0.0
        mode = Mode.IDLE
    }

    /** Advances simulation by [deltaMs]. Returns true while animation remains active. */
    fun step(deltaMs: Double): Boolean {
        if (mode == Mode.IDLE) return false
        val safeDtMs = deltaMs.coerceAtLeast(0.0)
        if (safeDtMs == 0.0) return true
        return if (mode == Mode.FLING) stepFling(safeDtMs) else stepSpring(safeDtMs)
    }

    private fun stepFling(dtMs: Double): Boolean {
        val prevVel = currentVel
        val nextVel = prevVel * exp(-ClockWheelMath.DECELERATION_RATE * friction * (dtMs / 1000.0))
        currentVel = nextVel
        if (abs(nextVel) < ClockWheelMath.MIN_VISIBLE_VELOCITY) {
            if (abs(endPos - currentPos) <= 4.0) {
                currentPos = endPos
                mode = Mode.IDLE
                return false
            }
            mode = Mode.SPRING
            return true
        }
        val delta = ((prevVel + nextVel) / 2.0) * (dtMs / 1000.0)
        currentPos += delta
        if (currentPos > maxEndPos || currentPos < minEndPos) {
            endPos = if (currentPos > maxEndPos) maxEndPos else minEndPos
            mode = Mode.SPRING
        }
        return true
    }

    private fun stepSpring(dtMs: Double): Boolean {
        val dtSec = min(dtMs, ClockWheelMath.MAX_DELTA_TIME_MS) / 1000.0
        val accel = (-currentVel * ClockWheelMath.SPRING_MEDIAN_DAMPING) +
            (ClockWheelMath.SPRING_TENSION * (endPos - currentPos))
        currentVel += accel * dtSec
        currentPos += currentVel * dtSec
        if (abs(currentPos - endPos) < 0.75 && abs(currentVel) < 60.0) {
            currentPos = endPos
            currentVel = 0.0
            mode = Mode.IDLE
            return false
        }
        return true
    }
}
