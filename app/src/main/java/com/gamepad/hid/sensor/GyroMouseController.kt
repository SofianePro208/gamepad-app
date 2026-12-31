package com.gamepad.hid.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lightweight gyroscope-driven Air Mouse controller using [Sensor.TYPE_GYROSCOPE].
 * Maps phone yaw (Z axis) and pitch (X axis) angular velocity directly to smooth relative
 * cursor deltas with sub-pixel accumulation and drift deadband.
 */
class GyroMouseController(
    context: Context,
    private val onDelta: (dx: Int, dy: Int) -> Unit,
) : SensorEventListener {
    private val sensorManager: SensorManager? = try {
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    } catch (_: Throwable) {
        null
    }
    private val gyroscope: Sensor? = try {
        sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    } catch (_: Throwable) {
        null
    }

    val isAvailable: Boolean get() = gyroscope != null

    @Volatile
    private var sensitivity: Float = 1.4f

    private var registered = false
    private var lastTimestampNs = 0L
    private var accumX = 0f
    private var accumY = 0f

    fun setSensitivity(value: Float) {
        sensitivity = value.coerceIn(0.4f, 4.0f)
    }

    fun start() {
        if (registered || sensorManager == null || gyroscope == null) return
        lastTimestampNs = 0L
        accumX = 0f
        accumY = 0f
        registered = try {
            sensorManager.registerListener(this, gyroscope, SensorManager.SENSOR_DELAY_GAME)
        } catch (_: Throwable) {
            false
        }
    }

    fun stop() {
        if (!registered || sensorManager == null) return
        try {
            sensorManager.unregisterListener(this)
        } catch (_: Throwable) {
        }
        registered = false
        lastTimestampNs = 0L
        accumX = 0f
        accumY = 0f
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_GYROSCOPE) return
        if (lastTimestampNs == 0L) {
            lastTimestampNs = event.timestamp
            return
        }
        val dt = ((event.timestamp - lastTimestampNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastTimestampNs = event.timestamp

        // In portrait orientation: rotating wrist left/right is yaw (Z), tilting up/down is pitch (X).
        val pitchRadPerSec = event.values[0]
        val yawRadPerSec = event.values[2]

        val deadband = 0.035f
        val filteredX = if (abs(yawRadPerSec) > deadband) yawRadPerSec else 0f
        val filteredY = if (abs(pitchRadPerSec) > deadband) pitchRadPerSec else 0f

        if (filteredX == 0f && filteredY == 0f) return

        val scale = BASE_PIXELS_PER_RAD * sensitivity
        accumX += -filteredX * scale * dt
        accumY += -filteredY * scale * dt

        val dx = accumX.roundToInt()
        val dy = accumY.roundToInt()
        if (dx != 0 || dy != 0) {
            accumX -= dx
            accumY -= dy
            onDelta(dx, dy)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val BASE_PIXELS_PER_RAD = 950f
    }
}
