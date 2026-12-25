package uk.georgehall.whenthefis.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * A short, soft two-note bell for a finished job. It's synthesised here (no sound file): each note is a sine
 * with a few bell-like partials, a quick attack and a long exponential fade. Plays only when the chime is on
 * in Settings and the phone's ringer is on normal, so silent and vibrate stay quiet.
 */
@Singleton
class Chime @Inject constructor(@ApplicationContext private val ctx: Context, private val store: SessionStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pcm: ShortArray by lazy { render() }
    private var last = 0L

    fun play() {
        if (!store.chimeEnabled) return
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val now = System.currentTimeMillis()
        if (now - last < 250) return // a quick run of ticks shouldn't pile up
        last = now
        scope.launch { runCatching { playPcm(pcm) } }
    }

    private fun playPcm(data: ShortArray) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(data.size * 2)
            .build()
        track.write(data, 0, data.size)
        track.play()
        Thread.sleep(data.size * 1000L / RATE + 100)
        track.release()
    }

    companion object {
        const val RATE = 44_100

        /** G5 then D6 (a rising fifth), overlapping like two struck chimes. */
        fun render(): ShortArray {
            val len = (RATE * 1.4).toInt()
            val out = FloatArray(len)
            note(out, 783.99, start = 0.0, gain = 0.55)
            note(out, 1174.66, start = 0.11, gain = 0.45)
            val peak = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6f)
            val scale = 0.32f / peak // gentle, well under full volume
            return ShortArray(len) { i -> (out[i] * scale * Short.MAX_VALUE).toInt().toShort() }
        }

        private fun note(out: FloatArray, f: Double, start: Double, gain: Double) {
            // Bell partials (ratio, level, decay per second).
            val partials = listOf(Triple(1.0, 1.0, 3.2), Triple(2.0, 0.35, 5.5), Triple(2.76, 0.18, 7.5), Triple(5.4, 0.06, 12.0))
            val s0 = (start * RATE).toInt()
            for (i in s0 until out.size) {
                val t = (i - s0).toDouble() / RATE
                val attack = (t / 0.004).coerceAtMost(1.0)
                var v = 0.0
                for ((r, l, d) in partials) v += l * exp(-d * t) * sin(2 * PI * f * r * t)
                out[i] += (v * attack * gain).toFloat()
            }
        }
    }
}
