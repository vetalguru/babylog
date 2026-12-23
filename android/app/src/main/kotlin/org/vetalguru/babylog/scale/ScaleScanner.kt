package org.vetalguru.babylog.scale

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Listens for the scale's advertisements while collected; nothing is paired or sent. */
object ScaleScanner {
    /** What Android asks before a Bluetooth scan: the scan permission, or location before Android 12. */
    val PERMISSIONS: Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun allowed(context: Context): Boolean = PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Why there can be no scan now, or null when there can. */
    enum class Problem { NO_BLUETOOTH, OFF, NOT_ALLOWED }

    fun problem(context: Context): Problem? {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return Problem.NO_BLUETOOTH
        return when {
            !allowed(context) -> Problem.NOT_ALLOWED
            !adapter.isEnabled -> Problem.OFF
            else -> null
        }
    }

    /** The scale's readings, as they come; ends with an error when the scan fails. */
    @SuppressLint("MissingPermission") // checked by problem() before collecting
    fun readings(context: Context): Flow<MiScale.Reading> = callbackFlow {
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
        if (scanner == null) {
            close(IllegalStateException("no Bluetooth LE scanner"))
            return@callbackFlow
        }
        val key = ParcelUuid(MiScale.SERVICE)
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                MiScale.parse(result.scanRecord?.getServiceData(key))?.let { trySend(it) }
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { onScanResult(0, it) }
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("scan failed: $errorCode"))
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }
}
