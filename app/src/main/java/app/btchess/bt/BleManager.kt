package app.btchess.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import app.btchess.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Pairing-free discovery and play over Bluetooth Low Energy.
 *
 * Host: runs a GATT server and advertises our service UUID; the player's name rides along in the scan
 * response (manufacturer data), so nothing about the phone's Bluetooth name has to change.
 * Guest: scans silently for that UUID, lists the hosts by player name, and connects as GATT client.
 * Both ends then speak the same newline protocol as before through [GattLink].
 */
@SuppressLint("MissingPermission")
class BleManager(context: Context) {
    private val ctx = context.applicationContext
    private val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter get() = mgr?.adapter

    val isEnabled: Boolean get() = adapter?.isEnabled == true

    companion object {
        private const val TAG = "BtChess"
        val SERVICE: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b11")
        val RX: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b12") // guest -> host (write)
        val TX: UUID = UUID.fromString("7b1d6c1e-5d3a-4a52-9c1f-6f0f3c2a9b13") // host -> guest (notify)
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val MFR_ID = 0xFFFF
        private const val WANT_MTU = 185
        private const val SEEN_TTL_MS = 6_000L
    }

    // ============================================================ host

    @Volatile
    private var server: BluetoothGattServer? = null
    private var advCb: AdvertiseCallback? = null
    @Volatile private var readvertise: (() -> Unit)? = null
    private var hostLink: HostLink? = null
    private var hostReady: CompletableDeferred<Link>? = null
    @Volatile private var hostDevice: BluetoothDevice? = null

    @Volatile
    var hostStatus = R.string.bt_starting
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
                    s.notifyCharacteristicChanged(d, c, true, chunk) == 0
                } else {
                    c.value = chunk
                    s.notifyCharacteristicChanged(d, c, true)
                }
            } catch (_: Exception) {
                false
            }
        }

        override fun release() {
            if (hostLink === this) shutdownHost()
        }
    }

    private fun nameBytes(name: String, max: Int): ByteArray {
        var out = name.trim()
        while (out.isNotEmpty() && out.toByteArray(Charsets.UTF_8).size > max) out = out.dropLast(1)
        return out.toByteArray(Charsets.UTF_8)
    }

    /** Starts the GATT server and advertising. The returned deferred completes when a guest is fully connected. */
    fun startHost(player: String): CompletableDeferred<Link>? {
        shutdownHost()
        val a = adapter
        val m = mgr
        if (a == null || m == null || !a.isEnabled) {
            hostStatus = R.string.bt_off
            return null
        }
        val adv = try { a.bluetoothLeAdvertiser } catch (_: SecurityException) { null }
        if (adv == null) {
            hostStatus = R.string.bt_no_advertise
            return null
        }
        val ready = CompletableDeferred<Link>()
        hostReady = ready
        val link = HostLink()
        hostLink = link

        val rx = BluetoothGattCharacteristic(
            RX,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val tx = BluetoothGattCharacteristic(
            TX, BluetoothGattCharacteristic.PROPERTY_INDICATE, BluetoothGattCharacteristic.PERMISSION_READ,
        )
        tx.addDescriptor(
            BluetoothGattDescriptor(CCCD, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE),
        )
        link.tx = tx
        val svc = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        svc.addCharacteristic(rx)
        svc.addCharacteristic(tx)

        val chunks = java.util.concurrent.ConcurrentHashMap<String, Int>() // MTU payload per connected device
        val cb = object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, service: BluetoothGattService) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    Log.w(TAG, "GATT service failed $status")
                    hostStatus = R.string.bt_host_error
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
                if (ours && characteristic.uuid == RX && value != null) link.feed(value)
                if (responseNeeded) respond(device, requestId, ours, offset, value)
            }

            override fun onDescriptorWriteRequest(
                device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
                preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
            ) {
                val free = hostDevice == null || hostDevice?.address == device.address
                if (responseNeeded) respond(device, requestId, free, offset, value)
                if (free && descriptor.uuid == CCCD && value != null && value.isNotEmpty() && value[0].toInt() != 0) {
                    hostDevice = device
                    link.device = device
                    chunks[device.address]?.let { link.chunkSize = it }
                    stopAdvertising()
                    hostStatus = R.string.bt_connected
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
            Log.w(TAG, "openGattServer failed", e)
            hostStatus = R.string.bt_host_error
            null
        }
        if (s == null) {
            shutdownHost()
            return null
        }
        server = s
        hostStatus = R.string.bt_starting
        val added = try { s.addService(svc) } catch (_: SecurityException) { false }
        if (!added) {
            hostStatus = R.string.bt_host_error
            shutdownHost()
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
            .addServiceUuid(ParcelUuid(SERVICE))
            .build()
        val resp = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addManufacturerData(MFR_ID, nameBytes(player, 24))
            .build()
        advCb?.let { try { adv.stopAdvertising(it) } catch (_: Exception) {} }
        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                hostStatus = R.string.bt_waiting
            }

            override fun onStartFailure(errorCode: Int) {
                if (errorCode == ADVERTISE_FAILED_ALREADY_STARTED) return
                Log.w(TAG, "advertising failed $errorCode")
                hostStatus = R.string.bt_host_error
                hostReady?.completeExceptionally(IllegalStateException("advertising failed $errorCode"))
            }
        }
        advCb = cb
        try {
            adv.startAdvertising(settings, data, resp, cb)
        } catch (e: Exception) {
            Log.w(TAG, "startAdvertising", e)
            hostStatus = R.string.bt_host_error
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
    fun shutdownHost() {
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

    // ============================================================ guest: scan

    private class Seen(var peer: Peer, var at: Long)

    /** Silent background scan: emits the current list of nearby hosts (named by their app player name). */
    fun scan(log: (String) -> Unit, note: (Int) -> Unit): Flow<List<Peer>> = callbackFlow {
        val sc = adapter?.bluetoothLeScanner
        if (sc == null) {
            note(R.string.scan_off)
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val seen = HashMap<String, Seen>()
        fun publish() {
            val now = SystemClock.elapsedRealtime()
            val list = synchronized(seen) {
                seen.values.removeAll { now - it.at > SEEN_TTL_MS }
                seen.values.map { it.peer }.sortedByDescending { it.rssi }
            }
            trySend(list)
        }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) {
                val rec = r.scanRecord
                val raw = rec?.getManufacturerSpecificData(MFR_ID)
                val name = raw?.toString(Charsets.UTF_8)?.trim().orEmpty()
                    .ifEmpty { r.device.address.takeLast(5) }
                val p = Peer(name, r.device.address, r.device, r.rssi)
                val isNew = synchronized(seen) {
                    val new = seen[p.address] == null
                    if (new) log("found $name ${p.address} ${r.rssi} dBm")
                    seen[p.address] = Seen(p, SystemClock.elapsedRealtime())
                    new
                }
                // results arrive many times a second: redraw at once only for a new host
                if (isNew) publish()
            }

            override fun onScanFailed(errorCode: Int) {
                log("scan failed $errorCode")
                note(
                    when (errorCode) {
                        ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> R.string.scan_busy
                        ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY -> R.string.scan_throttled
                        else -> R.string.scan_failed
                    },
                )
            }
        }
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            sc.startScan(filters, settings, cb)
            log("scan started (BLE, service filter)")
        } catch (e: Exception) {
            log("cannot scan: ${e.message}")
            note(R.string.scan_failed)
        }
        val pruner = launch {
            while (isActive) {
                delay(1_500)
                publish()
            }
        }
        awaitClose {
            pruner.cancel()
            try {
                sc.stopScan(cb)
            } catch (_: Exception) {
            }
        }
    }

    // ============================================================ guest: connect

    private inner class ClientLink(name: String) : GattLink(name) {
        var gatt: BluetoothGatt? = null
        var rx: BluetoothGattCharacteristic? = null

        @Suppress("DEPRECATION")
        override fun writeChunk(chunk: ByteArray): Boolean {
            val g = gatt ?: return false
            val c = rx ?: return false
            return try {
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeCharacteristic(c, chunk, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == 0
                } else {
                    c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    c.value = chunk
                    g.writeCharacteristic(c)
                }
            } catch (_: Exception) {
                false
            }
        }

        override fun release() {
            try {
                gatt?.disconnect()
                gatt?.close()
            } catch (_: Exception) {
            }
            gatt = null
        }
    }

    /** Connects to a listed host. Null on failure; [log] receives the reasons. */
    suspend fun connect(p: Peer, log: (String) -> Unit): Link? = withContext(Dispatchers.IO) {
        for (attempt in 1..2) {
            val link = ClientLink(p.name)
            val ready = CompletableDeferred<Boolean>()
            val cb = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                        if (!g.requestMtu(WANT_MTU)) g.discoverServices()
                    } else {
                        log("gatt state=$newState status=$status")
                        if (!ready.isCompleted) ready.complete(false) else link.remoteLost()
                    }
                }

                override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                    if (status == BluetoothGatt.GATT_SUCCESS) link.chunkSize = (mtu - 3).coerceIn(20, 180)
                    g.discoverServices()
                }

                @Suppress("DEPRECATION")
                override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                    val svc = g.getService(SERVICE)
                    val rxc = svc?.getCharacteristic(RX)
                    val txc = svc?.getCharacteristic(TX)
                    val cccd = txc?.getDescriptor(CCCD)
                    if (status != BluetoothGatt.GATT_SUCCESS || rxc == null || txc == null || cccd == null) {
                        log("services missing status=$status")
                        ready.complete(false)
                        return
                    }
                    link.rx = rxc
                    g.setCharacteristicNotification(txc, true)
                    val ok = if (Build.VERSION.SDK_INT >= 33) {
                        g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE) == 0
                    } else {
                        cccd.value = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                        g.writeDescriptor(cccd)
                    }
                    if (!ok) ready.complete(false)
                }

                override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                    ready.complete(status == BluetoothGatt.GATT_SUCCESS)
                }

                override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                    link.opDone(status == BluetoothGatt.GATT_SUCCESS)
                }

                // API 33+
                override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                    link.feed(value)
                }

                // API < 33
                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                    if (Build.VERSION.SDK_INT < 33) c.value?.let { link.feed(it) }
                }
            }
            try {
                link.gatt = p.device.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
            } catch (e: Exception) {
                log("connectGatt: ${e.message}")
                return@withContext null
            }
            val ok = try {
                withTimeoutOrNull(10_000) { ready.await() } == true
            } catch (e: kotlinx.coroutines.CancellationException) {
                link.close()
                throw e
            }
            if (ok) return@withContext link
            log("attempt $attempt failed")
            link.close()
            delay(600)
        }
        null
    }
}
