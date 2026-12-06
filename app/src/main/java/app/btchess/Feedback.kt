package app.btchess

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.PI
import kotlin.math.sin

/** Tiny, quiet "your turn" cue: a soft synthesized blip and a very short vibration. No audio assets. */
class Feedback(ctx: Context) {
    private val rate = 22050
    private val pcm: ShortArray = run {
        val n = rate * 110 / 1000
        ShortArray(n) { i ->
            val env = sin(PI * i / n) // smooth fade in/out, so no click
            val tone = sin(2 * PI * 740.0 * i / rate) + 0.35 * sin(2 * PI * 1480.0 * i / rate)
            (tone * env * 0.12 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    @Suppress("DEPRECATION")
    private val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val main = Handler(Looper.getMainLooper())

    fun yourTurn(sound: Boolean, vibrate: Boolean) {
        if (sound) playBlip()
        if (vibrate) buzz()
    }

    private fun playBlip() {
        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            main.postDelayed({
                try {
                    track.release()
                } catch (_: Exception) {
                }
            }, 400)
        } catch (_: Exception) {
        }
    }

    private fun buzz() {
        try {
            vibrator?.takeIf { it.hasVibrator() }?.vibrate(VibrationEffect.createOneShot(30, 70))
        } catch (_: Exception) {
        }
    }
}
