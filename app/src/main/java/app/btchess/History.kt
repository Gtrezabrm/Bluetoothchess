package app.btchess

import android.content.Context
import app.btchess.engine.Board
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

data class Tally(val name: String, val won: Int, val drawn: Int, val lost: Int) {
    val total get() = won + drawn + lost
}

object History {
    private const val MAX = 100

    private fun file(ctx: Context) = File(ctx.filesDir, "history.json")

    fun load(ctx: Context): List<GameRecord> = try {
        val arr = JSONArray(file(ctx).readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            GameRecord(
                o.getLong("t"), o.getString("o"), o.getBoolean("l"), o.getBoolean("w"), o.getString("r"),
                o.getString("k"), o.getInt("m"), o.getInt("i"), o.getString("mv").split(" ").filter { it.isNotEmpty() },
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun save(ctx: Context, list: List<GameRecord>) {
        try {
            val arr = JSONArray()
            list.take(MAX).forEach { r ->
                arr.put(
                    JSONObject().put("t", r.time).put("o", r.opponent).put("l", r.local).put("w", r.myWhite)
                        .put("r", r.result).put("k", r.kind).put("m", r.minutes).put("i", r.inc)
                        .put("mv", r.moves.joinToString(" ")),
                )
            }
            val tmp = File(ctx.filesDir, "history.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file(ctx))
        } catch (_: Exception) {
        }
    }

    /** Win / draw / loss per opponent over games played between two phones (finished ones only). */
    fun tallies(list: List<GameRecord>): List<Tally> =
        list.filter { it.mine() != null }.groupBy { it.opponent }.map { (n, rs) ->
            Tally(n, rs.count { it.mine() == 1 }, rs.count { it.mine() == 0 }, rs.count { it.mine() == -1 })
        }.sortedByDescending { it.total }

    private fun tag(name: String) = name.replace('"', '\'').replace('\\', '/').ifBlank { "Player" }

    fun pgn(r: GameRecord, myName: String): String {
        val me = tag(myName)
        val opp = tag(r.opponent)
        val white = if (r.local) "White" else if (r.myWhite) me else opp
        val black = if (r.local) "Black" else if (r.myWhite) opp else me
        val date = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(r.time))
        val sb = StringBuilder()
        sb.append("[Event \"Bluetooth Chess\"]\n[Date \"$date\"]\n[White \"$white\"]\n[Black \"$black\"]\n")
        sb.append("[Result \"${r.result}\"]\n")
        sb.append("[TimeControl \"${if (r.minutes > 0) "${r.minutes * 60}+${r.inc}" else "-"}\"]\n\n")
        var b = Board.start()
        val line = StringBuilder()
        for ((i, u) in r.moves.withIndex()) {
            val m = Board.parseUci(b, u)
            if (m < 0) break
            if (i % 2 == 0) line.append(i / 2 + 1).append(". ")
            line.append(b.san(m)).append(' ')
            b = b.make(m)
        }
        sb.append(line).append(r.result).append('\n')
        return sb.toString()
    }
}
