package app.filesetu.core

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Debounced, loud Windows-style exclamation chime synthesized at 44.1 kHz PCM.
 * Cancels any pending/overlapping trigger so rapid typing never spams AudioTrack threads.
 */
class SoundAlerts(private val scope: CoroutineScope) {
    private var playJob: Job? = null
    private val pcmSamples: ShortArray by lazy { synthesizeWindowsExclamation() }

    fun playDuplicateWarning(debounceMs: Long = 260L) {
        playJob?.cancel()
        playJob = scope.launch(Dispatchers.Default) {
            if (debounceMs > 0) delay(debounceMs)
            playPcm(pcmSamples)
        }
    }

    private fun synthesizeWindowsExclamation(): ShortArray {
        val sr = 44100
        val totalSamples = (sr * 0.65).toInt()
        val buf = ShortArray(totalSamples)

        fun addTone(
            startSec: Double,
            durSec: Double,
            freqHz: Double,
            harmHz: Double,
            amp: Double,
            decay: Double,
        ) {
            val s0 = (startSec * sr).toInt()
            val len = (durSec * sr).toInt()
            val attack = (0.008 * sr).toInt().coerceAtLeast(1)
            for (i in 0 until len) {
                val idx = s0 + i
                if (idx >= totalSamples) break
                val t = i.toDouble() / sr
                val env = (if (i < attack) i.toDouble() / attack else 1.0) * exp(-t * decay)
                val wave = 0.72 * sin(2.0 * PI * freqHz * t) +
                    0.22 * sin(2.0 * PI * harmHz * t) +
                    0.06 * sin(2.0 * PI * freqHz * 3.0 * t)
                val sample = buf[idx] + (wave * env * amp * 32000.0).toInt()
                buf[idx] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        // Crisp, loud Windows-like two-note alert chord (G5 -> E5 + B5 shimmer)
        addTone(0.00, 0.22, 783.99, 1567.98, 0.88, 7.0)
        addTone(0.14, 0.48, 659.25, 1318.51, 0.92, 4.8)
        addTone(0.14, 0.35, 987.77, 1975.53, 0.36, 6.2)
        return buf
    }

    private fun playPcm(samples: ShortArray) {
        var track: AudioTrack? = null
        try {
            val sr = 44100
            val byteLen = samples.size * 2
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val bufSize = minBuf.coerceAtLeast(byteLen)
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(samples, 0, samples.size)
            track.setVolume(min(1.0f, AudioTrack.getMaxVolume()))
            track.play()
            Thread.sleep(720)
        } catch (_: Throwable) {
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }
    }
}
