// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.gl

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import app.spektracam.engine.LutBaker
import app.spektracam.engine.OpenDrtCameraEngine
import app.spektracam.util.AppLogger
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig as KhronosEglConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Zero-GC 60fps OpenGL ES 3.0 live viewfinder renderer (v2.1.0):
 * - Portrait & landscape display-rotation compensation
 * - 17^3 3D LUT crossfade across all 104 looks (32 OpenDRT Camera + 25 SpektraLab + 47 Fotufilm)
 * - Real-time 0ms Planckian Kelvin White Balance (uWarmth / uTint)
 * - Real-time Black Pro-Mist / Gloam Optical Bloom & Filmulator Micro-Contrast Clarity
 * - Live 60fps 5-mode Double Exposure GPU ghost blending
 * - Instant ungraded raw-sensor FBO snapshot (fixes 12-bit RAW DNG before/after comparison!)
 * - Hardware-accelerated dual-surface EGL MediaCodec video & Live Photo recording!
 */
data class LiveHistogramData(
    val luma: FloatArray,
    val red: FloatArray,
    val green: FloatArray,
    val blue: FloatArray,
    val shadowClip: Boolean = false,
    val highlightClip: Boolean = false
)

class FilmPreviewRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val requestRenderCallback: () -> Unit,
    private val onHighlightMeterSample: ((clippedFraction: Float, brightFraction: Float, meanLuma: Float) -> Unit)? = null,
    private val onHistogramSample: ((LiveHistogramData) -> Unit)? = null
) : GLSurfaceView.Renderer {

    companion object {
        private const val TAG = "FilmPreviewRenderer"
        private const val LUT_SIZE = LutBaker.LUT_SIZE
        private const val METER_SIZE = 24
        private const val METER_INTERVAL_MS = 350L

        private const val METER_VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec2 aPos;
            layout(location = 1) in vec2 aTexCoord;
            uniform mat4 uRotMatrix;
            uniform mat4 uTexMatrix;
            out vec2 vTexCoord;
            void main() {
                vec4 rotated = uRotMatrix * vec4(aPos, 0.0, 1.0);
                gl_Position = vec4(rotated.xy, 0.0, 1.0);
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """

        private const val METER_FRAGMENT_SHADER = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision mediump float;
            in vec2 vTexCoord;
            out vec4 fragColor;
            uniform samplerExternalOES uCameraTex;
            void main() {
                fragColor = vec4(texture(uCameraTex, vTexCoord).rgb, 1.0);
            }
        """

        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec2 aPos;
            layout(location = 1) in vec2 aTexCoord;
            uniform mat4 uRotMatrix;
            uniform mat4 uTexMatrix;
            uniform vec2 uScale;
            uniform float uCropZoom;
            out vec2 vTexCoord;
            out vec2 vGhostUv;
            out vec2 vBridgeUv;
            void main() {
                vec4 rotated = uRotMatrix * vec4(aPos, 0.0, 1.0);
                gl_Position = vec4(rotated.xy * uScale, 0.0, 1.0);
                vec4 tc = uTexMatrix * vec4(aTexCoord, 0.0, 1.0);
                vTexCoord = tc.xy;
                vGhostUv = vec2(rotated.x * 0.5 + 0.5, 0.5 - rotated.y * 0.5);
                vBridgeUv = (rotated.xy * uCropZoom) * 0.5 + 0.5;
            }
        """

        private const val FRAGMENT_SHADER = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float;

            in vec2 vTexCoord;
            in vec2 vGhostUv;
            in vec2 vBridgeUv;
            out vec4 fragColor;

            uniform samplerExternalOES uCameraTex;
            uniform sampler2D uGhostTex;
            uniform sampler2D uSnapshotTex;
            uniform highp sampler3D uLutA;
            uniform highp sampler3D uLutB;
            uniform float uLutMix;
            uniform float uStrength;
            uniform float uGrain;
            uniform float uHalation;
            uniform float uSmartDr;
            uniform float uTime;
            uniform vec3 uWbGains;
            uniform float uBloomAmount;
            uniform vec3 uBloomTint;
            uniform float uClarity;
            uniform float uGhostActive;
            uniform int uGhostMode;
            uniform float uGhostBalance;
            uniform float uGhostFlipX;
            uniform vec2 uGhostUvScale;
            uniform float uBridgeMix;
            uniform float uBridgeSnapScale;
            uniform float uBridgeVeil;
            uniform float uSplitPixelX;

            float hash12(vec2 p) {
                vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            vec3 sampleLut(highp sampler3D lut, vec3 c) {
                vec3 clamped = clamp(c, 0.0, 1.0);
                vec3 coord = clamped * (16.0 / 17.0) + (0.5 / 17.0);
                return texture(lut, coord).rgb;
            }

            vec3 applyWhiteBalance(vec3 c, vec3 gains) {
                vec3 lin = pow(max(c, vec3(0.0)), vec3(2.2)) * gains;
                float peak = max(lin.r, max(lin.g, lin.b));
                if (peak > 0.88) {
                    float comp = 0.88 + 0.12 * ((peak - 0.88) / (peak - 0.76));
                    lin *= (comp / peak);
                }
                return pow(clamp(lin, 0.0, 1.0), vec3(1.0 / 2.2));
            }

            vec3 balanceDynamicRange(vec3 c, float amount) {
                if (amount <= 0.01) return c;
                float luma = dot(c, vec3(0.299, 0.587, 0.114));
                float shadowLift = pow(1.0 - clamp(luma, 0.0, 1.0), 3.4) * 0.06 * amount;
                float hiCompress = smoothstep(0.72, 1.0, luma) * 0.11 * amount;
                float targetLuma = clamp(luma + shadowLift - hiCompress, 0.0, 1.0);
                float ratio = (luma > 0.001) ? (targetLuma / luma) : 1.0;
                return clamp(mix(c, c * ratio, 0.78), 0.0, 1.0);
            }

            vec3 blendDoubleExposure(vec3 c1, vec3 c2, int mode, float balance) {
                float w2 = clamp(balance, 0.15, 0.85);
                float w1 = 1.0 - w2;
                if (mode == 0) {
                    vec3 l1 = pow(max(c1, vec3(0.0)), vec3(2.2));
                    vec3 l2 = pow(max(c2, vec3(0.0)), vec3(2.2));
                    vec3 sum = (l1 * w1 + l2 * w2) * 1.50;
                    float peak = max(sum.r, max(sum.g, sum.b));
                    if (peak > 0.66) {
                        float ex = peak - 0.66;
                        float comp = 0.66 + 0.34 * (ex / (ex + 0.34));
                        sum *= (comp / peak);
                    }
                    return pow(clamp(sum, 0.0, 1.0), vec3(1.0 / 2.2));
                } else if (mode == 1) {
                    float s1 = clamp(0.42 + w1 * 1.12, 0.32, 1.32);
                    float s2 = clamp(0.42 + w2 * 1.12, 0.32, 1.32);
                    vec3 a1 = clamp(c1 * s1, 0.0, 1.0);
                    vec3 a2 = clamp(c2 * s2, 0.0, 1.0);
                    vec3 sc = vec3(1.0) - (vec3(1.0) - a1) * (vec3(1.0) - a2);
                    return mix(sc, sc * sc * (3.0 - 2.0 * sc), 0.20);
                } else if (mode == 2) {
                    vec3 l1 = pow(max(c1, vec3(0.0)), vec3(2.2));
                    vec3 l2 = pow(max(c2, vec3(0.0)), vec3(2.2));
                    float b1 = clamp(w1 * 2.0, 0.35, 1.65);
                    float b2 = clamp(w2 * 2.0, 0.35, 1.65);
                    float y1 = dot(l1, vec3(0.299, 0.587, 0.114)) * b1;
                    float y2 = dot(l2, vec3(0.299, 0.587, 0.114)) * b2;
                    float t = clamp(0.5 + 0.5 * ((y2 - y1) / 0.16), 0.0, 1.0);
                    float st = t * t * (3.0 - 2.0 * t);
                    vec3 res = mix(l1, l2, st) + l1 * l2 * 0.14;
                    return pow(clamp(res, 0.0, 1.0), vec3(1.0 / 2.2));
                } else if (mode == 3) {
                    float b1 = clamp(w1 * 2.0, 0.35, 1.65);
                    float b2 = clamp(w2 * 2.0, 0.35, 1.65);
                    float y1 = dot(c1, vec3(0.299, 0.587, 0.114));
                    float y2 = dot(c2, vec3(0.299, 0.587, 0.114));
                    float t = clamp(0.5 + 0.5 * ((y1 * b2 - y2 * b1) / 0.22), 0.0, 1.0);
                    float st = t * t * (3.0 - 2.0 * t);
                    vec3 m = mix(c1, c2, st);
                    vec3 mul = clamp(c1 * c2 * 1.18, 0.0, 1.0);
                    return mix(m, mul, 0.32);
                } else {
                    vec3 l1 = pow(max(c1, vec3(0.0)), vec3(2.2));
                    vec3 l2 = pow(max(c2, vec3(0.0)), vec3(2.2));
                    vec3 g = pow(clamp(l1 * w1 + l2 * w2, 0.0, 1.0), vec3(1.0 / 2.2));
                    return mix(g, g * g * (3.0 - 2.0 * g), 0.15);
                }
            }

            void main() {
                vec3 rawSrc = texture(uCameraTex, vTexCoord).rgb;
                if (uBridgeMix > 0.001) {
                    vec2 sUv = (vBridgeUv - vec2(0.5)) / max(uBridgeSnapScale, 0.5) + vec2(0.5);
                    vec3 snapCol = (sUv.x >= 0.0 && sUv.x <= 1.0 && sUv.y >= 0.0 && sUv.y <= 1.0)
                        ? texture(uSnapshotTex, sUv).rgb
                        : vec3(0.02);
                    rawSrc = mix(rawSrc, snapCol, clamp(uBridgeMix, 0.0, 1.0));
                }
                vec3 preFilm = rawSrc;
                if (uGhostActive > 0.5) {
                    vec2 gUv = vGhostUv;
                    if (uGhostFlipX > 0.5) {
                        gUv.x = 1.0 - gUv.x;
                    }
                    gUv = clamp((gUv - vec2(0.5)) * uGhostUvScale + vec2(0.5), 0.0, 1.0);
                    vec3 ghostColor = texture(uGhostTex, gUv).rgb;
                    preFilm = blendDoubleExposure(ghostColor, rawSrc, uGhostMode, uGhostBalance);
                }

                // Instant 0ms Kelvin White Balance & Tint in live viewfinder!
                vec3 wbSrc = applyWhiteBalance(preFilm, uWbGains);
                vec3 src = balanceDynamicRange(wbSrc, uSmartDr);

                vec3 gradedA = sampleLut(uLutA, src);
                vec3 gradedB = sampleLut(uLutB, src);
                vec3 graded = mix(gradedA, gradedB, clamp(uLutMix, 0.0, 1.0));
                vec3 color = mix(src, graded, clamp(uStrength, 0.0, 1.0));

                // Live 60fps Filmulator clarity & Black Pro-Mist / Gloam optical bloom + Film Halation
                if (uBloomAmount > 0.02 || uClarity > 0.02 || uHalation > 0.02) {
                    vec2 stepSmall = vec2(0.0055, 0.0055);
                    vec2 stepWide = vec2(0.0155, 0.0155);
                    vec3 s1 = texture(uCameraTex, vTexCoord + vec2(stepSmall.x, 0.0)).rgb;
                    vec3 s2 = texture(uCameraTex, vTexCoord - vec2(stepSmall.x, 0.0)).rgb;
                    vec3 s3 = texture(uCameraTex, vTexCoord + vec2(0.0, stepSmall.y)).rgb;
                    vec3 s4 = texture(uCameraTex, vTexCoord - vec2(0.0, stepSmall.y)).rgb;
                    vec3 nearBlur = (s1 + s2 + s3 + s4) * 0.25;

                    if (uClarity > 0.02) {
                        float lum = dot(color, vec3(0.299, 0.587, 0.114));
                        float midW = clamp(4.0 * lum * (1.0 - lum), 0.15, 1.0);
                        vec3 nearWb = applyWhiteBalance(nearBlur, uWbGains);
                        color = clamp(color + (wbSrc - nearWb) * uClarity * 0.42 * midW, 0.0, 1.0);
                    }

                    if (uBloomAmount > 0.02) {
                        vec3 w1 = texture(uCameraTex, vTexCoord + vec2(stepWide.x, stepWide.y)).rgb;
                        vec3 w2 = texture(uCameraTex, vTexCoord + vec2(-stepWide.x, stepWide.y)).rgb;
                        vec3 w3 = texture(uCameraTex, vTexCoord + vec2(stepWide.x, -stepWide.y)).rgb;
                        vec3 w4 = texture(uCameraTex, vTexCoord + vec2(-stepWide.x, -stepWide.y)).rgb;
                        vec3 wideBlur = (nearBlur + (w1 + w2 + w3 + w4) * 0.25) * 0.5;
                        float blLuma = dot(wideBlur, vec3(0.299, 0.587, 0.114));
                        float bMask = smoothstep(0.62, 1.0, blLuma);
                        vec3 glow = clamp(wideBlur * bMask * uBloomAmount * 0.55 * uBloomTint, 0.0, 0.78);
                        color = vec3(1.0) - (vec3(1.0) - color) * (vec3(1.0) - glow);
                    }

                    if (uHalation > 0.02) {
                        float luma = dot(nearBlur, vec3(0.299, 0.587, 0.114));
                        float mask = smoothstep(0.86, 1.0, luma);
                        color += vec3(1.0, 0.28, 0.08) * mask * uHalation * 0.12;
                    }
                }

                if (uGrain > 0.02) {
                    float luma = dot(color, vec3(0.299, 0.587, 0.114));
                    float midWeight = 1.0 - abs(luma - 0.5) * 1.4;
                    float n = hash12(floor(gl_FragCoord.xy * 0.75) + vec2(uTime * 17.3, uTime * 31.7)) - 0.5;
                    color += vec3(n * uGrain * 0.10 * max(midWeight, 0.25));
                }

                if (uBridgeVeil > 0.001) {
                    vec3 satinWhite = vec3(0.96, 0.955, 0.94);
                    color = mix(color, satinWhite, clamp(uBridgeVeil, 0.0, 0.44));
                }

                // Live 60fps Half-Screen Split Compare (Left = Original Raw Sensor, Right = Film Look)
                if (uSplitPixelX >= 0.0 && gl_FragCoord.x < uSplitPixelX) {
                    color = preFilm;
                }

                fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
            }
        """

        private val QUAD_VERTICES = floatArrayOf(
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
        )
    }

    private var program = 0
    private var meterProgram = 0
    private var meterFboId = 0
    private var meterTexId = 0
    private var meterRotMatrixLoc = -1
    private var meterTexMatrixLoc = -1
    private var meterCameraTexLoc = -1
    private var lastMeterSampleMs = 0L
    private val meterReadBuf: ByteBuffer = ByteBuffer
        .allocateDirect(METER_SIZE * METER_SIZE * 4)
        .order(ByteOrder.nativeOrder())

    private var cameraTexId = 0
    private var lutTexA = 0
    private var lutTexB = 0
    private var ghostTexId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val frameAvailable = AtomicBoolean(false)

    private var uRotMatrixLoc = -1
    private var uTexMatrixLoc = -1
    private var uScaleLoc = -1
    private var uCameraTexLoc = -1
    private var uGhostTexLoc = -1
    private var uLutALoc = -1
    private var uLutBLoc = -1
    private var uLutMixLoc = -1
    private var uStrengthLoc = -1
    private var uGrainLoc = -1
    private var uHalationLoc = -1
    private var uSmartDrLoc = -1
    private var uTimeLoc = -1
    private var uWbGainsLoc = -1
    private var uBloomAmountLoc = -1
    private var uBloomTintLoc = -1
    private var uClarityLoc = -1
    private var uGhostActiveLoc = -1
    private var uGhostModeLoc = -1
    private var uGhostBalanceLoc = -1
    private var uGhostFlipXLoc = -1
    private var uGhostUvScaleLoc = -1
    private var uCropZoomLoc = -1
    private var uSnapshotTexLoc = -1
    private var uBridgeMixLoc = -1
    private var uBridgeSnapScaleLoc = -1
    private var uBridgeVeilLoc = -1
    private var uSplitPixelXLoc = -1

    // Dual-Texture GPU Snapshot FBO for 0-stutter, 0-blur cross-sensor optical dissolve (14mm–200mm)
    private var bridgeSnapFboId = 0
    private var bridgeSnapTexId = 0
    private var bridgeSnapW = 0
    private var bridgeSnapH = 0
    private var bridgeSnapValid = false

    private val focalBridgeLock = Any()
    @Volatile private var focalPhase: Int = 0 // 0=IDLE, 1=DEPARTING, 2=CROSSFADE
    private var focalPhaseStartMs: Long = 0L
    private var focalDirection: Float = 1f
    private var focalJumpStrength: Float = 1f
    private var focalNewLensReady: Boolean = false
    private var focalFramesAfterReady: Int = 0
    private var focalSnapPending: Boolean = false
    private var focalCrossfadeStartScale: Float = 1.0f
    private var focalCrossfadeStartVeil: Float = 0.34f

    private val texMatrix = FloatArray(16)
    private val rotMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val lutUploadBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(LutBaker.LUT_BYTES)
        .order(ByteOrder.nativeOrder())

    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(QUAD_VERTICES)
            position(0)
        }

    // Active EGL context handles for hardware video / live photo recording
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null

    // Hardware Recording state (synchronized between UI/ViewModel and GL thread)
    private val recordLock = Any()
    private var activeRecorder: FilmVideoRecorder? = null
    private var recordEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var pendingStopCallback: ((File?, Long) -> Unit)? = null
    @Volatile private var recordingCropFactor: Float = 1.0f

    // Instant ungraded raw-sensor FBO snapshot request (for 12-bit RAW DNG before/after compare!)
    private val snapshotLock = Any()
    private var pendingRawSnapshotCb: ((Bitmap?) -> Unit)? = null

    @Volatile private var pendingLutBytes: ByteArray? = null
    @Volatile private var currentLutBytes: ByteArray? = null
    @Volatile private var lutCrossfadeStartMs = 0L
    @Volatile private var viewWidth = 1
    @Volatile private var viewHeight = 1
    @Volatile private var camWidth = 1080
    @Volatile private var camHeight = 1440
    @Volatile private var displayRotationSurface = Surface.ROTATION_0

    // Live Double-Exposure Ghost Texture State
    private val ghostLock = Any()
    private var pendingGhostBitmap: Bitmap? = null
    @Volatile private var ghostClearPending: Boolean = false
    @Volatile private var ghostTextureLoaded: Boolean = false
    @Volatile private var ghostImgWidth: Int = 1
    @Volatile private var ghostImgHeight: Int = 1

    @Volatile var filmStrength: Float = 1.0f
    @Volatile var grainAmount: Float = 0.45f
    @Volatile var halationAmount: Float = 0.25f
    @Volatile var smartDrAmount: Float = 0.0f
    @Volatile var highlightMeterEnabled: Boolean = true
    @Volatile var histogramEnabled: Boolean = false
    @Volatile var warmth: Float = 0.0f
    @Volatile var tint: Float = 0.0f
    @Volatile var bloomAmount: Float = 0.0f
    @Volatile var bloomTintR: Float = 1.0f
    @Volatile var bloomTintG: Float = 1.0f
    @Volatile var bloomTintB: Float = 1.0f
    @Volatile var clarityAmount: Float = 0.0f
    @Volatile var doubleExposureModeIndex: Int = 0
    @Volatile var doubleExposureBalance: Float = 0.50f
    @Volatile var doubleExposureFlipX: Boolean = false
    @Volatile var splitCompareEnabled: Boolean = false
    @Volatile var splitCompareStageX: Float = 0.50f

    fun updateSplitCompare(enabled: Boolean, stageX: Float = splitCompareStageX) {
        splitCompareEnabled = enabled
        splitCompareStageX = stageX.coerceIn(0.05f, 0.95f)
        requestRenderCallback()
    }

    fun updateLut(lutBytes: ByteArray) {
        if (lutBytes.size != LutBaker.LUT_BYTES) return
        pendingLutBytes = lutBytes
        requestRenderCallback()
    }

    fun updateKelvinWhiteBalance(warmthVal: Float, tintVal: Float) {
        warmth = warmthVal.coerceIn(-1f, 1f)
        tint = tintVal.coerceIn(-1f, 1f)
        requestRenderCallback()
    }

    fun updateLiveOptics(bloom: Float, r: Float, g: Float, b: Float, clarity: Float) {
        bloomAmount = bloom.coerceIn(0f, 0.85f)
        bloomTintR = r
        bloomTintG = g
        bloomTintB = b
        clarityAmount = clarity.coerceIn(0f, 0.55f)
        requestRenderCallback()
    }

    fun setDoubleExposureGhost(bitmap: Bitmap?) {
        synchronized(ghostLock) {
            pendingGhostBitmap?.let { if (!it.isRecycled) it.recycle() }
            if (bitmap != null && !bitmap.isRecycled) {
                pendingGhostBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                ghostClearPending = false
            } else {
                pendingGhostBitmap = null
                ghostClearPending = true
            }
        }
        requestRenderCallback()
    }

    fun updateDoubleExposureParams(modeIndex: Int, balance: Float, flipX: Boolean) {
        doubleExposureModeIndex = modeIndex
        doubleExposureBalance = balance.coerceIn(0.15f, 0.85f)
        doubleExposureFlipX = flipX
        requestRenderCallback()
    }

    fun setCameraBufferSize(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            camWidth = width
            camHeight = height
            requestRenderCallback()
        }
    }

    fun setDisplayRotation(surfaceRotation: Int) {
        displayRotationSurface = surfaceRotation
        requestRenderCallback()
    }

    private data class BridgeRenderState(
        val liveCropZoom: Float = 1.0f,
        val snapMix: Float = 0.0f,
        val snapScale: Float = 1.0f,
        val satinVeil: Float = 0.0f
    )

    /**
     * Launches a zero-blur, dual-texture GPU snapshot cross-dissolve + satin-white optical veil
     * whenever switching across physical lenses or rebuilding Camera2 sessions (14mm <-> 200mm).
     * Captures the crisp outgoing frame into an offscreen FBO on the very next frame, smoothly
     * glides in the zoom direction with an airy luminous veil while Camera2 swaps sensors, and
     * performs a true 220ms 2-texture GPU cross-dissolve the instant the new lens settles!
     */
    fun startFocalBridgeTransition(fromMm: Int, toMm: Int) {
        val f = fromMm.coerceAtLeast(10).toFloat()
        val t = toMm.coerceAtLeast(10).toFloat()
        val logSpan = abs(ln((t / f).toDouble())).toFloat()
        val strength = (0.55f + (logSpan / 1.8f) * 0.45f).coerceIn(0.55f, 1.0f)
        synchronized(focalBridgeLock) {
            focalDirection = if (toMm >= fromMm) 1f else -1f
            focalJumpStrength = strength
            // If already mid-transition on a rapid double-tap, keep existing valid snapshot to avoid capturing dark frame!
            focalSnapPending = (focalPhase == 0) || !bridgeSnapValid
            focalPhase = 1
            focalPhaseStartMs = SystemClock.uptimeMillis()
            focalNewLensReady = false
            focalFramesAfterReady = 0
            focalCrossfadeStartScale = 1.0f
            focalCrossfadeStartVeil = 0.34f
        }
        requestRenderCallback()
    }

    /**
     * Called by Camera2Controller right after the new physical lens session starts repeating preview.
     */
    fun notifyNewLensLive() {
        synchronized(focalBridgeLock) {
            if (focalPhase == 1) {
                focalNewLensReady = true
                focalFramesAfterReady = 0
            }
        }
        requestRenderCallback()
    }

    private fun captureBridgeSnapshotFbo(camDisplayW: Int, camDisplayH: Int) {
        if (meterProgram == 0) return
        val longEdge = maxOf(camDisplayW, camDisplayH).coerceAtLeast(1)
        val scale = (640f / longEdge.toFloat()).coerceAtMost(1f)
        val targetW = (camDisplayW * scale).roundToInt().coerceIn(240, 640)
        val targetH = (camDisplayH * scale).roundToInt().coerceIn(240, 640)
        runCatching {
            if (bridgeSnapFboId == 0 || bridgeSnapTexId == 0 || bridgeSnapW != targetW || bridgeSnapH != targetH) {
                if (bridgeSnapFboId != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(bridgeSnapFboId), 0)
                if (bridgeSnapTexId != 0) GLES30.glDeleteTextures(1, intArrayOf(bridgeSnapTexId), 0)
                val tIds = IntArray(1)
                GLES30.glGenTextures(1, tIds, 0)
                bridgeSnapTexId = tIds[0]
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bridgeSnapTexId)
                GLES30.glTexImage2D(
                    GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
                    targetW, targetH, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
                )
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

                val fIds = IntArray(1)
                GLES30.glGenFramebuffers(1, fIds, 0)
                bridgeSnapFboId = fIds[0]
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bridgeSnapFboId)
                GLES30.glFramebufferTexture2D(
                    GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                    GLES30.GL_TEXTURE_2D, bridgeSnapTexId, 0
                )
                if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                    bridgeSnapValid = false
                    return
                }
                bridgeSnapW = targetW
                bridgeSnapH = targetH
            }

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bridgeSnapFboId)
            GLES30.glViewport(0, 0, bridgeSnapW, bridgeSnapH)
            GLES30.glUseProgram(meterProgram)
            GLES30.glUniformMatrix4fv(meterRotMatrixLoc, 1, false, rotMatrix, 0)
            GLES30.glUniformMatrix4fv(meterTexMatrixLoc, 1, false, texMatrix, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
            GLES30.glUniform1i(meterCameraTexLoc, 0)

            quadBuffer.position(0)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
            quadBuffer.position(2)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glDisableVertexAttribArray(1)
            bridgeSnapValid = true
        }.onFailure {
            bridgeSnapValid = false
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewWidth, viewHeight)
    }

    private fun computeFocalBridgeState(
        gotNewFrame: Boolean,
        camDisplayW: Int,
        camDisplayH: Int
    ): BridgeRenderState {
        if (focalPhase == 0) return BridgeRenderState()

        val needSnap: Boolean
        synchronized(focalBridgeLock) {
            needSnap = focalSnapPending
            focalSnapPending = false
        }
        if (needSnap) {
            captureBridgeSnapshotFbo(camDisplayW, camDisplayH)
        }

        val now = SystemClock.uptimeMillis()
        var needMoreFrames = false
        val result: BridgeRenderState
        synchronized(focalBridgeLock) {
            when (focalPhase) {
                1 -> {
                    val elapsed = (now - focalPhaseStartMs).coerceAtLeast(0L)
                    val departT = (elapsed / 150f).coerceIn(0f, 1f)
                    val inv = 1f - departT
                    val eased = 1f - inv * inv * inv
                    val snapScale = if (focalDirection > 0f) {
                        1.0f + (0.20f * focalJumpStrength) * eased
                    } else {
                        1.0f - (0.09f * focalJumpStrength) * eased
                    }
                    val veil = (0.36f * eased).coerceIn(0f, 0.36f)
                    if (focalNewLensReady && gotNewFrame) {
                        focalFramesAfterReady++
                    }
                    // Wait for 2 fresh frames from new physical sensor so AE/AWB is clean before cross-dissolve!
                    if ((focalNewLensReady && focalFramesAfterReady >= 2 && elapsed >= 65L) || elapsed >= 340L) {
                        focalPhase = 2
                        focalPhaseStartMs = now
                        focalCrossfadeStartScale = snapScale
                        focalCrossfadeStartVeil = veil.coerceAtLeast(0.24f)
                    }
                    needMoreFrames = true
                    result = BridgeRenderState(
                        liveCropZoom = 1.0f,
                        snapMix = if (bridgeSnapValid) 1.0f else 0.0f,
                        snapScale = snapScale,
                        satinVeil = veil
                    )
                }
                2 -> {
                    val elapsed = (now - focalPhaseStartMs).coerceAtLeast(0L)
                    val duration = 220f
                    val t = (elapsed / duration).coerceIn(0f, 1f)
                    val inv = 1f - t
                    val eased = 1f - inv * inv * inv
                    val rem = 1f - eased
                    val liveZoom = if (focalDirection < 0f) {
                        1.0f + (0.26f * focalJumpStrength) * rem
                    } else {
                        1.0f
                    }
                    val outSnapScale = if (focalDirection > 0f) {
                        focalCrossfadeStartScale + (0.12f * focalJumpStrength) * eased
                    } else {
                        (focalCrossfadeStartScale - 0.05f * eased).coerceAtLeast(0.82f)
                    }
                    val veil = (focalCrossfadeStartVeil * rem).coerceIn(0f, 0.44f)
                    if (t >= 1f) {
                        focalPhase = 0
                        needMoreFrames = false
                        result = BridgeRenderState()
                    } else {
                        needMoreFrames = true
                        result = BridgeRenderState(
                            liveCropZoom = liveZoom,
                            snapMix = if (bridgeSnapValid) rem else 0.0f,
                            snapScale = outSnapScale,
                            satinVeil = veil
                        )
                    }
                }
                else -> {
                    result = BridgeRenderState()
                }
            }
        }
        if (needMoreFrames) {
            requestRenderCallback()
        }
        return result
    }

    /**
     * Captures a single crisp upright ungraded camera frame from the OES camera texture via FBO
     * on the next GL draw (~6ms) — used so 12-bit RAW DNG photos ALWAYS have a clean upright
     * original preview for "按住对比原图"!
     */
    fun captureUngradedRawSnapshot(callback: (Bitmap?) -> Unit) {
        synchronized(snapshotLock) {
            pendingRawSnapshotCb = callback
        }
        requestRenderCallback()
    }

    /**
     * Starts hardware-accelerated GPU filtered MP4 recording (used for BOTH Video Mode & Live Photo Mode!).
     */
    fun startGpuRecording(
        outputFile: File,
        targetAspectRatio: Float,
        cropFactor: Float = 1.0f,
        maxEdge: Int = 1920,
        bitrate: Int = 12_000_000,
        fps: Int = 30,
        enableAudio: Boolean = false
    ): Boolean {
        val ratio = targetAspectRatio.coerceIn(0.45f, 2.8f)
        val rawW: Int
        val rawH: Int
        if (ratio >= 1f) {
            rawW = maxEdge
            rawH = (maxEdge / ratio).roundToInt()
        } else {
            rawH = maxEdge
            rawW = (maxEdge * ratio).roundToInt()
        }
        val recW = ((rawW / 16).coerceAtLeast(16)) * 16
        val recH = ((rawH / 16).coerceAtLeast(16)) * 16

        val rec = FilmVideoRecorder(
            outputFile = outputFile,
            requestedWidth = recW,
            requestedHeight = recH,
            requestedBitrate = bitrate,
            requestedFps = fps,
            enableAudio = enableAudio
        )
        if (!rec.start()) return false
        synchronized(recordLock) {
            activeRecorder = rec
            pendingStopCallback = null
            recordingCropFactor = cropFactor.coerceIn(1.0f, 3.6f)
        }
        requestRenderCallback()
        return true
    }

    fun stopGpuRecording(onFinished: (File?, Long) -> Unit) {
        synchronized(recordLock) {
            if (activeRecorder == null) {
                onFinished(null, 0L)
                return
            }
            pendingStopCallback = onFinished
        }
        requestRenderCallback()
    }

    fun isRecordingActive(): Boolean = synchronized(recordLock) { activeRecorder != null && pendingStopCallback == null }

    fun currentRecordingDurationMs(): Long = synchronized(recordLock) { activeRecorder?.elapsedDurationMs() ?: 0L }

    override fun onSurfaceCreated(gl: GL10?, config: KhronosEglConfig?) {
        GLES30.glClearColor(0.0f, 0.0f, 0.0f, 1f)
        cacheCurrentEglConfig()

        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uRotMatrixLoc = GLES30.glGetUniformLocation(program, "uRotMatrix")
        uTexMatrixLoc = GLES30.glGetUniformLocation(program, "uTexMatrix")
        uScaleLoc = GLES30.glGetUniformLocation(program, "uScale")
        uCameraTexLoc = GLES30.glGetUniformLocation(program, "uCameraTex")
        uGhostTexLoc = GLES30.glGetUniformLocation(program, "uGhostTex")
        uLutALoc = GLES30.glGetUniformLocation(program, "uLutA")
        uLutBLoc = GLES30.glGetUniformLocation(program, "uLutB")
        uLutMixLoc = GLES30.glGetUniformLocation(program, "uLutMix")
        uStrengthLoc = GLES30.glGetUniformLocation(program, "uStrength")
        uGrainLoc = GLES30.glGetUniformLocation(program, "uGrain")
        uHalationLoc = GLES30.glGetUniformLocation(program, "uHalation")
        uSmartDrLoc = GLES30.glGetUniformLocation(program, "uSmartDr")
        uTimeLoc = GLES30.glGetUniformLocation(program, "uTime")
        uWbGainsLoc = GLES30.glGetUniformLocation(program, "uWbGains")
        uBloomAmountLoc = GLES30.glGetUniformLocation(program, "uBloomAmount")
        uBloomTintLoc = GLES30.glGetUniformLocation(program, "uBloomTint")
        uClarityLoc = GLES30.glGetUniformLocation(program, "uClarity")
        uGhostActiveLoc = GLES30.glGetUniformLocation(program, "uGhostActive")
        uGhostModeLoc = GLES30.glGetUniformLocation(program, "uGhostMode")
        uGhostBalanceLoc = GLES30.glGetUniformLocation(program, "uGhostBalance")
        uGhostFlipXLoc = GLES30.glGetUniformLocation(program, "uGhostFlipX")
        uGhostUvScaleLoc = GLES30.glGetUniformLocation(program, "uGhostUvScale")
        uCropZoomLoc = GLES30.glGetUniformLocation(program, "uCropZoom")
        uSnapshotTexLoc = GLES30.glGetUniformLocation(program, "uSnapshotTex")
        uBridgeMixLoc = GLES30.glGetUniformLocation(program, "uBridgeMix")
        uBridgeSnapScaleLoc = GLES30.glGetUniformLocation(program, "uBridgeSnapScale")
        uBridgeVeilLoc = GLES30.glGetUniformLocation(program, "uBridgeVeil")
        uSplitPixelXLoc = GLES30.glGetUniformLocation(program, "uSplitPixelX")

        val tex = IntArray(4)
        GLES30.glGenTextures(4, tex, 0)
        cameraTexId = tex[0]
        lutTexA = tex[1]
        lutTexB = tex[2]
        ghostTexId = tex[3]

        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ghostTexId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        ghostTextureLoaded = false

        val identity = buildIdentityLut()
        init3dLutTexture(lutTexA, identity)
        init3dLutTexture(lutTexB, identity)
        currentLutBytes = identity

        initHighlightMeterFbo()

        val st = SurfaceTexture(cameraTexId).apply {
            setOnFrameAvailableListener {
                frameAvailable.set(true)
                requestRenderCallback()
            }
        }
        surfaceTexture = st
        onSurfaceTextureReady(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewWidth, viewHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val st = surfaceTexture ?: return
        var gotNewFrame = false
        if (frameAvailable.compareAndSet(true, false)) {
            try {
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
                gotNewFrame = true
            } catch (t: Throwable) {
                Log.w(TAG, "updateTexImage failed: ${t.message}")
            }
        }

        // Compute upright display rotation matrix
        val rotDeg = when (displayRotationSurface) {
            Surface.ROTATION_90 -> 90f
            Surface.ROTATION_180 -> 180f
            Surface.ROTATION_270 -> 270f
            else -> 0f
        }
        Matrix.setIdentityM(rotMatrix, 0)
        if (rotDeg != 0f) {
            Matrix.rotateM(rotMatrix, 0, rotDeg, 0f, 0f, 1f)
        }

        val isLandscape = displayRotationSurface == Surface.ROTATION_90 || displayRotationSurface == Surface.ROTATION_270
        val camDisplayW = if (isLandscape) maxOf(camWidth, camHeight).toFloat() else minOf(camWidth, camHeight).toFloat()
        val camDisplayH = if (isLandscape) minOf(camWidth, camHeight).toFloat() else maxOf(camWidth, camHeight).toFloat()
        val camRatio = camDisplayW / camDisplayH.coerceAtLeast(1f)

        // Handle pending ungraded raw snapshot (for 12-bit RAW DNG before/after compare!)
        val snapCb = synchronized(snapshotLock) {
            val c = pendingRawSnapshotCb
            pendingRawSnapshotCb = null
            c
        }
        if (snapCb != null) {
            val bmp = renderUngradedSnapshotFbo(camDisplayW.roundToInt(), camDisplayH.roundToInt())
            snapCb(bmp)
        }

        val needMeter = highlightMeterEnabled && onHighlightMeterSample != null
        val needHist = histogramEnabled && onHistogramSample != null
        if (gotNewFrame && (needMeter || needHist) && meterFboId != 0) {
            val now = SystemClock.uptimeMillis()
            val interval = if (needHist) 160L else METER_INTERVAL_MS
            if (now - lastMeterSampleMs >= interval) {
                lastMeterSampleMs = now
                sampleRawCameraHighlights(emitMeter = needMeter, emitHist = needHist)
            }
        }

        val incoming = pendingLutBytes
        if (incoming != null) {
            pendingLutBytes = null
            currentLutBytes?.let { prev -> upload3dLutTexture(lutTexA, prev) }
            upload3dLutTexture(lutTexB, incoming)
            currentLutBytes = incoming
            lutCrossfadeStartMs = SystemClock.uptimeMillis()
        }

        val elapsed = (SystemClock.uptimeMillis() - lutCrossfadeStartMs).coerceAtLeast(0L)
        val mixFactor = (elapsed / 200f).coerceIn(0f, 1f)
        if (mixFactor < 1f) {
            requestRenderCallback()
        }

        // Upload or clear live Double-Exposure Ghost Texture on GL thread
        var uploadGhost: Bitmap? = null
        var clearGhost = false
        synchronized(ghostLock) {
            if (ghostClearPending) {
                clearGhost = true
                ghostClearPending = false
            }
            if (pendingGhostBitmap != null) {
                uploadGhost = pendingGhostBitmap
                pendingGhostBitmap = null
            }
        }
        if (clearGhost) ghostTextureLoaded = false
        if (uploadGhost != null) {
            try {
                if (!uploadGhost!!.isRecycled) {
                    ghostImgWidth = uploadGhost!!.width.coerceAtLeast(1)
                    ghostImgHeight = uploadGhost!!.height.coerceAtLeast(1)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ghostTexId)
                    GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, uploadGhost, 0)
                    ghostTextureLoaded = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Ghost texture upload failed: ${t.message}")
            } finally {
                runCatching { if (!uploadGhost!!.isRecycled) uploadGhost!!.recycle() }
            }
        }

        // 1) Draw live display viewfinder pass (with dual-texture GPU snapshot crossfade + satin veil)
        val bridge = computeFocalBridgeState(gotNewFrame, camDisplayW.roundToInt(), camDisplayH.roundToInt())
        GLES30.glViewport(0, 0, viewWidth, viewHeight)
        drawFilmPass(
            targetW = viewWidth,
            targetH = viewHeight,
            camRatio = camRatio,
            mixFactor = mixFactor,
            cropZoom = bridge.liveCropZoom,
            bridgeMix = bridge.snapMix,
            bridgeSnapScale = bridge.snapScale,
            bridgeVeil = bridge.satinVeil,
            allowSplitCompare = true
        )

        // 2) Hardware GPU Video / Live Photo pass onto MediaCodec input EGLSurface!
        processGpuRecordingStep(camRatio, mixFactor, gotNewFrame)
    }

    private fun drawFilmPass(
        targetW: Int,
        targetH: Int,
        camRatio: Float,
        mixFactor: Float,
        cropZoom: Float,
        bridgeMix: Float = 0.0f,
        bridgeSnapScale: Float = 1.0f,
        bridgeVeil: Float = 0.0f,
        allowSplitCompare: Boolean = false
    ) {
        val viewRatio = targetW.toFloat() / targetH.toFloat().coerceAtLeast(1f)
        val baseScaleX: Float
        val baseScaleY: Float
        if (camRatio > viewRatio) {
            baseScaleX = camRatio / viewRatio
            baseScaleY = 1f
        } else {
            baseScaleX = 1f
            baseScaleY = viewRatio / camRatio
        }
        val scaleX = baseScaleX * cropZoom
        val scaleY = baseScaleY * cropZoom

        val ghostRatio = ghostImgWidth.toFloat() / ghostImgHeight.toFloat().coerceAtLeast(1f)
        val ghostScaleX = if (ghostRatio > camRatio) camRatio / ghostRatio else 1f
        val ghostScaleY = if (ghostRatio < camRatio) ghostRatio / camRatio else 1f
        val wb = OpenDrtCameraEngine.computeKelvinGains(warmth, tint)

        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(uRotMatrixLoc, 1, false, rotMatrix, 0)
        GLES30.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
        GLES30.glUniform2f(uScaleLoc, scaleX, scaleY)
        GLES30.glUniform1f(uLutMixLoc, mixFactor)
        GLES30.glUniform1f(uStrengthLoc, filmStrength)
        GLES30.glUniform1f(uGrainLoc, grainAmount)
        GLES30.glUniform1f(uHalationLoc, halationAmount)
        GLES30.glUniform1f(uSmartDrLoc, smartDrAmount)
        GLES30.glUniform1f(uTimeLoc, (SystemClock.uptimeMillis() % 10000L) / 1000f)
        GLES30.glUniform3f(uWbGainsLoc, wb[0], wb[1], wb[2])
        GLES30.glUniform1f(uBloomAmountLoc, bloomAmount)
        GLES30.glUniform3f(uBloomTintLoc, bloomTintR, bloomTintG, bloomTintB)
        GLES30.glUniform1f(uClarityLoc, clarityAmount)
        GLES30.glUniform1f(uGhostActiveLoc, if (ghostTextureLoaded) 1f else 0f)
        GLES30.glUniform1i(uGhostModeLoc, doubleExposureModeIndex)
        GLES30.glUniform1f(uGhostBalanceLoc, doubleExposureBalance)
        GLES30.glUniform1f(uGhostFlipXLoc, if (doubleExposureFlipX) 1f else 0f)
        GLES30.glUniform2f(uGhostUvScaleLoc, ghostScaleX, ghostScaleY)
        GLES30.glUniform1f(uCropZoomLoc, cropZoom)
        GLES30.glUniform1f(uBridgeMixLoc, bridgeMix)
        GLES30.glUniform1f(uBridgeSnapScaleLoc, bridgeSnapScale)
        GLES30.glUniform1f(uBridgeVeilLoc, bridgeVeil)
        val splitPx = if (allowSplitCompare && splitCompareEnabled) {
            (splitCompareStageX * targetW.toFloat()).coerceIn(1f, (targetW - 1).coerceAtLeast(1).toFloat())
        } else -1.0f
        GLES30.glUniform1f(uSplitPixelXLoc, splitPx)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES30.glUniform1i(uCameraTexLoc, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexA)
        GLES30.glUniform1i(uLutALoc, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexB)
        GLES30.glUniform1i(uLutBLoc, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ghostTexId)
        GLES30.glUniform1i(uGhostTexLoc, 3)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (bridgeSnapValid) bridgeSnapTexId else ghostTexId)
        GLES30.glUniform1i(uSnapshotTexLoc, 4)

        quadBuffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)

        quadBuffer.position(2)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun processGpuRecordingStep(camRatio: Float, mixFactor: Float, gotNewFrame: Boolean) {
        val recorder: FilmVideoRecorder?
        val stopCb: ((File?, Long) -> Unit)?
        val crop: Float
        synchronized(recordLock) {
            recorder = activeRecorder
            stopCb = pendingStopCallback
            crop = recordingCropFactor
        }
        if (recorder == null) return

        if (stopCb != null) {
            destroyRecordEglSurface()
            val dur = recorder.finishAndRelease()
            val outFile = if (dur > 0L) recorder.outputFile else null
            synchronized(recordLock) {
                activeRecorder = null
                pendingStopCallback = null
            }
            stopCb(outFile, dur)
            return
        }

        if (!gotNewFrame) return
        val surf = recorder.inputSurface ?: return
        val cfg = eglConfig
        if (eglDisplay == EGL14.EGL_NO_DISPLAY || eglContext == EGL14.EGL_NO_CONTEXT || cfg == null) {
            return
        }

        if (recordEglSurface == EGL14.EGL_NO_SURFACE) {
            val attribs = intArrayOf(EGL14.EGL_NONE)
            recordEglSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, surf, attribs, 0)
            if (recordEglSurface == EGL14.EGL_NO_SURFACE) {
                AppLogger.e(TAG, "eglCreateWindowSurface failed err=0x${Integer.toHexString(EGL14.eglGetError())}")
                val dur = recorder.finishAndRelease()
                synchronized(recordLock) {
                    activeRecorder = null
                }
                return
            }
        }

        val prevDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val prevRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        try {
            if (EGL14.eglMakeCurrent(eglDisplay, recordEglSurface, recordEglSurface, eglContext)) {
                GLES30.glViewport(0, 0, recorder.width, recorder.height)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                drawFilmPass(
                    targetW = recorder.width,
                    targetH = recorder.height,
                    camRatio = camRatio,
                    mixFactor = mixFactor,
                    cropZoom = crop
                )
                EGLExt.eglPresentationTimeANDROID(eglDisplay, recordEglSurface, recorder.nextPresentationTimeNs())
                EGL14.eglSwapBuffers(eglDisplay, recordEglSurface)
                recorder.drainVideo(endOfStream = false)
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "GPU recording frame draw error: ${t.message}")
        } finally {
            EGL14.eglMakeCurrent(eglDisplay, prevDraw, prevRead, eglContext)
            GLES30.glViewport(0, 0, viewWidth, viewHeight)
        }
    }

    private fun destroyRecordEglSurface() {
        if (recordEglSurface != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) {
            runCatching { EGL14.eglDestroySurface(eglDisplay, recordEglSurface) }
            recordEglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    private fun cacheCurrentEglConfig() {
        runCatching {
            eglDisplay = EGL14.eglGetCurrentDisplay()
            eglContext = EGL14.eglGetCurrentContext()
            if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
                val cfgId = IntArray(1)
                if (EGL14.eglQueryContext(eglDisplay, eglContext, EGL14.EGL_CONFIG_ID, cfgId, 0)) {
                    val attribs = intArrayOf(EGL14.EGL_CONFIG_ID, cfgId[0], EGL14.EGL_NONE)
                    val configs = arrayOfNulls<EGLConfig>(1)
                    val num = IntArray(1)
                    if (EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, num, 0) && num[0] > 0) {
                        eglConfig = configs[0]
                    }
                }
            }
        }
    }

    private fun renderUngradedSnapshotFbo(srcDisplayW: Int, srcDisplayH: Int): Bitmap? {
        if (meterProgram == 0) return null
        val longEdge = maxOf(srcDisplayW, srcDisplayH).coerceAtLeast(1)
        val scale = (1080f / longEdge.toFloat()).coerceAtMost(1f)
        val snapW = (srcDisplayW * scale).roundToInt().coerceIn(240, 1080)
        val snapH = (srcDisplayH * scale).roundToInt().coerceIn(240, 1080)

        val texIds = IntArray(1)
        val fboIds = IntArray(1)
        return try {
            GLES30.glGenTextures(1, texIds, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texIds[0])
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
                snapW, snapH, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)

            GLES30.glGenFramebuffers(1, fboIds, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboIds[0])
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D, texIds[0], 0
            )
            if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                return null
            }

            GLES30.glViewport(0, 0, snapW, snapH)
            GLES30.glUseProgram(meterProgram)
            // Flip Y when reading back from OpenGL FBO so row 0 is top of Android Bitmap!
            val flipRot = FloatArray(16)
            Matrix.setIdentityM(flipRot, 0)
            Matrix.scaleM(flipRot, 0, 1f, -1f, 1f)
            Matrix.multiplyMM(flipRot, 0, flipRot, 0, rotMatrix, 0)
            GLES30.glUniformMatrix4fv(meterRotMatrixLoc, 1, false, flipRot, 0)
            GLES30.glUniformMatrix4fv(meterTexMatrixLoc, 1, false, texMatrix, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
            GLES30.glUniform1i(meterCameraTexLoc, 0)

            quadBuffer.position(0)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
            quadBuffer.position(2)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glDisableVertexAttribArray(1)

            val buf = ByteBuffer.allocateDirect(snapW * snapH * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, snapW, snapH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            buf.rewind()
            val bmp = Bitmap.createBitmap(snapW, snapH, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buf)
            bmp
        } catch (t: Throwable) {
            Log.w(TAG, "renderUngradedSnapshotFbo failed: ${t.message}")
            null
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewWidth, viewHeight)
            if (fboIds[0] != 0) GLES30.glDeleteFramebuffers(1, fboIds, 0)
            if (texIds[0] != 0) GLES30.glDeleteTextures(1, texIds, 0)
        }
    }

    private fun initHighlightMeterFbo() {
        runCatching {
            meterProgram = createProgram(METER_VERTEX_SHADER, METER_FRAGMENT_SHADER)
            meterRotMatrixLoc = GLES30.glGetUniformLocation(meterProgram, "uRotMatrix")
            meterTexMatrixLoc = GLES30.glGetUniformLocation(meterProgram, "uTexMatrix")
            meterCameraTexLoc = GLES30.glGetUniformLocation(meterProgram, "uCameraTex")

            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            meterTexId = ids[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, meterTexId)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
                METER_SIZE, METER_SIZE, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)

            val fbos = IntArray(1)
            GLES30.glGenFramebuffers(1, fbos, 0)
            meterFboId = fbos[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, meterFboId)
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D, meterTexId, 0
            )
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                meterFboId = 0
            }
        }.onFailure {
            meterFboId = 0
        }
    }

    private fun sampleRawCameraHighlights(emitMeter: Boolean, emitHist: Boolean) {
        runCatching {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, meterFboId)
            GLES30.glViewport(0, 0, METER_SIZE, METER_SIZE)
            GLES30.glUseProgram(meterProgram)
            GLES30.glUniformMatrix4fv(meterRotMatrixLoc, 1, false, identityMatrix, 0)
            GLES30.glUniformMatrix4fv(meterTexMatrixLoc, 1, false, texMatrix, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
            GLES30.glUniform1i(meterCameraTexLoc, 0)

            quadBuffer.position(0)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
            quadBuffer.position(2)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glDisableVertexAttribArray(1)

            meterReadBuf.clear()
            GLES30.glReadPixels(0, 0, METER_SIZE, METER_SIZE, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, meterReadBuf)

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewWidth, viewHeight)

            val total = METER_SIZE * METER_SIZE
            var clipped = 0
            var bright = 0
            var darkClip = 0
            var lumaSum = 0f
            val bins = 32
            val lBins = if (emitHist) IntArray(bins) else null
            val rBins = if (emitHist) IntArray(bins) else null
            val gBins = if (emitHist) IntArray(bins) else null
            val bBins = if (emitHist) IntArray(bins) else null

            meterReadBuf.position(0)
            for (i in 0 until total) {
                val r = meterReadBuf.get().toInt() and 0xFF
                val g = meterReadBuf.get().toInt() and 0xFF
                val b = meterReadBuf.get().toInt() and 0xFF
                meterReadBuf.get()
                val mx = maxOf(r, maxOf(g, b))
                if (mx >= 242) clipped++
                if (mx >= 220) bright++
                if (mx <= 12) darkClip++
                val luma255 = (0.299f * r + 0.587f * g + 0.114f * b)
                lumaSum += luma255
                if (emitHist) {
                    lBins!![(luma255.toInt() shr 3).coerceIn(0, bins - 1)]++
                    rBins!![(r shr 3).coerceIn(0, bins - 1)]++
                    gBins!![(g shr 3).coerceIn(0, bins - 1)]++
                    bBins!![(b shr 3).coerceIn(0, bins - 1)]++
                }
            }
            if (emitMeter) {
                onHighlightMeterSample?.invoke(
                    clipped.toFloat() / total.toFloat(),
                    bright.toFloat() / total.toFloat(),
                    lumaSum / (total.toFloat() * 255f)
                )
            }
            if (emitHist && lBins != null && rBins != null && gBins != null && bBins != null) {
                var peak = 1
                for (k in 0 until bins) {
                    if (lBins[k] > peak) peak = lBins[k]
                    if (rBins[k] > peak) peak = rBins[k]
                    if (gBins[k] > peak) peak = gBins[k]
                    if (bBins[k] > peak) peak = bBins[k]
                }
                val invPeak = 1f / peak.toFloat()
                val lNorm = FloatArray(bins) { (lBins[it] * invPeak).coerceIn(0f, 1f) }
                val rNorm = FloatArray(bins) { (rBins[it] * invPeak).coerceIn(0f, 1f) }
                val gNorm = FloatArray(bins) { (gBins[it] * invPeak).coerceIn(0f, 1f) }
                val bNorm = FloatArray(bins) { (bBins[it] * invPeak).coerceIn(0f, 1f) }
                onHistogramSample?.invoke(
                    LiveHistogramData(
                        luma = lNorm,
                        red = rNorm,
                        green = gNorm,
                        blue = bNorm,
                        shadowClip = darkClip.toFloat() / total.toFloat() > 0.10f,
                        highlightClip = clipped.toFloat() / total.toFloat() > 0.05f
                    )
                )
            }
        }.onFailure {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewWidth, viewHeight)
        }
    }

    private fun init3dLutTexture(texId: Int, data: ByteArray) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        upload3dLutTexture(texId, data)
    }

    private fun upload3dLutTexture(texId: Int, data: ByteArray) {
        lutUploadBuffer.clear()
        lutUploadBuffer.put(data)
        lutUploadBuffer.flip()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texId)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8,
            LUT_SIZE, LUT_SIZE, LUT_SIZE, 0,
            GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, lutUploadBuffer
        )
    }

    private fun createProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSource)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSource)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        return shader
    }

    private fun buildIdentityLut(): ByteArray {
        val out = ByteArray(LutBaker.LUT_BYTES)
        var pos = 0
        for (b in 0 until LUT_SIZE) {
            val bv = ((b / 16f) * 255f).toInt().toByte()
            for (g in 0 until LUT_SIZE) {
                val gv = ((g / 16f) * 255f).toInt().toByte()
                for (r in 0 until LUT_SIZE) {
                    val rv = ((r / 16f) * 255f).toInt().toByte()
                    out[pos++] = rv
                    out[pos++] = gv
                    out[pos++] = bv
                }
            }
        }
        return out
    }
}
