// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import app.spektracam.model.ShutterSoundProfile
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Multi-Profile Acoustic Mechanical Camera Shutter Synthesizer (v2.2.0).
 *
 * Synthesizes 5 distinct tactile camera shutter signatures at 44.1 kHz PCM in memory
 * for zero-latency playback with organic housing resonance, curtain damping, mirror slap,
 * leaf-shutter thump, and film-advance mechanical texture:
 * 1) LEICA_M       - Whisper-crisp cloth focal-plane rangefinder shutter
 * 2) SLR_FM2       - Bright metallic titanium shutter + crisp mirror slap & spring return
 * 3) MEDIUM_FORMAT - Deep resonant leaf-shutter + solid waist-level body thud
 * 4) COMPACT_GR    - Ultra-tight, dry, instant street-camera snap
 * 5) RETRO_CCD     - Crisp lightweight electromechanical vintage compact shutter
 * 6) SILENT        - Completely silent
 */
object MechanicalShutterSound {

    private const val TAG = "ShutterSound"
    private const val SAMPLE_RATE = 44100

    private val pcmCache = ConcurrentHashMap<ShutterSoundProfile, ShortArray>()
    private var tickNormalPcm: ShortArray? = null
    private var tickFinalPcm: ShortArray? = null

    @Volatile
    var activeProfile: ShutterSoundProfile = ShutterSoundProfile.LEICA_M

    fun playCountdownTick(isFinalSecond: Boolean = false) {
        if (activeProfile.isSilent) return
        Thread {
            try {
                val pcm = if (isFinalSecond) {
                    tickFinalPcm ?: renderCountdownTick(freqHz = 2580.0).also { tickFinalPcm = it }
                } else {
                    tickNormalPcm ?: renderCountdownTick(freqHz = 1820.0).also { tickNormalPcm = it }
                }
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(maxOf(minBuf, pcm.size * 2))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(90L)
                runCatching { track.stop() }
                track.release()
            } catch (_: Throwable) { }
        }.start()
    }

    private fun renderCountdownTick(freqHz: Double): ShortArray {
        val total = (SAMPLE_RATE * 65) / 1000
        val out = ShortArray(total)
        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = (1.0 - exp(-t * 1100.0)) * exp(-t * 72.0)
            val s = (sin(2.0 * PI * freqHz * t) * 0.42 + sin(2.0 * PI * freqHz * 2.0 * t) * 0.12) * env
            out[i] = (tanh(s) * 0.72 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    fun play(profileOverride: ShutterSoundProfile? = null) {
        val target = profileOverride ?: activeProfile
        if (target.isSilent) return
        Thread {
            try {
                val pcm = pcmCache.computeIfAbsent(target) { synthesize(it) }
                val durationMs = ((pcm.size * 1000L) / SAMPLE_RATE).coerceAtLeast(80L)
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val bufBytes = maxOf(minBuf, pcm.size * 2)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(durationMs + 45L)
                try {
                    track.stop()
                } catch (_: Throwable) {}
                track.release()
            } catch (t: Throwable) {
                Log.w(TAG, "Shutter sound playback failed: ${t.message}")
            }
        }.start()
    }

    private fun synthesize(profile: ShutterSoundProfile): ShortArray {
        return when (profile) {
            ShutterSoundProfile.LEICA_M -> renderLeicaClothCurtain()
            ShutterSoundProfile.SLR_FM2 -> renderClassicSlrMirror()
            ShutterSoundProfile.MEDIUM_FORMAT -> renderMediumFormatLeaf()
            ShutterSoundProfile.COMPACT_GR -> renderCompactStreetSnap()
            ShutterSoundProfile.RETRO_CCD -> renderRetroCcdClick()
            ShutterSoundProfile.SILENT -> ShortArray(0)
        }
    }

    private class NoiseGen(seed: Int) {
        private var rng = seed
        private var lp1 = 0.0
        private var lp2 = 0.0

        fun raw(): Double {
            rng = rng xor (rng shl 13)
            rng = rng xor (rng ushr 17)
            rng = rng xor (rng shl 5)
            return ((rng and 0xFFFF) / 32767.5) - 1.0
        }

        fun step(alphaLow: Double = 0.65, alphaMid: Double = 0.35): Triple<Double, Double, Double> {
            val r = raw()
            lp1 = lp1 * alphaLow + r * (1.0 - alphaLow)
            lp2 = lp2 * alphaMid + r * (1.0 - alphaMid)
            val hp = r - lp2
            val bp = lp2 - lp1
            return Triple(lp1, bp, hp)
        }
    }

    /** 1) Leica M Rangefinder: muted brass click + silky rubberized cloth curtain + soft brass brake */
    private fun renderLeicaClothCurtain(): ShortArray {
        val total = (SAMPLE_RATE * 190) / 1000
        val out = ShortArray(total)
        val ng = NoiseGen(0x13579BDF)
        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            val ms = t * 1000.0
            val (lp, bp, hp) = ng.step(0.74, 0.42)
            var s = 0.0

            // Release button detent + first cloth curtain (0..26ms)
            if (ms in 0.0..26.0) {
                val eClick = exp(-t * 340.0)
                val eBody = exp(-t * 155.0)
                val brass = sin(2.0 * PI * 2450.0 * t) * 0.22 + sin(2.0 * PI * 4100.0 * t) * 0.12
                val cloth = bp * 0.65 * exp(-t * 170.0)
                val body = sin(2.0 * PI * (155.0 * exp(-t * 35.0) + 88.0) * t) * 0.56
                s += (hp * 0.50 + brass) * eClick + cloth + (body + lp * 0.38) * eBody
            }
            // Second cloth curtain brake (34..68ms)
            if (ms in 34.0..68.0) {
                val dt = (ms - 34.0) / 1000.0
                val eSnap = exp(-dt * 360.0)
                val eThud = exp(-dt * 180.0)
                val brake = sin(2.0 * PI * 3050.0 * dt) * 0.24 + hp * 0.52
                val thud = sin(2.0 * PI * 126.0 * dt) * 0.44 + bp * 0.35
                s += (brake * eSnap + thud * eThud) * 0.85
            }
            // Subtle damped brass escapement tick (96..155ms)
            for (tick in doubleArrayOf(98.0, 118.0, 140.0)) {
                if (ms >= tick && ms <= tick + 12.0) {
                    val dt = (ms - tick) / 1000.0
                    s += (sin(2.0 * PI * 1950.0 * dt) * 0.28 + hp * 0.38) * exp(-dt * 480.0) * 0.15
                }
            }
            out[i] = (tanh(s * 0.92) * 0.88 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /** 2) Classic 35mm SLR (Nikon FM2): crisp mirror flip-up + metallic titanium shutter + mirror return */
    private fun renderClassicSlrMirror(): ShortArray {
        val total = (SAMPLE_RATE * 245) / 1000
        val out = ShortArray(total)
        val ng = NoiseGen(0x2468ACE1)
        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            val ms = t * 1000.0
            val (lp, bp, hp) = ng.step(0.66, 0.36)
            var s = 0.0

            // Mirror slap up against foam damper (0..32ms)
            if (ms in 0.0..32.0) {
                val e1 = exp(-t * 170.0)
                val eSnap = exp(-t * 320.0)
                val slap = sin(2.0 * PI * (240.0 * exp(-t * 45.0) + 110.0) * t) * 0.72
                val metal = sin(2.0 * PI * 3600.0 * t) * 0.30 + sin(2.0 * PI * 5800.0 * t) * 0.20
                s += (slap + lp * 0.48) * e1 + (hp * 0.82 + metal) * eSnap
            }
            // Titanium honeycomb shutter blades (26..58ms)
            if (ms in 26.0..58.0) {
                val dt = (ms - 26.0) / 1000.0
                val eBlade = exp(-dt * 380.0)
                val zing = sin(2.0 * PI * 4400.0 * dt) * 0.34 + sin(2.0 * PI * 6900.0 * dt) * 0.20 + hp * 0.75
                s += zing * eBlade * 0.82
            }
            // Mirror spring return & prism housing ring (64..125ms)
            if (ms in 64.0..125.0) {
                val dt = (ms - 64.0) / 1000.0
                val eRet = exp(-dt * 125.0)
                val eClick = exp(-dt * 310.0)
                val spring = sin(2.0 * PI * 185.0 * dt) * 0.52 + sin(2.0 * PI * 920.0 * dt) * 0.16
                val latch = (sin(2.0 * PI * 3200.0 * dt) * 0.28 + hp * 0.65) * eClick
                s += ((spring + bp * 0.42) * eRet + latch) * 0.90
            }
            // Mechanical film advance micro-ratchet (148..215ms)
            for (tick in doubleArrayOf(150.0, 170.0, 192.0)) {
                if (ms >= tick && ms <= tick + 14.0) {
                    val dt = (ms - tick) / 1000.0
                    s += (sin(2.0 * PI * 2300.0 * dt) * 0.34 + hp * 0.45) * exp(-dt * 420.0) * 0.20
                }
            }
            out[i] = (tanh(s * 0.88) * 0.92 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /** 3) Medium Format (Hasselblad 500C/M): deep chesty barn-door + precision leaf shutter ker-chunk */
    private fun renderMediumFormatLeaf(): ShortArray {
        val total = (SAMPLE_RATE * 270) / 1000
        val out = ShortArray(total)
        val ng = NoiseGen(0x369CF258)
        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            val ms = t * 1000.0
            val (lp, bp, hp) = ng.step(0.80, 0.50)
            var s = 0.0

            // Large mirror & auxiliary rear baffle release (0..45ms) — deep resonant chesty punch!
            if (ms in 0.0..45.0) {
                val eLow = exp(-t * 95.0)
                val eClick = exp(-t * 280.0)
                val sub = sin(2.0 * PI * (125.0 * exp(-t * 25.0) + 64.0) * t) * 0.85
                val box = sin(2.0 * PI * 320.0 * t) * 0.32 * exp(-t * 140.0)
                val mech = (hp * 0.55 + sin(2.0 * PI * 2200.0 * t) * 0.25) * eClick
                s += (sub + lp * 0.52) * eLow + box + mech * 0.75
            }
            // Synchro-Compur leaf shutter snap (42..72ms)
            if (ms in 42.0..72.0) {
                val dt = (ms - 42.0) / 1000.0
                val eLeaf = exp(-dt * 420.0)
                val leaf = (sin(2.0 * PI * 3150.0 * dt) * 0.38 + sin(2.0 * PI * 5200.0 * dt) * 0.18 + hp * 0.72) * eLeaf
                s += leaf * 0.88
            }
            // Heavy rear light-trap baffle closing thump (82..165ms)
            if (ms in 82.0..165.0) {
                val dt = (ms - 82.0) / 1000.0
                val eClose = exp(-dt * 90.0)
                val thump = sin(2.0 * PI * (105.0 * exp(-dt * 22.0) + 58.0) * dt) * 0.78 + bp * 0.38
                val stop = (sin(2.0 * PI * 1850.0 * dt) * 0.22 + hp * 0.45) * exp(-dt * 300.0)
                s += (thump * eClose + stop) * 0.90
            }
            out[i] = (tanh(s * 0.90) * 0.94 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /** 4) Compact Street Camera (Ricoh GR): ultra-crisp, dry, fast leaf shutter tick */
    private fun renderCompactStreetSnap(): ShortArray {
        val total = (SAMPLE_RATE * 115) / 1000
        val out = ShortArray(total)
        val ng = NoiseGen(0x5A5A3C3C)
        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            val ms = t * 1000.0
            val (lp, bp, hp) = ng.step(0.62, 0.34)
            var s = 0.0

            // Featherweight fast leaf snap (0..18ms)
            if (ms in 0.0..18.0) {
                val e = exp(-t * 520.0)
                val body = sin(2.0 * PI * 280.0 * t) * 0.36 * exp(-t * 280.0)
                val tick = (hp * 0.78 + sin(2.0 * PI * 3900.0 * t) * 0.32 + sin(2.0 * PI * 6100.0 * t) * 0.18) * e
                s += tick + body + bp * 0.25 * e
            }
            // Instant close (22..46ms)
            if (ms in 22.0..46.0) {
                val dt = (ms - 22.0) / 1000.0
                val e = exp(-dt * 480.0)
                val tick = (hp * 0.68 + sin(2.0 * PI * 4500.0 * dt) * 0.26 + lp * 0.22) * e
                s += tick * 0.78
            }
            out[i] = (tanh(s * 0.95) * 0.82 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /** 5) Vintage 2000s CCD Compact: crisp micro-shutter + delicate glassy two-tone vintage chirp */
    private fun renderRetroCcdClick(): ShortArray {
        val total = (SAMPLE_RATE * 160) / 1000
        val out = ShortArray(total)
        val ng = NoiseGen(0x77119933)
        for (i in 0 until total) {
            val t = i.toDouble() / SAMPLE_RATE
            val ms = t * 1000.0
            val (_, bp, hp) = ng.step(0.60, 0.32)
            var s = 0.0

            // Tiny plastic/metal iris shutter (0..20ms)
            if (ms in 0.0..20.0) {
                val e = exp(-t * 420.0)
                s += (hp * 0.65 + sin(2.0 * PI * 4800.0 * t) * 0.30 + bp * 0.25) * e * 0.72
            }
            // Iconic subtle retro digital shutter double-click chime (24..90ms)
            if (ms in 24.0..54.0) {
                val dt = (ms - 24.0) / 1000.0
                val env = (1.0 - exp(-dt * 900.0)) * exp(-dt * 130.0)
                s += (sin(2.0 * PI * 2794.0 * dt) * 0.28 + sin(2.0 * PI * 5588.0 * dt) * 0.09) * env
            }
            if (ms in 54.0..110.0) {
                val dt = (ms - 54.0) / 1000.0
                val env = (1.0 - exp(-dt * 900.0)) * exp(-dt * 110.0)
                s += (sin(2.0 * PI * 3520.0 * dt) * 0.24 + hp * 0.28 * exp(-dt * 420.0)) * env
            }
            out[i] = (tanh(s * 0.92) * 0.80 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
