package app.btchess.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import app.btchess.R
import kotlinx.coroutines.CompletableDeferred

/**
 * Host side: a GATT server that advertises our service, so guests can find this phone
 * without pairing and without changing its Bluetooth name.
 */
@SuppressLint("MissingPermission")
class BleHost(context: Context) {
    private val ctx = context.applicationContext
    private val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter get() = mgr?.adapter

    val isEnabled: Boolean get() = adapter?.isEnabled == true


    @Volatile
    private var server: BluetoothGattServer? = null
    private var advCb: AdvertiseCallback? = null
    @Volatile private var readvertise: (() -> Unit)? = null
    private var hostLink: HostLink? = null
    private var hostReady: CompletableDeferred<Link>? = null
    @Volatile private var hostDevice: BluetoothDevice? = null

    @Volatile
    var status = R.string.bt_starting
        private set

    private inner class HostLink : GattLink() {
        @Volatile
        var device: BluetoothDevice? = null
        @Volatile
        var tx: BluetoothGattCharacteristic? = null

        @Suppress("DEPRECATION")
        override fun writeChunk(chunk: ByteArray): Boolean {
            val s = server ?: return false
            val d = device ?: return false
            val c = tx ?: return false
            return try {
                if (Build.VERSION.SDK_INT >= 33) {
                    s.notifyCharacteristicChanged(d, c, true, chunk) == BluetoothStatusCodes.SUCCESS
                } else {
                    c.value = chunk
                    s.notifyCharacteristicChanged(d, c, true)
                }
            } catch (_: Exception) {
                false
            }
        }

        override fun release() {
            if (hostLink === this) shutdown()
        }
    }

    private fun nameBytes(name: String, max: Int): ByteArray {
        var out = name.trim()
        while (out.isNotEmpty() && out.toByteArray(Charsets.UTF_8).size > max) out = out.dropLast(1)
        return out.toByteArray(Charsets.UTF_8)
    }

    /** Starts the GATT server and advertising. The returned deferred completes when a guest is fully connected. */
    fun start(player: String): CompletableDeferred<Link>? {
        shutdown()
        val a = adapter
        val m = mgr
        if (a == null || m == null || !a.isEnabled) {
            status = R.string.bt_off
            return null
        }
        val adv = try { a.bluetoothLeAdvertiser } catch (_: SecurityException) { null }
        if (adv == null) {
            status = R.string.bt_no_advertise
            return null
        }
        val ready = CompletableDeferred<Link>()
        hostReady = ready
        val link = HostLink()
        hostLink = link

        val rx = BluetoothGattCharacteristic(
            Ble.RX,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val tx = BluetoothGattCharacteristic(
            Ble.TX, BluetoothGattCharacteristic.PROPERTY_INDICATE, BluetoothGattCharacteristic.PERMISSION_READ,
        )
        tx.addDescriptor(
            BluetoothGattDescriptor(Ble.CCCD, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE),
        )
        link.tx = tx
        val svc = BluetoothGattService(Ble.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        svc.addCharacteristic(rx)
        svc.addCharacteristic(tx)

        val chunks = java.util.concurrent.ConcurrentHashMap<String, Int>() // MTU payload per connected device
        val cb = object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, service: BluetoothGattService) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    Log.w(Ble.TAG, "GATT service failed $status")
                    this@BleHost.status = R.string.bt_host_error
                    return
                }
                readvertise = { startAdvertising(adv, player) }
                startAdvertising(adv, player)
            }

            // Android also reports unrelated devices here (a watch, earbuds), so nobody is
            // treated as the opponent until it subscribes to our characteristic.
            override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    // a connection stops advertising; stay visible until somebody actually subscribes
                    if (!ready.isCompleted) readvertise?.invoke()
                    return
                }
                chunks.remove(device.address)
                if (hostDevice?.address == device.address) {
                    hostDevice = null
                    link.remoteLost()
                } else if (!ready.isCompleted) {
                    readvertise?.invoke() // a guest dropped during setup: keep waiting for the next one
                }
            }

            override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
                val size = (mtu - 3).coerceIn(20, 180)
                chunks[device.address] = size
                if (hostDevice?.address == device.address) link.chunkSize = size
            }

            override fun onCharacteristicWriteRequest(
                device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
                preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
            ) {
                val ours = device.address == hostDevice?.address
                if (ours && characteristic.uuid == Ble.RX && value != null) link.feed(value)
                if (responseNeeded) respond(device, requestId, ours, offset, value)
            }

            override fun onDescriptorWriteRequest(
                device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
                preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
            ) {
                val free = hostDevice == null || hostDevice?.address == device.address
                if (responseNeeded) respond(device, requestId, free, offset, value)
                if (free && descriptor.uuid == Ble.CCCD && value != null && value.isNotEmpty() && value[0].toInt() != 0) {
                    hostDevice = device
                    link.device = device
                    chunks[device.address]?.let { link.chunkSize = it }
                    stopAdvertising()
                    status = R.string.bt_connected
                    ready.complete(link)
                }
            }

            private fun respond(device: BluetoothDevice, requestId: Int, ok: Boolean, offset: Int, value: ByteArray?) {
                val code = if (ok) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE
                try {
                    server?.sendResponse(device, requestId, code, offset, value)
                } catch (_: SecurityException) {
                }
            }

            override fun onNotificationSent(device: BluetoothDevice, status: Int) {
                link.opDone(status == BluetoothGatt.GATT_SUCCESS)
            }
        }
        val s = try {
            m.openGattServer(ctx, cb)
        } catch (e: Exception) {
            Log.w(Ble.TAG, "openGattServer failed", e)
            status = R.string.bt_host_error
            null
        }
        if (s == null) {
            shutdown()
            return null
        }
        server = s
        status = R.string.bt_starting
        val added = try { s.addService(svc) } catch (_: SecurityException) { false }
        if (!added) {
            status = R.string.bt_host_error
            shutdown()
            return null
        }
        return ready
    }

    private fun startAdvertising(adv: android.bluetooth.le.BluetoothLeAdvertiser, player: String) {
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(Ble.SERVICE))
            .build()
        val resp = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addManufacturerData(Ble.MFR_ID, nameBytes(player, 24))
            .build()
        advCb?.let { try { adv.stopAdvertising(it) } catch (_: Exception) {} }
        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                status = R.string.bt_waiting
            }

            override fun onStartFailure(errorCode: Int) {
                if (errorCode == ADVERTISE_FAILED_ALREADY_STARTED) return
                Log.w(Ble.TAG, "advertising failed $errorCode")
                status = R.string.bt_host_error
                hostReady?.completeExceptionally(IllegalStateException("advertising failed $errorCode"))
            }
        }
        advCb = cb
        try {
            adv.startAdvertising(settings, data, resp, cb)
        } catch (e: Exception) {
            Log.w(Ble.TAG, "startAdvertising", e)
            status = R.string.bt_host_error
        }
    }

    private fun stopAdvertising() {
        val cb = advCb ?: return
        advCb = null
        try {
            adapter?.bluetoothLeAdvertiser?.stopAdvertising(cb)
        } catch (_: Exception) {
        }
    }

    /** Leaves host mode completely (stops advertising, drops the GATT server). */
    fun shutdown() {
        stopAdvertising()
        try {
            // closing the server alone can leave the radio link up, so the guest would not notice
            hostDevice?.let { server?.cancelConnection(it) }
            server?.close()
        } catch (_: Exception) {
        }
        server = null
        hostDevice = null
        hostLink = null
        hostReady = null
    }
}
