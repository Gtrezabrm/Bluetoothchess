package app.btchess.game

/** After a reconnect both phones send their moves; this decides whose history counts. */
object ResumeRule {
    /**
     * A history that only continues the other one wins (a move was lost on the way);
     * otherwise, equal or different, the host's counts, together with its clocks.
     */
    fun takeTheirs(mine: List<String>, theirs: List<String>, iAmHost: Boolean): Boolean = when {
        theirs.size > mine.size && theirs.subList(0, mine.size) == mine -> true
        mine.size > theirs.size && mine.subList(0, theirs.size) == theirs -> false
        else -> !iAmHost
    }
}
