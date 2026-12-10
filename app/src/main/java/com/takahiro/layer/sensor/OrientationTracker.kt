package com.takahiro.layer.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.sqrt

data class DeviceAttitude(
    val rollDeg: Float = 0f,
    val pitchDeg: Float = 0f
)

class OrientationTracker(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravitySensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _attitude = MutableStateFlow(DeviceAttitude())
    val attitude: StateFlow<DeviceAttitude> = _attitude.asStateFlow()

    private var smoothRoll = 0f
    private var smoothPitch = 0f
    private val alpha = 0.18f // EMA smoothing factor

    fun start() {
        gravitySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val gx = event.values[0]
        val gy = event.values[1]
        val gz = event.values[2]

        // Calculate roll (left-right tilt) and pitch (forward-back tilt) in degrees
        val rawRoll = Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat()
        val normG = sqrt(gx * gx + gy * gy)
        val rawPitch = Math.toDegrees(atan2(gz.toDouble(), normG.toDouble())).toFloat()

        smoothRoll += alpha * (rawRoll - smoothRoll)
        smoothPitch += alpha * (rawPitch - smoothPitch)

        _attitude.value = DeviceAttitude(
            rollDeg = smoothRoll,
            pitchDeg = smoothPitch
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}