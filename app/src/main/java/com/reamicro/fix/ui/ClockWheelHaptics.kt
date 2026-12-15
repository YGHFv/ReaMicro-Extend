package com.reamicro.fix.ui

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import org.lsposed.hiddenapibypass.HiddenApiBypass

/** Uses MIUI's native gear effect when the system reports support, then falls back to a public effect. */
internal object ClockWheelHaptics {
    private const val MIUI_HAPTIC_CONSTANTS = "miui.view.MiuiHapticFeedbackConstants"
    private const val MIUI_HAPTIC_UTIL = "miui.util.HapticFeedbackUtil"
    private const val MIUI_GEAR_HEAVY_FIELD = "FLAG_MIUI_GEAR_HEAVY"
    private const val SUPPORT_LINEAR_MOTOR_METHOD = "isSupportLinearMotorVibrate"

    private val gate = ClockWheelHapticGate()
    private val gearFeedbackId: Int? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                HiddenApiBypass.addHiddenApiExemptions(
                    "Lmiui/view/MiuiHapticFeedbackConstants;",
                    "Lmiui/util/HapticFeedbackUtil;",
                )
            }

            val constantsClass = Class.forName(MIUI_HAPTIC_CONSTANTS)
            val gearField = constantsClass.getDeclaredField(MIUI_GEAR_HEAVY_FIELD)
            val feedbackId = gearField.getInt(null)

            val hapticUtilClass = Class.forName(MIUI_HAPTIC_UTIL)
            val supportsFeedback = hapticUtilClass.getMethod(
                SUPPORT_LINEAR_MOTOR_METHOD,
                Int::class.javaPrimitiveType!!,
            )
            if (supportsFeedback.invoke(null, feedbackId) as? Boolean == true) feedbackId else null
        }.getOrNull()
    }

    fun performTick(view: View) {
        if (!gate.shouldPerform(SystemClock.uptimeMillis())) return

        val performedGearFeedback = gearFeedbackId?.let { feedbackId ->
            runCatching { view.performHapticFeedback(feedbackId) }.getOrDefault(false)
        } == true
        if (!performedGearFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
}
