package com.charli.auraxrlauncher.laser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class Puck2dLaserMathTest {

    private fun rotZ(deg: Float): Puck2dLaserMath.Quat {
        val h = Math.toRadians(deg.toDouble()).toFloat() * 0.5f
        return Puck2dLaserMath.Quat(0f, 0f, sin(h), cos(h))
    }

    private fun rotX(deg: Float): Puck2dLaserMath.Quat {
        val h = Math.toRadians(deg.toDouble()).toFloat() * 0.5f
        return Puck2dLaserMath.Quat(sin(h), 0f, 0f, cos(h))
    }

    @Test
    fun calibrate_centersCursorAtHalfHalf() {
        val cal = Puck2dLaserCalibration(smoothAlpha = 1f)
        val center = cal.update(rotZ(-30f))
        assertEquals(0.5f, center.x, 1e-4f)
        assertEquals(0.5f, center.y, 1e-4f)
    }

    @Test
    fun yawAndPitchMapIntoNormalizedWindowRange() {
        val cal = Puck2dLaserCalibration(smoothAlpha = 1f)
        cal.update(rotZ(0f))

        // Turn 26 deg right -> x = 1.0
        val right = cal.update(rotZ(-26f))
        assertEquals(1.0f, right.x, 0.02f)

        // Turn 26 deg left -> x = 0.0
        val left = cal.update(rotZ(26f))
        assertEquals(0.0f, left.x, 0.02f)

        // Tilt nose up 18 deg -> y = 0.0
        val up = cal.update(rotX(18f))
        assertEquals(0.0f, up.y, 0.02f)

        // Overshoot clamps cleanly to [0, 1]
        val clamped = cal.update(rotZ(-70f))
        assertTrue(clamped.x == 1.0f)
    }
}
