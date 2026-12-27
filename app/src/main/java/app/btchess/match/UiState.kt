package app.btchess.match


import androidx.annotation.StringRes
import app.btchess.bt.Peer
import app.btchess.data.GameRecord
import app.btchess.data.SavedGame

enum class Screen { HOME, HOST_WAIT, JOIN, GAME, REVIEW, HISTORY }

/** Everything outside the game itself: lobby, settings and history. */
data class UiState(
    val screen: Screen = Screen.HOME,
    val name: String = "",
    val devices: List<Peer> = emptyList(),
    @StringRes val scanNote: Int? = null,
    val diag: List<String> = emptyList(),
    @StringRes val hostStatus: Int? = null,
    val probingName: String = "",
    val sound: Boolean = true,
    val vibrate: Boolean = true,
    val colorPref: Int = 2, // 0 white, 1 black, 2 random
    val minutes: Int = 0, // 0 = no clock
    val inc: Int = 0, // seconds added after each move
    val history: List<GameRecord> = emptyList(),
    val saved: SavedGame? = null, // an unfinished game that can be continued
    val connecting: Boolean = false,
    @StringRes val notice: Int? = null,
)
