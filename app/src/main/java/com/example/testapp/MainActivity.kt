package com.example.testapp

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.*
import android.hardware.*
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.*

private var mSum = 0f
private var mCount = 0
private var aSum = 0f
private var aCount = 0
private var currentAdvertiseCallback: AdvertiseCallback? = null

class MainActivity : ComponentActivity() {
    private val permissionsGiven = mutableStateOf(false)
    private val permissions = arrayOf(
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.ACCESS_FINE_LOCATION
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val launcher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
            permissionsGiven.value = r.values.all { it }
        }
        launcher.launch(permissions)

        setContent {
                if (permissionsGiven.value) {
                    MainScreen()
                } else {
                    Text("Need Permissions")
                }

        }
    }
}

@Composable
fun MainScreen() {
    val context = LocalContext.current

    var aShow by remember { mutableFloatStateOf(0f) }
    var mShow by remember { mutableFloatStateOf(0f) }
    var mAvgShow by remember { mutableFloatStateOf(0f) }
    var insideTransport by remember { mutableStateOf(false) }
    var BLEMode by remember { mutableStateOf("ENERGY_SAVE") }

    val threshold = 0.15f
    val mWindow = remember { ArrayDeque<Float>() }
    val mValues = 15
    var transportStartThreshold by remember { mutableIntStateOf(0) }
    var transportEndThreshold by remember { mutableIntStateOf(0) }

    val bluetoothManager = remember { context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }
    val advertiser = bluetoothManager.adapter?.bluetoothLeAdvertiser
    val sensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }

    val sensorListener = remember {
        object : SensorEventListener {
            private var mLast = 0f
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    val x = event.values[0]
                    val y = event.values[1]
                    val z = event.values[2]
                    val a = sqrt(x*x + y*y + z*z)
                    val diff = abs(a - SensorManager.GRAVITY_EARTH)
                    aSum += diff * diff; aCount++
                } else if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
                    val x = event.values[0]
                    val y = event.values[1]
                    val z = event.values[2]
                    val m = sqrt(x*x + y*y + z*z)
                    if (mLast != 0f) {
                        val diff = abs(m - mLast)
                        mSum += diff * diff; mCount++
                    }
                    mLast = m
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
    }

    @SuppressLint("MissingPermission")
    fun updateBLE(isFast: Boolean) {
        try {
            currentAdvertiseCallback?.let { advertiser?.stopAdvertising(it) }
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(if (isFast) AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY else AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
                .setConnectable(false).build()
            val data = AdvertiseData.Builder()
                .addServiceUuid(ParcelUuid.fromString("b703abd3-fd25-49a8-a479-603255c9ef49")).build()
            val newCallback = object : AdvertiseCallback() {}
            currentAdvertiseCallback = newCallback
            advertiser?.startAdvertising(settings, data, newCallback)
            BLEMode = if (isFast) "FAST_MESH" else "ENERGY_SAVE"
        } catch (e: Exception) {}
    }

    LaunchedEffect(Unit) {
        updateBLE(false)
        while(true) {
            sensorManager.registerListener(sensorListener, sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), 200_000)
            sensorManager.registerListener(sensorListener, sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD), 200_000)

            repeat(6) {
                delay(1000)
                val mSix = if (mCount > 0) sqrt(mSum / mCount) else 0f
                val aSix = if (aCount > 0) sqrt(aSum / aCount) else 0f
                mShow = mSix; aShow = aSix
                mWindow.add(mSix); if (mWindow.size > mValues) mWindow.removeFirst()
                mSum = 0f; mCount = 0; aSum = 0f; aCount = 0
            }

            var statusChanged = false
            while (!statusChanged) {
                delay(1000)
                val mRMS = if (mCount > 0) sqrt(mSum / mCount) else 0f
                val aRMS = if (aCount > 0) sqrt(aSum / aCount) else 0f
                mShow = mRMS; aShow = aRMS
                mWindow.add(mRMS); if (mWindow.size > mValues) mWindow.removeFirst()

                val mAvg5s = if (mWindow.size >= 5) {
                    val s = mWindow.size
                    (mWindow[s-1] + mWindow[s-2] + mWindow[s-3] + mWindow[s-4] + mWindow[s-5]) / 5f
                } else 0f
                mAvgShow = mAvg5s

                if (mRMS > 0.3f) {
                    transportStartThreshold = (transportStartThreshold + 1).coerceAtMost(6)
                    if (transportStartThreshold >= 6) insideTransport = true
                } else transportStartThreshold = 0

                if (insideTransport) {
                    if (aRMS > 1.0f && mRMS < 0.4f) {
                        transportEndThreshold++
                        if (transportEndThreshold >= 30) { insideTransport = false; transportEndThreshold = 0 }
                    } else transportEndThreshold = 0
                }

                val resultBLEMode = if (insideTransport) {
                    if (mAvg5s < threshold) "FAST_MESH"
                    else "ENERGY_SAVE"
                } else {
                    if (aRMS > 1.1f) "FAST_MESH" else "ENERGY_SAVE"
                }

                if (resultBLEMode != BLEMode) {
                    updateBLE(resultBLEMode == "FAST_MESH")
                    statusChanged = true
                }
                mSum = 0f; mCount = 0; aSum = 0f; aCount = 0
            }

            sensorManager.unregisterListener(sensorListener)
            val sleepAfter = if (BLEMode == "ENERGY_SAVE") 35_000L else 25_000L
            delay(sleepAfter)
        }
    }

    Column {
        Text("BLE_MODE: $BLEMode")
        Text("STATUS_TRANSPORT: $insideTransport")
        Text("AVG_MAG: %.3f".format(mAvgShow))
        Text("MAG_RMS: %.3f | ACC_RMS: %.3f".format(mShow, aShow))
    }
}