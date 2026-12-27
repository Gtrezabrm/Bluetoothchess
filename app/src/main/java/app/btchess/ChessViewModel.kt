package app.btchess

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.btchess.audio.Feedback
import app.btchess.bt.BleRadio
import app.btchess.bt.Peer
import app.btchess.data.FileDisk
import app.btchess.data.GameRecord
import app.btchess.data.GameStore
import app.btchess.data.Settings
import app.btchess.game.Cue
import app.btchess.game.GameUi
import app.btchess.game.Replay
import app.btchess.match.Match
import app.btchess.match.Screen
import app.btchess.match.UiState
import app.btchess.review.ReviewController
import app.btchess.review.ReviewState
import app.btchess.ui.GameActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The Android side: builds the parts and connects the screens to them. Settings, sound, review and
 * history navigation live here; playing against another phone is [Match]'s job.
 */
class ChessViewModel(app: Application) : AndroidViewModel(app), GameActions {
    private val settings = Settings(app)
    private val feedback = Feedback(app)

    private val _ui = MutableStateFlow(
        UiState(
            name = settings.name, sound = settings.sound, vibrate = settings.vibrate,
            colorPref = settings.color, minutes = settings.minutes, inc = settings.increment,
        ),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val reviews = ReviewController(viewModelScope)
    private val match = Match(
        scope = viewModelScope,
        ui = _ui,
        radio = BleRadio(app),
        store = GameStore(FileDisk(app), viewModelScope),
        now = SystemClock::elapsedRealtime,
        playCue = { feedback.play(it, _ui.value.sound, _ui.value.vibrate) },
        prefersAutoFlip = { settings.autoFlip },
        closeReview = reviews::close,
    )
    private val games get() = match.games
    val game: StateFlow<GameUi?> get() = match.game
    val review: StateFlow<ReviewState?> get() = reviews.state

    private var reviewBack = Screen.GAME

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

    override fun toggleSound() {
        val on = !_ui.value.sound
        settings.sound = on
        _ui.update { it.copy(sound = on) }
        if (!on) return
        feedback.play(Cue.MOVE, sound = true, vibrate = false) // audible confirmation
        val audio = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) notify(R.string.volume_muted)
    }

    override fun toggleVibrate() {
        val on = !_ui.value.vibrate
        settings.vibrate = on
        _ui.update { it.copy(vibrate = on) }
        if (on) feedback.play(Cue.CAPTURE, sound = false, vibrate = true) // feel it right away
    }

    override fun toggleFlip() {
        games.flip()
        games.current?.let { settings.autoFlip = it.autoFlip }
    }

    private fun notify(@StringRes res: Int) = _ui.update { it.copy(notice = res) }
    fun clearNotice() = _ui.update { it.copy(notice = null) }

    // ---------- lobby and game ----------

    fun startHosting() = match.startHosting()
    fun goJoin() = match.goJoin()
    fun rescan() = match.goJoin()
    fun connectTo(p: Peer) = match.connectTo(p)
    fun startLocal() = match.startLocal()
    fun goHome() = match.goHome()
    fun forfeit() = match.forfeit()
    fun persist() = match.persist()
    fun resumeSaved() = match.resumeSaved()
    fun discardSaved() = match.discardSaved()

    override fun onSquare(s: Int) = games.onSquare(s)
    override fun choosePromotion(piece: Int) = games.choosePromotion(piece)
    override fun cancelPromotion() = games.cancelPromotion()
    override fun resign() = match.resign()
    override fun offerDraw() = games.offerDraw()
    override fun answerDraw(accept: Boolean) = games.answerDraw(accept)
    override fun requestTakeback() = games.requestTakeback()
    override fun answerTakeback(accept: Boolean) = games.answerTakeback(accept)
    override fun claimWin() = games.claimWin()
    override fun rematch() = games.rematch()

    // ---------- review and history ----------

    override fun openReview() {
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

    override fun onCleared() {
        match.leave(deliberate = false)
        feedback.release()
    }
}
