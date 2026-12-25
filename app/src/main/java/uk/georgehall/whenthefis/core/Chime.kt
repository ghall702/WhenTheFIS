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
import kotlin.math.abs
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
        private const val LENGTH_S = 1.9

        /**
         * A little bit of magic: a quick rising celesta arpeggio (G5 B5 D6 G6 B6), each note slightly detuned
         * against itself for shimmer, a scatter of tiny high sparkles as it lands, and a soft echo so it hangs in
         * the air. Everything is fixed (seeded), so it sounds the same every time.
         */
        fun render(): ShortArray {
            val len = (RATE * LENGTH_S).toInt()
            val out = FloatArray(len)
            val notes = listOf(783.99, 987.77, 1174.66, 1567.98, 1975.53)
            notes.forEachIndexed { i, f ->
                // Each note a touch quieter than the last, the top one held a little longer.
                celesta(out, f, start = i * 0.055, gain = 0.5 - i * 0.05, decay = if (i == notes.lastIndex) 2.2 else 3.4)
            }
            sparkles(out, from = 0.22, count = 14)
            echo(out)
            // Gentle fade at the very end so it never clicks off.
            val fade = (RATE * 0.25).toInt()
            for (i in 0 until fade) out[len - fade + i] *= (1f - i.toFloat() / fade)
            val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-6f)
            val scale = 0.32f / peak // gentle, well under full volume
            return ShortArray(len) { i -> (out[i] * scale * Short.MAX_VALUE).toInt().toShort() }
        }

        /** A celesta-like strike: a bright fundamental, a quieter octave and a glassy 3rd partial, two voices ±4 cents. */
        private fun celesta(out: FloatArray, f: Double, start: Double, gain: Double, decay: Double) {
            val partials = listOf(Triple(1.0, 1.0, decay), Triple(2.0, 0.28, decay * 1.8), Triple(3.0, 0.08, decay * 3.0), Triple(4.2, 0.04, decay * 4.5))
            val detune = listOf(1.0 - 0.0023, 1.0 + 0.0023)
            val s0 = (start * RATE).toInt()
            for (i in s0 until out.size) {
                val t = (i - s0).toDouble() / RATE
                val attack = (t / 0.003).coerceAtMost(1.0)
                var v = 0.0
                for ((r, l, d) in partials) {
                    val env = l * exp(-d * t)
                    if (env < 1e-4) continue
                    for (k in detune) v += env * sin(2 * PI * f * r * k * t)
                }
                out[i] += (v * 0.5 * attack * gain).toFloat()
            }
        }

        /** Tiny, very short high pings scattered over the landing, like fairy dust. */
        private fun sparkles(out: FloatArray, from: Double, count: Int) {
            val rnd = java.util.Random(7)
            val pentatonic = listOf(2349.32, 2637.02, 3135.96, 3520.0, 3951.07, 4698.63)
            repeat(count) { n ->
                val start = from + n * 0.045 + rnd.nextDouble() * 0.03
                val f = pentatonic[rnd.nextInt(pentatonic.size)]
                val g = 0.11 * (1.0 - n.toDouble() / count) + 0.03
                val s0 = (start * RATE).toInt()
                val end = minOf(out.size, s0 + (RATE * 0.35).toInt())
                for (i in s0 until end) {
                    val t = (i - s0).toDouble() / RATE
                    out[i] += (g * (t / 0.002).coerceAtMost(1.0) * exp(-14.0 * t) * sin(2 * PI * f * t)).toFloat()
                }
            }
        }

        /** A soft, darkening echo (three taps) so the chime blooms instead of stopping dead. */
        private fun echo(out: FloatArray) {
            val dry = out.copyOf()
            for ((delayS, level) in listOf(0.11 to 0.32f, 0.23 to 0.18f, 0.37 to 0.09f)) {
                val d = (delayS * RATE).toInt()
                var lp = 0f
                for (i in d until out.size) {
                    lp += 0.35f * (dry[i - d] - lp) // one-pole low-pass: each echo a little duller
                    out[i] += lp * level
                }
            }
        }
    }
}
