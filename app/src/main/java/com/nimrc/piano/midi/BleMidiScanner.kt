package com.nimrc.piano.midi

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import com.nimrc.piano.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class BleCandidate(val address: String, val name: String, val device: BluetoothDevice)

data class BleScanState(val scanning: Boolean = false, val found: List<BleCandidate> = emptyList(), val error: String? = null)

/** Scans for BLE MIDI keyboards (MIDI service UUID); connecting goes through MidiManager. */
class BleMidiScanner(context: Context) {
    private val appContext = context.applicationContext
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(BleScanState())
    val state: StateFlow<BleScanState> = _state.asStateFlow()

    private val callback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val d = result.device
            val name = result.scanRecord?.deviceName ?: runCatching { d.name }.getOrNull() ?: d.address
            _state.update { s ->
                if (s.found.any { it.address == d.address }) s else s.copy(found = s.found + BleCandidate(d.address, name, d))
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _state.update { it.copy(scanning = false, error = appContext.getString(R.string.ble_error_scan_failed, errorCode)) }
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        if (scanner == null) {
            _state.update { it.copy(error = appContext.getString(R.string.ble_error_disabled)) }
            return
        }
        _state.value = BleScanState(scanning = true)
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(MIDI_SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(listOf(filter), settings, callback) }
            .onFailure { e -> _state.update { it.copy(scanning = false, error = e.message) } }
        handler.postDelayed(::stop, 12_000)
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        handler.removeCallbacksAndMessages(null)
        if (_state.value.scanning) runCatching { adapter?.bluetoothLeScanner?.stopScan(callback) }
        _state.update { it.copy(scanning = false) }
    }

    companion object {
        val MIDI_SERVICE: java.util.UUID = java.util.UUID.fromString("03B80E5A-EDE8-4B33-A751-6CE34EC4C700")

        val permissions: Array<String> = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    }
}
