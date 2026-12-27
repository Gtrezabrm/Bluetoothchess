package app.btchess.match

import app.btchess.R
import app.btchess.bt.Link
import app.btchess.bt.Peer
import app.btchess.bt.Radio
import app.btchess.data.GameStore
import app.btchess.game.Cue
import app.btchess.game.GameController
import app.btchess.game.GameUi
import app.btchess.game.Notice
import app.btchess.game.toRecord
import app.btchess.net.Msg
import app.btchess.net.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Getting two phones into one game and keeping them there: lobby, connection events, leaving and
 * resuming. No Android in here, so two of these can play each other in a test.
 */
class Match(
    private val scope: CoroutineScope,
    private val ui: MutableStateFlow<UiState>,
    private val radio: Radio,
    private val store: GameStore,
    now: () -> Long,
    private val playCue: (Cue) -> Unit,
    private val prefersAutoFlip: () -> Boolean,
    private val closeReview: () -> Unit,
) : Session.Events, GameController.Host {
    private val session = Session(radio, scope, this, now)
    val games = GameController(scope, this, now)
    val game: StateFlow<GameUi?> get() = games.state

    private var lobbyJob: Job? = null // scanning, or the host status line
    private var savedSerial = 0
    private var resuming = false // the link being attached is for a paused game

    init {
        publishStore()
        scope.launch { // every finished game is written to the history once
            games.state.collect { g -> if (g?.over != null) saveOnce(g) }
        }
        scope.launch { // keep the unfinished game stored as it changes
            games.state
                .distinctUntilChangedBy { g -> g?.let { listOf(it.id, it.moves, it.paused, it.over) } }
                .collect { persist() }
        }
    }

    private fun say(res: Int) = ui.update { it.copy(notice = res) }

    // ---------- lobby ----------

    fun startHosting() {
        leave()
        val started = session.startHosting(onFailed = {
            if (ui.value.screen == Screen.HOST_WAIT) {
                ui.update { it.copy(screen = Screen.HOME, notice = R.string.host_failed) }
            }
        })
        if (!started) {
            goHome()
            say(R.string.host_failed)
            return
        }
        ui.update { it.copy(screen = Screen.HOST_WAIT, notice = null, hostStatus = radio.hostStatus) }
        lobbyJob = scope.launch { // live status line on the waiting screen
            while (ui.value.screen == Screen.HOST_WAIT) {
                if (!radio.isOn) { // Bluetooth was switched off: nobody can find us
                    goHome()
                    say(R.string.bt_off)
                    break
                }
                ui.update { it.copy(hostStatus = radio.hostStatus) }
                delay(700)
            }
        }
    }

    fun goJoin() {
        leave()
        session.becomeGuest()
        ui.update {
            it.copy(
                screen = Screen.JOIN, devices = emptyList(), diag = emptyList(), scanNote = null,
                connecting = false, notice = null,
            )
        }
        lobbyJob = scope.launch {
            session.scan(::log, note = { res -> ui.update { it.copy(scanNote = res) } })
                .collect { list -> ui.update { it.copy(devices = list) } }
        }
    }

    private fun log(line: String) = ui.update { it.copy(diag = (it.diag + line).takeLast(200)) }

    fun connectTo(p: Peer) {
        lobbyJob?.cancel()
        ui.update { it.copy(connecting = true, probingName = p.name) }
        session.connect(p, ::log, onFailed = { joinFailed() })
    }

    /** Back to the live list, with the reason shown. */
    private fun joinFailed() {
        goJoin()
        say(R.string.connect_failed)
    }

    fun startLocal() {
        leave()
        games.opponent = ""
        games.begin(myWhite = true, local = true, ui.value.minutes, ui.value.inc)
    }

    fun goHome() {
        leave()
        ui.update { it.copy(screen = Screen.HOME, connecting = false) }
    }

    /** [deliberate] is false when the app is being closed: that is not giving up the game. */
    fun leave(deliberate: Boolean = true) {
        persist()
        lobbyJob?.cancel()
        closeReview()
        // tell the opponent this is on purpose, so their phone does not sit waiting for us
        val g = games.current
        session.leave(farewell = if (deliberate && g != null && !g.local && !g.paused) Msg.Bye else null)
        games.close()
    }

    // ---------- giving up ----------

    fun resign() {
        val offline = games.current?.paused == true
        games.resign()
        if (offline) { // stop searching: the game is decided
            session.leave(farewell = null)
            games.opponentLeft()
        }
    }

    /** Leaving a two-phone game that has started is a loss, on both phones. */
    fun forfeit() {
        games.resign()
        games.current?.let { if (it.over != null) saveOnce(it) }
        persist()
        goHome()
    }

    // ---------- the stored game ----------

    fun persist() {
        val g = games.current ?: return
        store.keep(g.id, games.snapshot(session.isHost, session.hostName))
        publishStore()
    }

    private fun publishStore() = ui.update { it.copy(history = store.history, saved = store.saved) }

    fun resumeSaved() {
        val s = store.saved ?: return
        leave()
        // the role first: storing the restored game records it
        if (!s.local) session.resume(s.isHost, s.hostName)
        games.restore(s)
    }

    fun discardSaved() {
        store.discard()
        publishStore()
    }

    private fun saveOnce(g: GameUi) {
        if (savedSerial == games.serial) return
        savedSerial = games.serial
        store.add(g.toRecord(store.now()) ?: return)
        publishStore()
    }

    // ---------- connection events ----------

    override val playerName: String get() = ui.value.name
    override val plies: Int get() = games.current?.moves?.size ?: 0

    override fun onAttaching(peerName: String) {
        resuming = games.current?.paused == true
        if (!resuming) games.opponent = peerName
    }

    override fun onOpen(link: Link) {
        when {
            // show which game we have; drop whoever cannot answer with the same one
            resuming -> {
                games.resumeMessage()?.let { session.send(it) }
                after(6_000) {
                    if (session.isCurrent(link) && games.current?.paused == true) session.reconnect()
                }
            }
            session.isHost -> games.hostNewGame(ui.value.colorPref, ui.value.minutes, ui.value.inc)
            // the host must send START right away; otherwise give up instead of hanging forever
            else -> after(8_000) { if (session.isCurrent(link) && games.current == null) joinFailed() }
        }
    }

    private fun after(ms: Long, block: () -> Unit) {
        scope.launch {
            delay(ms)
            block()
        }
    }

    override fun onLine(line: String) {
        when (val msg = Msg.parse(line) ?: return) {
            // while paused the name is only trusted once the game itself has matched
            is Msg.Hi -> if (games.current?.paused != true && msg.name.isNotBlank()) games.opponent = msg.name
            Msg.Bye -> when {
                games.current?.paused == true -> session.reconnect()
                else -> {
                    session.leave(farewell = null)
                    if (games.current == null) goJoin() else games.opponentLeft()
                }
            }
            else -> games.receive(msg)
        }
    }

    override fun onLost() {
        val g = games.current
        when {
            g == null -> ui.update { it.copy(connecting = false, screen = Screen.HOME, notice = R.string.connect_failed) }
            g.local -> Unit
            g.over != null -> games.opponentLeft()
            else -> {
                games.pause()
                session.reconnect()
            }
        }
    }

    override fun onSilence(silent: Boolean) = games.setSlowLink(silent)

    // ---------- what the game needs from us ----------

    override val isHost: Boolean get() = session.isHost
    override val autoFlip: Boolean get() = prefersAutoFlip()
    override fun send(msg: Msg) = session.send(msg)
    override fun cue(cue: Cue) = playCue(cue)

    override fun notify(notice: Notice) = say(
        when (notice) {
            Notice.DRAW_SENT -> R.string.draw_sent
            Notice.DRAW_DECLINED -> R.string.draw_declined
            Notice.TAKEBACK_SENT -> R.string.takeback_sent
            Notice.TAKEBACK_DECLINED -> R.string.takeback_declined
            Notice.TAKEBACK_NONE -> R.string.takeback_none
        },
    )

    override fun onGameStarted() {
        closeReview()
        ui.update { it.copy(screen = Screen.GAME, connecting = false) }
    }
}
