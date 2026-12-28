package com.nimrc.piano.midi

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nimrc.piano.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

enum class Transport(val zh: String) { USB("USB"), BLUETOOTH("蓝牙"), VIRTUAL("虚拟") }

data class DeviceSummary(
    val id: Int,
    val name: String,
    /** What fits in the top bar: the product without the maker, e.g. "P-Series". */
    val short: String,
    val transport: Transport,
    /** Ports that send to us: the keys. */
    val outputs: Int,
    /** Ports we can send to: the keyboard's own sound. */
    val inputs: Int,
)

enum class ConnectionStatus { NO_DEVICE, CONNECTING, CONNECTED, LOST }

data class MidiState(
    val supported: Boolean = true,
    val devices: List<DeviceSummary> = emptyList(),
    val connected: DeviceSummary? = null,
    val status: ConnectionStatus = ConnectionStatus.NO_DEVICE,
    /** The device that went away, while waiting for it to come back. */
    val lost: String? = null,
    val error: String? = null,
) {
    val canSend: Boolean get() = connected != null && connected.inputs > 0
}

/**
 * Finds MIDI keyboards through MidiManager, connects to one automatically, and reconnects
 * when one is plugged back in. USB needs no permission prompt: the system MIDI service owns
 * the USB device.
 */
class MidiController(context: Context, private val onMessage: (MidiMessage, Long) -> Unit) {
    private val appContext = context.applicationContext
    private val manager: MidiManager? = context.getSystemService(MidiManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(MidiState(supported = manager != null))
    val state: StateFlow<MidiState> = _state.asStateFlow()

    private var device: MidiDevice? = null
    private var outPort: MidiOutputPort? = null
    private var inPort: MidiInputPort? = null
    private var connecting: Int? = null
    private var started = false

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) {
            refreshDevices()
            if (_state.value.connected == null && connecting == null && usable(info)) connect(info)
        }

        override fun onDeviceRemoved(info: MidiDeviceInfo) {
            refreshDevices()
            val current = _state.value.connected
            if (current != null && current.id == info.id) {
                close()
                _state.update { it.copy(connected = null, status = ConnectionStatus.LOST, lost = current.name) }
                autoConnect()
            }
        }
    }

    fun start() {
        val m = manager ?: return
        if (started) return
        started = true
        m.registerDeviceCallback(MidiManager.TRANSPORT_MIDI_BYTE_STREAM, { handler.post(it) }, callback)
        refreshDevices()
        autoConnect()
    }

    fun stop() {
        if (!started) return
        started = false
        manager?.unregisterDeviceCallback(callback)
        close()
        _state.update { it.copy(connected = null, status = ConnectionStatus.NO_DEVICE) }
    }

    fun connect(id: Int) {
        deviceInfos().firstOrNull { it.id == id }?.let(::connect)
    }

    fun connectBluetooth(bt: BluetoothDevice) {
        val m = manager ?: return
        close()
        _state.update { it.copy(status = ConnectionStatus.CONNECTING, error = null) }
        m.openBluetoothDevice(bt, { dev ->
            if (dev == null) {
                _state.update { it.copy(status = ConnectionStatus.NO_DEVICE, error = appContext.getString(R.string.midi_error_ble_connect_failed)) }
            } else {
                attach(dev)
            }
        }, handler)
    }

    /** Sends raw bytes to the keyboard, scheduled at [timestampNanos]. False when there is no MIDI in. */
    fun send(bytes: ByteArray, timestampNanos: Long = System.nanoTime()): Boolean {
        val port = inPort ?: return false
        return try {
            port.send(bytes, 0, bytes.size, timestampNanos)
            true
        } catch (e: IOException) {
            Log.w(TAG, "send failed", e)
            false
        }
    }

    private fun autoConnect() {
        val candidates = deviceInfos().filter(::usable)
        val best = candidates.minByOrNull {
            when (it.type) {
                MidiDeviceInfo.TYPE_USB -> 0
                MidiDeviceInfo.TYPE_BLUETOOTH -> 1
                else -> 2
            }
        } ?: return
        connect(best)
    }

    private fun usable(info: MidiDeviceInfo) = info.outputPortCount > 0

    private fun connect(info: MidiDeviceInfo) {
        val m = manager ?: return
        close()
        connecting = info.id
        _state.update { it.copy(status = ConnectionStatus.CONNECTING, error = null) }
        m.openDevice(info, { dev ->
            connecting = null
            if (dev == null) {
                _state.update { it.copy(status = ConnectionStatus.NO_DEVICE, error = appContext.getString(R.string.midi_error_cannot_open, nameOf(info))) }
            } else {
                attach(dev)
            }
        }, handler)
    }

    private fun attach(dev: MidiDevice) {
        val info = dev.info
        val out = if (info.outputPortCount > 0) dev.openOutputPort(0) else null
        if (out == null) {
            dev.close()
            _state.update { it.copy(status = ConnectionStatus.NO_DEVICE, error = appContext.getString(R.string.midi_error_no_readable_output, nameOf(info))) }
            return
        }
        val parser = MidiParser()
        out.connect(object : MidiReceiver() {
            override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                parser.feed(msg, offset, count) { onMessage(it, timestamp) }
            }
        })
        device = dev
        outPort = out
        inPort = if (info.inputPortCount > 0) dev.openInputPort(0) else null
        val summary = summarize(info).copy(inputs = if (inPort != null) info.inputPortCount else 0)
        _state.update { it.copy(connected = summary, status = ConnectionStatus.CONNECTED, lost = null, error = null) }
        refreshDevices()
    }

    private fun close() {
        runCatching { outPort?.close() }
        runCatching { inPort?.close() }
        runCatching { device?.close() }
        outPort = null
        inPort = null
        device = null
    }

    private fun refreshDevices() {
        _state.update { s -> s.copy(devices = deviceInfos().map(::summarize)) }
    }

    private fun deviceInfos(): List<MidiDeviceInfo> {
        val m = manager ?: return emptyList()
        return m.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
    }

    private fun summarize(info: MidiDeviceInfo) = DeviceSummary(
        id = info.id,
        name = nameOf(info),
        short = info.properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT)?.takeIf { it.isNotBlank() } ?: nameOf(info),
        transport = when (info.type) {
            MidiDeviceInfo.TYPE_USB -> Transport.USB
            MidiDeviceInfo.TYPE_BLUETOOTH -> Transport.BLUETOOTH
            else -> Transport.VIRTUAL
        },
        outputs = info.outputPortCount,
        inputs = info.inputPortCount,
    )

    private fun nameOf(info: MidiDeviceInfo): String {
        val p = info.properties
        return p.getString(MidiDeviceInfo.PROPERTY_NAME)
            ?: listOfNotNull(p.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER), p.getString(MidiDeviceInfo.PROPERTY_PRODUCT))
                .joinToString(" ").ifBlank { appContext.getString(R.string.midi_device_default_name) }
    }

    companion object {
        private const val TAG = "MidiController"
    }
}
