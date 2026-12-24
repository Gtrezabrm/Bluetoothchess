package app.btchess.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import app.btchess.R

enum class Cue { MOVE, CAPTURE, CHECK, CASTLE, TURN, WIN, LOSE, ILLEGAL, TICK }

/** Game audio: its own SoundPool on the GAME stream, completely separate from notifications. */
class GameSounds(context: Context) {
    private val ids = HashMap<Cue, Int>()
    private val ready = HashSet<Int>()

    @Volatile
    private var released = false
    var volume = 0.9f

    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0) synchronized(ready) { ready += id }
        }
        val app = context.applicationContext
        mapOf(
            Cue.MOVE to R.raw.move, Cue.CAPTURE to R.raw.capture, Cue.CHECK to R.raw.check,
            Cue.CASTLE to R.raw.castle, Cue.TURN to R.raw.turn, Cue.WIN to R.raw.win,
            Cue.LOSE to R.raw.lose, Cue.ILLEGAL to R.raw.illegal, Cue.TICK to R.raw.tick,
        ).forEach { (cue, res) -> ids[cue] = pool.load(app, res, 1) }
    }

    fun play(cue: Cue, vol: Float = volume): Boolean {
        if (released) return false
        val id = ids[cue] ?: return false
        if (synchronized(ready) { id !in ready }) return false // still loading
        return pool.play(id, vol, vol, 1, 0, 1f) != 0
    }

    fun release() {
        released = true
        pool.release()
    }
}
