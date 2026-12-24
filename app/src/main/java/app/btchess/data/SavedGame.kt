package app.btchess.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/** The one unfinished game, kept so it can be continued after the app or the phone was closed. */
data class SavedGame(
    val id: String,
    val opponent: String,
    val myWhite: Boolean,
    val local: Boolean,
    val isHost: Boolean,
    val hostName: String, // what the host advertises: the guest searches for it
    val moves: List<String>,
    val whiteMs: Long,
    val blackMs: Long,
    val minutes: Int,
    val inc: Int,
) {
    companion object {
        private fun file(ctx: Context) = File(ctx.filesDir, "saved.json")

        fun load(ctx: Context): SavedGame? = try {
            val o = JSONObject(file(ctx).readText())
            SavedGame(
                o.getString("id"), o.getString("o"), o.getBoolean("w"), o.getBoolean("l"), o.getBoolean("h"),
                o.getString("hn"), o.getString("mv").split(" ").filter { it.isNotEmpty() },
                o.getLong("wm"), o.getLong("bm"), o.getInt("m"), o.getInt("i"),
            )
        } catch (_: Exception) {
            null
        }

        /** Null removes the stored game. */
        fun store(ctx: Context, s: SavedGame?) {
            try {
                if (s == null) {
                    file(ctx).delete()
                    return
                }
                val o = JSONObject().put("id", s.id).put("o", s.opponent).put("w", s.myWhite).put("l", s.local)
                    .put("h", s.isHost).put("hn", s.hostName).put("mv", s.moves.joinToString(" "))
                    .put("wm", s.whiteMs).put("bm", s.blackMs).put("m", s.minutes).put("i", s.inc)
                val tmp = File(ctx.filesDir, "saved.tmp")
                tmp.writeText(o.toString())
                tmp.renameTo(file(ctx))
            } catch (_: Exception) {
            }
        }
    }
}
