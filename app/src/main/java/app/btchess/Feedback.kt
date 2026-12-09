package app.btchess

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

enum class Cue { MOVE, CAPTURE, CHECK, CASTLE, TURN, WIN, LOSE, ILLEGAL }

/**
 * Short game cues backed by SoundPool.
 *
 * Loads are asynchronous, so early cues are queued briefly instead of being silently dropped.
 * Access to the pending queue and loaded IDs is synchronized because SoundPool callbacks are
 * delivered on a different thread from game/UI events.
 */
class GameSounds(context: Context) {
    private val lock = Any()
    private val ids = HashMap<Cue, Int>()
    private val ready = HashSet<Int>()
    private val failed = HashSet<Int>()
    private val pending = ArrayDeque<Pair<Cue, Float>>()

    @Volatile
    private var released = false

    var volume = 0.9f

    private val pool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()

    init {
        pool.setOnLoadCompleteListener { soundPool, sampleId, status ->
            synchronized(lock) {
                if (released) return@setOnLoadCompleteListener
                if (status == 0) {
                    ready += sampleId
                    val cue = ids.entries.firstOrNull { it.value == sampleId }?.key
                    if (cue != null) {
                        val queued = pending.filter { it.first == cue }
                        pending.removeAll { it.first == cue }
                        queued.forEach { (_, requestedVolume) ->
                            soundPool.play(sampleId, requestedVolume, requestedVolume, 1, 0, 1f)
                        }
                    }
                } else {
                    failed += sampleId
                    val cue = ids.entries.firstOrNull { it.value == sampleId }?.key
                    if (cue != null) pending.removeAll { it.first == cue }
                }
            }
        }

        val app = context.applicationContext
        mapOf(
            Cue.MOVE to R.raw.move,
            Cue.CAPTURE to R.raw.capture,
            Cue.CHECK to R.raw.check,
            Cue.CASTLE to R.raw.castle,
            Cue.TURN to R.raw.turn,
            Cue.WIN to R.raw.win,
            Cue.LOSE to R.raw.lose,
            Cue.ILLEGAL to R.raw.illegal,
        ).forEach { (cue, res) ->
            val sampleId = pool.load(app, res, 1)
            ids[cue] = sampleId
            if (sampleId == 0) failed += sampleId
        }
    }

    fun play(cue: Cue, vol: Float = volume): Boolean = synchronized(lock) {
        if (released) return@synchronized false
        val id = ids[cue] ?: return@synchronized false
        val safeVolume = vol.coerceIn(0f, 1f)
        if (id in failed) return@synchronized false
        if (id in ready) {
            return@synchronized pool.play(id, safeVolume, safeVolume, 1, 0, 1f) != 0
        }

        // Bound the queue so a slow/failed device cannot accumulate stale sounds indefinitely.
        if (pending.size >= MAX_PENDING_CUES) pending.removeFirst()
        pending.addLast(cue to safeVolume)
        true
    }

    fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            pending.clear()
            ready.clear()
            failed.clear()
            ids.clear()
            pool.setOnLoadCompleteListener(null)
            pool.release()
        }
    }

    private companion object {
        const val MAX_PENDING_CUES = 8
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

    private fun systemAllows(v: Vibrator): Boolean =
        v.hasVibrator() &&
            Settings.System.getInt(app.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0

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
            timings += len.toLong()
            amps += amp
            t += len
        }
        val a = if (v.hasAmplitudeControl()) amps.toIntArray()
        else amps.map { if (it > 0) VibrationEffect.DEFAULT_AMPLITUDE else 0 }.toIntArray()
        return VibrationEffect.createWaveform(timings.toLongArray(), a, -1)
    }

    private fun effect(v: Vibrator, cue: Cue): VibrationEffect = when (cue) {
        Cue.MOVE ->
            if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            else VibrationEffect.createOneShot(13, 70)
        Cue.CAPTURE -> pattern(v, Triple(0, 25, 200), Triple(55, 15, 120))
        Cue.CHECK -> pattern(v, Triple(0, 18, 150), Triple(90, 10, 200), Triple(160, 10, 200))
        Cue.CASTLE -> pattern(v, Triple(0, 14, 90), Triple(90, 14, 90))
        Cue.TURN -> pattern(v, Triple(0, 18, 130), Triple(150, 22, 180))
        Cue.WIN -> pattern(v, Triple(0, 15, 110), Triple(170, 15, 150), Triple(340, 30, 220))
        Cue.LOSE -> pattern(v, Triple(0, 25, 160), Triple(260, 20, 100))
        Cue.ILLEGAL -> VibrationEffect.createOneShot(20, 60)
    }

    @Suppress("DEPRECATION")
    fun play(cue: Cue) {
        try {
            val v = vibrator ?: return
            if (!systemAllows(v)) return
            val e = effect(v, cue)
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                v.vibrate(
                    e,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
        } catch (_: Exception) {
            // Haptics are optional and must never interrupt a chess move.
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
