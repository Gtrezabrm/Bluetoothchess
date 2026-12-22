package app.btchess.review

import app.btchess.engine.Board
import app.btchess.engine.Review
import app.btchess.game.Replay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ReviewState(
    val done: Int,
    val total: Int,
    val result: Review.Result?,
    val boards: List<Board>,
    val moves: List<Int>,
    val sans: List<String>,
    val selected: Int,
    val whiteName: String = "",
    val blackName: String = "",
    val flipped: Boolean = false,
)

/** Post-game review: runs the analyser in the background and tracks the selected ply. */
class ReviewController(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<ReviewState?>(null)
    val state: StateFlow<ReviewState?> = _state.asStateFlow()
    private var job: Job? = null

    fun open(replay: Replay, whiteName: String, blackName: String, flipped: Boolean) {
        job?.cancel()
        val moves = replay.moves
        _state.value = ReviewState(
            0, moves.size + 1, null, replay.boards, moves, replay.sans, moves.size, whiteName, blackName, flipped,
        )
        job = scope.launch(Dispatchers.Default) {
            val result = Review.analyze(moves) { done, _ ->
                if (isActive) _state.update { it?.copy(done = done) }
                isActive
            }
            if (result != null && isActive) _state.update { it?.copy(done = it.total, result = result) }
        }
    }

    fun select(ply: Int) = _state.update { it?.copy(selected = ply.coerceIn(0, it.moves.size)) }

    fun close() {
        job?.cancel()
        job = null
    }
}
