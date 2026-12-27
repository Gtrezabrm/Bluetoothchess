package app.btchess.data

import android.content.Context

/** Where games are kept; tests keep them in memory. */
interface Disk {
    fun history(): List<GameRecord>
    fun saveHistory(list: List<GameRecord>)
    fun saved(): SavedGame?
    fun storeSaved(game: SavedGame?)
}

class FileDisk(context: Context) : Disk {
    private val ctx = context.applicationContext
    override fun history() = History.load(ctx)
    override fun saveHistory(list: List<GameRecord>) = History.save(ctx, list)
    override fun saved() = SavedGame.load(ctx)
    override fun storeSaved(game: SavedGame?) = SavedGame.store(ctx, game)
}
