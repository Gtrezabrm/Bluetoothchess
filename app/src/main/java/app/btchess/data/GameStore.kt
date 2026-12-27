package app.btchess.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The history and the one unfinished game: what is on disk, and the rules for changing it. */
class GameStore(
    private val disk: Disk,
    private val scope: CoroutineScope,
    val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    var history: List<GameRecord> = disk.history()
        private set
    var saved: SavedGame? = disk.saved()
        private set

    fun add(record: GameRecord) {
        history = (listOf(record) + history).take(History.MAX)
        val list = history
        scope.launch(io) { disk.saveHistory(list) }
    }

    /**
     * The game with [id] now looks like [game] (null: nothing left to continue). Only one unfinished
     * game is kept, so one that gets replaced goes to the history.
     */
    fun keep(id: String, game: SavedGame?) {
        val old = saved
        if (game == null && old?.id != id) return // never delete another game
        if (game != null && old != null && old.id != game.id) add(old.unfinished())
        saved = game
        disk.storeSaved(game)
    }

    /** The player lets the unfinished game go: it is recorded, but not as a loss. */
    fun discard() {
        add(saved?.unfinished() ?: return)
        saved = null
        disk.storeSaved(null)
    }

    private fun SavedGame.unfinished() = GameRecord(
        now(), if (local) "" else opponent, local, myWhite, "*",
        "DISCONNECT", minutes, inc, moves,
    )
}
