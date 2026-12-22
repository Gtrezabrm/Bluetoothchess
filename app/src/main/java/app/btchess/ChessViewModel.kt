package app.btchess

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.btchess.bt.BleManager
import app.btchess.bt.Link
import app.btchess.bt.Peer
import app.btchess.engine.Board
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/**
 * Wire protocol (one UTF-8 line per message):
 *   HI|name      both sides, right after connecting
 *   START|w|m|i  host -> guest: w = 1 if the host plays white, m minutes (0 = no clock), i increment seconds
 *   MV|e2e4q     a move (UCI, optional promotion letter)
 *   RES          I resign
 *   DRW / DOK / DNO   draw offer / accept / decline
 *   TKB|n|size / TOK|n|size / TNO   take back last n plies (size = moves played, for sync)
 *   RMT          I want a rematch (host starts it once both asked; colors swap)
 *   TMO          my clock ran out
 *   PING|n       heartbeat with the number of plies played; a peer that has fewer answers NEED
 *   NEED / ALL|uci,uci,...   resend of the whole move list
 *   CLK|w|b      host -> guest after a reconnect: remaining milliseconds
 *   BYE          I left the game on purpose (do not try to reconnect)
 */
class ChessViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("btchess", Context.MODE_PRIVATE)
    private val ble = BleManager(app)

    private val feedback = Feedback(app)

    private fun saveRecord(g: GameUi) {
        val end = g.over ?: return
        if (g.moves.isEmpty()) return
        val result = when {
            end.kind == EndKind.DISCONNECT -> "*"
            end.whiteWins == true -> "1-0"
            end.whiteWins == false -> "0-1"
            else -> "1/2-1/2"
        }
        val r = GameRecord(
            System.currentTimeMillis(), if (g.local) "" else g.opponent, g.local, g.myWhite, result,
            end.kind.name, g.clockMin, g.incSec, g.moves.map { Board.uci(it) },
        )
        val list = (listOf(r) + _ui.value.history).take(100)
        _ui.update { it.copy(history = list) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { History.save(getApplication(), list) }
    }

    fun openHistory() = _ui.update { it.copy(screen = Screen.HISTORY) }

    fun openRecord(r: GameRecord) {
        var b = Board.start()
        val boards = arrayListOf(b)
        val moves = ArrayList<Int>()
        val sans = ArrayList<String>()
        for (u in r.moves) {
            val m = Board.parseUci(b, u)
            if (m < 0) break
            sans.add(b.san(m))
            b = b.make(m)
            moves.add(m)
            boards.add(b)
        }
        if (moves.isEmpty()) return
        val me = _ui.value.name
        val opp = r.opponent.ifBlank { "" }
        val w = if (r.local) "" else if (r.myWhite) me else opp
        val bl = if (r.local) "" else if (r.myWhite) opp else me
        reviewBack = Screen.HISTORY
        startReview(boards, moves, sans, w, bl, flipped = !r.local && !r.myWhite)
    }

    fun toggleFlip() {
        val g = _game.value ?: return
        _game.value = g.copy(autoFlip = !g.autoFlip)
        prefs.edit().putBoolean("flip", !g.autoFlip).apply()
    }

    private val _ui = MutableStateFlow(
        UiState(
            name = prefs.getString("name", null) ?: Build.MODEL.orEmpty().take(18),
            sound = prefs.getBoolean("sound", true),
            vibrate = prefs.getBoolean("vibrate", true),
            colorPref = prefs.getInt("color", 2),
            minutes = prefs.getInt("minutes", 0),
            inc = prefs.getInt("inc", 0),
        )
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _game = MutableStateFlow<GameUi?>(null)
    val game: StateFlow<GameUi?> = _game.asStateFlow()

    private val _review = MutableStateFlow<ReviewState?>(null)
    val review: StateFlow<ReviewState?> = _review.asStateFlow()
    private var reviewJob: Job? = null

    private var gameSerial = 0
    private var savedSerial = 0
    private var reviewBack = Screen.GAME

    init {
        _ui.update { it.copy(history = History.load(app)) }
        viewModelScope.launch { // every finished game is written to the history once
            _game.collect { g ->
                if (g?.over != null && savedSerial != gameSerial) {
                    savedSerial = gameSerial
                    saveRecord(g)
                }
            }
        }
    }


    fun openReview() {
        val g = _game.value ?: return
        if (g.moves.isEmpty()) return
        val boards = ArrayList<Board>()
        var b = Board.start()
        boards.add(b)
        for (m in g.moves) {
            b = b.make(m)
            boards.add(b)
        }
        reviewBack = Screen.GAME
        val w = if (g.myWhite || g.local) _ui.value.name else g.opponent
        val bl = if (!g.myWhite && !g.local) _ui.value.name else g.opponent
        startReview(boards, g.moves, g.sans, w, bl, flipped = !g.local && !g.myWhite)
    }

    private fun startReview(boards: List<Board>, moves: List<Int>, sans: List<String>, w: String, bl: String, flipped: Boolean) {
        _review.value = ReviewState(0, moves.size + 1, null, boards, moves, sans, moves.size, w, bl, flipped)
        _ui.update { it.copy(screen = Screen.REVIEW) }
        reviewJob?.cancel()
        reviewJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val me = this.coroutineContext[Job]
            val res = app.btchess.engine.Review.analyze(moves) { d, _ ->
                _review.update { it?.copy(done = d) }
                me?.isActive != false
            }
            if (res != null && me?.isActive != false) _review.update { it?.copy(done = it.total, result = res) }
        }
    }

    fun reviewSelect(i: Int) = _review.update { it?.copy(selected = i.coerceIn(0, it.moves.size)) }

    fun closeReview() {
        reviewJob?.cancel()
        reviewJob = null
        _ui.update { it.copy(screen = reviewBack) }
    }

    private var statusJob: kotlinx.coroutines.Job? = null
    private var link: Link? = null
    private var isHost = false
    private var job: Job? = null
    private var scanJob: Job? = null
    private var beat: Job? = null
    private var watch: Job? = null
    @Volatile
    private var lastRx = 0L
    private var opponentName = ""
    private var hostScanName = "" // the (possibly shortened) name the host advertises
    private var keys = mutableListOf<String>()

    // ---------- home / lobby ----------

    fun setName(n: String) {
        val clean = n.replace("|", "").replace("\n", "").replace("\r", "").take(18)
        _ui.update { it.copy(name = clean) }
        prefs.edit().putString("name", clean).apply()
    }

    fun setColorPref(c: Int) {
        _ui.update { it.copy(colorPref = c) }
        prefs.edit().putInt("color", c).apply()
    }

    fun setTimeControl(m: Int, inc: Int) {
        _ui.update { it.copy(minutes = m, inc = inc) }
        prefs.edit().putInt("minutes", m).putInt("inc", inc).apply()
    }

    fun toggleSound() {
        val on = !_ui.value.sound
        _ui.update { it.copy(sound = on) }
        prefs.edit().putBoolean("sound", on).apply()
        if (on) {
            feedback.play(Cue.MOVE, true, false) // audible confirmation
            val am = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0) {
                _ui.update { it.copy(notice = R.string.volume_muted) }
            }
        }
    }


    fun toggleVibrate() {
        // (own preference, independent from sound)
        val on = !_ui.value.vibrate
        _ui.update { it.copy(vibrate = on) }
        prefs.edit().putBoolean("vibrate", on).apply()
        if (on) feedback.play(Cue.CAPTURE, false, true) // feel it right away
    }

    fun notify(@StringRes res: Int) = _ui.update { it.copy(notice = res) }
    fun clearNotice() = _ui.update { it.copy(notice = null) }

    fun startHosting() {
        leaveLink()
        isHost = true
        val ready = ble.startHost(_ui.value.name)
        _ui.update { it.copy(screen = Screen.HOST_WAIT, notice = null, hostStatus = ble.hostStatus) }
        if (ready == null) {
            val why = ble.hostStatus
            goHome()
            android.util.Log.w("BtChess", "hosting failed: ${getApplication<Application>().resources.getResourceEntryName(why)}")
            _ui.update { it.copy(notice = R.string.host_failed) }
            return
        }
        statusJob = viewModelScope.launch { // live status line on the waiting screen
            while (isHost && _ui.value.screen == Screen.HOST_WAIT) {
                _ui.update { it.copy(hostStatus = ble.hostStatus) }
                delay(700)
            }
        }
        job = viewModelScope.launch {
            val l = try {
                ready.await()
            } catch (e: Exception) {
                null
            }
            if (l != null) {
                attach(l)
            } else {
                _ui.update {
                    if (it.screen == Screen.HOST_WAIT) it.copy(screen = Screen.HOME, notice = R.string.host_failed) else it
                }
            }
        }
    }

    fun goJoin() {
        leaveLink()
        isHost = false
        _ui.update {
            it.copy(
                screen = Screen.JOIN, devices = emptyList(), diag = emptyList(), scanNote = null,
                connecting = false, notice = null,
            )
        }
        scanJob = viewModelScope.launch {
            ble.scan(
                log = { line -> _ui.update { it.copy(diag = (it.diag + line).takeLast(200)) } },
                note = { res -> _ui.update { it.copy(scanNote = res) } },
            ).collect { list -> _ui.update { it.copy(devices = list) } }
        }
    }

    fun rescan() = goJoin()

    fun connectTo(p: Peer) {
        scanJob?.cancel()
        scanJob = null
        _ui.update { it.copy(connecting = true, probingName = p.name) }
        hostScanName = p.name
        job = viewModelScope.launch {
            val l = ble.connect(p) { line -> _ui.update { it.copy(diag = (it.diag + line).takeLast(200)) } }
            if (l == null) {
                goJoin() // back to the live list
                _ui.update { it.copy(notice = R.string.connect_failed) }
            } else {
                attach(l)
            }
        }
    }

    fun startLocal() {
        leaveLink()
        opponentName = ""
        beginGame(myWhite = true, local = true, minutes = _ui.value.minutes, inc = _ui.value.inc)
    }

    fun goHome() {
        leaveLink()
        _game.value = null
        _ui.update { it.copy(screen = Screen.HOME, connecting = false) }
    }

    private fun leaveLink() {
        job?.cancel()
        job = null
        scanJob?.cancel()
        scanJob = null
        beat?.cancel()
        beat = null
        statusJob?.cancel()
        statusJob = null
        reviewJob?.cancel()
        reviewJob = null
        watch?.cancel()
        watch = null
        _review.value = null
        clockJob?.cancel()
        clockJob = null
        // tell the opponent this is on purpose, so their phone does not sit waiting for us
        if (_game.value?.local == false) link?.sendNow("BYE")
        link?.close()
        link = null
        ble.shutdownHost()
    }

    // ---------- connection ----------

    private fun attach(l: Link) {
        link = l
        opponentName = l.remoteName
        lastRx = android.os.SystemClock.elapsedRealtime()
        watch?.cancel()
        watch = viewModelScope.launch { // only a warning: never closes the game
            while (true) {
                delay(2_000)
                if (link !== l) break
                val g = _game.value ?: continue
                val slow = !g.local && g.over == null && android.os.SystemClock.elapsedRealtime() - lastRx > 12_000
                if (slow != g.slowLink) _game.value = g.copy(slowLink = slow)
            }
        }
        beat?.cancel()
        beat = viewModelScope.launch {
            while (true) {
                delay(5_000)
                if (link !== l) break
                send("PING|" + (_game.value?.moves?.size ?: 0))
            }
        }
        l.start(
            onLine = { line -> viewModelScope.launch { onLine(line) } },
            onClosed = { viewModelScope.launch { onClosed(l) } },
        )
        if (link !== l) return // the peer already left while the first lines were processed
        send("HI|" + _ui.value.name)
        if (_game.value?.paused == true) {
            // resume only when the right opponent says HI; drop whoever stays silent
            viewModelScope.launch {
                delay(6_000)
                if (link === l && _game.value?.paused == true) searchAgain()
            }
            return
        }
        if (!isHost) {
            // the host must send START right away; otherwise give up instead of hanging forever
            viewModelScope.launch {
                delay(8_000)
                if (link === l && _game.value == null) {
                    goJoin()
                    _ui.update { it.copy(notice = R.string.connect_failed) }
                }
            }
        }
        if (isHost) {
            val hostWhite = when (_ui.value.colorPref) {
                0 -> true
                1 -> false
                else -> Random.nextBoolean()
            }
            val min = _ui.value.minutes
            val inc = _ui.value.inc
            send("START|" + (if (hostWhite) "1" else "0") + "|" + min + "|" + inc)
            beginGame(myWhite = hostWhite, local = false, minutes = min, inc = inc)
        }
    }

    private fun send(line: String) {
        link?.send(line)
    }

    private fun onClosed(l: Link) {
        if (l !== link) return
        val g = _game.value
        if (g == null) {
            link = null
            _ui.update { it.copy(connecting = false, screen = Screen.HOME, notice = R.string.connect_failed) }
        } else if (g.over == null) {
            if (g.local) return
            pauseForReconnect(g)
        } else {
            _game.value = g.copy(opponentGone = true)
        }
    }

    /** The link broke mid-game: freeze everything and try to find each other again. */
    private fun pauseForReconnect(g: GameUi) {
        beat?.cancel()
        watch?.cancel()
        clockJob?.cancel()
        clockJob = null
        link = null
        if (g.clockMin > 0) {
            val t = now()
            if (g.board.white) baseW -= t - turnStart else baseB -= t - turnStart
            turnStart = t
        }
        _game.value = g.copy(
            paused = true, slowLink = false, selected = -1, targets = emptySet(), pendingPromo = null,
            drawOffered = false, drawPending = false, takebackPending = false, takebackOffered = 0,
        )
        searchAgain()
    }

    private fun searchAgain() {
        link?.close()
        link = null
        job?.cancel()
        scanJob?.cancel()
        job = viewModelScope.launch { if (isHost) waitForGuest() else findHost() }
    }

    /** Stays visible until the opponent is back; survives Bluetooth being switched off and on. */
    private suspend fun waitForGuest() {
        while (_game.value?.paused == true) {
            val ready = if (ble.isEnabled) ble.startHost(_ui.value.name) else null
            if (ready == null) {
                delay(2_000)
                continue
            }
            while (!ready.isCompleted && ble.isEnabled) delay(1_000)
            val l = if (ready.isCompleted) runCatching { ready.await() }.getOrNull() else null
            if (l != null) {
                attach(l)
                return
            }
            ble.shutdownHost()
            delay(2_000)
        }
    }

    private suspend fun findHost() {
        while (_game.value?.paused == true) {
            val peer = withTimeoutOrNull(15_000) {
                ble.scan(log = {}, note = {})
                    .map { list -> list.firstOrNull { it.name == hostScanName } }
                    .filterNotNull().first()
            }
            val l = peer?.let { ble.connect(it) {} }
            if (l != null) {
                attach(l)
                return
            }
            delay(1_500)
        }
    }

    private fun resumeGame() {
        val g = _game.value ?: return
        _game.value = g.copy(paused = false)
        if (g.clockMin > 0) {
            if (isHost) send("CLK|$baseW|$baseB")
            startClock(g.clockMin, keep = true)
        }
        send("PING|" + g.moves.size)
    }

    /** The player gives up waiting for the opponent to come back. */
    fun endReconnect() {
        val g = _game.value ?: return
        if (!g.paused) return
        job?.cancel()
        job = null
        ble.shutdownHost()
        _game.value = g.copy(paused = false, over = GameEnd(EndKind.DISCONNECT, null))
    }

    private fun opponentLeft() {
        beat?.cancel()
        watch?.cancel()
        link?.close()
        link = null
        val g = _game.value ?: return goJoin()
        val end = g.over ?: GameEnd(EndKind.DISCONNECT, null)
        _game.value = g.copy(
            over = end, opponentGone = true, slowLink = false, selected = -1, targets = emptySet(),
            pendingPromo = null, drawOffered = false, drawPending = false, takebackOffered = 0,
        )
    }

    private fun onLine(line: String) {
        lastRx = android.os.SystemClock.elapsedRealtime()
        _game.value?.takeIf { it.slowLink }?.let { _game.value = it.copy(slowLink = false) }
        val parts = line.split("|", limit = 2)
        val arg = parts.getOrNull(1).orEmpty()
        when (parts[0]) {
            "HI" -> {
                val g = _game.value
                val name = arg.take(24)
                if (g?.paused == true && g.opponent.isNotBlank() && name != g.opponent) {
                    searchAgain() // somebody else joined while we waited for our opponent
                    return
                }
                if (name.isNotBlank()) opponentName = name
                _game.update { it?.copy(opponent = opponentName) }
                if (g?.paused == true) resumeGame()
            }
            "BYE" -> opponentLeft()
            "START" -> if (!isHost) {
                val f = arg.split("|")
                val min = (f.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 180)
                val inc = (f.getOrNull(2)?.toIntOrNull() ?: 0).coerceIn(0, 60)
                beginGame(myWhite = f[0] != "1", local = false, minutes = min, inc = inc)
            }
            "CLK" -> if (!isHost) {
                val f = arg.split("|")
                val w = f.getOrNull(0)?.toLongOrNull()
                val bl = f.getOrNull(1)?.toLongOrNull()
                if (w != null && bl != null) {
                    baseW = w
                    baseB = bl
                    turnStart = now()
                }
            }
            "TMO" -> _game.value?.let { g ->
                if (g.over == null) finish(g, GameEnd(EndKind.TIMEOUT, whiteWins = g.myWhite))
            }
            "MV" -> remoteMove(arg)
            "RES" -> _game.value?.let { g ->
                if (g.over == null) finish(g, GameEnd(EndKind.RESIGN, whiteWins = g.myWhite))
            }
            "DRW" -> _game.update { g -> g?.takeIf { it.over == null }?.copy(drawOffered = true) ?: g }
            "DOK" -> _game.value?.let { g ->
                if (g.over == null && g.drawPending) finish(g, GameEnd(EndKind.AGREED, null))
            }
            "DNO" -> {
                _game.update { it?.copy(drawPending = false) }
                notify(R.string.draw_declined)
            }
            "TKB" -> _game.value?.let { g ->
                val f = arg.split("|")
                val n = f.getOrNull(0)?.toIntOrNull() ?: 0
                val size = f.getOrNull(1)?.toIntOrNull() ?: -1
                if (g.over == null && n in 1..2 && size == g.moves.size && n <= size) {
                    _game.value = g.copy(takebackOffered = n)
                } else {
                    send("TNO")
                }
            }
            "TOK" -> _game.value?.let { g ->
                val f = arg.split("|")
                val n = f.getOrNull(0)?.toIntOrNull() ?: 0
                val size = f.getOrNull(1)?.toIntOrNull() ?: -1
                if (g.over == null && g.takebackPending && size == g.moves.size && n in 1..size) undo(n)
            }
            "TNO" -> {
                _game.update { it?.copy(takebackPending = false) }
                notify(R.string.takeback_declined)
            }
            "PING" -> _game.value?.let { g ->
                val theirs = arg.toIntOrNull() ?: return@let
                if (!g.local && g.over == null && theirs > g.moves.size) send("NEED") // a move got lost on the way
            }
            "NEED" -> _game.value?.let { g ->
                if (!g.local && g.moves.isNotEmpty()) send("ALL|" + g.moves.joinToString(",") { Board.uci(it) })
            }
            "ALL" -> _game.value?.let { g ->
                if (g.local || g.over != null) return@let
                val list = arg.split(",").filter { it.isNotEmpty() }
                if (list.size <= g.moves.size) return@let
                for (i in g.moves.indices) if (Board.uci(g.moves[i]) != list[i]) return@let // histories differ: do nothing
                for (i in g.moves.size until list.size) {
                    val cur = _game.value ?: return@let
                    val m = Board.parseUci(cur.board, list[i])
                    if (m < 0) return@let
                    play(m, remote = true)
                }
            }
            "RMT" -> {
                _game.update { it?.copy(rematchTheirs = true) }
                maybeRematch()
            }
        }
    }

    // ---------- game ----------

    private var baseW = 0L
    private var baseB = 0L
    private var turnStart = 0L
    private var clockJob: kotlinx.coroutines.Job? = null

    private fun now() = android.os.SystemClock.elapsedRealtime()

    private fun startClock(min: Int, keep: Boolean = false) {
        clockJob?.cancel()
        clockJob = null
        if (min <= 0) return
        if (!keep) {
            baseW = min * 60_000L
            baseB = baseW
        }
        turnStart = now()
        clockJob = viewModelScope.launch {
            while (true) {
                delay(200)
                val g = _game.value ?: continue
                if (g.over != null) break
                val used = now() - turnStart
                val w = if (g.board.white) baseW - used else baseW
                val bl = if (!g.board.white) baseB - used else baseB
                val activeLeft = if (g.board.white) w else bl
                if (activeLeft <= 0L && (g.local || g.board.white == g.myWhite)) {
                    if (!g.local) send("TMO")
                    finish(g, GameEnd(EndKind.TIMEOUT, whiteWins = !g.board.white))
                    break
                }
                if (w / 1000 != g.whiteMs / 1000 || bl / 1000 != g.blackMs / 1000) {
                    _game.value = g.copy(whiteMs = maxOf(w, 0), blackMs = maxOf(bl, 0))
                }
            }
        }
    }

    private fun beginGame(myWhite: Boolean, local: Boolean, minutes: Int = 0, inc: Int = 0) {
        gameSerial++
        reviewJob?.cancel()
        val b = Board.start()
        keys = mutableListOf(b.key())
        _game.value = GameUi(
            board = b, myWhite = myWhite, local = local,
            opponent = opponentName, legal = b.legal().toList(),
            clockMin = minutes, incSec = inc, autoFlip = prefs.getBoolean("flip", true), whiteMs = minutes * 60_000L, blackMs = minutes * 60_000L,
        )
        startClock(minutes)
        _ui.update { it.copy(screen = Screen.GAME, connecting = false) }
    }

    fun onSquare(s: Int) {
        val g = _game.value ?: return
        if (g.paused) return
        if (g.over != null || g.pendingPromo != null) return
        val b = g.board
        if (!g.local && b.white != g.myWhite) return
        if (s in g.targets) {
            val ms = g.legal.filter { Board.fromSq(it) == g.selected && Board.toSq(it) == s }
            if (ms.size > 1) {
                _game.value = g.copy(pendingPromo = ms)
            } else if (ms.size == 1) {
                play(ms[0], remote = false)
            }
            return
        }
        val own = if (b.white) b.sq[s] > 0 else b.sq[s] < 0
        _game.value = if (own && s != g.selected) {
            g.copy(
                selected = s,
                targets = g.legal.filter { Board.fromSq(it) == s }.map { Board.toSq(it) }.toSet(),
            )
        } else {
            g.copy(selected = -1, targets = emptySet())
        }
    }

    fun choosePromotion(piece: Int) {
        val g = _game.value ?: return
        if (g.over != null) return
        val m = g.pendingPromo?.firstOrNull { Board.promoOf(it) == piece } ?: return
        play(m, remote = false)
    }

    fun cancelPromotion() {
        _game.update { it?.copy(pendingPromo = null, selected = -1, targets = emptySet()) }
    }

    private fun remoteMove(text: String) {
        val g = _game.value ?: return
        if (g.over != null || g.local || g.board.white == g.myWhite) return
        val m = Board.parseUci(g.board, text)
        if (m >= 0) play(m, remote = true)
    }

    private fun play(m: Int, remote: Boolean) {
        val g = _game.value ?: return
        if (g.over != null) return
        val b = g.board
        val san = b.san(m)
        val nb = b.make(m)
        val key = nb.key()
        keys.add(key)
        val moverWhite = b.white
        if (g.clockMin > 0) {
            val t = now()
            if (moverWhite) baseW -= t - turnStart else baseB -= t - turnStart
            if (moverWhite) baseW += g.incSec * 1000L else baseB += g.incSec * 1000L
            turnStart = t
        }
        val end: GameEnd? = when (nb.status()) {
            Board.CHECKMATE -> GameEnd(EndKind.CHECKMATE, moverWhite)
            Board.STALEMATE -> GameEnd(EndKind.STALEMATE, null)
            Board.FIFTY -> GameEnd(EndKind.FIFTY, null)
            Board.MATERIAL -> GameEnd(EndKind.MATERIAL, null)
            else -> if (keys.count { it == key } >= 3) GameEnd(EndKind.REPETITION, null) else null
        }
        _game.value = g.copy(
            board = nb, selected = -1, targets = emptySet(), lastMove = m,
            sans = g.sans + san, moves = g.moves + m, legal = nb.legal().toList(), over = end,
            pendingPromo = null, drawOffered = false, drawPending = false,
            takebackPending = false, takebackOffered = 0,
            whiteMs = if (g.clockMin > 0) maxOf(baseW, 0) else 0, blackMs = if (g.clockMin > 0) maxOf(baseB, 0) else 0,
        )
        if (!remote) send("MV|" + Board.uci(m))
        val cue = when {
            san.endsWith("+") || san.endsWith("#") -> Cue.CHECK
            san.startsWith("O-O") -> Cue.CASTLE
            san.contains('x') -> Cue.CAPTURE
            else -> Cue.MOVE
        }
        cueNow(cue)
        if (end != null) {
            cueAfter(380, endCue(g, end))
        } else if (remote && !g.local) {
            cueAfter(260, Cue.TURN) // the opponent just moved: it is my turn now
        }
    }

    private fun cueNow(cue: Cue?) {
        if (cue == null) return
        val s = _ui.value
        feedback.play(cue, s.sound, s.vibrate)
    }

    private fun cueAfter(ms: Long, cue: Cue?) {
        if (cue == null) return
        viewModelScope.launch {
            delay(ms)
            cueNow(cue)
        }
    }

    private fun endCue(g: GameUi, end: GameEnd): Cue? = when {
        end.kind == EndKind.DISCONNECT || end.whiteWins == null -> null
        g.local -> Cue.WIN
        end.whiteWins == g.myWhite -> Cue.WIN
        else -> Cue.LOSE
    }

    private fun finish(g: GameUi, end: GameEnd) {
        cueAfter(200, endCue(g, end))
        _game.value = g.copy(over = end, selected = -1, targets = emptySet(), pendingPromo = null, drawOffered = false)
    }

    fun resign() {
        val g = _game.value ?: return
        if (g.paused) return
        if (g.over != null) return
        val loserWhite = if (g.local) g.board.white else g.myWhite
        if (!g.local) send("RES")
        finish(g, GameEnd(EndKind.RESIGN, whiteWins = !loserWhite))
    }

    fun offerDraw() {
        val g = _game.value ?: return
        if (g.paused) return
        if (g.local || g.over != null || g.drawPending) return
        _game.value = g.copy(drawPending = true)
        send("DRW")
        notify(R.string.draw_sent)
    }

    fun answerDraw(accept: Boolean) {
        val g = _game.value ?: return
        if (accept && g.over == null) {
            send("DOK")
            finish(g, GameEnd(EndKind.AGREED, null))
        } else {
            send("DNO")
            _game.value = g.copy(drawOffered = false)
        }
    }

    /** Takes back the last [n] plies (rebuilds the position by replaying what is left). */
    private fun undo(n: Int) {
        val g = _game.value ?: return
        if (g.over != null || n < 1 || n > g.moves.size) return
        val keep = g.moves.dropLast(n)
        var b = Board.start()
        keys = mutableListOf(b.key())
        for (m in keep) {
            b = b.make(m)
            keys.add(b.key())
        }
        if (g.clockMin > 0) {
            val t = now()
            if (g.board.white) baseW -= t - turnStart else baseB -= t - turnStart
            turnStart = t
        }
        _game.value = g.copy(
            board = b, moves = keep, sans = g.sans.dropLast(n), lastMove = keep.lastOrNull() ?: -1,
            legal = b.legal().toList(), selected = -1, targets = emptySet(), pendingPromo = null,
            drawOffered = false, drawPending = false, takebackPending = false, takebackOffered = 0,
        )
        cueNow(Cue.MOVE)
    }

    /** Ask to take back my last move (and the opponent's reply, if it has been played). */
    fun requestTakeback() {
        val g = _game.value ?: return
        if (g.paused) return
        if (g.over != null || g.moves.isEmpty()) return
        val myTurn = g.local || g.board.white == g.myWhite
        val n = if (g.local) 1 else if (myTurn) 2 else 1
        if (n > g.moves.size) {
            notify(R.string.takeback_none)
            return
        }
        if (g.local) {
            undo(1)
            return
        }
        if (g.takebackPending) return
        _game.value = g.copy(takebackPending = true)
        send("TKB|$n|${g.moves.size}")
        notify(R.string.takeback_sent)
    }

    fun answerTakeback(accept: Boolean) {
        val g = _game.value ?: return
        val n = g.takebackOffered
        if (accept && g.over == null && n in 1..g.moves.size) {
            send("TOK|$n|${g.moves.size}")
            undo(n)
        } else {
            send("TNO")
            _game.value = g.copy(takebackOffered = 0)
        }
    }

    fun rematch() {
        val g = _game.value ?: return
        if (g.local) {
            beginGame(myWhite = true, local = true, minutes = g.clockMin, inc = g.incSec)
            return
        }
        _game.value = g.copy(rematchMine = true)
        send("RMT")
        maybeRematch()
    }

    private fun maybeRematch() {
        val g = _game.value ?: return
        if (isHost && g.rematchMine && g.rematchTheirs && g.over?.kind != EndKind.DISCONNECT) {
            val hostWhite = !g.myWhite
            send("START|" + (if (hostWhite) "1" else "0") + "|" + g.clockMin + "|" + g.incSec)
            beginGame(myWhite = hostWhite, local = false, minutes = g.clockMin, inc = g.incSec)
        }
    }

    override fun onCleared() {
        leaveLink()
        feedback.release()
    }
}
