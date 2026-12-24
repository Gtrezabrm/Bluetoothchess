package app.btchess.net

import android.content.Context
import android.os.SystemClock
import app.btchess.bt.BleClient
import app.btchess.bt.BleHost
import app.btchess.bt.BleScanner
import app.btchess.bt.Link
import app.btchess.bt.Peer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The connection to the opponent: hosting, joining, heartbeat and reconnecting.
 * It knows nothing about chess. All calls and callbacks are on the main thread.
 */
class Session(context: Context, private val scope: CoroutineScope, private val events: Events) {
    interface Events {
        val playerName: String

        /** Plies played so far, sent with every heartbeat. */
        val plies: Int

        /** A link is about to start; [peerName] is what we know before its first line. */
        fun onAttaching(peerName: String)

        /** The link is up and our HI has been sent. */
        fun onOpen(link: Link)
        fun onLine(line: String)
        fun onLost()

        /** True when nothing has arrived for a while (only a warning, never closes). */
        fun onSilence(silent: Boolean)
    }

    private val ctx = context.applicationContext
    val host = BleHost(ctx)
    private val scanner = BleScanner(ctx)
    private val client = BleClient(ctx)

    var isHost = false
        private set
    private var link: Link? = null
    private var job: Job? = null
    private var beat: Job? = null
    private var lastRx = 0L
    /** The (possibly shortened) name the host advertises; what a guest searches for. */
    var hostName = ""
        private set

    fun isCurrent(l: Link) = link === l

    fun send(msg: Msg) {
        link?.send(msg.line())
    }

    /** Starts hosting; false when Bluetooth refused. [onFailed] runs if it breaks while waiting. */
    fun startHosting(onFailed: () -> Unit): Boolean {
        isHost = true
        val ready = host.start(events.playerName) ?: return false
        job = scope.launch {
            val l = runCatching { ready.await() }.getOrNull()
            ensureActive() // left on purpose: not a failure
            if (l != null) attach(l) else onFailed()
        }
        return true
    }

    fun becomeGuest() {
        isHost = false
    }

    fun scan(log: (String) -> Unit, note: (Int) -> Unit) = scanner.scan(log, note)

    fun connect(p: Peer, log: (String) -> Unit, onFailed: () -> Unit) {
        hostName = p.name
        job = scope.launch {
            val l = client.connect(p, log)
            if (l != null) attach(l) else onFailed()
        }
    }

    /** Drops the current link and everything pending. [farewell] is delivered first. */
    fun leave(farewell: Msg?) {
        job?.cancel()
        job = null
        beat?.cancel()
        if (farewell != null) link?.sendNow(farewell.line())
        link?.close()
        link = null
        host.shutdown()
    }

    /** Looks for the opponent of a stored game, in the role we had then. */
    fun resume(asHost: Boolean, name: String) {
        isHost = asHost
        hostName = name
        reconnect()
    }

    /** Keeps trying until the same opponent's phone is back (or [leave]). */
    fun reconnect() {
        beat?.cancel()
        link?.close()
        link = null
        job?.cancel()
        job = scope.launch { if (isHost) waitForGuest() else findHost() }
    }

    /** Survives Bluetooth being switched off and on. */
    private suspend fun waitForGuest() {
        while (true) {
            val ready = if (host.isEnabled) host.start(events.playerName) else null
            if (ready == null) {
                delay(2_000)
                continue
            }
            while (!ready.isCompleted && host.isEnabled) delay(1_000)
            val l = if (ready.isCompleted) runCatching { ready.await() }.getOrNull() else null
            if (l != null) {
                attach(l)
                return
            }
            host.shutdown()
            delay(2_000)
        }
    }

    private suspend fun findHost() {
        while (true) {
            val peer = withTimeoutOrNull(15_000) {
                scanner.scan(log = {}, note = {})
                    .map { list -> list.firstOrNull { it.name == hostName } }
                    .filterNotNull().first()
            }
            val l = peer?.let { client.connect(it) {} }
            if (l != null) {
                attach(l)
                return
            }
            delay(1_500)
        }
    }

    private fun attach(l: Link) {
        link = l
        lastRx = SystemClock.elapsedRealtime()
        events.onAttaching(l.remoteName)
        beat?.cancel()
        beat = scope.launch {
            var tick = 0
            while (link === l) {
                delay(1_000)
                if (++tick % 5 == 0) send(Msg.Ping(events.plies))
                events.onSilence(SystemClock.elapsedRealtime() - lastRx > SILENCE_MS)
            }
        }
        l.start(
            onLine = { line ->
                scope.launch {
                    lastRx = SystemClock.elapsedRealtime()
                    events.onLine(line)
                }
            },
            onClosed = { scope.launch { if (link === l) { link = null; events.onLost() } } },
        )
        if (link !== l) return // the peer already left while the first lines were processed
        send(Msg.Hi(events.playerName))
        events.onOpen(l)
    }

    private companion object {
        const val SILENCE_MS = 12_000L
    }
}
