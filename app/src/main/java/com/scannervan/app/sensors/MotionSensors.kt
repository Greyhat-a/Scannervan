package com.scannervan.app.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Compass heading and accumulated movement, only while somebody has called [start].
 * Heading is magnetic. It is only used to label deliberate position marks, never to guess
 * where a transmitter is from a single reading.
 */
@Singleton
class MotionSensors @Inject constructor(
    @ApplicationContext context: Context,
) : SensorEventListener {
    private val manager: SensorManager? = context.getSystemService(SensorManager::class.java)
    private val rotation: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val linear: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accel: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val hasHeading: Boolean get() = rotation != null
    val hasMotion: Boolean get() = linear != null || accel != null

    private val _heading = MutableStateFlow<Float?>(null)
    val heading: StateFlow<Float?> = _heading.asStateFlow()

    /** Monotonic movement measure. Compare two readings to see whether the device was carried between them. */
    private val _motionEnergy = MutableStateFlow(0.0)
    val motionEnergy: StateFlow<Double> = _motionEnergy.asStateFlow()

    private var users = 0
    private var lastMotionNs = 0L
    private val rotMatrix = FloatArray(9)
    private val remapped = FloatArray(9)
    private val orientation = FloatArray(3)

    @Synchronized
    fun start() {
        if (users++ > 0) return
        val m = manager ?: return
        lastMotionNs = 0L
        rotation?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        val motion = linear ?: accel
        motion?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    @Synchronized
    fun stop() {
        if (users == 0) return
        users--
        if (users == 0) {
            manager?.unregisterListener(this)
            _heading.value = null
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> updateHeading(event.values)
            Sensor.TYPE_LINEAR_ACCELERATION -> updateMotion(event, subtractGravity = false)
            Sensor.TYPE_ACCELEROMETER -> if (linear == null) updateMotion(event, subtractGravity = true)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun updateHeading(values: FloatArray) {
        SensorManager.getRotationMatrixFromVector(rotMatrix, values)
        SensorManager.getOrientation(rotMatrix, orientation)
        var azimuth = orientation[0]
        // Tablet held upright rather than flat: use the direction the back of the device faces.
        if (abs(orientation[1]) > 0.9f) {
            if (SensorManager.remapCoordinateSystem(rotMatrix, SensorManager.AXIS_X, SensorManager.AXIS_Z, remapped)) {
                SensorManager.getOrientation(remapped, orientation)
                azimuth = orientation[0]
            }
        }
        var deg = Math.toDegrees(azimuth.toDouble()).toFloat()
        if (deg < 0f) deg += 360f
        val old = _heading.value
        if (old == null || abs(old - deg) >= 0.5f) _heading.value = deg
    }

    private fun updateMotion(event: SensorEvent, subtractGravity: Boolean) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        var mag = sqrt(x * x + y * y + z * z).toDouble()
        if (subtractGravity) mag = abs(mag - SensorManager.GRAVITY_EARTH.toDouble())
        val now = event.timestamp
        if (lastMotionNs != 0L) {
            val dt = (now - lastMotionNs) / 1_000_000_000.0
            // Noise gate so a device resting on a table does not accumulate "movement".
            if (mag > NOISE_GATE && dt in 0.0..0.5) _motionEnergy.value = _motionEnergy.value + mag * dt
        }
        lastMotionNs = now
    }

    private companion object {
        const val NOISE_GATE = 0.4
    }
}
