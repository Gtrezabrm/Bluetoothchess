package app.btchess

import androidx.annotation.StringRes
import app.btchess.bt.Peer
import app.btchess.engine.Board

enum class Screen { HOME, HOST_WAIT, JOIN, GAME, REVIEW, HISTORY }

data class UiState(
    val screen: Screen = Screen.HOME,
    val name: String = "",
    val devices: List<Peer> = emptyList(),
    @StringRes val scanNote: Int? = null,
    val diag: List<String> = emptyList(),
    @StringRes val hostStatus: Int? = null,
    val probingName: String = "",
    val sound: Boolean = true,
    val vibrate: Boolean = true,
    val colorPref: Int = 2, // 0 white, 1 black, 2 random
    val minutes: Int = 0, // 0 = no clock
    val inc: Int = 0, // seconds added after each move
    val history: List<GameRecord> = emptyList(),
    val connecting: Boolean = false,
    @StringRes val notice: Int? = null,
)

enum class EndKind { CHECKMATE, STALEMATE, RESIGN, AGREED, FIFTY, MATERIAL, REPETITION, DISCONNECT, TIMEOUT }

/** whiteWins: true = white won, false = black won, null = draw / no winner. */
data class GameEnd(val kind: EndKind, val whiteWins: Boolean?)

data class GameUi(
    val board: Board,
    val myWhite: Boolean,
    val local: Boolean,
    val opponent: String,
    val legal: List<Int>,
    val selected: Int = -1,
    val targets: Set<Int> = emptySet(),
    val lastMove: Int = -1,
    val sans: List<String> = emptyList(),
    val over: GameEnd? = null,
    val pendingPromo: List<Int>? = null,
    val drawOffered: Boolean = false,
    val drawPending: Boolean = false,
    val rematchMine: Boolean = false,
    val rematchTheirs: Boolean = false,
    val opponentGone: Boolean = false,
    val moves: List<Int> = emptyList(),
    val slowLink: Boolean = false,
    val takebackPending: Boolean = false,
    val takebackOffered: Int = 0, // plies the opponent asks to undo, 0 = none
    val clockMin: Int = 0,
    val incSec: Int = 0,
    val paused: Boolean = false, // link lost, waiting to reconnect
    val autoFlip: Boolean = true, // one-phone games: board turns to the side to move
    val whiteMs: Long = 0,
    val blackMs: Long = 0,
)

data class ReviewState(
    val done: Int,
    val total: Int,
    val result: app.btchess.engine.Review.Result?,
    val boards: List<Board>,
    val moves: List<Int>,
    val sans: List<String>,
    val selected: Int,
    val whiteName: String = "",
    val blackName: String = "",
    val flipped: Boolean = false,
)
