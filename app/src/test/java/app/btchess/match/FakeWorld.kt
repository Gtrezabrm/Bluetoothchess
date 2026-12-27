package app.btchess.match

import app.btchess.bt.Link
import app.btchess.bt.Peer
import app.btchess.bt.Radio
import app.btchess.data.Disk
import app.btchess.data.GameRecord
import app.btchess.data.SavedGame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

class MemoryDisk : Disk {
    private var records = emptyList<GameRecord>()
    private var game: SavedGame? = null
    override fun history() = records
    override fun saveHistory(list: List<GameRecord>) {
        records = list
    }
    override fun saved() = game
    override fun storeSaved(game: SavedGame?) {
        this.game = game
    }
}

/** The air between the pretend phones: who is visible, and which links are up. */
class Air(val scope: CoroutineScope) {
    private val visible = LinkedHashMap<FakeRadio, Pair<String, CompletableDeferred<Link>>>()
    private val links = ArrayList<FakeLink>()

    /** Out of range: nothing can be found or connected. */
    var blocked = false

    inner class FakeLink(val owner: FakeRadio, override val remoteName: String) : Link {
        lateinit var other: FakeLink
        var open = true
            private set
        private var onLine: ((String) -> Unit)? = null
        private var onClosed: (() -> Unit)? = null
        private val early = ArrayList<String>()
        private var lostBeforeStart = false
        private val queued = ArrayList<Job>() // lines not yet across

        override fun start(onLine: (String) -> Unit, onClosed: () -> Unit) {
            this.onLine = onLine
            this.onClosed = onClosed
            early.toList().forEach(onLine)
            early.clear()
            if (lostBeforeStart) onClosed()
        }

        override fun send(line: String) {
            if (!open || owner.muted) return
            val to = other
            queued += scope.launch {
                delay(5)
                if (!to.open) return@launch
                val receive = to.onLine
                if (receive != null) receive(line) else to.early.add(line)
            }
        }

        override fun sendNow(line: String) {
            send(line)
            queued.clear() // waited for: a close can no longer drop it
        }

        /** Our own close: like the real link, lines still waiting to be written are dropped. */
        override fun close() {
            if (!open) return
            open = false
            queued.forEach { it.cancel() }
            val to = other
            scope.launch {
                delay(5)
                to.lost()
            }
        }

        fun lost() {
            if (!open) return
            open = false
            val closed = onClosed
            if (closed != null) closed() else lostBeforeStart = true
        }
    }

    fun openLinks() = links.count { it.open }

    /** The connection breaks for both sides. */
    fun cut() = links.toList().forEach { it.lost() }

    /** The phone vanishes: app killed or battery empty. */
    fun vanish(radio: FakeRadio) {
        visible.remove(radio)
        links.filter { it.owner === radio }.forEach { it.close() }
    }

    inner class FakeRadio : Radio {
        override var isOn = true
            private set
        override val hostStatus = 0

        /** The app on this phone has frozen: the radio link stays up, nothing is said. */
        var muted = false

        fun switchOff() {
            isOn = false
            visible.remove(this)
            links.filter { it.owner === this }.forEach {
                it.other.lost()
                it.lost()
            }
        }

        fun switchOn() {
            isOn = true
        }

        override fun host(player: String): CompletableDeferred<Link>? {
            if (!isOn) return null
            val ready = CompletableDeferred<Link>()
            visible[this] = player to ready
            return ready
        }

        override fun stopHosting() {
            visible.remove(this)
            links.filter { it.owner === this }.forEach { it.close() }
        }

        override fun scan(log: (String) -> Unit, note: (Int) -> Unit): Flow<List<Peer>> = flow {
            while (true) {
                val list = if (blocked || !isOn) {
                    emptyList()
                } else {
                    visible.entries.filter { it.key !== this@FakeRadio }
                        .map { Peer(it.value.first, it.key.hashCode().toString(), null) }
                }
                emit(list)
                delay(300)
            }
        }

        override suspend fun connect(peer: Peer, log: (String) -> Unit): Link? {
            delay(200)
            if (blocked || !isOn) return null
            val entry = visible.entries.firstOrNull { it.key.hashCode().toString() == peer.address } ?: return null
            val (name, ready) = entry.value
            val host = entry.key
            visible.remove(host)
            val mine = FakeLink(this, name)
            val theirs = FakeLink(host, "")
            mine.other = theirs
            theirs.other = mine
            links += mine
            links += theirs
            ready.complete(theirs)
            return mine
        }
    }
}
