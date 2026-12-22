package app.btchess.game

import app.btchess.engine.Board

/** A game rebuilt from its moves: the position after every ply, and the notation. */
class Replay private constructor(val boards: List<Board>, val moves: List<Int>, val sans: List<String>) {
    val last: Board get() = boards.last()

    /** Repetition keys of all positions, including the start. */
    fun keys(): MutableList<String> = boards.mapTo(mutableListOf()) { it.key() }

    companion object {
        fun of(moves: List<Int>): Replay {
            var b = Board.start()
            val boards = arrayListOf(b)
            val sans = ArrayList<String>(moves.size)
            for (m in moves) {
                sans.add(b.san(m))
                b = b.make(m)
                boards.add(b)
            }
            return Replay(boards, moves, sans)
        }

        /** Stops at the first move that is not legal. */
        fun ofUci(uci: List<String>): Replay {
            var b = Board.start()
            val moves = ArrayList<Int>(uci.size)
            for (u in uci) {
                val m = Board.parseUci(b, u)
                if (m < 0) break
                moves.add(m)
                b = b.make(m)
            }
            return of(moves)
        }
    }
}
