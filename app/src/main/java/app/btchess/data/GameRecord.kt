package app.btchess.data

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
}
