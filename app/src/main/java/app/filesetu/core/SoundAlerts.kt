package app.filesetu.core

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** The warning chime, made from sine tones, so there is no sound file. */
class SoundAlerts(private val scope: CoroutineScope) {
    private var job: Job? = null

    private val samples: ShortArray by lazy {
        val out = FloatArray(RATE * 65 / 100)
        // start, length (seconds), pitch (Hz), strength, how fast it fades
        for ((start, length, hz, amp, fade) in listOf(
            floatArrayOf(0.00f, 0.22f, 783.99f, 0.88f, 7.0f),
            floatArrayOf(0.14f, 0.48f, 659.25f, 0.92f, 4.8f),
            floatArrayOf(0.14f, 0.35f, 987.77f, 0.36f, 6.2f),
        )) {
            val first = (start * RATE).toInt()
            for (i in 0 until (length * RATE).toInt()) {
                val k = first + i
                if (k >= out.size) break
                val t = i.toDouble() / RATE
                val w = 2 * PI * hz * t
                val rise = (t / 0.008).coerceAtMost(1.0)
                out[k] += ((0.72 * sin(w) + 0.22 * sin(2 * w) + 0.06 * sin(3 * w)) * rise * exp(-t * fade) * amp).toFloat()
            }
        }
        ShortArray(out.size) { (out[it].coerceIn(-1f, 1f) * 32_000).toInt().toShort() }
    }

    /** Waits a moment first: while somebody types, only the last call sounds. */
    fun warn(delayMs: Long = 260) {
        job?.cancel()
        job = scope.launch {
            delay(delayMs)
            runCatching { play() }
        }
    }

    private suspend fun play() {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        try {
            track.write(samples, 0, samples.size)
            track.play()
            delay(720)
        } finally {
            track.release()
        }
    }

    private companion object {
        const val RATE = 44_100
    }
}
