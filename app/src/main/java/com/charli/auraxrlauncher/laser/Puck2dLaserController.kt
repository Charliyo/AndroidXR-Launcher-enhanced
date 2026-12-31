package com.charli.auraxrlauncher.laser

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log

/**
 * Streams smoothed normalized `[0f..1f]` laser pointer coordinates from the Aura puck IMU.
 */
class Puck2dLaserController(
    context: Context,
    private val onPoint: (LaserPoint2d) -> Unit,
) : SensorEventListener {

    companion object {
        private const val TAG = "AuraXR2dLaser"
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    private val calibration = Puck2dLaserCalibration()
    private val quatBuffer = FloatArray(4)
    private var lastQuat: Puck2dLaserMath.Quat? = null
    private var running = false

    val isAvailable: Boolean
        get() = rotationSensor != null

    fun start() {
        if (running) return
        val sensor = rotationSensor ?: run {
            Log.w(TAG, "No rotation vector sensor available")
            return
        }
        running = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        Log.i(TAG, "Registered 2D puck laser sensor '${sensor.name}' ok=$running")
    }

    fun stop() {
        if (!running) return
        sensorManager.unregisterListener(this)
        running = false
    }

    fun recenter() {
        val q = lastQuat
        if (q != null) {
            calibration.calibrate(q)
            onPoint(LaserPoint2d(0.5f, 0.5f))
            Log.i(TAG, "Recentered 2D puck laser to (0.5, 0.5)")
        } else {
            calibration.reset()
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getQuaternionFromVector(quatBuffer, event.values)
        val q = Puck2dLaserMath.Quat(
            x = quatBuffer[1],
            y = quatBuffer[2],
            z = quatBuffer[3],
            w = quatBuffer[0],
        )
        lastQuat = q
        onPoint(calibration.update(q))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
