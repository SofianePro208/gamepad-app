package com.gamepad.hid.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import com.gamepad.hid.hid.GyroStickMode
import kotlin.math.abs

/**
 * Landscape Gamepad motion controller supporting:
 * - [GyroStickMode.STEERING]: Uses gravity (or accelerometer fallback) roll angle to drive
 *   Left Stick X steadily like a steering wheel.
 * - [GyroStickMode.AIMING]: Uses gyroscope angular velocity to drive Right Stick X/Y smoothly
 *   for fine camera/aim control.
 *
 * Automatically flips polarity when held in reverse landscape ([Surface.ROTATION_270]).
 */
class GyroGamepadController(
    context: Context,
    private val onAxesUpdate: (mode: GyroStickMode, x: Float, y: Float) -> Unit,
) : SensorEventListener {
    private val sensorManager: SensorManager? = try {
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    } catch (_: Throwable) {
        null
    }
    private val gravitySensor: Sensor? = try {
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    } catch (_: Throwable) {
        null
    }
    private val gyroSensor: Sensor? = try {
        sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    } catch (_: Throwable) {
        null
    }

    val hasSteeringSensor: Boolean get() = gravitySensor != null
    val hasAimingSensor: Boolean get() = gyroSensor != null

    @Volatile
    private var activeMode: GyroStickMode = GyroStickMode.OFF

    @Volatile
    private var sensitivity: Float = 1.4f

    @Volatile
    private var displayRotation: Int = Surface.ROTATION_90

    private var registeredSensor: Sensor? = null
    private var filteredSteer = 0f
    private var filteredAimX = 0f
    private var filteredAimY = 0f

    fun updateConfig(mode: GyroStickMode, sensitivity: Float, rotation: Int) {
        this.sensitivity = sensitivity.coerceIn(0.4f, 3.0f)
        this.displayRotation = rotation
        if (this.activeMode != mode) {
            stop()
            this.activeMode = mode
        }
    }

    fun setDisplayRotation(rotation: Int) {
        this.displayRotation = rotation
    }

    fun startIfNeeded() {
        val manager = sensorManager ?: return
        val desired = when (activeMode) {
            GyroStickMode.STEERING -> gravitySensor
            GyroStickMode.AIMING -> gyroSensor
            GyroStickMode.OFF -> null
        }
        if (desired == null) {
            stop()
            return
        }
        if (registeredSensor === desired) return
        stop()
        filteredSteer = 0f
        filteredAimX = 0f
        filteredAimY = 0f
        try {
            if (manager.registerListener(this, desired, SensorManager.SENSOR_DELAY_GAME)) {
                registeredSensor = desired
            }
        } catch (_: Throwable) {
            registeredSensor = null
        }
    }

    fun stop() {
        val manager = sensorManager
        if (manager != null && registeredSensor != null) {
            try {
                manager.unregisterListener(this)
            } catch (_: Throwable) {
            }
            registeredSensor = null
        }
        filteredSteer = 0f
        filteredAimX = 0f
        filteredAimY = 0f
        onAxesUpdate(activeMode, 0f, 0f)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        // Flip signs when phone is held upside-down in reverse landscape (ROTATION_270).
        val rotSign = if (displayRotation == Surface.ROTATION_270) -1f else 1f

        when (activeMode) {
            GyroStickMode.STEERING -> {
                if (event.sensor.type != Sensor.TYPE_GRAVITY &&
                    event.sensor.type != Sensor.TYPE_ACCELEROMETER
                ) return
                // In ROTATION_90 landscape, tilting left lowers phone's top (negative Y accel).
                val rawG = (event.values[1] * rotSign) / SensorManager.GRAVITY_EARTH
                val deadband = 0.045f
                val mapped = if (abs(rawG) <= deadband) 0f else {
                    // At ~45° tilt (~0.71g) with sensitivity=1.0 -> full lock.
                    (rawG * 1.45f * sensitivity).coerceIn(-1f, 1f)
                }
                filteredSteer = filteredSteer * 0.65f + mapped * 0.35f
                val outX = if (abs(filteredSteer) < 0.01f) 0f else filteredSteer
                onAxesUpdate(GyroStickMode.STEERING, outX, 0f)
            }

            GyroStickMode.AIMING -> {
                if (event.sensor.type != Sensor.TYPE_GYROSCOPE) return
                // In ROTATION_90 landscape: yaw is X axis (values[0]), pitch is Y axis (values[1]).
                val yawRate = -event.values[0] * rotSign
                val pitchRate = -event.values[1] * rotSign
                val deadband = 0.03f
                val rawX = if (abs(yawRate) <= deadband) 0f else (yawRate * 0.42f * sensitivity).coerceIn(-1f, 1f)
                val rawY = if (abs(pitchRate) <= deadband) 0f else (pitchRate * 0.42f * sensitivity).coerceIn(-1f, 1f)
                filteredAimX = filteredAimX * 0.55f + rawX * 0.45f
                filteredAimY = filteredAimY * 0.55f + rawY * 0.45f
                val outX = if (abs(filteredAimX) < 0.01f) 0f else filteredAimX
                val outY = if (abs(filteredAimY) < 0.01f) 0f else filteredAimY
                onAxesUpdate(GyroStickMode.AIMING, outX, outY)
            }

            GyroStickMode.OFF -> Unit
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
