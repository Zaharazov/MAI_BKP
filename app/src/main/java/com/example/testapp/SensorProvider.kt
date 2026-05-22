package ru.mai.zahar.ble

import android.content.Context
import android.hardware.*
import kotlin.math.*

class SensorProvider(context: Context) {
    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val aSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val mSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    var mSum = 0f
    var mCount = 0
    var aSum = 0f
    var aCount = 0
    var mLast = 0f

    val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val a = sqrt(x*x + y*y + z*z)
                val diff = abs(a - SensorManager.GRAVITY_EARTH)
                aSum += diff * diff
                aCount++
            } else if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val m = sqrt(x*x + y*y + z*z)
                if (mLast != 0f) {
                    val diff = abs(m - mLast)
                    mSum += diff * diff
                    mCount++
                }
                mLast = m
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    fun register() {
        sensorManager.registerListener(sensorListener, aSensor, 200_000)
        sensorManager.registerListener(sensorListener, mSensor, 200_000)
    }

    fun unregister() {
        sensorManager.unregisterListener(sensorListener)
    }
}