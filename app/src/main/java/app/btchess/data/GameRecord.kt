package app.btchess.data

import app.btchess.engine.Board
import app.btchess.game.EndKind
import app.btchess.game.GameUi

/** One finished (or abandoned) game. Moves are stored as UCI strings. */
data class GameRecord(
    val time: Long,
    val opponent: String, // "" for a game on one phone
    val local: Boolean,
    val myWhite: Boolean,
    val result: String, // "1-0", "0-1", "1/2-1/2" or "*"
    val kind: String,
    val minutes: Int,
    val inc: Int,
    val moves: List<String>,
) {
    /** 1 = I won, 0 = draw, -1 = I lost, null = unfinished or a one-phone game. */
    fun mine(): Int? = if (local) null else when (result) {
        "1-0" -> if (myWhite) 1 else -1
        "0-1" -> if (myWhite) -1 else 1
        "1/2-1/2" -> 0
        else -> null
    }

    companion object {
        fun of(g: GameUi, now: Long): GameRecord? {
            val end = g.over ?: return null
            if (g.moves.isEmpty()) return null
            val result = when {
                end.kind == EndKind.DISCONNECT -> "*"
                end.whiteWins == true -> "1-0"
                end.whiteWins == false -> "0-1"
                else -> "1/2-1/2"
            }
            return GameRecord(
                now, if (g.local) "" else g.opponent, g.local, g.myWhite, result,
                end.kind.name, g.clockMin, g.incSec, g.moves.map { Board.uci(it) },
            )
        }
    }
}
