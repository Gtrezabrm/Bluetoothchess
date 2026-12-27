package app.btchess.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The history and the one unfinished game: what is on disk, and the rules for changing it. */
class GameStore(context: Context, private val scope: CoroutineScope) {
    private val ctx = context.applicationContext

    var history: List<GameRecord> = History.load(ctx)
        private set
    var saved: SavedGame? = SavedGame.load(ctx)
        private set

    fun add(record: GameRecord) {
        history = (listOf(record) + history).take(History.MAX)
        val list = history
        scope.launch(Dispatchers.IO) { History.save(ctx, list) }
    }

    /**
     * The game with [id] now looks like [now] (null: nothing left to continue). Only one unfinished
     * game is kept, so one that gets replaced goes to the history.
     */
    fun keep(id: String, now: SavedGame?) {
        val old = saved
        if (now == null && old?.id != id) return // never delete another game
        if (now != null && old != null && old.id != now.id) add(old.unfinished())
        saved = now
        SavedGame.store(ctx, now)
    }

    /** The player lets the unfinished game go: it is recorded, but not as a loss. */
    fun discard() {
        add(saved?.unfinished() ?: return)
        saved = null
        SavedGame.store(ctx, null)
    }

    private fun SavedGame.unfinished() = GameRecord(
        System.currentTimeMillis(), if (local) "" else opponent, local, myWhite, "*",
        "DISCONNECT", minutes, inc, moves,
    )
}
