package app.btchess

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.btchess.audio.Cue
import app.btchess.audio.Feedback
import app.btchess.bt.Link
import app.btchess.bt.Peer
import app.btchess.data.GameRecord
import app.btchess.data.History
import app.btchess.data.SavedGame
import app.btchess.game.EndKind
import app.btchess.data.Settings
import app.btchess.game.GameController
import app.btchess.game.GameUi
import app.btchess.game.Replay
import app.btchess.net.Msg
import app.btchess.net.Session
import app.btchess.review.ReviewController
import app.btchess.review.ReviewState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Wires the screens to the three parts that do the work: [Session] (the link to the opponent),
 * [GameController] (the game) and [ReviewController] (analysis). Navigation and settings live here.
 */
class ChessViewModel(app: Application) : AndroidViewModel(app), Session.Events, GameController.Host {
    private val settings = Settings(app)
    private val feedback = Feedback(app)

    private val _ui = MutableStateFlow(
        UiState(
            name = settings.name, sound = settings.sound, vibrate = settings.vibrate,
            colorPref = settings.color, minutes = settings.minutes, inc = settings.increment,
            history = History.load(app), saved = SavedGame.load(app),
        ),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val session = Session(app, viewModelScope, this)
    private val games = GameController(viewModelScope, this)
    private val reviews = ReviewController(viewModelScope)
    val game: StateFlow<GameUi?> get() = games.state
    val review: StateFlow<ReviewState?> get() = reviews.state

    private var lobbyJob: Job? = null // scanning, or the host status line
    private var reviewBack = Screen.GAME
    private var savedSerial = 0
    private var resuming = false // the link being attached is for a paused game

    init {
        viewModelScope.launch { // every finished game is written to the history once
            games.state.collect { g -> if (g?.over != null) saveOnce(g) }
        }
        viewModelScope.launch { // keep the unfinished game stored as it changes
            games.state
                .distinctUntilChangedBy { g -> g?.let { listOf(it.id, it.moves, it.paused, it.over) } }
                .collect { persist() }
        }
    }

    // ---------- settings ----------

    fun setName(n: String) {
        val clean = n.replace("|", "").replace("\n", "").replace("\r", "").take(18)
        settings.name = clean
        _ui.update { it.copy(name = clean) }
    }

    fun setColorPref(c: Int) {
        settings.color = c
        _ui.update { it.copy(colorPref = c) }
    }

    fun setTimeControl(minutes: Int, increment: Int) {
        settings.minutes = minutes
        settings.increment = increment
        _ui.update { it.copy(minutes = minutes, inc = increment) }
    }

    fun toggleSound() {
        val on = !_ui.value.sound
        settings.sound = on
        _ui.update { it.copy(sound = on) }
        if (!on) return
        feedback.play(Cue.MOVE, sound = true, vibrate = false) // audible confirmation
        val audio = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) notify(R.string.volume_muted)
    }

    fun toggleVibrate() {
        val on = !_ui.value.vibrate
        settings.vibrate = on
        _ui.update { it.copy(vibrate = on) }
        if (on) feedback.play(Cue.CAPTURE, sound = false, vibrate = true) // feel it right away
    }

    fun toggleFlip() {
        games.flip()
        games.current?.let { settings.autoFlip = it.autoFlip }
    }

    override fun notify(@StringRes res: Int) = _ui.update { it.copy(notice = res) }
    fun clearNotice() = _ui.update { it.copy(notice = null) }

    // ---------- lobby ----------

    fun startHosting() {
        leave()
        val started = session.startHosting(onFailed = {
            if (_ui.value.screen == Screen.HOST_WAIT) {
                _ui.update { it.copy(screen = Screen.HOME, notice = R.string.host_failed) }
            }
        })
        if (!started) {
            val why = getApplication<Application>().resources.getResourceEntryName(session.host.status)
            Log.w("BtChess", "hosting failed: $why")
            goHome()
            notify(R.string.host_failed)
            return
        }
        _ui.update { it.copy(screen = Screen.HOST_WAIT, notice = null, hostStatus = session.host.status) }
        lobbyJob = viewModelScope.launch { // live status line on the waiting screen
            while (_ui.value.screen == Screen.HOST_WAIT) {
                if (!session.host.isEnabled) { // Bluetooth was switched off: nobody can find us
                    goHome()
                    notify(R.string.bt_off)
                    break
                }
                _ui.update { it.copy(hostStatus = session.host.status) }
                delay(700)
            }
        }
    }

    fun goJoin() {
        leave()
        session.becomeGuest()
        _ui.update {
            it.copy(
                screen = Screen.JOIN, devices = emptyList(), diag = emptyList(), scanNote = null,
                connecting = false, notice = null,
            )
        }
        lobbyJob = viewModelScope.launch {
            session.scan(::log, note = { res -> _ui.update { it.copy(scanNote = res) } })
                .collect { list -> _ui.update { it.copy(devices = list) } }
        }
    }

    private fun log(line: String) = _ui.update { it.copy(diag = (it.diag + line).takeLast(200)) }

    fun rescan() = goJoin()

    fun connectTo(p: Peer) {
        lobbyJob?.cancel()
        _ui.update { it.copy(connecting = true, probingName = p.name) }
        session.connect(p, ::log, onFailed = { joinFailed() })
    }

    /** Back to the live list, with the reason shown. */
    private fun joinFailed() {
        goJoin()
        notify(R.string.connect_failed)
    }

    fun startLocal() {
        leave()
        games.opponent = ""
        games.begin(myWhite = true, local = true, _ui.value.minutes, _ui.value.inc)
    }

    fun goHome() {
        leave()
        _ui.update { it.copy(screen = Screen.HOME, connecting = false) }
    }

    /** [deliberate] is false when the app is being closed: that is not giving up the game. */
    private fun leave(deliberate: Boolean = true) {
        persist()
        lobbyJob?.cancel()
        reviews.close()
        // tell the opponent this is on purpose, so their phone does not sit waiting for us
        val g = games.current
        session.leave(farewell = if (deliberate && g != null && !g.local && !g.paused) Msg.Bye else null)
        games.close()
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
        val app = getApplication<Application>()
        val now = games.snapshot(session.isHost, session.hostName)
        // never delete another game's record: only the one that just ended or lost all its moves
        if (now == null && _ui.value.saved?.id != g.id) return
        // only one game is kept: the one it replaces goes to the history as unfinished
        _ui.value.saved?.let { old -> if (now != null && old.id != now.id) addUnfinished(old) }
        SavedGame.store(app, now)
        _ui.update { it.copy(saved = now) }
    }

    fun resumeSaved() {
        val s = _ui.value.saved ?: return
        leave()
        // the role first: storing the restored game records it
        if (!s.local) session.resume(s.isHost, s.hostName)
        games.restore(s)
    }

    /** Gives up on the stored game; it goes to the history as unfinished, not as a loss. */
    fun discardSaved() {
        addUnfinished(_ui.value.saved ?: return)
        SavedGame.store(getApplication(), null)
        _ui.update { it.copy(saved = null) }
    }

    private fun addUnfinished(s: SavedGame) = addRecord(
        GameRecord(
            System.currentTimeMillis(), if (s.local) "" else s.opponent, s.local, s.myWhite, "*",
            EndKind.DISCONNECT.name, s.minutes, s.inc, s.moves,
        ),
    )

    // ---------- connection events ----------

    override val playerName: String get() = _ui.value.name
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
            session.isHost -> games.hostNewGame(_ui.value.colorPref, _ui.value.minutes, _ui.value.inc)
            // the host must send START right away; otherwise give up instead of hanging forever
            else -> after(8_000) { if (session.isCurrent(link) && games.current == null) joinFailed() }
        }
    }

    private fun after(ms: Long, block: () -> Unit) {
        viewModelScope.launch {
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
            g == null -> _ui.update { it.copy(connecting = false, screen = Screen.HOME, notice = R.string.connect_failed) }
            g.local -> Unit
            g.over != null -> games.opponentLeft()
            else -> {
                games.pause()
                session.reconnect()
            }
        }
    }

    override fun onSilence(silent: Boolean) = games.setSlowLink(silent)

    // ---------- game ----------

    override val isHost: Boolean get() = session.isHost
    override val autoFlip: Boolean get() = settings.autoFlip
    override fun send(msg: Msg) = session.send(msg)

    override fun cue(cue: Cue) {
        val s = _ui.value
        feedback.play(cue, s.sound, s.vibrate)
    }

    override fun onGameStarted() {
        reviews.close()
        _ui.update { it.copy(screen = Screen.GAME, connecting = false) }
    }

    fun onSquare(s: Int) = games.onSquare(s)
    fun choosePromotion(piece: Int) = games.choosePromotion(piece)
    fun cancelPromotion() = games.cancelPromotion()
    fun resign() {
        val offline = games.current?.paused == true
        games.resign()
        if (offline) { // stop searching: the game is decided
            session.leave(farewell = null)
            games.opponentLeft()
        }
    }
    fun offerDraw() = games.offerDraw()
    fun answerDraw(accept: Boolean) = games.answerDraw(accept)
    fun requestTakeback() = games.requestTakeback()
    fun answerTakeback(accept: Boolean) = games.answerTakeback(accept)
    fun claimWin() = games.claimWin()
    fun rematch() = games.rematch()

    // ---------- review and history ----------

    fun openReview() {
        val g = games.current ?: return
        if (g.moves.isEmpty()) return
        val me = _ui.value.name
        val white = if (g.myWhite || g.local) me else g.opponent
        val black = if (!g.myWhite && !g.local) me else g.opponent
        showReview(Screen.GAME, Replay.of(g.moves), white, black, flipped = !g.local && !g.myWhite)
    }

    fun openRecord(r: GameRecord) {
        val replay = Replay.ofUci(r.moves)
        if (replay.moves.isEmpty()) return
        val me = _ui.value.name
        val white = if (r.local) "" else if (r.myWhite) me else r.opponent
        val black = if (r.local) "" else if (r.myWhite) r.opponent else me
        showReview(Screen.HISTORY, replay, white, black, flipped = !r.local && !r.myWhite)
    }

    private fun showReview(back: Screen, replay: Replay, white: String, black: String, flipped: Boolean) {
        reviewBack = back
        reviews.open(replay, white, black, flipped)
        _ui.update { it.copy(screen = Screen.REVIEW) }
    }

    fun reviewSelect(ply: Int) = reviews.select(ply)

    fun closeReview() {
        reviews.close()
        _ui.update { it.copy(screen = reviewBack) }
    }

    fun openHistory() = _ui.update { it.copy(screen = Screen.HISTORY) }

    private fun saveOnce(g: GameUi) {
        if (savedSerial == games.serial) return
        savedSerial = games.serial
        GameRecord.of(g, System.currentTimeMillis())?.let(::addRecord)
    }

    private fun addRecord(record: GameRecord) {
        val list = (listOf(record) + _ui.value.history).take(History.MAX)
        _ui.update { it.copy(history = list) }
        viewModelScope.launch(Dispatchers.IO) { History.save(getApplication(), list) }
    }

    override fun onCleared() {
        leave(deliberate = false)
        feedback.release()
    }
}
