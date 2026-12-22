package app.btchess.game

/** Two chess clocks. Time only runs between [resume] and [stop]; [now] is in milliseconds. */
class GameClock(private val now: () -> Long) {
    private var white = 0L
    private var black = 0L
    private var since = 0L
    private var running = false
    private var whiteToMove = true

    fun reset(millis: Long) {
        white = millis
        black = millis
        running = false
        whiteToMove = true
    }

    fun resume(whiteToMove: Boolean) {
        charge()
        this.whiteToMove = whiteToMove
        since = now()
        running = true
    }

    fun stop() {
        charge()
        running = false
    }

    /** The side on move has moved: take its time, add the increment, start the other side. */
    fun press(increment: Long) {
        charge()
        if (whiteToMove) white += increment else black += increment
        whiteToMove = !whiteToMove
    }

    /** Overwrites both times (the host's values after a reconnect). */
    fun set(white: Long, black: Long) {
        this.white = white
        this.black = black
        since = now()
    }

    /** Time left, negative once the flag has fallen. */
    fun left(forWhite: Boolean): Long {
        val used = if (running && forWhite == whiteToMove) now() - since else 0L
        return (if (forWhite) white else black) - used
    }

    private fun charge() {
        if (!running) return
        val t = now()
        if (whiteToMove) white -= t - since else black -= t - since
        since = t
    }
}
