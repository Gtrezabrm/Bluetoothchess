package app.btchess.net

/**
 * The wire protocol: one UTF-8 line per message, `KIND|arg|arg`.
 * [parse] returns null for anything unknown or malformed, so bad input is ignored.
 */
sealed class Msg {
    /** Both sides, right after connecting. */
    data class Hi(val name: String) : Msg()

    /** Host -> guest: begin a game. [minutes] 0 = no clock, [increment] seconds per move. */
    data class Start(val hostWhite: Boolean, val minutes: Int, val increment: Int, val id: String) : Msg()

    data class Move(val uci: String) : Msg()
    object Resign : Msg()
    object DrawOffer : Msg()
    object DrawAccept : Msg()
    object DrawDecline : Msg()

    /** Take back the last [plies]; [size] = moves played, so both sides agree on the position. */
    data class TakebackAsk(val plies: Int, val size: Int) : Msg()
    data class TakebackAccept(val plies: Int, val size: Int) : Msg()
    object TakebackDecline : Msg()

    object Rematch : Msg()

    /** My own clock ran out. */
    object Timeout : Msg()

    /** Your clock ran out and you did not say so: I claim the win. */
    object Flag : Msg()

    /** Heartbeat with the number of plies played; a peer that has fewer answers [Need]. */
    data class Ping(val plies: Int) : Msg()
    object Need : Msg()
    data class All(val moves: List<String>) : Msg()

    /** Both sides after a reconnect: which game this is, remaining milliseconds and the moves. */
    data class Resume(val id: String, val white: Long, val black: Long, val moves: List<String>) : Msg()

    /** I left on purpose, do not try to reconnect. */
    object Bye : Msg()

    fun line(): String = when (this) {
        is Hi -> "HI|$name"
        is Start -> "START|${if (hostWhite) 1 else 0}|$minutes|$increment|$id"
        is Move -> "MV|$uci"
        Resign -> "RES"
        DrawOffer -> "DRW"
        DrawAccept -> "DOK"
        DrawDecline -> "DNO"
        is TakebackAsk -> "TKB|$plies|$size"
        is TakebackAccept -> "TOK|$plies|$size"
        TakebackDecline -> "TNO"
        Rematch -> "RMT"
        Timeout -> "TMO"
        Flag -> "FLAG"
        is Ping -> "PING|$plies"
        Need -> "NEED"
        is All -> "ALL|" + moves.joinToString(",")
        is Resume -> "RSM|$id|$white|$black|" + moves.joinToString(",")
        Bye -> "BYE"
    }

    companion object {
        fun parse(line: String): Msg? {
            val parts = line.split("|", limit = 2)
            val arg = parts.getOrNull(1).orEmpty()
            val f = arg.split("|")
            fun int(i: Int) = f.getOrNull(i)?.toIntOrNull()
            fun long(i: Int) = f.getOrNull(i)?.toLongOrNull()
            return when (parts[0]) {
                "HI" -> Hi(arg.take(24))
                "START" -> Start(
                    f[0] == "1", (int(1) ?: 0).coerceIn(0, 180), (int(2) ?: 0).coerceIn(0, 60), f.getOrNull(3).orEmpty(),
                )
                "MV" -> Move(arg)
                "RES" -> Resign
                "DRW" -> DrawOffer
                "DOK" -> DrawAccept
                "DNO" -> DrawDecline
                "TKB" -> TakebackAsk(int(0) ?: return null, int(1) ?: return null)
                "TOK" -> TakebackAccept(int(0) ?: return null, int(1) ?: return null)
                "TNO" -> TakebackDecline
                "RMT" -> Rematch
                "TMO" -> Timeout
                "FLAG" -> Flag
                "PING" -> Ping(int(0) ?: return null)
                "NEED" -> Need
                "ALL" -> All(arg.split(",").filter { it.isNotEmpty() })
                "RSM" -> Resume(
                    f[0], long(1) ?: return null, long(2) ?: return null,
                    f.getOrNull(3).orEmpty().split(",").filter { it.isNotEmpty() },
                )
                "BYE" -> Bye
                else -> null
            }
        }
    }
}
