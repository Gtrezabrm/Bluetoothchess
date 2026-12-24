package app.btchess.game

import app.btchess.engine.Board

enum class EndKind { CHECKMATE, STALEMATE, RESIGN, AGREED, FIFTY, MATERIAL, REPETITION, DISCONNECT, TIMEOUT }

/** whiteWins: true = white won, false = black won, null = draw / no winner. */
data class GameEnd(val kind: EndKind, val whiteWins: Boolean?)

/** Everything the game screen shows. */
data class GameUi(
    val board: Board,
    val myWhite: Boolean,
    val id: String = "", // the same on both phones; a game is only resumed when it matches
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
    val canClaimWin: Boolean = false, // the opponent's time ran out but their phone says nothing
)
