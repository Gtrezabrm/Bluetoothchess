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
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

enum class ScanPhase { BONDED, SEARCH, PROBE, IDLE }

sealed interface ScanEvent {
    /** A nearby device was seen, or its name / signal changed. */
    data class Seen(val peer: Peer) : ScanEvent

    /** One line of the diagnostic report. */
    data class Log(val line: String) : ScanEvent

    /** Which stage the scan is in; [note] explains why nothing may be found. */
    data class Phase(val phase: ScanPhase, val note: String = "") : ScanEvent

    /** Now trying to connect to this candidate. */
    data class Probe(val peer: Peer) : ScanEvent

    data class ProbeResult(val address: String, val result: String) : ScanEvent

    /** Connected to a host. */
    data class Joined(val peer: Peer, val link: BtLink) : ScanEvent

    /** No host answered. */
    data object Done : ScanEvent
}

/**
 * Classic Bluetooth (RFCOMM) host / join / discovery.
 * Insecure RFCOMM is used on purpose: no pairing dialog is needed, just tap and play.
 * Callers must make sure runtime permissions are granted first (MainActivity does).
 *
 * Finding a host never trusts names alone: paired phones are tried first, then discovery runs,
 * then candidates are probed by really connecting (the host's RFCOMM service answers).
 * A phone named "BTChess:<player>" (the host renames itself while waiting) is only a hint
 * that moves it to the front and ends discovery early.
 */
@SuppressLint("MissingPermission")
class BtManager(private val ctx: Context) {
    private val adapter: BluetoothAdapter? = ctx.getSystemService(BluetoothManager::class.java)?.adapter
    private val namePrefs = ctx.getSharedPreferences("btchess_bt", Context.MODE_PRIVATE)

    @Volatile
    private var server: BluetoothServerSocket? = null

    @Volatile
    private var inflight: BluetoothSocket? = null
    private val dog = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "bt-watchdog").apply { isDaemon = true }
    }

    // ------------------------------------------------------------ host side

    /** Start listening synchronously (so Cancel can always close it), accept later. */
    fun listen(): Boolean = try {
        stopListening()
        server = adapter?.listenUsingInsecureRfcommWithServiceRecord("BluetoothChess", APP_UUID)
        server != null
    } catch (e: Exception) {
        false
    }

    /** Host: blocks until a friend connects. Returns null on failure or cancel. */
    suspend fun accept(): BtLink? = withContext(Dispatchers.IO) {
        val s = server ?: return@withContext null
        try {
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

    /** Host: show up as "BTChess:<player>" so guests recognise this phone. Returns a status string. */
    fun advertise(player: String): String {
        val a = adapter ?: return "no adapter"
        return try {
            val cur = a.name
            if (cur != null && !cur.startsWith(NAME_PREFIX)) {
                namePrefs.edit().putString("orig", cur).apply()
            } else if (namePrefs.getString("orig", null) == null) {
                namePrefs.edit().putString("orig", Build.MODEL ?: "Phone").apply()
            }
            val ok = a.setName(NAME_PREFIX + player.take(18))
            "setName=$ok"
        } catch (e: SecurityException) {
            "setName denied"
        }
    }

    /** Put the phone's own Bluetooth name back (safe to call any time, even twice). */
    fun restoreName() {
        val a = adapter ?: return
        val orig = namePrefs.getString("orig", null) ?: return
        try {
            val cur = a.name
            if (cur != null && !cur.startsWith(NAME_PREFIX)) {
                namePrefs.edit().remove("orig").apply() // already back to normal
            } else {
                a.setName(orig) // keep "orig" until we have seen the name really change back
            }
        } catch (_: SecurityException) {
        }
    }

    /** One line for the host screen / report: name, visibility, listening. */
    fun hostStatus(): String {
        val a = adapter ?: return "no adapter"
        return try {
            val mode = when (a.scanMode) {
                BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE -> "VISIBLE"
                BluetoothAdapter.SCAN_MODE_CONNECTABLE -> "NOT visible"
                else -> "OFF"
            }
            "name='${a.name}'  $mode  listening=${server != null}"
        } catch (e: SecurityException) {
            "no Bluetooth permission"
        }
    }

    // ------------------------------------------------------------ guest side

    fun bonded(): List<Peer> = try {
        adapter?.bondedDevices.orEmpty().map { Peer(it.name ?: it.address, it.address, true, it) }
    } catch (e: SecurityException) {
        emptyList()
    }

    fun stopDiscovery() {
        try {
            adapter?.cancelDiscovery()
        } catch (_: SecurityException) {
        }
    }

    /** Guest: connect to a chosen host (manual tap in the list). */
    suspend fun connect(p: Peer): BtLink? = withContext(Dispatchers.IO) {
        stopDiscovery()
        val l = tryConnect(p.device, 2, 9_000) { }
        if (!isActive) {
            l?.close()
            null
        } else {
            l
        }
    }

    /** Blocking connection attempts with a watchdog; never throws. */
    private fun tryConnect(d: BluetoothDevice, attempts: Int, timeoutMs: Long, onErr: (String) -> Unit): BtLink? {
        try {
            adapter?.cancelDiscovery()
        } catch (_: SecurityException) {
        }
        for (n in 1..attempts) {
            var sock: BluetoothSocket? = null
            var timer: ScheduledFuture<*>? = null
            try {
                val s = d.createInsecureRfcommSocketToServiceRecord(APP_UUID)
                sock = s
                inflight = s
                timer = dog.schedule({
                    try {
                        s.close()
                    } catch (_: IOException) {
                    }
                }, timeoutMs, TimeUnit.MILLISECONDS)
                s.connect()
                timer.cancel(false)
                inflight = null
                return BtLink(s)
            } catch (e: IOException) {
                timer?.cancel(false)
                inflight = null
                try {
                    sock?.close()
                } catch (_: IOException) {
                }
                onErr("attempt $n: ${e.message}")
                if (n < attempts) Thread.sleep(700)
            } catch (e: SecurityException) {
                onErr("SecurityException ${e.message}")
                return null
            }
        }
        return null
    }

    private fun phoneish(d: BluetoothDevice): Boolean {
        if (d.type == BluetoothDevice.DEVICE_TYPE_LE) return false
        val m = d.bluetoothClass?.majorDeviceClass ?: return true
        return m == BluetoothClass.Device.Major.PHONE || m == BluetoothClass.Device.Major.COMPUTER ||
            m == BluetoothClass.Device.Major.UNCATEGORIZED || m == BluetoothClass.Device.Major.MISC
    }

    /**
     * Finds and joins a game by itself:
     *  1. paired phones are tried first (no discovery needed),
     *  2. discovery runs (ends early when a "BTChess:" named phone shows up),
     *  3. remaining candidates are probed one by one, named hosts and strongest signal first.
     * Everything is logged for the on-screen report. Cancelling the collector cleans up.
     */
    fun scan(): Flow<ScanEvent> = callbackFlow {
        val t0 = System.currentTimeMillis()
        fun log(s: String) {
            trySend(ScanEvent.Log("%5.1fs %s".format((System.currentTimeMillis() - t0) / 1000.0, s)))
        }

        val a = adapter
        if (a == null) {
            log("no Bluetooth adapter")
            trySend(ScanEvent.Done)
            close()
            awaitClose { }
            return@callbackFlow
        }

        val seen = LinkedHashMap<String, Peer>()
        fun snapshot(): List<Peer> = synchronized(seen) { seen.values.toList() }
        val finished = CompletableDeferred<Unit>()
        val hostSeen = CompletableDeferred<Unit>()
        var ours = false

        fun upsert(d: BluetoothDevice, extraName: String?, rssi: Int, src: String) {
            val cached = try {
                d.name
            } catch (_: SecurityException) {
                null
            }
            val raw = (extraName ?: cached)?.takeIf { it.isNotBlank() }
            val host = raw?.startsWith(NAME_PREFIX) == true
            val shown = if (host) raw!!.removePrefix(NAME_PREFIX).ifBlank { d.address } else raw ?: d.address
            val pair = synchronized(seen) {
                val old = seen[d.address]
                val keepRssi = if (rssi == Short.MIN_VALUE.toInt()) old?.rssi ?: Int.MIN_VALUE else rssi
                val p = Peer(
                    shown, d.address, d.bondState == BluetoothDevice.BOND_BONDED, d, host, keepRssi,
                    old?.probe.orEmpty(),
                )
                seen[d.address] = p
                old to p
            }
            val (old, p) = pair
            log("$src ${d.address} extra=${extraName ?: "-"} cached=${cached ?: "-"} rssi=$rssi type=${d.type} bond=${d.bondState}")
            if (old == null || old.name != p.name || old.host != p.host || old.rssi != p.rssi) {
                trySend(ScanEvent.Seen(p))
            }
            if (host) hostSeen.complete(Unit)
        }

        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> deviceFrom(i)?.let {
                        upsert(
                            it, i.getStringExtra(BluetoothDevice.EXTRA_NAME),
                            i.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt(), "FOUND",
                        )
                    }
                    BluetoothDevice.ACTION_NAME_CHANGED -> deviceFrom(i)?.let {
                        upsert(it, i.getStringExtra(BluetoothDevice.EXTRA_NAME), Short.MIN_VALUE.toInt(), "NAME ")
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                        ours = true
                        log("discovery STARTED")
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        log("discovery FINISHED (ours=$ours)")
                        if (ours) finished.complete(Unit) // ignore a stale FINISHED from an earlier run
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            ctx, r,
            IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothDevice.ACTION_NAME_CHANGED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )

        launch(Dispatchers.IO) {
            val tried = HashSet<String>()

            /** Returns true when the scan is over (joined or cancelled). */
            suspend fun probe(p: Peer, attempts: Int, ms: Long): Boolean {
                tried += p.address
                trySend(ScanEvent.Probe(p))
                var err = ""
                val l = tryConnect(p.device, attempts, ms) {
                    err = it
                    log("probe ${p.address} ${p.name}: $it")
                }
                if (!isActive) {
                    l?.close()
                    return true
                }
                trySend(ScanEvent.ProbeResult(p.address, if (l != null) "OK" else err.ifBlank { "failed" }))
                if (l != null) {
                    namePrefs.edit().putString("last_peer", p.address).apply()
                    trySend(ScanEvent.Joined(p, l))
                    close()
                    return true
                }
                return false
            }

            try {
                val locOn = LocationManagerCompat.isLocationEnabled(ctx.getSystemService(LocationManager::class.java))
                log(
                    "env SDK ${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL} name='${a.name}' " +
                        "enabled=${a.isEnabled} discovering=${a.isDiscovering} bonded=${a.bondedDevices.size} location=$locOn",
                )
                a.cancelDiscovery()
                if (a.isDiscovering) delay(700)

                // PHASE 1: try only the last successful peer before starting discovery.
                // Probing every paired phone can delay discovery by several full socket timeouts.
                trySend(ScanEvent.Phase(ScanPhase.BONDED))
                val last = namePrefs.getString("last_peer", null)
                if (!last.isNullOrBlank()) {
                    val previousPeer = try {
                        a.getRemoteDevice(last)
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                    if (previousPeer != null && phoneish(previousPeer)) {
                        upsert(previousPeer, null, Short.MIN_VALUE.toInt(), "LAST ")
                        val p = snapshot().first { it.address == previousPeer.address }
                        if (probe(p, 1, 3_500)) return@launch
                    }
                }

                // PHASE 2: discovery
                trySend(ScanEvent.Phase(ScanPhase.SEARCH))
                var started = false
                for (n in 1..3) {
                    started = a.startDiscovery()
                    log("startDiscovery #$n -> $started")
                    if (started) break
                    delay(1_500)
                }
                if (!started) {
                    trySend(
                        ScanEvent.Phase(
                            ScanPhase.SEARCH,
                            "Search refused: Location is off (Android 11 or older), the Bluetooth scan " +
                                "permission is missing, or Android is throttling. Wait 30 s and search again.",
                        ),
                    )
                } else {
                    val deadline = System.currentTimeMillis() + 16_000
                    while (isActive && !finished.isCompleted && !hostSeen.isCompleted &&
                        System.currentTimeMillis() < deadline
                    ) delay(100)
                    if (!finished.isCompleted && !hostSeen.isCompleted) log("discovery timeout")
                }
                a.cancelDiscovery()
                delay(700) // let the radio settle before connecting

                // PHASE 3: probe candidates, named hosts first, then strongest signal; skip LE-only
                trySend(ScanEvent.Phase(ScanPhase.PROBE))
                val cands = snapshot()
                    .filter { it.address !in tried && it.device.type != BluetoothDevice.DEVICE_TYPE_LE }
                    .filter { it.host || it.rssi == Int.MIN_VALUE || it.rssi > -90 }
                    .sortedWith(compareByDescending<Peer> { it.host }.thenByDescending { it.rssi })
                    .take(4)
                if (cands.isEmpty()) log("no probe candidates")
                for (p in cands) {
                    if (!isActive) return@launch
                    if (probe(p, 1, 4_500)) return@launch
                }
                trySend(ScanEvent.Phase(ScanPhase.IDLE))
                trySend(ScanEvent.Done)
                close()
            } catch (e: SecurityException) {
                log("SecurityException: ${e.message}")
                trySend(ScanEvent.Phase(ScanPhase.IDLE, "Missing Bluetooth permission"))
                trySend(ScanEvent.Done)
                close()
            }
        }

        awaitClose {
            try {
                inflight?.close()
            } catch (_: IOException) {
            }
            try {
                a.cancelDiscovery()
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
