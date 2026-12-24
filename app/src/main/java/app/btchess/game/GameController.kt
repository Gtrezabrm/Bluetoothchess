package app.btchess.game

import android.os.SystemClock
import app.btchess.R
import app.btchess.audio.Cue
import app.btchess.data.SavedGame
import app.btchess.engine.Board
import app.btchess.net.Msg
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** The game being played: moves, clocks, offers, and what the opponent's messages do to it. */
class GameController(private val scope: CoroutineScope, private val host: Host) {
    interface Host {
        val isHost: Boolean
        val autoFlip: Boolean
        fun send(msg: Msg)
        fun notify(res: Int)
        fun cue(cue: Cue)
        fun onGameStarted()

        /** A new game replaced one that was still waiting to be resumed. */
        fun onAbandoned(game: GameUi)
    }

    private val _state = MutableStateFlow<GameUi?>(null)
    val state: StateFlow<GameUi?> = _state.asStateFlow()
    val current: GameUi? get() = _state.value

    /** Counts games, so each finished one is saved once. */
    var serial = 0
        private set

    var opponent = ""
        set(value) {
            field = value
            _state.update { it?.copy(opponent = value) }
        }

    private val clock = GameClock { SystemClock.elapsedRealtime() }
    private var clockJob: Job? = null
    private var keys = mutableListOf<String>()
    private var lastTick = -1L // the low-time second already sounded

    // ---------- lifecycle ----------

    fun begin(myWhite: Boolean, local: Boolean, minutes: Int, increment: Int, id: String = newId()) {
        serial++
        val b = Board.start()
        keys = mutableListOf(b.key())
        val time = minutes * 60_000L
        _state.value = GameUi(
            board = b, myWhite = myWhite, id = id, local = local, opponent = opponent, legal = b.legal().toList(),
            clockMin = minutes, incSec = increment, autoFlip = host.autoFlip, whiteMs = time, blackMs = time,
        )
        clock.reset(time)
        stopClock()
        if (minutes > 0) startClock(whiteToMove = true)
        host.onGameStarted()
    }

    /** Host side of a new game: announce it and begin. [color]: 0 white, 1 black, 2 random. */
    fun hostNewGame(color: Int, minutes: Int, increment: Int) {
        val white = when (color) {
            0 -> true
            1 -> false
            else -> Random.nextBoolean()
        }
        val id = newId()
        host.send(Msg.Start(white, minutes, increment, id))
        begin(white, local = false, minutes, increment, id)
    }

    private fun newId() = java.lang.Long.toHexString(Random.nextLong())

    /** Puts a stored game back. A two-phone game waits, paused, for the opponent. */
    fun restore(s: SavedGame) {
        serial++
        stopClock()
        opponent = s.opponent
        val replay = Replay.ofUci(s.moves)
        keys = replay.keys()
        clock.reset(s.minutes * 60_000L)
        clock.set(s.whiteMs, s.blackMs)
        _state.value = GameUi(
            board = replay.last, myWhite = s.myWhite, id = s.id, local = s.local, opponent = s.opponent,
            legal = replay.last.legal().toList(), moves = replay.moves, sans = replay.sans,
            lastMove = replay.moves.lastOrNull() ?: -1, clockMin = s.minutes, incSec = s.inc,
            autoFlip = host.autoFlip, whiteMs = maxOf(s.whiteMs, 0), blackMs = maxOf(s.blackMs, 0),
            paused = !s.local,
        )
        if (s.local && s.minutes > 0) startClock(replay.last.white)
        host.onGameStarted()
    }

    /** What has to be stored to continue this game later; null when there is nothing to continue. */
    fun snapshot(isHost: Boolean, hostName: String): SavedGame? {
        val g = current ?: return null
        if (g.over != null || g.moves.isEmpty()) return null
        return SavedGame(
            id = g.id, opponent = g.opponent, myWhite = g.myWhite, local = g.local, isHost = isHost,
            hostName = hostName, moves = g.moves.map { Board.uci(it) }, whiteMs = clock.left(true),
            blackMs = clock.left(false), minutes = g.clockMin, inc = g.incSec,
        )
    }

    /** Sent to the opponent after a reconnect, so both can agree on the position. */
    fun resumeMessage(): Msg? {
        val g = current ?: return null
        return Msg.Resume(g.id, clock.left(true), clock.left(false), g.moves.map { Board.uci(it) })
    }

    fun close() {
        stopClock()
        _state.value = null
    }

    fun flip() = _state.update { it?.copy(autoFlip = !it.autoFlip) }

    fun setSlowLink(slow: Boolean) {
        _state.update { g -> g?.copy(slowLink = slow && !g.local && g.over == null && !g.paused) }
    }

    // ---------- connection changes ----------

    /** The link broke mid-game: freeze everything until the same game is shown again. */
    fun pause() {
        stopClock()
        _state.update {
            it?.copy(
                paused = true, slowLink = false, selected = -1, targets = emptySet(), pendingPromo = null,
                drawOffered = false, drawPending = false, takebackPending = false, takebackOffered = 0,
                canClaimWin = false,
            )
        }
    }

    /** The opponent is back with the same game: take the newer history and carry on. */
    private fun resumeWith(msg: Msg.Resume) {
        val g = current ?: return
        if (!g.paused || g.over != null || msg.id != g.id) return
        var next = g.copy(paused = false)
        if (ResumeRule.takeTheirs(g.moves.map { Board.uci(it) }, msg.moves, host.isHost)) {
            val replay = Replay.ofUci(msg.moves)
            keys = replay.keys()
            next = next.copy(
                board = replay.last, moves = replay.moves, sans = replay.sans,
                lastMove = replay.moves.lastOrNull() ?: -1, legal = replay.last.legal().toList(),
            )
            clock.set(msg.white, msg.black)
        }
        _state.value = next
        if (next.clockMin > 0) startClock(next.board.white)
    }

    /** The opponent's phone is gone for good. */
    fun opponentLeft() {
        stopClock()
        _state.update {
            it?.copy(
                over = it.over ?: GameEnd(EndKind.DISCONNECT, null), opponentGone = true, paused = false,
                slowLink = false, selected = -1, targets = emptySet(), pendingPromo = null,
                drawOffered = false, drawPending = false, takebackOffered = 0, canClaimWin = false,
            )
        }
    }

    // ---------- my actions ----------

    private fun playing(): GameUi? = current?.takeIf { it.over == null && !it.paused }

    fun onSquare(s: Int) {
        val g = playing() ?: return
        if (g.pendingPromo != null) return
        val b = g.board
        if (!g.local && b.white != g.myWhite) return
        if (s in g.targets) {
            val ms = g.legal.filter { Board.fromSq(it) == g.selected && Board.toSq(it) == s }
            if (ms.size > 1) {
                _state.value = g.copy(pendingPromo = ms)
            } else if (ms.size == 1) {
                play(ms[0], remote = false)
            }
            return
        }
        val own = if (b.white) b.sq[s] > 0 else b.sq[s] < 0
        _state.value = if (own && s != g.selected) {
            g.copy(
                selected = s,
                targets = g.legal.filter { Board.fromSq(it) == s }.map { Board.toSq(it) }.toSet(),
            )
        } else {
            g.copy(selected = -1, targets = emptySet())
        }
    }

    fun choosePromotion(piece: Int) {
        val m = playing()?.pendingPromo?.firstOrNull { Board.promoOf(it) == piece } ?: return
        play(m, remote = false)
    }

    fun cancelPromotion() {
        _state.update { it?.copy(pendingPromo = null, selected = -1, targets = emptySet()) }
    }

    fun resign() {
        val g = current?.takeIf { it.over == null } ?: return
        val loserWhite = if (g.local) g.board.white else g.myWhite
        if (!g.local && !g.paused) host.send(Msg.Resign)
        finish(GameEnd(EndKind.RESIGN, whiteWins = !loserWhite))
    }

    fun offerDraw() {
        val g = playing() ?: return
        if (g.local || g.drawPending) return
        _state.value = g.copy(drawPending = true)
        host.send(Msg.DrawOffer)
        host.notify(R.string.draw_sent)
    }

    fun answerDraw(accept: Boolean) {
        val g = current ?: return
        if (accept && g.over == null) {
            host.send(Msg.DrawAccept)
            finish(GameEnd(EndKind.AGREED, null))
        } else {
            host.send(Msg.DrawDecline)
            _state.value = g.copy(drawOffered = false)
        }
    }

    /** Ask to take back my last move (and the opponent's reply, if it has been played). */
    fun requestTakeback() {
        val g = playing() ?: return
        if (g.moves.isEmpty()) return
        if (g.local) {
            undo(1)
            return
        }
        val n = if (g.board.white == g.myWhite) 2 else 1
        if (n > g.moves.size) {
            host.notify(R.string.takeback_none)
            return
        }
        if (g.takebackPending) return
        _state.value = g.copy(takebackPending = true)
        host.send(Msg.TakebackAsk(n, g.moves.size))
        host.notify(R.string.takeback_sent)
    }

    fun answerTakeback(accept: Boolean) {
        val g = current ?: return
        val n = g.takebackOffered
        if (accept && g.over == null && n in 1..g.moves.size) {
            host.send(Msg.TakebackAccept(n, g.moves.size))
            undo(n)
        } else {
            host.send(Msg.TakebackDecline)
            _state.value = g.copy(takebackOffered = 0)
        }
    }

    fun claimWin() {
        val g = playing() ?: return
        if (!g.canClaimWin) return
        host.send(Msg.Flag)
        finish(flagFall(g.board, winnerWhite = g.myWhite))
    }

    fun rematch() {
        val g = current ?: return
        if (g.local) {
            begin(myWhite = true, local = true, g.clockMin, g.incSec)
            return
        }
        _state.value = g.copy(rematchMine = true)
        host.send(Msg.Rematch)
        maybeRematch()
    }

    private fun maybeRematch() {
        val g = current ?: return
        if (host.isHost && g.rematchMine && g.rematchTheirs && g.over?.kind != EndKind.DISCONNECT) {
            // colors swap
            hostNewGame(if (g.myWhite) 1 else 0, g.clockMin, g.incSec)
        }
    }

    // ---------- the opponent's messages ----------

    /** Game messages only; the connection ones (HI, BYE) are handled by the owner. */
    fun receive(msg: Msg) {
        if (msg is Msg.Start) {
            if (!host.isHost) {
                current?.takeIf { it.paused && it.moves.isNotEmpty() }?.let { host.onAbandoned(it) }
                begin(myWhite = !msg.hostWhite, local = false, msg.minutes, msg.increment, msg.id)
            }
            return
        }
        if (msg is Msg.Resume) {
            resumeWith(msg)
            return
        }
        // nothing else counts until the other phone has shown it has the same game
        val g = current?.takeIf { !it.paused } ?: return
        val running = g.over == null
        when (msg) {
            is Msg.Move -> if (running && !g.local && g.board.white != g.myWhite) {
                val m = Board.parseUci(g.board, msg.uci)
                if (m >= 0) play(m, remote = true)
            }
            // their clock ran out, or they claim that mine did
            Msg.Timeout -> if (running) finish(flagFall(g.board, winnerWhite = g.myWhite))
            Msg.Flag -> if (running) finish(flagFall(g.board, winnerWhite = !g.myWhite))
            Msg.Resign -> if (running) finish(GameEnd(EndKind.RESIGN, whiteWins = g.myWhite))
            Msg.DrawOffer -> if (running) _state.value = g.copy(drawOffered = true)
            Msg.DrawAccept -> if (running && g.drawPending) finish(GameEnd(EndKind.AGREED, null))
            Msg.DrawDecline -> {
                _state.value = g.copy(drawPending = false)
                host.notify(R.string.draw_declined)
            }
            is Msg.TakebackAsk -> if (running && msg.plies in 1..2 && msg.size == g.moves.size && msg.plies <= msg.size) {
                _state.value = g.copy(takebackOffered = msg.plies)
            } else {
                host.send(Msg.TakebackDecline)
            }
            is Msg.TakebackAccept ->
                if (running && g.takebackPending && msg.size == g.moves.size && msg.plies in 1..msg.size) undo(msg.plies)
            Msg.TakebackDecline -> {
                _state.value = g.copy(takebackPending = false)
                host.notify(R.string.takeback_declined)
            }
            is Msg.Ping -> if (!g.local && running && msg.plies > g.moves.size) host.send(Msg.Need) // a move got lost
            Msg.Need -> if (!g.local && g.moves.isNotEmpty()) host.send(Msg.All(g.moves.map { Board.uci(it) }))
            is Msg.All -> catchUp(msg.moves)
            Msg.Rematch -> {
                _state.value = g.copy(rematchTheirs = true)
                maybeRematch()
            }
            is Msg.Hi, is Msg.Start, is Msg.Resume, Msg.Bye -> Unit
        }
    }

    private fun catchUp(list: List<String>) {
        val g = current ?: return
        if (g.local || g.over != null || list.size <= g.moves.size) return
        // histories differ: do nothing
        for (i in g.moves.indices) if (Board.uci(g.moves[i]) != list[i]) return
        for (i in g.moves.size until list.size) {
            val m = Board.parseUci(current?.board ?: return, list[i])
            if (m < 0) return
            play(m, remote = true)
        }
    }

    // ---------- moves ----------

    private fun play(m: Int, remote: Boolean) {
        val g = current ?: return
        if (g.over != null) return
        val b = g.board
        val san = b.san(m)
        val nb = b.make(m)
        val key = nb.key()
        keys.add(key)
        if (g.clockMin > 0) clock.press(g.incSec * 1000L)
        val end: GameEnd? = when (nb.status()) {
            Board.CHECKMATE -> GameEnd(EndKind.CHECKMATE, b.white)
            Board.STALEMATE -> GameEnd(EndKind.STALEMATE, null)
            Board.FIFTY -> GameEnd(EndKind.FIFTY, null)
            Board.MATERIAL -> GameEnd(EndKind.MATERIAL, null)
            else -> if (keys.count { it == key } >= 3) GameEnd(EndKind.REPETITION, null) else null
        }
        if (end != null) stopClock()
        _state.value = g.copy(
            board = nb, selected = -1, targets = emptySet(), lastMove = m,
            sans = g.sans + san, moves = g.moves + m, legal = nb.legal().toList(), over = end,
            pendingPromo = null, drawOffered = false, drawPending = false,
            takebackPending = false, takebackOffered = 0, canClaimWin = false,
            whiteMs = shownTime(g, white = true), blackMs = shownTime(g, white = false),
        )
        if (!remote) host.send(Msg.Move(Board.uci(m)))
        host.cue(
            when {
                san.endsWith("+") || san.endsWith("#") -> Cue.CHECK
                san.startsWith("O-O") -> Cue.CASTLE
                san.contains('x') -> Cue.CAPTURE
                else -> Cue.MOVE
            },
        )
        if (end != null) {
            cueAfter(380, endCue(g, end))
        } else if (remote && !g.local) {
            cueAfter(260, Cue.TURN) // the opponent just moved: it is my turn now
        }
    }

    /** Takes back the last [n] plies (rebuilds the position by replaying what is left). */
    private fun undo(n: Int) {
        val g = current ?: return
        if (g.over != null || n < 1 || n > g.moves.size) return
        val replay = Replay.of(g.moves.dropLast(n))
        keys = replay.keys()
        // the side that was on move pays for the time spent; the clock then runs for the restored side
        if (g.clockMin > 0) clock.resume(replay.last.white)
        _state.value = g.copy(
            board = replay.last, moves = replay.moves, sans = replay.sans, lastMove = replay.moves.lastOrNull() ?: -1,
            legal = replay.last.legal().toList(), selected = -1, targets = emptySet(), pendingPromo = null,
            drawOffered = false, drawPending = false, takebackPending = false, takebackOffered = 0, canClaimWin = false,
        )
        host.cue(Cue.MOVE)
    }

    private fun flagFall(board: Board, winnerWhite: Boolean) =
        GameEnd(EndKind.TIMEOUT, if (board.canMate(winnerWhite)) winnerWhite else null)

    private fun finish(end: GameEnd) {
        val g = current ?: return
        stopClock()
        cueAfter(200, endCue(g, end))
        _state.value = g.copy(
            over = end, selected = -1, targets = emptySet(), pendingPromo = null, drawOffered = false,
            canClaimWin = false, paused = false,
        )
    }

    private fun endCue(g: GameUi, end: GameEnd): Cue? = when {
        end.kind == EndKind.DISCONNECT || end.whiteWins == null -> null
        g.local || end.whiteWins == g.myWhite -> Cue.WIN
        else -> Cue.LOSE
    }

    private fun cueAfter(ms: Long, cue: Cue?) {
        if (cue == null) return
        scope.launch {
            delay(ms)
            host.cue(cue)
        }
    }

    // ---------- clock ----------

    private fun shownTime(g: GameUi, white: Boolean) = if (g.clockMin > 0) maxOf(clock.left(white), 0) else 0

    private fun stopClock() {
        clockJob?.cancel()
        clockJob = null
        clock.stop()
    }

    private fun startClock(whiteToMove: Boolean) {
        clock.resume(whiteToMove)
        clockJob?.cancel()
        clockJob = scope.launch {
            while (true) {
                delay(100)
                if (!tick()) break
            }
        }
    }

    /** Updates the shown times and calls the flag; false once the game is over. */
    private fun tick(): Boolean {
        val g = current ?: return false
        if (g.over != null) return false
        val moverLeft = clock.left(g.board.white)
        val myFlag = g.local || g.board.white == g.myWhite
        if (moverLeft <= 0 && myFlag) {
            if (!g.local) host.send(Msg.Timeout)
            finish(flagFall(g.board, winnerWhite = !g.board.white))
            return false
        }
        // each phone calls only its own flag; if theirs stays silent, offer the win
        val claim = !myFlag && moverLeft <= -CLAIM_AFTER_MS
        if (myFlag && moverLeft in 1..LOW_TIME_MS) {
            val second = g.moves.size * 100L + (moverLeft + 999) / 1000
            if (second != lastTick) {
                lastTick = second
                host.cue(Cue.TICK)
            }
        }
        val w = shownTime(g, white = true)
        val b = shownTime(g, white = false)
        // tenths are shown in the last seconds, whole seconds before that
        fun shown(ms: Long) = if (ms < LOW_TIME_MS) ms / 100 else 1000 + ms / 1000
        if (shown(w) != shown(g.whiteMs) || shown(b) != shown(g.blackMs) || claim != g.canClaimWin) {
            _state.value = g.copy(whiteMs = w, blackMs = b, canClaimWin = claim)
        }
        return true
    }

    private companion object {
        const val CLAIM_AFTER_MS = 5_000L
        const val LOW_TIME_MS = 10_000L
    }
}
