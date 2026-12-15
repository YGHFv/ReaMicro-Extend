package com.reamicro.fix.ui

import android.graphics.Path
import android.view.animation.PathInterpolator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettlePhase
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.nav.transition.NavSwipeEdge
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.navDirectionalTransition
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign

// COUI-Kit navigation3 BackTransitions and BackMotionState, driven by the existing route stack.
private const val BACK_COMMIT_MS = 450
private const val BACK_SHRINK = 0.15f
private val navigationOffset = 96.dp

private val sharedAxisRelease = NavSettleSpec.Spring(stiffness = 1250f, dampingRatio = 1f)

internal val CouiChatGptTransition = navGraphicsTransition(
    motion = NavMotion(
        programmatic = NavSettleSpec.Tween(250, CubicBezierEasing(0.22f, 0.65f, 0.32f, 1f)),
        commit = sharedAxisRelease,
        cancel = sharedAxisRelease,
    ),
) { scope ->
    val depth = scope.relativeDepth.coerceIn(-1f, 1f)
    val direction = if (scope.layoutDirection == LayoutDirection.Rtl) -1f else 1f
    // The opaque foreground clears the viewport. Only the covered page travels a third of it.
    val distance = if (depth < 0f) depth else depth / 3f
    translationX = -direction * distance * scope.layoutSize.width
}

private fun activitySlide(pop: Boolean): NavTransition = navGraphicsTransition(
    motion = NavMotion(programmatic = NavSettleSpec.Tween(300, LinearEasing)),
    scrim = { 0f },
) { scope ->
    val depth = scope.relativeDepth.coerceIn(-1f, 1f)
    val offset = with(scope.density) { navigationOffset.roundToPx() }
    // Opening uses fast-out-slow-in. Closing uses a cubic ease-out on both pages.
    val distance = abs(depth)
    val displacement = when {
        pop && depth > 0f -> distance * distance * distance
        pop -> 1f - (1f - distance) * (1f - distance) * (1f - distance)
        depth > 0f -> FastOutSlowInEasing.transform(distance)
        else -> 1f - FastOutSlowInEasing.transform(1f - distance)
    }
    translationX = (if (depth > 0f) -offset else offset) * displacement
    alpha = if (depth > 0f) 1f else 1f - displacement
}

private val gestureEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
private val commitEasing = PathInterpolator(
    Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
        cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
    },
)
private val releaseSpring = FloatSpringSpec(dampingRatio = 0.75f, stiffness = 200f)

private fun commitFraction(elapsedMillis: Float): Float {
    val time = (elapsedMillis / BACK_COMMIT_MS).coerceIn(0f, 1f)
    return ((1.0 - cos(Math.PI * time)) / 2.0).toFloat()
}

internal fun couiAospTransition(cornerRadiusPx: Float): NavTransition {
    val predictive = navGraphicsTransition(
        motion = NavMotion(
            commit = NavSettleSpec.Tween(BACK_COMMIT_MS, LinearEasing),
            cancel = NavSettleSpec.Spring(stiffness = 1500f, dampingRatio = 1f),
        ),
        scrim = { scope ->
            val settle = scope.settle
            when {
                scope.relativeDepth <= 0f -> 0f
                settle?.phase == NavSettlePhase.Commit -> 1f - commitFraction(settle.elapsedMillis)
                else -> 1f
            }
        },
    ) { scope ->
        val gesture = scope.gesture ?: return@navGraphicsTransition
        // The host can keep the gesture for one frame after the revealed page reaches the top.
        val depth = scope.relativeDepth
        if (depth == 0f) return@navGraphicsTransition
        val width = scope.layoutSize.width.toFloat()
        val height = scope.layoutSize.height.toFloat().coerceAtLeast(1f)
        val margin = with(scope.density) { 8.dp.toPx() }
        val offset = with(scope.density) { navigationOffset.toPx() }
        val closing = depth < 0f
        val release = scope.settle?.takeIf { it.phase == NavSettlePhase.Commit }
        // Freeze the gesture pose at commit. On cancellation, retrace the current depth.
        val progress = when {
            release != null -> gesture.progress
            closing -> -depth
            else -> 1f - depth
        }
        val preview = gestureEasing.transform(progress.coerceIn(0f, 1f))
        val shrink = BACK_SHRINK * preview
        val deltaY = (gesture.touchY - gesture.initialTouchY).takeIf { it.isFinite() } ?: 0f
        val remaining = 1f - (abs(deltaY) * 2f / height).coerceIn(0f, 1f)
        val follow = (height * shrink / 2f - margin).coerceAtLeast(0f) * (1f - remaining * remaining) * sign(deltaY)
        val time = commitFraction(release?.elapsedMillis ?: 0f)
        val commit = commitEasing.getInterpolation(time)
        val bounce = if (release == null) 1f else {
            val velocity = (release.releaseVelocity * 200f * BACK_SHRINK)
                .coerceIn(if (preview < 0.1f) 120f else 0f, 1000f)
            releaseSpring.getValueFromNanos(
                (release.elapsedMillis * 1_000_000L).toLong(), 1f, 1f, -velocity / 100f,
            ).coerceAtMost(1f)
        }
        val initialScale = if (closing) 1f else (1f - 2f * cornerRadiusPx / height).coerceIn(0f, 0.95f)
        scaleX = lerp(initialScale * (1f - shrink), 1f, commit) * bounce
        scaleY = scaleX
        translationY = follow * (1f - commit)
        if (closing) {
            val edgeShift = if (gesture.swipeEdge == NavSwipeEdge.Right) 0f else width * BACK_SHRINK / 2f - margin
            translationX = edgeShift * preview + (width * shrink / 2f + offset) * commit
            alpha = (1f - 5f * time).coerceAtLeast(0f)
        } else {
            translationX = -maxOf(width * initialScale * BACK_SHRINK, offset) * (1f - commit)
        }
    }
    return navDirectionalTransition(
        push = activitySlide(pop = false),
        pop = activitySlide(pop = true),
        predictivePop = predictive,
    )
}
