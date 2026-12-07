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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

sealed interface ScanEvent {
    /** A nearby device was seen (or its name changed). */
    data class Found(val peer: Peer) : ScanEvent

    /** Radio discovery finished or was cut short because a host was recognised. */
    data object DiscoveryDone : ScanEvent

    /** Now trying to connect to this candidate. */
    data class Probe(val peer: Peer) : ScanEvent

    /** Connected to a host. */
    data class Joined(val link: BtLink) : ScanEvent

    /** No host answered. */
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
    private val namePrefs = ctx.getSharedPreferences("btchess_bt", Context.MODE_PRIVATE)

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
            val l = BtLink(sock)
            if (!isActive) {
                l.close()
                null
            } else {
                l
            }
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

    /** Guest: connect to a chosen host (two attempts, classic Bluetooth is flaky on the first try). */
    suspend fun connect(p: Peer): BtLink? = withContext(Dispatchers.IO) {
        stopDiscovery()
        val l = tryConnect(p.device, 2)
        if (!isActive) {
            l?.close()
            null
        } else {
            l
        }
    }

    /** Host: show up as "BTChess:<player>" so guests recognise this phone instantly. */
    fun advertise(player: String) {
        val a = adapter ?: return
        try {
            val cur = a.name ?: return
            if (!cur.startsWith(NAME_PREFIX)) namePrefs.edit().putString("orig", cur).apply()
            a.name = NAME_PREFIX + player.take(18)
        } catch (_: SecurityException) {
        }
    }

    /** Put the phone's own Bluetooth name back (safe to call any time). */
    fun restoreName() {
        val orig = namePrefs.getString("orig", null) ?: return
        try {
            adapter?.name = orig
        } catch (_: SecurityException) {
        }
        namePrefs.edit().remove("orig").apply()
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

    private fun peerFrom(d: BluetoothDevice, nameExtra: String?): Peer {
        val raw = (nameExtra ?: try {
            d.name
        } catch (e: SecurityException) {
            null
        })?.takeIf { it.isNotBlank() }
        val host = raw?.startsWith(NAME_PREFIX) == true
        val shown = when {
            host -> raw!!.removePrefix(NAME_PREFIX).ifBlank { d.address }
            else -> raw ?: d.address
        }
        return Peer(shown, d.address, d.bondState == BluetoothDevice.BOND_BONDED, d, host)
    }

    /** One blocking connection attempt series. Never throws. */
    private fun tryConnect(d: BluetoothDevice, attempts: Int): BtLink? {
        try {
            adapter?.cancelDiscovery()
        } catch (_: SecurityException) {
        }
        for (n in 0 until attempts) {
            var sock: BluetoothSocket? = null
            try {
                sock = d.createInsecureRfcommSocketToServiceRecord(APP_UUID)
                sock.connect()
                return BtLink(sock)
            } catch (e: IOException) {
                try {
                    sock?.close()
                } catch (_: IOException) {
                }
                if (n < attempts - 1) Thread.sleep(500)
            } catch (e: SecurityException) {
                return null
            }
        }
        return null
    }

    /**
     * Finds a game by itself: discovery (stopped early as soon as a phone named "BTChess:..." shows
     * up), then it tries to connect to the candidates one by one. The first phone that really
     * hosts a game answers and we are joined. Cancelling the collector cleans everything up.
     */
    fun scan(): Flow<ScanEvent> = callbackFlow {
        val seen = java.util.Collections.synchronizedMap(LinkedHashMap<String, Peer>())
        val finished = CompletableDeferred<Unit>()
        val fast = CompletableDeferred<Unit>()

        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = deviceFrom(i) ?: return
                        val p = peerFrom(d, i.getStringExtra(BluetoothDevice.EXTRA_NAME))
                        val prev = seen.put(p.address, p)
                        if (prev == null || prev.name != p.name || prev.host != p.host) trySend(ScanEvent.Found(p))
                        if (p.host) fast.complete(Unit)
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> finished.complete(Unit)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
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
            while (!finished.isCompleted && !fast.isCompleted) delay(100)
            try {
                adapter?.cancelDiscovery()
            } catch (_: SecurityException) {
            }
            trySend(ScanEvent.DiscoveryDone)
            val snapshot = synchronized(seen) { seen.values.toList() }
            val ordered = (
                snapshot.filter { it.host } +
                    snapshot.filter { !it.host && likelyPhone(it.device) }.sortedByDescending { it.paired }
                ).take(12)
            for (p in ordered) {
                if (!isActive) return@launch
                trySend(ScanEvent.Probe(p))
                val link = tryConnect(p.device, if (p.host) 2 else 1)
                if (!isActive) {
                    link?.close()
                    return@launch
                }
                if (link != null) {
                    trySend(ScanEvent.Joined(link))
                    close()
                    return@launch
                }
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
