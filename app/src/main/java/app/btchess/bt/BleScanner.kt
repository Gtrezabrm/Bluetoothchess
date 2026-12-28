package app.btchess.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.os.SystemClock
import app.btchess.R
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Guest side: lists the hosts nearby, by their player name. */
@SuppressLint("MissingPermission")
class BleScanner(context: Context) {
    private val ctx = context.applicationContext
    private val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter get() = mgr?.adapter

    private companion object {
        const val SEEN_TTL_MS = 6_000L
    }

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
                val raw = rec?.getManufacturerSpecificData(Ble.MFR_ID)
                val name = raw?.toString(Charsets.UTF_8)?.trim().orEmpty()
                    .ifEmpty { r.device.address.takeLast(5) }
                val p = Peer(name, r.device.address, r.device, r.rssi)
                val isNew = synchronized(seen) {
                    val new = seen[p.address] == null
                    if (new) log("found $name ${p.address.takeLast(5)} ${r.rssi} dBm")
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
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(Ble.SERVICE)).build())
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
}
