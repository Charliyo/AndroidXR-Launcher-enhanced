package com.charli.auraxrlauncher

import com.charli.auraxrlauncher.model.DoubleTapInterceptMode
import com.charli.auraxrlauncher.service.DoubleTapDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapDetectorTest {

    @Test
    fun consumeSecondTapModePassesTapOneAndConsumesTapTwo() {
        val d = DoubleTapDetector(
            doubleTapWindowMs = 400L,
            maxShortTapHoldMs = 450L,
            interceptMode = DoubleTapInterceptMode.CONSUME_SECOND_TAP,
        )

        val d1 = d.onTargetKey(isDown = true, nowMs = 1000L)
        assertFalse(d1.consumeEvent)
        assertFalse(d1.triggerDoubleTap)

        val u1 = d.onTargetKey(isDown = false, nowMs = 1100L)
        assertFalse(u1.consumeEvent)
        assertFalse(u1.triggerDoubleTap)
        assertFalse(u1.triggerDelayedSingleTap)

        val d2 = d.onTargetKey(isDown = true, nowMs = 1320L)
        assertTrue(d2.consumeEvent)
        assertFalse(d2.triggerDoubleTap)

        val u2 = d.onTargetKey(isDown = false, nowMs = 1400L)
        assertTrue(u2.consumeEvent)
        assertTrue(u2.triggerDoubleTap)
    }

    @Test
    fun slowSecondTapDoesNotTriggerDoubleTap() {
        val d = DoubleTapDetector(doubleTapWindowMs = 400L, maxShortTapHoldMs = 450L)

        d.onTargetKey(isDown = true, nowMs = 1000L)
        d.onTargetKey(isDown = false, nowMs = 1100L)

        val d2 = d.onTargetKey(isDown = true, nowMs = 1700L)
        assertFalse(d2.consumeEvent)
        val u2 = d.onTargetKey(isDown = false, nowMs = 1780L)
        assertFalse(u2.triggerDoubleTap)
    }

    @Test
    fun longPressDoesNotArmDoubleTap() {
        val d = DoubleTapDetector(doubleTapWindowMs = 400L, maxShortTapHoldMs = 450L)

        // Hold for 800ms (XR recenter gesture)
        d.onTargetKey(isDown = true, nowMs = 1000L)
        val u1 = d.onTargetKey(isDown = false, nowMs = 1800L)
        assertFalse(u1.consumeEvent)
        assertFalse(u1.triggerDoubleTap)

        // Quick tap right after long press must NOT trigger double-tap
        val d2 = d.onTargetKey(isDown = true, nowMs = 1950L)
        assertFalse(d2.consumeEvent)
        val u2 = d.onTargetKey(isDown = false, nowMs = 2020L)
        assertFalse(u2.triggerDoubleTap)
    }

    @Test
    fun passthroughObserveNeverConsumesYetTriggers() {
        val d = DoubleTapDetector(
            doubleTapWindowMs = 400L,
            interceptMode = DoubleTapInterceptMode.PASSTHROUGH_OBSERVE,
        )

        assertFalse(d.onTargetKey(isDown = true, nowMs = 100L).consumeEvent)
        assertFalse(d.onTargetKey(isDown = false, nowMs = 180L).consumeEvent)
        assertFalse(d.onTargetKey(isDown = true, nowMs = 350L).consumeEvent)
        val u2 = d.onTargetKey(isDown = false, nowMs = 420L)
        assertFalse(u2.consumeEvent)
        assertTrue(u2.triggerDoubleTap)
    }

    @Test
    fun fullInterceptConsumesBothAndSignalsDelayedSingleTap() {
        val d = DoubleTapDetector(
            doubleTapWindowMs = 400L,
            interceptMode = DoubleTapInterceptMode.FULL_INTERCEPT,
        )

        assertTrue(d.onTargetKey(isDown = true, nowMs = 100L).consumeEvent)
        val u1 = d.onTargetKey(isDown = false, nowMs = 180L)
        assertTrue(u1.consumeEvent)
        assertTrue(u1.triggerDelayedSingleTap)
        assertFalse(u1.triggerDoubleTap)

        assertTrue(d.onTargetKey(isDown = true, nowMs = 320L).consumeEvent)
        val u2 = d.onTargetKey(isDown = false, nowMs = 400L)
        assertTrue(u2.consumeEvent)
        assertTrue(u2.triggerDoubleTap)
    }
}
