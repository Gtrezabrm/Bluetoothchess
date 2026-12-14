package app.btchess

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.media.SoundPool

enum class Cue { MOVE, CAPTURE, CHECK, CASTLE, TURN, WIN, LOSE, ILLEGAL }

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
            Cue.LOSE to R.raw.lose, Cue.ILLEGAL to R.raw.illegal,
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

/** Haptics whose rhythm follows the sound of each cue (pulse times = sound onsets). */
class GameHaptics(context: Context) {
    private val app = context.applicationContext

    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    // Not tied to the system "touch feedback" switch (many phones keep it off): the in-game chip decides.
    private fun systemAllows(v: Vibrator): Boolean = v.hasVibrator()

    /** pulses: (startMs, lengthMs, amplitude 1..255) */
    private fun pattern(v: Vibrator, vararg p: Triple<Int, Int, Int>): VibrationEffect {
        val timings = ArrayList<Long>()
        val amps = ArrayList<Int>()
        var t = 0
        for ((start, len, amp) in p) {
            if (start > t) {
                timings += (start - t).toLong()
                amps += 0
                t = start
            }
            val l = maxOf(len, 24) // shorter pulses are often below what a motor can render
            timings += l.toLong()
            amps += maxOf(amp, 150)
            t += l
        }
        val a = if (v.hasAmplitudeControl()) amps.toIntArray()
        else amps.map { if (it > 0) VibrationEffect.DEFAULT_AMPLITUDE else 0 }.toIntArray()
        return VibrationEffect.createWaveform(timings.toLongArray(), a, -1)
    }

    private fun effect(v: Vibrator, cue: Cue): VibrationEffect = when (cue) {
        Cue.MOVE -> VibrationEffect.createOneShot(28, if (v.hasAmplitudeControl()) 170 else VibrationEffect.DEFAULT_AMPLITUDE)
        Cue.CAPTURE -> pattern(v, Triple(0, 25, 200), Triple(55, 15, 120))
        Cue.CHECK -> pattern(v, Triple(0, 18, 150), Triple(90, 10, 200), Triple(160, 10, 200))
        Cue.CASTLE -> pattern(v, Triple(0, 14, 90), Triple(90, 14, 90))
        Cue.TURN -> pattern(v, Triple(0, 18, 130), Triple(150, 22, 180))
        Cue.WIN -> pattern(v, Triple(0, 15, 110), Triple(170, 15, 150), Triple(340, 30, 220))
        Cue.LOSE -> pattern(v, Triple(0, 25, 160), Triple(260, 20, 100))
        Cue.ILLEGAL -> VibrationEffect.createOneShot(40, if (v.hasAmplitudeControl()) 150 else VibrationEffect.DEFAULT_AMPLITUDE)
    }

    @Suppress("DEPRECATION")
    fun play(cue: Cue) {
        try {
            val v = vibrator ?: return
            if (!systemAllows(v)) return
            val e = effect(v, cue)
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                v.vibrate(
                    e,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
        } catch (_: Exception) {
        }
    }
}

class Feedback(context: Context) {
    private val sounds = GameSounds(context)
    private val haptics = GameHaptics(context)

    fun play(cue: Cue, sound: Boolean, vibrate: Boolean) {
        if (sound) sounds.play(cue)
        if (vibrate) haptics.play(cue)
    }

    fun release() = sounds.release()
}
