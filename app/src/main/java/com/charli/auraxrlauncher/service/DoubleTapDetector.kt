package com.charli.auraxrlauncher.service

import com.charli.auraxrlauncher.model.DoubleTapInterceptMode

data class KeyDecision(
    val consumeEvent: Boolean,
    val triggerDoubleTap: Boolean,
    val triggerDelayedSingleTap: Boolean = false,
)

/**
 * Pure JVM state machine that detects rapid double-taps on the XREAL Aura
 * glasses Home button while keeping long-press XR display recentering safe.
 */
class DoubleTapDetector(
    var doubleTapWindowMs: Long = DEFAULT_DOUBLE_TAP_WINDOW_MS,
    var maxShortTapHoldMs: Long = DEFAULT_MAX_SHORT_TAP_HOLD_MS,
    var interceptMode: DoubleTapInterceptMode = DoubleTapInterceptMode.CONSUME_SECOND_TAP,
) {
    companion object {
        const val DEFAULT_DOUBLE_TAP_WINDOW_MS = 400L
        const val DEFAULT_MAX_SHORT_TAP_HOLD_MS = 450L
        private const val UNSET_MS = Long.MIN_VALUE / 2
    }

    private var currentDownMs: Long = UNSET_MS
    private var lastShortTapUpMs: Long = UNSET_MS
    private var secondTapInProgress: Boolean = false

    fun onTargetKey(isDown: Boolean, nowMs: Long): KeyDecision {
        val mode = interceptMode
        return if (isDown) {
            currentDownMs = nowMs
            val isWithinWindow = (nowMs - lastShortTapUpMs) in 0..doubleTapWindowMs
            if (isWithinWindow) {
                secondTapInProgress = true
                KeyDecision(
                    consumeEvent = mode != DoubleTapInterceptMode.PASSTHROUGH_OBSERVE,
                    triggerDoubleTap = false,
                )
            } else {
                secondTapInProgress = false
                KeyDecision(
                    consumeEvent = mode == DoubleTapInterceptMode.FULL_INTERCEPT,
                    triggerDoubleTap = false,
                )
            }
        } else {
            val holdMs = if (currentDownMs != UNSET_MS) nowMs - currentDownMs else Long.MAX_VALUE
            currentDownMs = UNSET_MS

            if (secondTapInProgress) {
                secondTapInProgress = false
                lastShortTapUpMs = UNSET_MS
                KeyDecision(
                    consumeEvent = mode != DoubleTapInterceptMode.PASSTHROUGH_OBSERVE,
                    triggerDoubleTap = true,
                )
            } else if (holdMs in 0..maxShortTapHoldMs) {
                lastShortTapUpMs = nowMs
                KeyDecision(
                    consumeEvent = mode == DoubleTapInterceptMode.FULL_INTERCEPT,
                    triggerDoubleTap = false,
                    triggerDelayedSingleTap = mode == DoubleTapInterceptMode.FULL_INTERCEPT,
                )
            } else {
                // Long press: preserve XR recenter and do not arm double-tap
                lastShortTapUpMs = UNSET_MS
                KeyDecision(
                    consumeEvent = false,
                    triggerDoubleTap = false,
                )
            }
        }
    }

    fun reset() {
        currentDownMs = UNSET_MS
        lastShortTapUpMs = UNSET_MS
        secondTapInProgress = false
    }
}
