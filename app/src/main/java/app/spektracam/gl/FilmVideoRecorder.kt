// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.gl

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.SystemClock
import android.view.Surface
import app.spektracam.util.AppLogger
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Hardware-Accelerated OpenGL Surface MediaCodec H.264 + AAC MP4 Recorder (v2.2.0).
 *
 * Supports user-selectable 720P / 1080P / 4K and 24 / 30 / 60 fps with automatic
 * hardware MediaCodecList capability negotiation so mid-range chips NEVER crash
 * when 4K or 60fps exceeds encoder limits.
 */
class FilmVideoRecorder(
    val outputFile: File,
    requestedWidth: Int,
    requestedHeight: Int,
    private val requestedBitrate: Int = 12_000_000,
    private val requestedFps: Int = 30,
    private val enableAudio: Boolean = false
) {
    companion object {
        private const val TAG = "FilmVideoRecorder"
        private const val AUDIO_SAMPLE_RATE = 44100
        private const val AUDIO_BITRATE = 128_000

        data class NegotiatedSpec(
            val width: Int,
            val height: Int,
            val fps: Int,
            val bitrate: Int,
            val wasClamped: Boolean
        )

        /**
         * Queries the device's hardware H.264 AVC encoder VideoCapabilities and clamps
         * width/height/fps gracefully if the requested mode exceeds hardware limits.
         */
        fun negotiateSpec(reqW: Int, reqH: Int, reqFps: Int, reqBitrate: Int): NegotiatedSpec {
            var w = ((reqW / 16).coerceAtLeast(16)) * 16
            var h = ((reqH / 16).coerceAtLeast(16)) * 16
            var fps = reqFps.coerceIn(24, 60)
            var bitrate = reqBitrate
            var clamped = false

            runCatching {
                val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
                val avcInfo = list.codecInfos.firstOrNull { info ->
                    info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
                } ?: return@runCatching
                val caps = avcInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities
                    ?: return@runCatching

                val maxW = caps.supportedWidths.upper
                val maxH = caps.supportedHeights.upper
                val wAlign = caps.widthAlignment.coerceAtLeast(16)
                val hAlign = caps.heightAlignment.coerceAtLeast(16)

                if (w > maxW || h > maxH) {
                    val scale = minOf(maxW.toFloat() / w.toFloat(), maxH.toFloat() / h.toFloat())
                    w = ((w * scale).roundToInt() / wAlign).coerceAtLeast(16) * wAlign
                    h = ((h * scale).roundToInt() / hAlign).coerceAtLeast(16) * hAlign
                    clamped = true
                }

                // If size + fps not supported, step down fps first (60 -> 30), then shrink size gracefully
                if (!caps.areSizeAndRateSupported(w, h, fps.toDouble())) {
                    if (fps > 30 && caps.areSizeAndRateSupported(w, h, 30.0)) {
                        fps = 30
                        clamped = true
                    } else {
                        var attempt = 0
                        while (!caps.areSizeAndRateSupported(w, h, fps.toDouble()) && attempt < 4) {
                            w = ((w * 0.75f).roundToInt() / wAlign).coerceAtLeast(16) * wAlign
                            h = ((h * 0.75f).roundToInt() / hAlign).coerceAtLeast(16) * hAlign
                            if (fps > 30) fps = 30
                            clamped = true
                            attempt++
                        }
                    }
                }
                val brRange = caps.bitrateRange
                bitrate = bitrate.coerceIn(brRange.lower, brRange.upper)
            }

            return NegotiatedSpec(w, h, fps, bitrate, clamped)
        }

        fun probeMaxVideoCapabilitySummary(): String {
            return runCatching {
                val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
                val avcInfo = list.codecInfos.firstOrNull { info ->
                    info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
                } ?: return "未检测到硬件 H.264 编码器"
                val caps = avcInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities
                    ?: return "编码器 ${avcInfo.name}（无视频能力元数据）"
                val ok4k60 = caps.areSizeAndRateSupported(3840, 2160, 60.0) || caps.areSizeAndRateSupported(2160, 3840, 60.0)
                val ok4k30 = caps.areSizeAndRateSupported(3840, 2160, 30.0) || caps.areSizeAndRateSupported(2160, 3840, 30.0)
                val ok1080p60 = caps.areSizeAndRateSupported(1920, 1080, 60.0) || caps.areSizeAndRateSupported(1080, 1920, 60.0)
                val tier = when {
                    ok4k60 -> "最高支持 4K 60帧"
                    ok4k30 -> "最高支持 4K 30帧 / 1080P ${if (ok1080p60) "60帧" else "30帧"}"
                    ok1080p60 -> "最高支持 1080P 60帧"
                    else -> "最高支持 1080P 30帧"
                }
                "$tier (${avcInfo.name}, ${caps.supportedWidths.upper}x${caps.supportedHeights.upper})"
            }.getOrDefault("硬件视频能力检测失败")
        }
    }

    private val negotiated: NegotiatedSpec = negotiateSpec(requestedWidth, requestedHeight, requestedFps, requestedBitrate)
    val width: Int get() = negotiated.width
    val height: Int get() = negotiated.height
    val actualFps: Int get() = negotiated.fps
    val wasClamped: Boolean get() = negotiated.wasClamped

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var audioThread: Thread? = null
    private var muxer: MediaMuxer? = null

    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var muxerStarted = false
    private var audioActive = false

    private val muxerLock = Any()
    private val videoBufferInfo = MediaCodec.BufferInfo()
    private val stopping = AtomicBoolean(false)
    private var startTimeNs = 0L
    private var firstFramePtsNs = -1L
    private var lastPtsUs = -1L
    private var recordedFrames = 0

    var inputSurface: Surface? = null
        private set

    fun start(): Boolean {
        return try {
            outputFile.parentFile?.mkdirs()
            val w = negotiated.width
            val h = negotiated.height
            val fps = negotiated.fps
            val br = negotiated.bitrate

            val vFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, br)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            vCodec.configure(vFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surf = vCodec.createInputSurface()
            vCodec.start()
            videoEncoder = vCodec
            inputSurface = surf

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            startTimeNs = SystemClock.elapsedRealtimeNanos()

            if (enableAudio) {
                audioActive = startAudioPipeline()
            }
            AppLogger.i(
                TAG,
                "Started FilmVideoRecorder ${w}x${h} @${fps}fps br=${br / 1_000_000}Mbps " +
                    "clamped=$wasClamped audio=$audioActive -> ${outputFile.name}"
            )
            true
        } catch (t: Throwable) {
            AppLogger.e(TAG, "FilmVideoRecorder start failed (${negotiated.width}x${negotiated.height}@${negotiated.fps}fps)", t)
            releaseQuietly()
            false
        }
    }

    fun nextPresentationTimeNs(): Long {
        val now = SystemClock.elapsedRealtimeNanos()
        if (firstFramePtsNs < 0L) {
            firstFramePtsNs = now
            return 0L
        }
        return (now - firstFramePtsNs).coerceAtLeast(0L)
    }

    fun elapsedDurationMs(): Long {
        if (startTimeNs <= 0L) return 0L
        return ((SystemClock.elapsedRealtimeNanos() - startTimeNs) / 1_000_000L).coerceAtLeast(0L)
    }

    fun drainVideo(endOfStream: Boolean) {
        val codec = videoEncoder ?: return
        try {
            if (endOfStream) {
                runCatching { codec.signalEndOfInputStream() }
            }
            while (true) {
                val status = codec.dequeueOutputBuffer(videoBufferInfo, if (endOfStream) 10_000L else 0L)
                when {
                    status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream) break
                    }
                    status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        synchronized(muxerLock) {
                            if (videoTrackIndex < 0) {
                                videoTrackIndex = muxer?.addTrack(codec.outputFormat) ?: -1
                                maybeStartMuxerLocked()
                            }
                        }
                    }
                    status >= 0 -> {
                        val buf = codec.getOutputBuffer(status)
                        if (buf != null && videoBufferInfo.size > 0 && (videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            synchronized(muxerLock) {
                                if (muxerStarted && videoTrackIndex >= 0) {
                                    if (videoBufferInfo.presentationTimeUs <= lastPtsUs) {
                                        videoBufferInfo.presentationTimeUs = lastPtsUs + 1_000L
                                    }
                                    lastPtsUs = videoBufferInfo.presentationTimeUs
                                    buf.position(videoBufferInfo.offset)
                                    buf.limit(videoBufferInfo.offset + videoBufferInfo.size)
                                    muxer?.writeSampleData(videoTrackIndex, buf, videoBufferInfo)
                                    recordedFrames++
                                }
                            }
                        }
                        codec.releaseOutputBuffer(status, false)
                        if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            break
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "drainVideo error (eos=$endOfStream)", t)
        }
    }

    fun finishAndRelease(): Long {
        if (!stopping.compareAndSet(false, true)) return 0L
        val dur = elapsedDurationMs()
        try {
            drainVideo(endOfStream = true)
            audioThread?.join(600L)
        } catch (_: Throwable) {}
        releaseQuietly()
        AppLogger.i(TAG, "Finished recording: ${outputFile.name} frames=$recordedFrames dur=${dur}ms size=${outputFile.length()}")
        return if (outputFile.isFile && outputFile.length() > 1024L && recordedFrames > 0) dur else 0L
    }

    private fun maybeStartMuxerLocked() {
        if (muxerStarted) return
        val readyVideo = videoTrackIndex >= 0
        val readyAudio = !audioActive || audioTrackIndex >= 0
        if (readyVideo && readyAudio) {
            runCatching {
                muxer?.start()
                muxerStarted = true
            }.onFailure {
                AppLogger.e(TAG, "MediaMuxer.start failed", it)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioPipeline(): Boolean {
        return try {
            val minBuf = AudioRecord.getMinBufferSize(
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return false
            val rec = AudioRecord(
                MediaRecorder.AudioSource.CAMCORDER,
                AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }

            val aFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, AUDIO_SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, minBuf * 2)
            }
            val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            aCodec.configure(aFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            aCodec.start()
            rec.startRecording()

            audioRecord = rec
            audioEncoder = aCodec

            val t = Thread({
                val pcm = ByteArray(minBuf)
                val info = MediaCodec.BufferInfo()
                var lastAudioPtsUs = -1L
                try {
                    while (!stopping.get()) {
                        val read = rec.read(pcm, 0, pcm.size)
                        if (read > 0) {
                            val inIdx = aCodec.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val inBuf: ByteBuffer? = aCodec.getInputBuffer(inIdx)
                                inBuf?.clear()
                                inBuf?.put(pcm, 0, read)
                                val ptsUs = ((SystemClock.elapsedRealtimeNanos() - startTimeNs) / 1000L).coerceAtLeast(0L)
                                aCodec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                            }
                        }
                        drainAudioLoop(aCodec, info, endOfStream = false) { pts ->
                            val fixed = if (pts <= lastAudioPtsUs) lastAudioPtsUs + 1_000L else pts
                            lastAudioPtsUs = fixed
                            fixed
                        }
                    }
                    val eosIdx = aCodec.dequeueInputBuffer(10_000L)
                    if (eosIdx >= 0) {
                        val ptsUs = ((SystemClock.elapsedRealtimeNanos() - startTimeNs) / 1000L).coerceAtLeast(0L)
                        aCodec.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                    drainAudioLoop(aCodec, info, endOfStream = true) { pts ->
                        val fixed = if (pts <= lastAudioPtsUs) lastAudioPtsUs + 1_000L else pts
                        lastAudioPtsUs = fixed
                        fixed
                    }
                } catch (e: Throwable) {
                    AppLogger.w(TAG, "Audio loop ended: ${e.message}")
                }
            }, "TredAudioRec")
            audioThread = t
            t.start()
            true
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Audio capture unavailable (recording video without audio): ${t.message}")
            false
        }
    }

    private fun drainAudioLoop(
        aCodec: MediaCodec,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        monotonicPts: (Long) -> Long
    ) {
        while (true) {
            val outIdx = aCodec.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (audioTrackIndex < 0) {
                            audioTrackIndex = muxer?.addTrack(aCodec.outputFormat) ?: -1
                            maybeStartMuxerLocked()
                        }
                    }
                }
                outIdx >= 0 -> {
                    val outBuf = aCodec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        synchronized(muxerLock) {
                            if (muxerStarted && audioTrackIndex >= 0) {
                                info.presentationTimeUs = monotonicPts(info.presentationTimeUs)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                muxer?.writeSampleData(audioTrackIndex, outBuf, info)
                            }
                        }
                    }
                    aCodec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun releaseQuietly() {
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
        audioEncoder = null
        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null
        runCatching { inputSurface?.release() }
        inputSurface = null
        synchronized(muxerLock) {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
                muxerStarted = false
            }
            runCatching { muxer?.release() }
            muxer = null
        }
    }
}
