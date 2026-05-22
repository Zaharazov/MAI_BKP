package ru.mai.zahar.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.os.*

class BLEScannerManager(context: Context, private val onPacketReceived: () -> Unit) {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val scanner = bluetoothManager.adapter?.bluetoothLeScanner
    private var currentScanCallback: ScanCallback? = null

    private val filter = ScanFilter.Builder()
        .setServiceUuid(ParcelUuid.fromString("b703abd3-fd25-49a8-a479-603255c9ef49"))
        .build()
    private val filters = listOf(filter)

    private val fastSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
    private val safeSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
    private val balancedSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()

    @SuppressLint("MissingPermission")
    fun updateBLE(targetMode: String): String {
        try {
            currentScanCallback?.let { scanner?.stopScan(it) }

            val settings = when (targetMode) {
                "FAST_MESH" -> fastSettings
                "BALANCED" -> balancedSettings
                else -> safeSettings
            }

            val newCallback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    onPacketReceived()
                }
            }

            currentScanCallback = newCallback
            scanner?.startScan(filters, settings, newCallback)
            return targetMode
        } catch (e: Exception) {
            return targetMode
        }
    }
}