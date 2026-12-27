package app.btchess.audio

import app.btchess.game.Cue
import android.content.Context

class Feedback(context: Context) {
    private val sounds = GameSounds(context)
    private val haptics = GameHaptics(context)

    fun play(cue: Cue, sound: Boolean, vibrate: Boolean) {
        if (sound) sounds.play(cue)
        if (vibrate) haptics.play(cue)
    }

    fun release() = sounds.release()
}
