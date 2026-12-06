package com.focusflight.core.designsystem

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Cabin sounds synthesised on the fly (no audio assets): the two-tone seat-belt chime, a paper tear
 * crackle, a soft UI click and an optional cabin ambience loop (brown noise air + low engine hum).
 * Settings → Sounds / Cabin ambience switch them.
 */
object FFSound {
    @Volatile var enabled = true
    @Volatile var ambienceEnabled = false
    private const val SR = 44100
    private var ambience: Thread? = null
    @Volatile private var ambienceOn = false

    private fun attrs() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    private fun play(samples: ShortArray) {
        if (!enabled) return
        thread(name = "ff-sound", isDaemon = true) {
            runCatching {
                val t = AudioTrack.Builder().setAudioAttributes(attrs())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build()
                t.write(samples, 0, samples.size); t.play()
                Thread.sleep(samples.size * 1000L / SR + 80)
                t.release()
            }
        }
    }

    private fun bell(f: Double, dur: Double, gain: Double, out: DoubleArray, at: Int) {
        // a small struck bell: fundamental + inharmonic partials, exponential decay
        val partials = doubleArrayOf(1.0, 2.0, 2.76, 5.4)
        val amps = doubleArrayOf(1.0, 0.42, 0.22, 0.08)
        val n = (dur * SR).toInt()
        for (i in 0 until n) {
            val tt = i.toDouble() / SR
            var v = 0.0
            for (k in partials.indices) v += amps[k] * sin(2 * PI * f * partials[k] * tt) * exp(-tt * (2.6 + k * 1.8))
            val attack = (tt / 0.004).coerceAtMost(1.0)
            if (at + i < out.size) out[at + i] += v * gain * attack
        }
    }

    private fun toPcm(d: DoubleArray): ShortArray { val g = FFAudio.volume.toDouble(); return ShortArray(d.size) { (d[it].coerceIn(-1.0, 1.0) * 32767 * 0.8 * g).toInt().toShort() } }

    /** Soft glassy UI click: a damped 2.4 kHz ping over a few ms of filtered noise. */
    fun click(gain: Float = 0.3f) {
        val n = (SR * 0.03).toInt()
        val r = Random(System.nanoTime())
        val out = DoubleArray(n) { i ->
            val t = i.toDouble() / SR
            val e = exp(-t / 0.006)
            (sin(2 * PI * 2400 * t) * 0.6 + r.nextDouble(-1.0, 1.0) * 0.25) * e * gain
        }
        play(toPcm(out))
    }

    /** "Ding-dong" cabin chime (boarding, takeoff, landing). */
    fun chime() {
        val out = DoubleArray((SR * 2.2).toInt())
        bell(783.99, 1.8, 0.32, out, 0)              // G5
        bell(622.25, 1.9, 0.32, out, (SR * 0.42).toInt()) // D#5
        play(toPcm(out))
    }

    /** Short dry crackle for one notch of the perforation. */
    fun tear(strength: Float = 0.5f) {
        val n = (SR * 0.045).toInt()
        val r = Random(System.nanoTime())
        var lp = 0.0
        val out = DoubleArray(n) { i ->
            val e = exp(-i.toDouble() / (SR * 0.012))
            val w = if (r.nextFloat() < 0.18f) r.nextDouble(-1.0, 1.0) else 0.0
            lp += (w - lp) * 0.55
            (w - lp) * e * 0.55 * strength
        }
        play(toPcm(out))
    }

    /** Larger rip when the stub comes free. */
    fun rip() {
        val n = (SR * 0.32).toInt()
        val r = Random(7)
        var lp = 0.0
        val out = DoubleArray(n) { i ->
            val tt = i.toDouble() / n
            val env = (tt / 0.05).coerceAtMost(1.0) * exp(-tt * 5.0)
            val w = if (r.nextFloat() < 0.35f) r.nextDouble(-1.0, 1.0) else 0.0
            lp += (w - lp) * 0.35
            (w - lp * 0.6) * env * 0.6
        }
        play(toPcm(out))
    }

    /** Cabin ambience while in flight. */
    fun startAmbience() {
        if (!ambienceEnabled || ambienceOn) return
        ambienceOn = true
        ambience = thread(name = "ff-ambience", isDaemon = true) {
            runCatching {
                val buf = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(buf).build()
                t.play()
                val r = Random(3)
                val chunk = ShortArray(2048)
                var brown = 0.0; var ph = 0.0; var ph2 = 0.0; var fade = 0.0; var i = 0L
                while (ambienceOn) {
                    for (k in chunk.indices) {
                        brown = (brown + r.nextDouble(-1.0, 1.0) * 0.02) * 0.998
                        ph += 2 * PI * 92.0 / SR; ph2 += 2 * PI * 138.5 / SR
                        val slow = 0.85 + 0.15 * sin(i / SR.toDouble() * 0.21)
                        fade = (fade + 1.0 / (SR * 2.5)).coerceAtMost(1.0)
                        val v = (brown * 3.2 * slow + 0.035 * sin(ph) + 0.018 * sin(ph2)) * fade * 0.5
                        chunk[k] = (v.coerceIn(-1.0, 1.0) * 32767).toInt().toShort(); i++
                    }
                    t.write(chunk, 0, chunk.size)
                }
                t.stop(); t.release()
            }
        }
    }

    fun stopAmbience() { ambienceOn = false; ambience = null }
}
