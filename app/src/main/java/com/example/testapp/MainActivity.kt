package ru.mai.zahar.ble

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.*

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

    var aShow by remember { mutableFloatStateOf(0f) }
    var mShow by remember { mutableFloatStateOf(0f) }
    var mAvgShow by remember { mutableFloatStateOf(0f) }
    var aAvgShow by remember { mutableFloatStateOf(0f) }
    var insideTransport by remember { mutableStateOf(false) }
    var BLEMode by remember { mutableStateOf("ENERGY_SAVE") }

    var packetsCount by remember { mutableIntStateOf(0) }

    val sensorProvider = remember { SensorProvider(context) }
    val contextManager = remember { ContextManager() }
    val bleScannerManager = remember { BLEScannerManager(context) { packetsCount++ } }

    LaunchedEffect(Unit) {
        BLEMode = bleScannerManager.updateBLE("ENERGY_SAVE")

        while(true) {
            sensorProvider.register()
            delay(200)

            repeat(6) {
                delay(1000)
                val mSix = if (sensorProvider.mCount > 0) sqrt(sensorProvider.mSum / sensorProvider.mCount) else 0f
                val aSix = if (sensorProvider.aCount > 0) sqrt(sensorProvider.aSum / sensorProvider.aCount) else 0f
                mShow = mSix
                aShow = aSix
                contextManager.mWindow.add(mSix)
                if (contextManager.mWindow.size > contextManager.mValues) contextManager.mWindow.removeFirst()

                sensorProvider.mSum = 0f; sensorProvider.mCount = 0; sensorProvider.aSum = 0f; sensorProvider.aCount = 0
            }

            sensorProvider.unregister()

            var statusChanged = false
            while (!statusChanged) {
                sensorProvider.mLast = 0f

                sensorProvider.register()
                delay(500)
                sensorProvider.unregister()

                val result = contextManager.processMetrics(
                    sensorProvider.mSum, sensorProvider.mCount,
                    sensorProvider.aSum, sensorProvider.aCount,
                    BLEMode
                )

                mShow = result.mRMS
                aShow = result.aRMS
                mAvgShow = result.mAvg5s
                aAvgShow = result.aAvg5s
                insideTransport = result.insideTransport

                if (result.resultBLEMode != BLEMode) {
                    BLEMode = bleScannerManager.updateBLE(result.resultBLEMode)
                    statusChanged = true
                }

                sensorProvider.mSum = 0f; sensorProvider.mCount = 0; sensorProvider.aSum = 0f; sensorProvider.aCount = 0
                delay(500)
            }

            when (BLEMode) {
                "FAST_MESH" -> {
                    delay(1_000L)
                    BLEMode = bleScannerManager.updateBLE("BALANCED")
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