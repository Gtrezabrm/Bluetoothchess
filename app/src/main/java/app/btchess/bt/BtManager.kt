package app.btchess.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

sealed interface ScanEvent {
    /** Any nearby device (used by the "show all devices" list). */
    data class Found(val peer: Peer) : ScanEvent

    /** Radio discovery finished; SDP probing of candidates starts. */
    data object DiscoveryDone : ScanEvent

    /** Confirmed: this phone is hosting a Bluetooth Chess game. */
    data class Host(val peer: Peer) : ScanEvent

    /** Everything finished. */
    data object Done : ScanEvent
}

/**
 * Classic Bluetooth (RFCOMM) host / join / discovery.
 * Insecure RFCOMM is used on purpose: no pairing dialog is needed, just tap and play.
 * Callers must make sure runtime permissions are granted first (MainActivity does).
 */
@SuppressLint("MissingPermission")
class BtManager(private val ctx: Context) {
    private val adapter: BluetoothAdapter? = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    @Volatile
    private var server: BluetoothServerSocket? = null
    private var receiver: BroadcastReceiver? = null

    fun bonded(): List<Peer> = try {
        adapter?.bondedDevices.orEmpty().map { Peer(it.name ?: it.address, it.address, true, it) }
    } catch (e: SecurityException) {
        emptyList()
    }

    /** Host: blocks until a friend connects. Returns null on failure or cancel. */
    suspend fun accept(): BtLink? = withContext(Dispatchers.IO) {
        try {
            val s = adapter?.listenUsingInsecureRfcommWithServiceRecord("BluetoothChess", APP_UUID)
                ?: return@withContext null
            server = s
            val sock = s.accept()
            try {
                s.close()
            } catch (_: IOException) {
            }
            server = null
            BtLink(sock)
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }
    }

    fun stopListening() {
        try {
            server?.close()
        } catch (_: IOException) {
        }
        server = null
    }

    /** Guest: connect to a host (two attempts, classic Bluetooth is flaky on the first try). */
    suspend fun connect(p: Peer): BtLink? = withContext(Dispatchers.IO) {
        stopDiscovery()
        var result: BtLink? = null
        var attempt = 0
        while (result == null && attempt < 2) {
            attempt++
            var sock: BluetoothSocket? = null
            try {
                sock = p.device.createInsecureRfcommSocketToServiceRecord(APP_UUID)
                sock.connect()
                result = BtLink(sock)
            } catch (e: IOException) {
                try {
                    sock?.close()
                } catch (_: IOException) {
                }
                Thread.sleep(500)
            } catch (e: SecurityException) {
                break
            }
        }
        result
    }

    fun startDiscovery(onFound: (Peer) -> Unit, onDone: () -> Unit) {
        stopDiscovery()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = deviceFrom(i) ?: return
                        val n = try {
                            d.name
                        } catch (e: SecurityException) {
                            null
                        }
                        onFound(Peer(n ?: d.address, d.address, d.bondState == BluetoothDevice.BOND_BONDED, d))
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> onDone()
                }
            }
        }
        receiver = r
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(ctx, r, filter, ContextCompat.RECEIVER_EXPORTED)
        val started = try {
            adapter?.startDiscovery() == true
        } catch (e: SecurityException) {
            false
        }
        if (!started) onDone()
    }

    fun stopDiscovery() {
        try {
            adapter?.cancelDiscovery()
        } catch (_: SecurityException) {
        }
        receiver?.let {
            try {
                ctx.unregisterReceiver(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        receiver = null
    }

    private fun likelyPhone(d: BluetoothDevice): Boolean {
        val major = try {
            d.bluetoothClass?.majorDeviceClass
        } catch (e: SecurityException) {
            null
        }
        return major == null || major == BluetoothClass.Device.Major.PHONE ||
            major == BluetoothClass.Device.Major.UNCATEGORIZED ||
            major == BluetoothClass.Device.Major.COMPUTER
    }

    @Suppress("DEPRECATION")
    private fun uuidsFrom(i: Intent, d: BluetoothDevice?): List<ParcelUuid> {
        val fromIntent = i.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
            ?.filterIsInstance<ParcelUuid>().orEmpty()
        if (fromIntent.isNotEmpty()) return fromIntent
        return try {
            d?.uuids?.toList().orEmpty()
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /**
     * Discovery followed by one-by-one SDP probing: only phones that publish our service UUID
     * (= are hosting a game) are reported as [ScanEvent.Host]. Cancelling the collector cleans up.
     */
    fun scan(): Flow<ScanEvent> = callbackFlow {
        val seen = java.util.Collections.synchronizedMap(LinkedHashMap<String, Peer>())
        val sdp = Channel<Pair<String, Boolean>>(Channel.UNLIMITED)
        val finished = CompletableDeferred<Unit>()

        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = deviceFrom(i) ?: return
                        val n = i.getStringExtra(BluetoothDevice.EXTRA_NAME)
                            ?: try {
                                d.name
                            } catch (e: SecurityException) {
                                null
                            }
                        val p = Peer(
                            n?.takeIf { it.isNotBlank() } ?: d.address,
                            d.address,
                            d.bondState == BluetoothDevice.BOND_BONDED,
                            d,
                        )
                        if (seen.put(p.address, p) == null) trySend(ScanEvent.Found(p))
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> finished.complete(Unit)
                    BluetoothDevice.ACTION_UUID -> {
                        val d = deviceFrom(i) ?: return
                        sdp.trySend(d.address to uuidsFrom(i, d).any { it.uuid == APP_UUID })
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_UUID)
        }
        ContextCompat.registerReceiver(ctx, r, filter, ContextCompat.RECEIVER_EXPORTED)

        val started = try {
            adapter?.cancelDiscovery()
            adapter?.startDiscovery() == true
        } catch (e: SecurityException) {
            false
        }
        if (!started) finished.complete(Unit)

        launch(Dispatchers.IO) {
            finished.await()
            try {
                adapter?.cancelDiscovery()
            } catch (_: SecurityException) {
            }
            trySend(ScanEvent.DiscoveryDone)
            val candidates = synchronized(seen) { seen.values.toList() }
                .filter { likelyPhone(it.device) }
                .take(8)
            for (p in candidates) {
                while (sdp.tryReceive().isSuccess) {
                    // drop stale answers
                }
                val ok = try {
                    p.device.fetchUuidsWithSdp()
                } catch (e: SecurityException) {
                    false
                }
                if (!ok) continue
                val isHost = withTimeoutOrNull(7_000) {
                    var res: Boolean? = null
                    while (res == null) {
                        val (addr, has) = sdp.receive()
                        if (addr == p.address) res = has
                    }
                    res
                } ?: false
                if (isHost) trySend(ScanEvent.Host(p))
            }
            trySend(ScanEvent.Done)
            close()
        }

        awaitClose {
            try {
                adapter?.cancelDiscovery()
            } catch (_: SecurityException) {
            }
            try {
                ctx.unregisterReceiver(r)
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun deviceFrom(i: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) {
            i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
}
