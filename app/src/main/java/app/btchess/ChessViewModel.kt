package app.btchess

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.btchess.bt.BtLink
import app.btchess.bt.BtManager
import app.btchess.bt.Peer
import app.btchess.bt.ScanEvent
import app.btchess.bt.ScanPhase
import app.btchess.engine.Board
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Wire protocol (one UTF-8 line per message):
 *   HI|name      both sides, right after connecting
 *   START|1/0    host -> guest, 1 = host plays white
 *   MV|e2e4q     a move (UCI, optional promotion letter)
 *   RES          I resign
 *   DRW / DOK / DNO   draw offer / accept / decline
 *   RMT          I want a rematch (host starts it once both asked; colors swap)
 */
class ChessViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("btchess", Context.MODE_PRIVATE)
    private val bt = BtManager(app)

    private val feedback = Feedback(app)

    init {
        bt.restoreName() // in case the app was killed while hosting
    }

    private val _ui = MutableStateFlow(
        UiState(
            name = prefs.getString("name", null) ?: Build.MODEL.orEmpty().take(18),
            sound = prefs.getBoolean("sound", true),
            vibrate = prefs.getBoolean("vibrate", true),
        )
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _game = MutableStateFlow<GameUi?>(null)
    val game: StateFlow<GameUi?> = _game.asStateFlow()

    private var link: BtLink? = null
    private var isHost = false
    private var job: Job? = null
    private var scanJob: Job? = null
    private var beat: Job? = null
    @Volatile private var lastInboundAt = 0L
    private var opponentName = ""
    private var keys = mutableListOf<String>()

    // ---------- home / lobby ----------

    fun setName(n: String) {
        val clean = n.replace("|", "").replace("\n", "").replace("\r", "").take(18)
        _ui.update { it.copy(name = clean) }
        prefs.edit().putString("name", clean).apply()
    }

    fun toggleSound() {
        val on = !_ui.value.sound
        _ui.update { it.copy(sound = on) }
        prefs.edit().putBoolean("sound", on).apply()
        if (on) feedback.play(Cue.MOVE, true, false) // audible confirmation
    }

    fun toggleVibrate() {
        val on = !_ui.value.vibrate
        _ui.update { it.copy(vibrate = on) }
        prefs.edit().putBoolean("vibrate", on).apply()
    }

    fun notify(@StringRes res: Int) = _ui.update { it.copy(notice = res) }
    fun clearNotice() = _ui.update { it.copy(notice = null) }

    fun startHosting() {
        leaveLink()
        isHost = true
        val rename = bt.advertise(_ui.value.name)
        val listening = bt.listen()
        _ui.update {
            it.copy(screen = Screen.HOST_WAIT, notice = null, hostStatus = "$rename listening=$listening")
        }
        if (!listening) {
            goHome()
            notify(R.string.host_failed)
            return
        }
        viewModelScope.launch { // live status line on the waiting screen
            while (isHost && _ui.value.screen == Screen.HOST_WAIT) {
                _ui.update { it.copy(hostStatus = bt.hostStatus()) }
                delay(1_000)
            }
        }
        job = viewModelScope.launch {
            val l = bt.accept()
            if (l != null) {
                attach(l)
            } else {
                _ui.update {
                    if (it.screen == Screen.HOST_WAIT) it.copy(screen = Screen.HOME, notice = R.string.host_failed) else it
                }
            }
        }
    }

    fun onDiscoverableResult(granted: Boolean) {
        if (!granted) notify(R.string.not_visible)
    }

    fun goJoin() {
        leaveLink()
        isHost = false
        _ui.update {
            it.copy(
                screen = Screen.JOIN, devices = emptyList(), diag = emptyList(), scanNote = "",
                phase = ScanPhase.BONDED, probingName = "", connecting = false, notice = null,
            )
        }
        scanJob = viewModelScope.launch {
            bt.scan().collect { ev ->
                when (ev) {
                    is ScanEvent.Seen -> _ui.update { s ->
                        val old = s.devices.firstOrNull { it.address == ev.peer.address }
                        s.copy(
                            devices = s.devices.filter { it.address != ev.peer.address } +
                                ev.peer.copy(probe = old?.probe.orEmpty()),
                        )
                    }
                    is ScanEvent.Log -> _ui.update { it.copy(diag = (it.diag + ev.line).takeLast(300)) }
                    is ScanEvent.Phase -> _ui.update {
                        it.copy(phase = ev.phase, scanNote = ev.note.ifEmpty { it.scanNote })
                    }
                    is ScanEvent.Probe -> _ui.update {
                        it.copy(probingName = ev.peer.name, phase = ScanPhase.PROBE).markProbe(ev.peer.address, "…")
                    }
                    is ScanEvent.ProbeResult -> _ui.update { it.markProbe(ev.address, ev.result) }
                    is ScanEvent.Joined -> {
                        _ui.update { it.copy(phase = ScanPhase.IDLE, connecting = true) }
                        attach(ev.link)
                    }
                    ScanEvent.Done -> _ui.update { it.copy(phase = ScanPhase.IDLE) }
                }
            }
        }
    }

    private fun UiState.markProbe(addr: String, r: String) =
        copy(devices = devices.map { if (it.address == addr) it.copy(probe = r) else it })

    fun rescan() = goJoin()

    fun connectTo(p: Peer) {
        scanJob?.cancel()
        scanJob = null
        bt.stopDiscovery()
        _ui.update { it.copy(connecting = true, phase = ScanPhase.IDLE) }
        job = viewModelScope.launch {
            val l = bt.connect(p)
            if (l == null) {
                _ui.update { it.copy(connecting = false, notice = R.string.connect_failed) }
            } else {
                attach(l)
            }
        }
    }

    fun startLocal() {
        leaveLink()
        opponentName = ""
        beginGame(myWhite = true, local = true)
    }

    fun goHome() {
        leaveLink()
        _game.value = null
        _ui.update { it.copy(screen = Screen.HOME, connecting = false, phase = ScanPhase.IDLE) }
    }

    private fun leaveLink() {
        job?.cancel()
        job = null
        scanJob?.cancel()
        scanJob = null
        beat?.cancel()
        beat = null
        bt.stopListening()
        bt.stopDiscovery()
        link?.close()
        link = null
        bt.restoreName()
    }

    // ---------- connection ----------

    private fun attach(l: BtLink) {
        link = l
        opponentName = l.remoteName
        beat?.cancel()
        lastInboundAt = System.currentTimeMillis()
        beat = viewModelScope.launch {
            while (link === l) {
                delay(5_000)
                if (link !== l) break
                // Any inbound protocol frame proves the socket is still alive. This also remains
                // compatible with older app versions that send PING but do not answer it.
                if (System.currentTimeMillis() - lastInboundAt > 20_000L) {
                    l.close()
                    onClosed(l)
                    break
                }
                if (!l.send("PING")) {
                    l.close()
                    onClosed(l)
                    break
                }
            }
        }
        l.start(
            onLine = { line -> viewModelScope.launch { onLine(line) } },
            onClosed = { viewModelScope.launch { onClosed(l) } },
        )
        send("HI|" + _ui.value.name)
        if (isHost) bt.restoreName() // a guest is connected, no need to advertise any more
        if (!isHost) {
            // the host must send START right away; otherwise give up instead of hanging forever
            viewModelScope.launch {
                delay(8_000)
                if (link === l && _game.value == null) {
                    l.close()
                    link = null
                    _ui.update { it.copy(connecting = false, notice = R.string.connect_failed) }
                }
            }
        }
        if (isHost) {
            val hostWhite = Random.nextBoolean()
            send("START|" + if (hostWhite) "1" else "0")
            beginGame(myWhite = hostWhite, local = false)
        }
    }

    private fun send(line: String) {
        link?.send(line)
    }

    private fun onClosed(l: BtLink) {
        if (l !== link) return
        link = null
        beat?.cancel()
        beat = null
        val g = _game.value
        if (g == null) {
            _ui.update { it.copy(connecting = false, screen = Screen.HOME, notice = R.string.connect_failed) }
        } else if (g.over == null) {
            _game.value = g.copy(
                over = GameEnd(EndKind.DISCONNECT, null), selected = -1, targets = emptySet(),
                pendingPromo = null, drawOffered = false, drawPending = false,
            )
        } else {
            _game.value = g.copy(opponentGone = true)
        }
    }

    private fun onLine(line: String) {
        lastInboundAt = System.currentTimeMillis()
        val parts = line.split("|", limit = 2)
        val arg = parts.getOrNull(1).orEmpty()
        when (parts[0]) {
            "PING" -> send("PONG")
            "PONG" -> Unit
            "HI" -> {
                if (arg.isNotBlank()) opponentName = arg.take(24)
                _game.update { it?.copy(opponent = opponentName) }
            }
            "START" -> if (!isHost) beginGame(myWhite = arg != "1", local = false)
            "MV" -> remoteMove(arg)
            "RES" -> _game.value?.let { g ->
                if (g.over == null) finish(g, GameEnd(EndKind.RESIGN, whiteWins = g.myWhite))
            }
            "DRW" -> _game.update { g -> g?.takeIf { it.over == null }?.copy(drawOffered = true) ?: g }
            "DOK" -> _game.value?.let { g ->
                if (g.over == null && g.drawPending) finish(g, GameEnd(EndKind.AGREED, null))
            }
            "DNO" -> {
                _game.update { it?.copy(drawPending = false) }
                notify(R.string.draw_declined)
            }
            "RMT" -> {
                _game.update { it?.copy(rematchTheirs = true) }
                maybeRematch()
            }
        }
    }

    // ---------- game ----------

    private fun beginGame(myWhite: Boolean, local: Boolean) {
        val b = Board.start()
        keys = mutableListOf(b.key())
        _game.value = GameUi(
            board = b, myWhite = myWhite, local = local,
            opponent = opponentName, legal = b.legal().toList(),
        )
        _ui.update { it.copy(screen = Screen.GAME, connecting = false, phase = ScanPhase.IDLE) }
    }

    fun onSquare(s: Int) {
        val g = _game.value ?: return
        if (g.over != null || g.pendingPromo != null) return
        val b = g.board
        if (!g.local && b.white != g.myWhite) return
        if (s in g.targets) {
            val ms = g.legal.filter { Board.fromSq(it) == g.selected && Board.toSq(it) == s }
            if (ms.size > 1) {
                _game.value = g.copy(pendingPromo = ms)
            } else if (ms.size == 1) {
                play(ms[0], remote = false)
            }
            return
        }
        val own = if (b.white) b.sq[s] > 0 else b.sq[s] < 0
        _game.value = if (own && s != g.selected) {
            g.copy(
                selected = s,
                targets = g.legal.filter { Board.fromSq(it) == s }.map { Board.toSq(it) }.toSet(),
            )
        } else {
            g.copy(selected = -1, targets = emptySet())
        }
    }

    fun choosePromotion(piece: Int) {
        val g = _game.value ?: return
        if (g.over != null) return
        val m = g.pendingPromo?.firstOrNull { Board.promoOf(it) == piece } ?: return
        play(m, remote = false)
    }

    fun cancelPromotion() {
        _game.update { it?.copy(pendingPromo = null, selected = -1, targets = emptySet()) }
    }

    private fun remoteMove(text: String) {
        val g = _game.value ?: return
        if (g.over != null || g.local || g.board.white == g.myWhite) return
        val m = Board.parseUci(g.board, text)
        if (m >= 0) play(m, remote = true)
    }

    private fun play(m: Int, remote: Boolean) {
        val g = _game.value ?: return
        if (g.over != null) return
        val b = g.board
        val san = b.san(m)
        val nb = b.make(m)
        val key = nb.key()
        keys.add(key)
        val moverWhite = b.white
        val end: GameEnd? = when (nb.status()) {
            Board.CHECKMATE -> GameEnd(EndKind.CHECKMATE, moverWhite)
            Board.STALEMATE -> GameEnd(EndKind.STALEMATE, null)
            Board.FIFTY -> GameEnd(EndKind.FIFTY, null)
            Board.MATERIAL -> GameEnd(EndKind.MATERIAL, null)
            else -> if (keys.count { it == key } >= 3) GameEnd(EndKind.REPETITION, null) else null
        }
        _game.value = g.copy(
            board = nb, selected = -1, targets = emptySet(), lastMove = m,
            sans = g.sans + san, legal = nb.legal().toList(), over = end,
            pendingPromo = null, drawOffered = false, drawPending = false,
        )
        if (!remote) send("MV|" + Board.uci(m))
        val cue = when {
            san.endsWith("+") || san.endsWith("#") -> Cue.CHECK
            san.startsWith("O-O") -> Cue.CASTLE
            san.contains('x') -> Cue.CAPTURE
            else -> Cue.MOVE
        }
        cueNow(cue)
        if (end != null) {
            cueAfter(380, endCue(g, end))
        } else if (remote && !g.local) {
            cueAfter(260, Cue.TURN) // the opponent just moved: it is my turn now
        }
    }

    private fun cueNow(cue: Cue?) {
        if (cue == null) return
        val s = _ui.value
        feedback.play(cue, s.sound, s.vibrate)
    }

    private fun cueAfter(ms: Long, cue: Cue?) {
        if (cue == null) return
        viewModelScope.launch {
            delay(ms)
            cueNow(cue)
        }
    }

    private fun endCue(g: GameUi, end: GameEnd): Cue? = when {
        end.kind == EndKind.DISCONNECT || end.whiteWins == null -> null
        g.local -> Cue.WIN
        end.whiteWins == g.myWhite -> Cue.WIN
        else -> Cue.LOSE
    }

    private fun finish(g: GameUi, end: GameEnd) {
        cueAfter(200, endCue(g, end))
        _game.value = g.copy(over = end, selected = -1, targets = emptySet(), pendingPromo = null, drawOffered = false)
    }

    fun resign() {
        val g = _game.value ?: return
        if (g.over != null) return
        val loserWhite = if (g.local) g.board.white else g.myWhite
        if (!g.local) send("RES")
        finish(g, GameEnd(EndKind.RESIGN, whiteWins = !loserWhite))
    }

    fun offerDraw() {
        val g = _game.value ?: return
        if (g.local || g.over != null || g.drawPending) return
        _game.value = g.copy(drawPending = true)
        send("DRW")
        notify(R.string.draw_sent)
    }

    fun answerDraw(accept: Boolean) {
        val g = _game.value ?: return
        if (accept && g.over == null) {
            send("DOK")
            finish(g, GameEnd(EndKind.AGREED, null))
        } else {
            send("DNO")
            _game.value = g.copy(drawOffered = false)
        }
    }

    fun rematch() {
        val g = _game.value ?: return
        if (g.local) {
            beginGame(myWhite = true, local = true)
            return
        }
        _game.value = g.copy(rematchMine = true)
        send("RMT")
        maybeRematch()
    }

    private fun maybeRematch() {
        val g = _game.value ?: return
        if (isHost && g.rematchMine && g.rematchTheirs && g.over?.kind != EndKind.DISCONNECT) {
            val hostWhite = !g.myWhite
            send("START|" + if (hostWhite) "1" else "0")
            beginGame(myWhite = hostWhite, local = false)
        }
    }

    override fun onCleared() {
        leaveLink()
        feedback.release()
    }
}
