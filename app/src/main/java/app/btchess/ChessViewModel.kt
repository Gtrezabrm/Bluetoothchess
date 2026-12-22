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
            history = History.load(app),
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

    init {
        viewModelScope.launch { // every finished game is written to the history once
            games.state.collect { g ->
                if (g?.over != null && savedSerial != games.serial) {
                    savedSerial = games.serial
                    save(g)
                }
            }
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

    private fun leave() {
        lobbyJob?.cancel()
        reviews.close()
        // tell the opponent this is on purpose, so their phone does not sit waiting for us
        session.leave(farewell = if (games.current?.local == false) Msg.Bye else null)
        games.close()
    }

    // ---------- connection events ----------

    override val playerName: String get() = _ui.value.name
    override val plies: Int get() = games.current?.moves?.size ?: 0

    override fun onAttaching(peerName: String) {
        games.opponent = if (games.current?.paused == true) games.current?.opponent.orEmpty() else peerName
    }

    override fun onOpen(link: Link) {
        when {
            // resume only when the right opponent says HI; drop whoever stays silent
            games.current?.paused == true -> after(6_000) {
                if (session.isCurrent(link) && games.current?.paused == true) session.reconnect()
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
            is Msg.Hi -> greet(msg.name)
            Msg.Bye -> {
                session.leave(farewell = null)
                if (games.current == null) goJoin() else games.opponentLeft()
            }
            else -> games.receive(msg)
        }
    }

    private fun greet(name: String) {
        val g = games.current
        if (g?.paused == true && g.opponent.isNotBlank() && name != g.opponent) {
            session.reconnect() // somebody else joined while we waited for our opponent
            return
        }
        if (name.isNotBlank()) games.opponent = name
        if (g?.paused == true) games.resume()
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

    /** The player gives up waiting for the opponent to come back. */
    fun endReconnect() {
        if (games.current?.paused != true) return // they came back just now
        session.leave(farewell = Msg.Bye) // a link may already be attached but not yet greeted
        games.giveUp()
    }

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
    fun resign() = games.resign()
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

    private fun save(g: GameUi) {
        val record = GameRecord.of(g, System.currentTimeMillis()) ?: return
        val list = (listOf(record) + _ui.value.history).take(History.MAX)
        _ui.update { it.copy(history = list) }
        viewModelScope.launch(Dispatchers.IO) { History.save(getApplication(), list) }
    }

    override fun onCleared() {
        leave()
        feedback.release()
    }
}
