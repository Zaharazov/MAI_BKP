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
private var currentScanCallback: ScanCallback? = null

class MainActivity : ComponentActivity() {
    private val permissionsGiven = mutableStateOf(false)
    private val permissions = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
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

    val filter = remember { ScanFilter.Builder()
        .setServiceUuid(ParcelUuid.fromString("b703abd3-fd25-49a8-a479-603255c9ef49"))
        .build() }
    val filters = remember { listOf(filter) }

    val fastSettings = remember { ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .build() }

    val safeSettings = remember { ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
        .build() }

    val balancedSettings = remember { ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
        .build() }

    var aShow by remember { mutableFloatStateOf(0f) }
    var mShow by remember { mutableFloatStateOf(0f) }
    var mAvgShow by remember { mutableFloatStateOf(0f) }
    var aAvgShow by remember { mutableFloatStateOf(0f) }
    var insideTransport by remember { mutableStateOf(false) }
    var BLEMode by remember { mutableStateOf("ENERGY_SAVE") }

    val threshold = 0.34f
    val aWindow = remember { ArrayDeque<Float>() }
    val mWindow = remember { ArrayDeque<Float>() }
    val mValues = 15
    val aValues = 10

    var transportStartThreshold by remember { mutableIntStateOf(0) }
    var transportEndThreshold by remember { mutableIntStateOf(0) }

    val bluetoothManager = remember { context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }
    val scanner = remember { bluetoothManager.adapter?.bluetoothLeScanner }
    val sensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }

    val sensorListener = remember {
        object : SensorEventListener {
            var mLast = 0f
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

    var packetsCount by remember { mutableIntStateOf(0) }

    @SuppressLint("MissingPermission")
    fun updateBLE(targetMode: String) {
        try {
            currentScanCallback?.let { scanner?.stopScan(it) }

            val settings = when (targetMode) {
                "FAST_MESH" -> fastSettings
                "BALANCED" -> balancedSettings
                else -> safeSettings
            }

            val newCallback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    packetsCount++
                }
            }

            currentScanCallback = newCallback
            scanner?.startScan(filters, settings, newCallback)
            BLEMode = targetMode
        } catch (e: Exception) {}
    }

    LaunchedEffect(Unit) {
        updateBLE("ENERGY_SAVE")
        val aSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val mSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        while(true) {
            sensorManager.registerListener(sensorListener, aSensor, 200_000)
            sensorManager.registerListener(sensorListener, mSensor, 200_000)
            delay(200)

            repeat(6) {
                delay(1000)

                val mSix = if (mCount > 0) sqrt(mSum / mCount) else 0f
                val aSix = if (aCount > 0) sqrt(aSum / aCount) else 0f
                mShow = mSix; aShow = aSix
                mWindow.add(mSix); if (mWindow.size > mValues) mWindow.removeFirst()
                mSum = 0f; mCount = 0; aSum = 0f; aCount = 0
            }

            sensorManager.unregisterListener(sensorListener)

            var statusChanged = false
            while (!statusChanged) {
                sensorListener.mLast = 0f

                sensorManager.registerListener(sensorListener, aSensor, 200_000)
                sensorManager.registerListener(sensorListener, mSensor, 200_000)
                delay(500)
                sensorManager.unregisterListener(sensorListener)

                val mRMS = if (mCount > 0) sqrt(mSum / mCount) else 0f
                val aRMS = if (aCount > 0) sqrt(aSum / aCount) else 0f
                mShow = mRMS; aShow = aRMS
                mWindow.add(mRMS); if (mWindow.size > mValues) mWindow.removeFirst()
                aWindow.add(aRMS); if (aWindow.size > aValues) aWindow.removeFirst()

                val mAvg5s = if (mWindow.isNotEmpty()) mWindow.takeLast(5).average().toFloat() else 0f
                val aAvg5s = if (aWindow.isNotEmpty()) aWindow.takeLast(5).average().toFloat() else 0f
                mAvgShow = mAvg5s
                aAvgShow = aAvg5s

                if (mRMS > 0.72f) {
                    transportStartThreshold = (transportStartThreshold + 1).coerceAtMost(6)
                    if (transportStartThreshold >= 6) insideTransport = true
                } else transportStartThreshold = 0

                if (insideTransport) {
                    if (aRMS > 2.0f && mRMS < 0.62f) {
                        transportEndThreshold++
                        if (transportEndThreshold >= 30) {
                            insideTransport = false; transportEndThreshold = 0
                        }
                    } else transportEndThreshold = 0
                }

                val resultBLEMode = if (insideTransport) {
                    if (mAvg5s < threshold) "FAST_MESH"
                    else "ENERGY_SAVE"
                } else {
                    if (aAvg5s > 2.1f) "BALANCED" else "ENERGY_SAVE"
                }

                if (resultBLEMode != BLEMode) {
                    updateBLE(resultBLEMode)
                    statusChanged = true
                }
                mSum = 0f; mCount = 0; aSum = 0f; aCount = 0
                delay(500)
            }

            when (BLEMode) {
                "FAST_MESH" -> {
                    delay(1_000L)
                    updateBLE("BALANCED")
                    delay(22_000L)
                }
                "BALANCED" -> {
                    delay(20_000L)
                }
                else -> {
                    delay(39_000L)
                }
            }
        }
    }

    Column {
        Text("BLE_MODE: $BLEMode")
        Text("STATUS_TRANSPORT: $insideTransport")

        Text("mAvgShow: $mAvgShow")
        Text("aAvgShow: $aAvgShow")

        Text("Packets detected: $packetsCount")
    }
}