package app.btchess.game

import app.btchess.data.GameRecord
import app.btchess.engine.Board

/** The history entry of a finished game; null while it runs or before the first move. */
fun GameUi.toRecord(now: Long): GameRecord? {
    val end = over ?: return null
    if (moves.isEmpty()) return null
    val result = when {
        end.kind == EndKind.DISCONNECT -> "*"
        end.whiteWins == true -> "1-0"
        end.whiteWins == false -> "0-1"
        else -> "1/2-1/2"
    }
    return GameRecord(
        now, if (local) "" else opponent, local, myWhite, result,
        end.kind.name, clockMin, incSec, moves.map { Board.uci(it) },
    )
}
