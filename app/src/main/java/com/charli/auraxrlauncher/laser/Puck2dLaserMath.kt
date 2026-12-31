package com.charli.auraxrlauncher.laser

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LaserPoint2d(val x: Float, val y: Float)

/**
 * Pure Kotlin math mapping the Aura puck's 200 Hz IMU (`TYPE_GAME_ROTATION_VECTOR`)
 * into normalized `[0f..1f]` window coordinates for 2D MiruXR-style point-and-click.
 */
object Puck2dLaserMath {
    const val DEFAULT_HALF_YAW_DEG = 26f
    const val DEFAULT_HALF_PITCH_DEG = 18f
    const val DEFAULT_SMOOTH_ALPHA = 0.35f

    data class Quat(val x: Float, val y: Float, val z: Float, val w: Float) {
        fun rotate(vx: Float, vy: Float, vz: Float): FloatArray {
            val ix = w * vx + y * vz - z * vy
            val iy = w * vy + z * vx - x * vz
            val iz = w * vz + x * vy - y * vx
            val iw = -x * vx - y * vy - z * vz
            return floatArrayOf(
                ix * w + iw * -x + iy * -z - iz * -y,
                iy * w + iw * -y + iz * -x - ix * -z,
                iz * w + iw * -z + ix * -y - iy * -x,
            )
        }
    }

    /** Forward pointing vector `(0, 1, 0)` rotated into Android ENU world frame. */
    fun puckForwardEnu(q: Quat): FloatArray {
        val v = q.rotate(0f, 1f, 0f)
        val len = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).coerceAtLeast(1e-6f)
        return floatArrayOf(v[0] / len, v[1] / len, v[2] / len)
    }

    /** Normalizes angle difference into `[-PI, PI]`. */
    fun wrapAngleRad(rad: Float): Float {
        var a = rad
        val twoPi = (Math.PI * 2.0).toFloat()
        val pi = Math.PI.toFloat()
        while (a > pi) a -= twoPi
        while (a < -pi) a += twoPi
        return a
    }

    fun enuToNormalized2d(
        fwdEnu: FloatArray,
        zeroAzimuthRad: Float,
        zeroElevationRad: Float,
        halfYawRad: Float = Math.toRadians(DEFAULT_HALF_YAW_DEG.toDouble()).toFloat(),
        halfPitchRad: Float = Math.toRadians(DEFAULT_HALF_PITCH_DEG.toDouble()).toFloat(),
    ): LaserPoint2d {
        val rawAz = atan2(fwdEnu[0], fwdEnu[1])
        val rawEl = asin(fwdEnu[2].coerceIn(-1f, 1f))
        val relAz = wrapAngleRad(rawAz - zeroAzimuthRad)
        val relEl = rawEl - zeroElevationRad

        val nx = (0.5f + relAz / (2f * halfYawRad)).coerceIn(0f, 1f)
        val ny = (0.5f - relEl / (2f * halfPitchRad)).coerceIn(0f, 1f)
        return LaserPoint2d(nx, ny)
    }
}

class Puck2dLaserCalibration(
    private val smoothAlpha: Float = Puck2dLaserMath.DEFAULT_SMOOTH_ALPHA,
) {
    var isCalibrated: Boolean = false
        private set

    private var zeroAzimuthRad = 0f
    private var zeroElevationRad = 0f
    private var smoothed = LaserPoint2d(0.5f, 0.5f)
    private var hasSample = false

    fun calibrate(q: Puck2dLaserMath.Quat) {
        val fwd = Puck2dLaserMath.puckForwardEnu(q)
        zeroAzimuthRad = atan2(fwd[0], fwd[1])
        zeroElevationRad = asin(fwd[2].coerceIn(-1f, 1f))
        isCalibrated = true
        smoothed = LaserPoint2d(0.5f, 0.5f)
        hasSample = false
    }

    fun reset() {
        isCalibrated = false
        hasSample = false
        smoothed = LaserPoint2d(0.5f, 0.5f)
    }

    fun update(q: Puck2dLaserMath.Quat): LaserPoint2d {
        if (!isCalibrated) calibrate(q)
        val raw = Puck2dLaserMath.enuToNormalized2d(
            fwdEnu = Puck2dLaserMath.puckForwardEnu(q),
            zeroAzimuthRad = zeroAzimuthRad,
            zeroElevationRad = zeroElevationRad,
        )
        smoothed = if (!hasSample) {
            hasSample = true
            raw
        } else {
            LaserPoint2d(
                x = smoothed.x + (raw.x - smoothed.x) * smoothAlpha,
                y = smoothed.y + (raw.y - smoothed.y) * smoothAlpha,
            )
        }
        return smoothed
    }
}
