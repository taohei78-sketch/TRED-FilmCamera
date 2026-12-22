// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.gallery

import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import app.spektracam.engine.CropAspectPreset
import app.spektracam.engine.PhotoEditParams
import app.spektracam.engine.PhotoEditorEngine
import app.spektracam.gl.PhotoEditorGlRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class EditorTab(val label: String) {
    CROP("Crop"),
    LIGHT("Light"),
    COLOR("Color"),
    HSL("HSL"),
    CURVE("Curves"),
    LOCAL("Local"),
    TEXTURE("Texture")
}

private enum class CurveChannel(val label: String, val color: Color) {
    RGB("RGB", Color(0xFFF2F2F4)),
    R("Red", Color(0xFFE05A5A)),
    G("Green", Color(0xFF5FC67A)),
    B("Blue", Color(0xFF5E9BFF))
}

private val HslDotColors = listOf(
    Color(0xFFE04B4B), // red
    Color(0xFFE88A38), // orange
    Color(0xFFE2C744), // yellow
    Color(0xFF52B86A), // green
    Color(0xFF3FB8C4), // cyan
    Color(0xFF4C86E8), // blue
    Color(0xFF8B62E6), // purple
    Color(0xFFD958A8)  // magenta
)

private enum class LightTool(val label: String) {
    EXPOSURE("Exposure"),
    BRILLIANCE("Light"),
    BRIGHTNESS("Brightness"),
    CONTRAST("Contrast"),
    HIGHLIGHTS("Highlights"),
    SHADOWS("Shadows"),
    WHITES("Whites"),
    BLACKS("Blacks")
}

private enum class ColorTool(val label: String) {
    WARMTH("White Balance"),
    TINT("Tone"),
    VIBRANCE("Vibrance"),
    SATURATION("Saturation"),
    COLOR_DEPTH("Color Depth"),
    BW("B&W")
}

private enum class LocalLightTool(val label: String) {
    EDGE("Edge Light"),
    CENTER("Center Brightness"),
    RADIUS("Center Range"),
    TOP("Top Light"),
    BOTTOM("Bottom Light"),
    LEFT("Left Light"),
    RIGHT("Right Light")
}

private enum class TextureTool(val label: String) {
    TEXTURE("Texture Detail"),
    SHARPNESS("Clarity & Sharpen"),
    FADE("Fade"),
    GLOW("Soft Glow"),
    GRAIN("Grain")
}

private enum class CropDragHandle {
    NONE, TL, TR, BL, BR, LEFT, RIGHT, TOP, BOTTOM, MOVE
}

/**
 * Full-Featured Pro Photo Editor (v2.3.0):
 * Minimalist darkroom monochrome aesthetic (Lightroom / VSCO / Apple Photos inspired).
 * - Interactive Draggable Crop & Geometry (ratios, free, rotate ±90°, H/V flip, straighten)
 * - Light (exposure / light / brightness / contrast / highlights / shadows / whites / blacks)
 * - Color (temperature / tint / vibrance / saturation / color depth / B&W)
 * - 8-Hue Selective HSL (hue / saturation / luminance)
 * - Interactive 5-Point RGB/R/G/B Tone Curve
 * - Spatial / Local Light Field (edge light / center brightness / range / top / bottom / left / right)
 * - Texture & Atmosphere (texture detail / clarity / fade / soft glow / grain)
 */
@Composable
fun PhotoEditorScreen(
    sourceFile: File,
    onCancel: () -> Unit,
    onSaved: (File) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var basePreview by remember(sourceFile.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var params by remember(sourceFile.absolutePath) { mutableStateOf(PhotoEditParams()) }

    var activeTab by remember { mutableStateOf(EditorTab.LIGHT) }
    var activeLightTool by remember { mutableStateOf(LightTool.EXPOSURE) }
    var activeColorTool by remember { mutableStateOf(ColorTool.WARMTH) }
    var activeLocalTool by remember { mutableStateOf(LocalLightTool.EDGE) }
    var activeTextureTool by remember { mutableStateOf(TextureTool.TEXTURE) }
    var activeHslIdx by remember { mutableIntStateOf(0) }
    var activeCurveChannel by remember { mutableStateOf(CurveChannel.RGB) }
    var activeAspect by remember { mutableStateOf(CropAspectPreset.FREE) }

    var comparingOriginal by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    // Hardware OpenGL ES 3.0 Real-Time Renderer (<1ms per frame = locked 60-120fps on every slider move!)
    val glRenderer = remember(sourceFile.absolutePath) { PhotoEditorGlRenderer() }
    var glViewRef by remember(sourceFile.absolutePath) { mutableStateOf<GLSurfaceView?>(null) }

    // Decode working GPU texture once (~1440px crisp upright preview)
    LaunchedEffect(sourceFile.absolutePath) {
        val loaded = withContext(Dispatchers.IO) {
            PhotoEditorEngine.decodeScaledUpright(sourceFile, maxEdge = 1440)
        }
        basePreview = loaded
        if (loaded != null) {
            glRenderer.setSourceBitmap(loaded)
            glViewRef?.requestRender()
        }
    }

    val applyCropInPreview = activeTab != EditorTab.CROP

    // Push state straight to GPU RenderThread IMMEDIATELY on every composition — ZERO delay, ZERO cancellation!
    SideEffect {
        glRenderer.updateState(params, applyCrop = applyCropInPreview, showOriginal = comparingOriginal)
        glViewRef?.requestRender()
    }

    DisposableEffect(sourceFile.absolutePath) {
        onDispose {
            basePreview?.let { if (!it.isRecycled) runCatching { it.recycle() } }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1) Minimalist Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
                .background(Color.Black)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Cancel",
                color = Color(0xFFB5B5BE),
                fontSize = 14.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !isSaving) { onCancel() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (params.hasAnyEdits()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF161619))
                            .border(0.5.dp, Color(0xFF28282E), RoundedCornerShape(999.dp))
                            .clickable(enabled = !isSaving) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                params = PhotoEditParams()
                                activeAspect = CropAspectPreset.FREE
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset", tint = Color(0xFFCCCCCC), modifier = Modifier.size(13.dp))
                        Text("Reset", color = Color(0xFFCCCCCC), fontSize = 11.5.sp)
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (comparingOriginal) Color(0xFFF2F2F4) else Color(0xFF161619))
                            .border(0.5.dp, Color(0xFF28282E), RoundedCornerShape(999.dp))
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        comparingOriginal = true
                                        tryAwaitRelease()
                                        comparingOriginal = false
                                    }
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.Compare,
                            contentDescription = "Compare Original",
                            tint = if (comparingOriginal) Color.Black else Color(0xFFCCCCCC),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (comparingOriginal) "Original" else "Compare",
                            color = if (comparingOriginal) Color.Black else Color(0xFFCCCCCC),
                            fontSize = 11.5.sp,
                            fontWeight = if (comparingOriginal) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (params.hasAnyEdits() && !isSaving) Color(0xFFF2F2F4) else Color(0xFF1D1D22))
                    .clickable(enabled = !isSaving && params.hasAnyEdits()) {
                        isSaving = true
                        scope.launch {
                            val outDir = File(context.filesDir, "rolls").apply { mkdirs() }
                            val outFile = File(outDir, "EDIT_${System.currentTimeMillis()}.jpg")
                            val ok = withContext(Dispatchers.IO) {
                                PhotoEditorEngine.exportEditedToFile(sourceFile, outFile, params)
                            }
                            isSaving = false
                            if (ok) {
                                onSaved(outFile)
                            }
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.6.dp, color = Color.White)
                } else {
                    Text(
                        text = "Save",
                        color = if (params.hasAnyEdits()) Color.Black else Color(0xFF666670),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 2) Live 120fps GPU OpenGL ES 3.0 Preview Stage (+ interactive draggable Crop Box on CROP tab)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .zIndex(0f)
                .clipToBounds()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val srcBmp = basePreview
            if (srcBmp != null) {
                val rotOdd = ((params.rotation90Steps % 2) + 2) % 2 == 1
                val curRotW = if (rotOdd) srcBmp.height else srcBmp.width
                val curRotH = if (rotOdd) srcBmp.width else srcBmp.height

                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                    factory = { ctx ->
                        GLSurfaceView(ctx).apply {
                            setEGLContextClientVersion(3)
                            setZOrderMediaOverlay(true)
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                holder.addCallback(object : android.view.SurfaceHolder.Callback {
                                    private fun clearVote(s: android.view.Surface?) {
                                        if (s == null || !s.isValid) return
                                        runCatching {
                                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                                s.setFrameRate(0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, android.view.Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS)
                                            } else {
                                                s.setFrameRate(0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                                            }
                                        }
                                    }
                                    override fun surfaceCreated(h: android.view.SurfaceHolder) = clearVote(h.surface)
                                    override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, ht: Int) = clearVote(h.surface)
                                    override fun surfaceDestroyed(h: android.view.SurfaceHolder) = Unit
                                })
                            }
                            setRenderer(glRenderer)
                            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                            glViewRef = this
                            requestRender()
                        }
                    }
                )

                if (activeTab == EditorTab.CROP && !comparingOriginal) {
                    InteractiveCropOverlay(
                        imageW = curRotW,
                        imageH = curRotH,
                        params = params,
                        lockedAspect = when (activeAspect) {
                            CropAspectPreset.FREE -> null
                            CropAspectPreset.ORIGINAL -> curRotW.toFloat() / curRotH.toFloat().coerceAtLeast(1f)
                            else -> activeAspect.ratio
                        },
                        onCropChanged = { l, t, r, b ->
                            params = params.copy(cropLeft = l, cropTop = t, cropRight = r, cropBottom = b)
                        }
                    )
                }
            } else {
                CircularProgressIndicator(color = Color(0xFFF2F2F4), strokeWidth = 1.8.dp)
            }
        }

        // 3) Tool Parameter Deck (clean editorial surface #0C0C0E)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0C0C0E))
                .padding(top = 10.dp, bottom = 6.dp)
        ) {
            when (activeTab) {
                EditorTab.CROP -> CropControlPanel(
                    params = params,
                    previewBitmap = basePreview,
                    activeAspect = activeAspect,
                    onSelectAspect = { preset ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeAspect = preset
                        val bmp = basePreview
                        if (bmp != null) {
                            val rotOdd = ((params.rotation90Steps % 2) + 2) % 2 == 1
                            val rw = if (rotOdd) bmp.height else bmp.width
                            val rh = if (rotOdd) bmp.width else bmp.height
                            val targetRatio = when (preset) {
                                CropAspectPreset.FREE -> null
                                CropAspectPreset.ORIGINAL -> rw.toFloat() / rh.toFloat().coerceAtLeast(1f)
                                else -> preset.ratio
                            }
                            if (targetRatio != null) {
                                val rect = PhotoEditorEngine.centeredCropForAspect(rw, rh, targetRatio)
                                params = params.copy(
                                    cropLeft = rect.left,
                                    cropTop = rect.top,
                                    cropRight = rect.right,
                                    cropBottom = rect.bottom
                                )
                            }
                        }
                    },
                    onRotateLeft = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        params = params.copy(
                            rotation90Steps = (params.rotation90Steps + 3) % 4,
                            cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f
                        )
                    },
                    onRotateRight = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        params = params.copy(
                            rotation90Steps = (params.rotation90Steps + 1) % 4,
                            cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f
                        )
                    },
                    onFlipH = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        params = params.copy(flipHorizontal = !params.flipHorizontal)
                    },
                    onFlipV = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        params = params.copy(flipVertical = !params.flipVertical)
                    },
                    onStraighten = { deg ->
                        params = params.copy(straightenDeg = deg)
                    },
                    onResetCrop = {
                        activeAspect = CropAspectPreset.FREE
                        params = params.copy(
                            cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f,
                            rotation90Steps = 0, straightenDeg = 0f,
                            flipHorizontal = false, flipVertical = false
                        )
                    }
                )

                EditorTab.LIGHT -> {
                    val value = when (activeLightTool) {
                        LightTool.EXPOSURE -> params.exposure
                        LightTool.BRILLIANCE -> params.brilliance
                        LightTool.BRIGHTNESS -> params.brightness
                        LightTool.CONTRAST -> params.contrast
                        LightTool.HIGHLIGHTS -> params.highlights
                        LightTool.SHADOWS -> params.shadows
                        LightTool.WHITES -> params.whites
                        LightTool.BLACKS -> params.blacks
                    }
                    val range = if (activeLightTool == LightTool.EXPOSURE) -2f..2f else -1f..1f
                    EditorSliderBlock(
                        label = activeLightTool.label,
                        valueText = if (activeLightTool == LightTool.EXPOSURE) "%+.2f EV".format(value) else "%+d".format((value * 100).roundToInt()),
                        value = value,
                        range = range,
                        onReset = {
                            params = updateLightTool(params, activeLightTool, 0f)
                        },
                        onChange = { v ->
                            params = updateLightTool(params, activeLightTool, v)
                        }
                    )
                    SubToolStrip(
                        items = LightTool.entries.map { it.label to (abs(getLightToolValue(params, it)) > 0.008f) },
                        selectedIndex = LightTool.entries.indexOf(activeLightTool),
                        onSelect = { idx -> activeLightTool = LightTool.entries[idx] }
                    )
                }

                EditorTab.COLOR -> {
                    val value = getColorToolValue(params, activeColorTool)
                    val range = if (activeColorTool == ColorTool.BW) 0f..1f else -1f..1f
                    EditorSliderBlock(
                        label = activeColorTool.label,
                        valueText = if (activeColorTool == ColorTool.BW) "${(value * 100).roundToInt()}%" else "%+d".format((value * 100).roundToInt()),
                        value = value,
                        range = range,
                        onReset = { params = updateColorTool(params, activeColorTool, 0f) },
                        onChange = { v -> params = updateColorTool(params, activeColorTool, v) }
                    )
                    SubToolStrip(
                        items = ColorTool.entries.map { it.label to (abs(getColorToolValue(params, it)) > 0.008f) },
                        selectedIndex = ColorTool.entries.indexOf(activeColorTool),
                        onSelect = { idx -> activeColorTool = ColorTool.entries[idx] }
                    )
                }

                EditorTab.HSL -> HslControlPanel(
                    params = params,
                    activeIndex = activeHslIdx,
                    onSelectColor = { activeHslIdx = it },
                    onUpdateHsl = { hVal, sVal, lVal ->
                        val nextH = params.hslHue.toMutableList().apply { this[activeHslIdx] = hVal }
                        val nextS = params.hslSat.toMutableList().apply { this[activeHslIdx] = sVal }
                        val nextL = params.hslLum.toMutableList().apply { this[activeHslIdx] = lVal }
                        params = params.copy(hslHue = nextH, hslSat = nextS, hslLum = nextL)
                    }
                )

                EditorTab.CURVE -> ToneCurveControlPanel(
                    params = params,
                    channel = activeCurveChannel,
                    onSelectChannel = { activeCurveChannel = it },
                    onUpdatePoints = { pts ->
                        params = when (activeCurveChannel) {
                            CurveChannel.RGB -> params.copy(curveRgb = pts)
                            CurveChannel.R -> params.copy(curveR = pts)
                            CurveChannel.G -> params.copy(curveG = pts)
                            CurveChannel.B -> params.copy(curveB = pts)
                        }
                    }
                )

                EditorTab.LOCAL -> {
                    val value = getLocalToolValue(params, activeLocalTool)
                    val isRadius = activeLocalTool == LocalLightTool.RADIUS
                    val range = if (isRadius) 0.25f..0.95f else -1f..1f
                    val valueText = when {
                        isRadius -> "${(value * 100).roundToInt()}%"
                        activeLocalTool == LocalLightTool.EDGE -> when {
                            value > 0.02f -> "Lift +%d".format((value * 100).roundToInt())
                            value < -0.02f -> "Vignette %d".format((value * 100).roundToInt())
                            else -> "0"
                        }
                        else -> "%+d".format((value * 100).roundToInt())
                    }
                    EditorSliderBlock(
                        label = activeLocalTool.label,
                        valueText = valueText,
                        value = value,
                        range = range,
                        onReset = {
                            params = updateLocalTool(params, activeLocalTool, if (isRadius) 0.58f else 0f)
                        },
                        onChange = { v -> params = updateLocalTool(params, activeLocalTool, v) }
                    )
                    SubToolStrip(
                        items = LocalLightTool.entries.map {
                            val v = getLocalToolValue(params, it)
                            val active = if (it == LocalLightTool.RADIUS) abs(v - 0.58f) > 0.02f else abs(v) > 0.008f
                            it.label to active
                        },
                        selectedIndex = LocalLightTool.entries.indexOf(activeLocalTool),
                        onSelect = { idx -> activeLocalTool = LocalLightTool.entries[idx] }
                    )
                }

                EditorTab.TEXTURE -> {
                    val value = getTextureToolValue(params, activeTextureTool)
                    val range = if (activeTextureTool == TextureTool.TEXTURE) -1f..1f else 0f..1f
                    EditorSliderBlock(
                        label = activeTextureTool.label,
                        valueText = if (activeTextureTool == TextureTool.TEXTURE) "%+d".format((value * 100).roundToInt()) else "${(value * 100).roundToInt()}",
                        value = value,
                        range = range,
                        onReset = { params = updateTextureTool(params, activeTextureTool, 0f) },
                        onChange = { v -> params = updateTextureTool(params, activeTextureTool, v) }
                    )
                    SubToolStrip(
                        items = TextureTool.entries.map { it.label to (abs(getTextureToolValue(params, it)) > 0.008f) },
                        selectedIndex = TextureTool.entries.indexOf(activeTextureTool),
                        onSelect = { idx -> activeTextureTool = TextureTool.entries[idx] }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // 4) Bottom 7-Tab Editorial Navigation Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) Color(0xFF1E1E24) else Color.Transparent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeTab = tab
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) Color(0xFFF5F5F7) else Color(0xFF84848E),
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .size(width = if (selected) 14.dp else 0.dp, height = 1.6.dp)
                                .background(Color(0xFFF2F2F4))
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Draggable Crop Box Overlay aligned pixel-for-pixel over the live GPU OpenGL ES 3.0 preview.
 */
@Composable
private fun InteractiveCropOverlay(
    imageW: Int,
    imageH: Int,
    params: PhotoEditParams,
    lockedAspect: Float?,
    onCropChanged: (Float, Float, Float, Float) -> Unit
) {
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 28.dp.toPx() }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val boxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val imgAspect = imageW.toFloat() / imageH.toFloat().coerceAtLeast(1f)
        val boxAspect = boxW / boxH

        val dispW: Float
        val dispH: Float
        if (imgAspect > boxAspect) {
            dispW = boxW
            dispH = boxW / imgAspect
        } else {
            dispH = boxH
            dispW = boxH * imgAspect
        }
        val offsetX = (boxW - dispW) * 0.5f
        val offsetY = (boxH - dispH) * 0.5f

        var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }
        var latestL by remember { mutableStateOf(params.cropLeft) }
        var latestT by remember { mutableStateOf(params.cropTop) }
        var latestR by remember { mutableStateOf(params.cropRight) }
        var latestB by remember { mutableStateOf(params.cropBottom) }
        latestL = params.cropLeft
        latestT = params.cropTop
        latestR = params.cropRight
        latestB = params.cropBottom

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(dispW, dispH, lockedAspect) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val cl = offsetX + latestL * dispW
                            val ct = offsetY + latestT * dispH
                            val cr = offsetX + latestR * dispW
                            val cb = offsetY + latestB * dispH
                            activeHandle = when {
                                hypot(pos.x - cl, pos.y - ct) < hitRadiusPx -> CropDragHandle.TL
                                hypot(pos.x - cr, pos.y - ct) < hitRadiusPx -> CropDragHandle.TR
                                hypot(pos.x - cl, pos.y - cb) < hitRadiusPx -> CropDragHandle.BL
                                hypot(pos.x - cr, pos.y - cb) < hitRadiusPx -> CropDragHandle.BR
                                abs(pos.x - cl) < hitRadiusPx && pos.y in ct..cb -> CropDragHandle.LEFT
                                abs(pos.x - cr) < hitRadiusPx && pos.y in ct..cb -> CropDragHandle.RIGHT
                                abs(pos.y - ct) < hitRadiusPx && pos.x in cl..cr -> CropDragHandle.TOP
                                abs(pos.y - cb) < hitRadiusPx && pos.x in cl..cr -> CropDragHandle.BOTTOM
                                pos.x in cl..cr && pos.y in ct..cb -> CropDragHandle.MOVE
                                else -> CropDragHandle.NONE
                            }
                        },
                        onDragEnd = { activeHandle = CropDragHandle.NONE },
                        onDragCancel = { activeHandle = CropDragHandle.NONE },
                        onDrag = { change, drag ->
                            if (activeHandle == CropDragHandle.NONE) return@detectDragGestures
                            change.consume()
                            val dx = drag.x / dispW
                            val dy = drag.y / dispH
                            val minSize = 0.14f

                            var l = latestL
                            var t = latestT
                            var r = latestR
                            var b = latestB

                            if (activeHandle == CropDragHandle.MOVE) {
                                val wFrac = r - l
                                val hFrac = b - t
                                l = (l + dx).coerceIn(0f, 1f - wFrac)
                                t = (t + dy).coerceIn(0f, 1f - hFrac)
                                r = l + wFrac
                                b = t + hFrac
                            } else {
                                when (activeHandle) {
                                    CropDragHandle.TL -> {
                                        l = (l + dx).coerceIn(0f, r - minSize)
                                        t = (t + dy).coerceIn(0f, b - minSize)
                                    }
                                    CropDragHandle.TR -> {
                                        r = (r + dx).coerceIn(l + minSize, 1f)
                                        t = (t + dy).coerceIn(0f, b - minSize)
                                    }
                                    CropDragHandle.BL -> {
                                        l = (l + dx).coerceIn(0f, r - minSize)
                                        b = (b + dy).coerceIn(t + minSize, 1f)
                                    }
                                    CropDragHandle.BR -> {
                                        r = (r + dx).coerceIn(l + minSize, 1f)
                                        b = (b + dy).coerceIn(t + minSize, 1f)
                                    }
                                    CropDragHandle.LEFT -> l = (l + dx).coerceIn(0f, r - minSize)
                                    CropDragHandle.RIGHT -> r = (r + dx).coerceIn(l + minSize, 1f)
                                    CropDragHandle.TOP -> t = (t + dy).coerceIn(0f, b - minSize)
                                    CropDragHandle.BOTTOM -> b = (b + dy).coerceIn(t + minSize, 1f)
                                    else -> Unit
                                }

                                // Enforce locked aspect ratio cleanly
                                if (lockedAspect != null) {
                                    val desiredNormRatio = lockedAspect / imgAspect
                                    val curW = (r - l).coerceAtLeast(minSize)
                                    val curH = (b - t).coerceAtLeast(minSize)
                                    if (activeHandle == CropDragHandle.TOP || activeHandle == CropDragHandle.BOTTOM) {
                                        val nextW = (curH * desiredNormRatio).coerceIn(minSize, 1f)
                                        val cx = (l + r) * 0.5f
                                        l = (cx - nextW * 0.5f).coerceIn(0f, 1f - nextW)
                                        r = l + nextW
                                    } else {
                                        val nextH = (curW / desiredNormRatio).coerceIn(minSize, 1f)
                                        if (activeHandle == CropDragHandle.TL || activeHandle == CropDragHandle.TR) {
                                            t = (b - nextH).coerceIn(0f, b - minSize)
                                            val clampedW = ((b - t) * desiredNormRatio).coerceIn(minSize, 1f)
                                            if (activeHandle == CropDragHandle.TL) l = (r - clampedW).coerceIn(0f, r - minSize)
                                            else r = (l + clampedW).coerceIn(l + minSize, 1f)
                                        } else {
                                            b = (t + nextH).coerceIn(t + minSize, 1f)
                                            val clampedW = ((b - t) * desiredNormRatio).coerceIn(minSize, 1f)
                                            if (activeHandle == CropDragHandle.BL) l = (r - clampedW).coerceIn(0f, r - minSize)
                                            else r = (l + clampedW).coerceIn(l + minSize, 1f)
                                        }
                                    }
                                }
                            }

                            latestL = l; latestT = t; latestR = r; latestB = b
                            onCropChanged(l, t, r, b)
                        }
                    )
                }
        ) {
            val cl = offsetX + params.cropLeft * dispW
            val ct = offsetY + params.cropTop * dispH
            val cr = offsetX + params.cropRight * dispW
            val cb = offsetY + params.cropBottom * dispH
            val cw = (cr - cl).coerceAtLeast(1f)
            val ch = (cb - ct).coerceAtLeast(1f)

            // Dimmed outer crop surround
            val dim = Color(0xAA000000)
            drawRect(dim, Offset(offsetX, offsetY), Size(dispW, (ct - offsetY).coerceAtLeast(0f)))
            drawRect(dim, Offset(offsetX, cb), Size(dispW, (offsetY + dispH - cb).coerceAtLeast(0f)))
            drawRect(dim, Offset(offsetX, ct), Size((cl - offsetX).coerceAtLeast(0f), ch))
            drawRect(dim, Offset(cr, ct), Size((offsetX + dispW - cr).coerceAtLeast(0f), ch))

            // Rule of thirds subtle grid
            val gridColor = Color.White.copy(alpha = 0.28f)
            for (i in 1..2) {
                val gx = cl + cw * (i / 3f)
                val gy = ct + ch * (i / 3f)
                drawLine(gridColor, Offset(gx, ct), Offset(gx, cb), strokeWidth = 0.8.dp.toPx())
                drawLine(gridColor, Offset(cl, gy), Offset(cr, gy), strokeWidth = 0.8.dp.toPx())
            }

            // Crisp outer frame
            drawRect(
                color = Color.White.copy(alpha = 0.92f),
                topLeft = Offset(cl, ct),
                size = Size(cw, ch),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Bold Leica-style corner L-brackets
            val arm = min(18.dp.toPx(), min(cw, ch) * 0.25f)
            val strokeW = 2.8.dp.toPx()
            val c = Color.White
            // TL
            drawLine(c, Offset(cl, ct), Offset(cl + arm, ct), strokeW, StrokeCap.Square)
            drawLine(c, Offset(cl, ct), Offset(cl, ct + arm), strokeW, StrokeCap.Square)
            // TR
            drawLine(c, Offset(cr, ct), Offset(cr - arm, ct), strokeW, StrokeCap.Square)
            drawLine(c, Offset(cr, ct), Offset(cr, ct + arm), strokeW, StrokeCap.Square)
            // BL
            drawLine(c, Offset(cl, cb), Offset(cl + arm, cb), strokeW, StrokeCap.Square)
            drawLine(c, Offset(cl, cb), Offset(cl, cb - arm), strokeW, StrokeCap.Square)
            // BR
            drawLine(c, Offset(cr, cb), Offset(cr - arm, cb), strokeW, StrokeCap.Square)
            drawLine(c, Offset(cr, cb), Offset(cr, cb - arm), strokeW, StrokeCap.Square)
        }
    }
}

@Composable
private fun CropControlPanel(
    params: PhotoEditParams,
    previewBitmap: Bitmap?,
    activeAspect: CropAspectPreset,
    onSelectAspect: (CropAspectPreset) -> Unit,
    onRotateLeft: () -> Unit,
    onRotateRight: () -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onStraighten: (Float) -> Unit,
    onResetCrop: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Straighten slider
        EditorSliderBlock(
            label = "Level",
            valueText = "%+.1f°".format(params.straightenDeg),
            value = params.straightenDeg,
            range = -15f..15f,
            onReset = { onStraighten(0f) },
            onChange = onStraighten
        )

        // Geometry quick buttons: Rotate L/R, Flip H/V, Reset Crop
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CropIconButton(Icons.AutoMirrored.Filled.RotateLeft, "Rotate Left", Modifier.weight(1f), onClick = onRotateLeft)
            CropIconButton(Icons.AutoMirrored.Filled.RotateRight, "Rotate Right", Modifier.weight(1f), onClick = onRotateRight)
            CropIconButton(Icons.Default.Flip, "Flip Horizontal", Modifier.weight(1f), active = params.flipHorizontal, onClick = onFlipH)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (params.flipVertical) Color(0xFFF2F2F4) else Color(0xFF17171B))
                    .clickable(onClick = onFlipV),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Flip Vertical",
                    color = if (params.flipVertical) Color.Black else Color(0xFFD0D0D8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF17171B))
                    .clickable(onClick = onResetCrop)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Reset", color = Color(0xFF9C9CA6), fontSize = 11.sp)
            }
        }

        // Aspect ratio pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CropAspectPreset.entries.forEach { preset ->
                val selected = preset == activeAspect
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) Color(0xFFF2F2F4) else Color(0xFF17171B))
                        .clickable { onSelectAspect(preset) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = preset.label,
                        color = if (selected) Color.Black else Color(0xFFB8B8C2),
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun CropIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Color(0xFFF2F2F4) else Color(0xFF17171B))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = if (active) Color.Black else Color(0xFFD0D0D8), modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, color = if (active) Color.Black else Color(0xFFD0D0D8), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun HslControlPanel(
    params: PhotoEditParams,
    activeIndex: Int,
    onSelectColor: (Int) -> Unit,
    onUpdateHsl: (Float, Float, Float) -> Unit
) {
    val curH = params.hslHue[activeIndex]
    val curS = params.hslSat[activeIndex]
    val curL = params.hslLum[activeIndex]

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 8 color swatches
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 0 until 8) {
                val selected = i == activeIndex
                val modified = abs(params.hslHue[i]) > 0.01f || abs(params.hslSat[i]) > 0.01f || abs(params.hslLum[i]) > 0.01f
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectColor(i) }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (selected) 24.dp else 20.dp)
                            .clip(CircleShape)
                            .background(HslDotColors[i])
                            .border(
                                width = if (selected) 2.dp else 0.5.dp,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = PhotoEditParams.HSL_NAMES[i],
                        color = if (selected) Color.White else if (modified) Color(0xFFD4A955) else Color(0xFF7D7D87),
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        CompactSliderRow(
            label = "Hue",
            valueText = "%+d°".format((curH * 30f).roundToInt()),
            value = curH,
            onReset = { onUpdateHsl(0f, curS, curL) },
            onChange = { onUpdateHsl(it, curS, curL) }
        )
        CompactSliderRow(
            label = "Saturation",
            valueText = "%+d".format((curS * 100f).roundToInt()),
            value = curS,
            onReset = { onUpdateHsl(curH, 0f, curL) },
            onChange = { onUpdateHsl(curH, it, curL) }
        )
        CompactSliderRow(
            label = "Luminance",
            valueText = "%+d".format((curL * 100f).roundToInt()),
            value = curL,
            onReset = { onUpdateHsl(curH, curS, 0f) },
            onChange = { onUpdateHsl(curH, curS, it) }
        )
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    valueText: String,
    value: Float,
    onReset: () -> Unit,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFFB5B5BE),
            fontSize = 11.5.sp,
            modifier = Modifier
                .width(46.dp)
                .clickable(onClick = onReset)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = -1f..1f,
            modifier = Modifier
                .weight(1f)
                .height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFF2F2F4),
                activeTrackColor = Color(0xFFF2F2F4),
                inactiveTrackColor = Color(0xFF28282E)
            )
        )
        Text(
            text = valueText,
            color = if (abs(value) > 0.01f) Color.White else Color(0xFF70707A),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .width(42.dp)
                .clickable(onClick = onReset)
        )
    }
}

@Composable
private fun ToneCurveControlPanel(
    params: PhotoEditParams,
    channel: CurveChannel,
    onSelectChannel: (CurveChannel) -> Unit,
    onUpdatePoints: (List<Float>) -> Unit
) {
    val points = when (channel) {
        CurveChannel.RGB -> params.curveRgb
        CurveChannel.R -> params.curveR
        CurveChannel.G -> params.curveG
        CurveChannel.B -> params.curveB
    }
    var draggingPointIdx by remember { mutableIntStateOf(-1) }
    var latestPts by remember { mutableStateOf(points) }
    latestPts = points

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CurveChannel.entries.forEach { ch ->
                    val selected = ch == channel
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) ch.color else Color(0xFF17171B))
                            .clickable { onSelectChannel(ch) }
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = ch.label,
                            color = if (selected) Color.Black else Color(0xFFB0B0BA),
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
            Text(
                text = "Reset Curve",
                color = Color(0xFF8E8E98),
                fontSize = 11.5.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onUpdatePoints(PhotoEditParams.DEFAULT_CURVE) }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        // Interactive 5-Point Draggable Curve Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF121215))
                .border(0.6.dp, Color(0xFF26262C), RoundedCornerShape(10.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .pointerInput(channel) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val normX = (pos.x / w).coerceIn(0f, 1f)
                                draggingPointIdx = (normX * 4f).roundToInt().coerceIn(0, 4)
                            },
                            onDragEnd = { draggingPointIdx = -1 },
                            onDragCancel = { draggingPointIdx = -1 },
                            onDrag = { change, _ ->
                                val idx = draggingPointIdx
                                if (idx !in 0..4) return@detectDragGestures
                                change.consume()
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val nextY = (1f - change.position.y / h).coerceIn(0f, 1f)
                                val updated = latestPts.toMutableList()
                                updated[idx] = nextY
                                latestPts = updated
                                onUpdatePoints(updated)
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                // 4x4 grid
                val grid = Color.White.copy(alpha = 0.08f)
                for (i in 1..3) {
                    val x = w * (i / 4f)
                    val y = h * (i / 4f)
                    drawLine(grid, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                }
                // Diagonal identity line
                drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, h), Offset(w, 0f), strokeWidth = 1f)

                // Smooth monotone spline path
                val path = Path()
                val steps = 48
                for (s in 0..steps) {
                    val xNorm = s / steps.toFloat()
                    val yNorm = PhotoEditorEngine.evalMonotoneCurve(points, xNorm)
                    val px = xNorm * w
                    val py = (1f - yNorm) * h
                    if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, color = channel.color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

                // 5 draggable anchor dots
                for (i in 0..4) {
                    val px = (i / 4f) * w
                    val py = (1f - points[i]) * h
                    val active = i == draggingPointIdx
                    drawCircle(Color.Black, radius = if (active) 7.dp.toPx() else 5.5.dp.toPx(), center = Offset(px, py))
                    drawCircle(channel.color, radius = if (active) 5.5.dp.toPx() else 4.dp.toPx(), center = Offset(px, py))
                }
            }
        }
    }
}

@Composable
private fun EditorSliderBlock(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onReset: () -> Unit,
    onChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color(0xFFEAEAEF), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Text(
                text = valueText,
                color = Color(0xFFA8A8B2),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onReset)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFF2F2F4),
                activeTrackColor = Color(0xFFF2F2F4),
                inactiveTrackColor = Color(0xFF28282E)
            )
        )
    }
}

@Composable
private fun SubToolStrip(
    items: List<Pair<String, Boolean>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { idx, (label, modified) ->
            val selected = idx == selectedIndex
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (selected) Color(0xFFF2F2F4) else Color(0xFF17171B))
                    .border(
                        width = 0.5.dp,
                        color = if (selected) Color.White else if (modified) Color(0xFFD4A955).copy(alpha = 0.7f) else Color(0xFF28282E),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.Black else if (modified) Color(0xFFE8C87A) else Color(0xFFB5B5BE),
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

private fun getLightToolValue(p: PhotoEditParams, t: LightTool): Float = when (t) {
    LightTool.EXPOSURE -> p.exposure
    LightTool.BRILLIANCE -> p.brilliance
    LightTool.BRIGHTNESS -> p.brightness
    LightTool.CONTRAST -> p.contrast
    LightTool.HIGHLIGHTS -> p.highlights
    LightTool.SHADOWS -> p.shadows
    LightTool.WHITES -> p.whites
    LightTool.BLACKS -> p.blacks
}

private fun updateLightTool(p: PhotoEditParams, t: LightTool, v: Float): PhotoEditParams = when (t) {
    LightTool.EXPOSURE -> p.copy(exposure = v)
    LightTool.BRILLIANCE -> p.copy(brilliance = v)
    LightTool.BRIGHTNESS -> p.copy(brightness = v)
    LightTool.CONTRAST -> p.copy(contrast = v)
    LightTool.HIGHLIGHTS -> p.copy(highlights = v)
    LightTool.SHADOWS -> p.copy(shadows = v)
    LightTool.WHITES -> p.copy(whites = v)
    LightTool.BLACKS -> p.copy(blacks = v)
}

private fun getColorToolValue(p: PhotoEditParams, t: ColorTool): Float = when (t) {
    ColorTool.WARMTH -> p.warmth
    ColorTool.TINT -> p.tint
    ColorTool.VIBRANCE -> p.vibrance
    ColorTool.SATURATION -> p.saturation
    ColorTool.COLOR_DEPTH -> p.colorDepth
    ColorTool.BW -> p.blackAndWhite
}

private fun updateColorTool(p: PhotoEditParams, t: ColorTool, v: Float): PhotoEditParams = when (t) {
    ColorTool.WARMTH -> p.copy(warmth = v)
    ColorTool.TINT -> p.copy(tint = v)
    ColorTool.VIBRANCE -> p.copy(vibrance = v)
    ColorTool.SATURATION -> p.copy(saturation = v)
    ColorTool.COLOR_DEPTH -> p.copy(colorDepth = v)
    ColorTool.BW -> p.copy(blackAndWhite = v)
}

private fun getLocalToolValue(p: PhotoEditParams, t: LocalLightTool): Float = when (t) {
    LocalLightTool.EDGE -> p.edgeLight
    LocalLightTool.CENTER -> p.centerLight
    LocalLightTool.RADIUS -> p.centerRadius
    LocalLightTool.TOP -> p.topLight
    LocalLightTool.BOTTOM -> p.bottomLight
    LocalLightTool.LEFT -> p.leftLight
    LocalLightTool.RIGHT -> p.rightLight
}

private fun updateLocalTool(p: PhotoEditParams, t: LocalLightTool, v: Float): PhotoEditParams = when (t) {
    LocalLightTool.EDGE -> p.copy(edgeLight = v)
    LocalLightTool.CENTER -> p.copy(centerLight = v)
    LocalLightTool.RADIUS -> p.copy(centerRadius = v)
    LocalLightTool.TOP -> p.copy(topLight = v)
    LocalLightTool.BOTTOM -> p.copy(bottomLight = v)
    LocalLightTool.LEFT -> p.copy(leftLight = v)
    LocalLightTool.RIGHT -> p.copy(rightLight = v)
}

private fun getTextureToolValue(p: PhotoEditParams, t: TextureTool): Float = when (t) {
    TextureTool.TEXTURE -> p.texture
    TextureTool.SHARPNESS -> p.sharpness
    TextureTool.FADE -> p.fade
    TextureTool.GLOW -> p.glow
    TextureTool.GRAIN -> p.grain
}

private fun updateTextureTool(p: PhotoEditParams, t: TextureTool, v: Float): PhotoEditParams = when (t) {
    TextureTool.TEXTURE -> p.copy(texture = v)
    TextureTool.SHARPNESS -> p.copy(sharpness = v)
    TextureTool.FADE -> p.copy(fade = v)
    TextureTool.GLOW -> p.copy(glow = v)
    TextureTool.GRAIN -> p.copy(grain = v)
}
