// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import app.spektracam.BuildConfig
import app.spektracam.model.DateStampStyle
import app.spektracam.model.EngineType
import app.spektracam.model.FilmCategory
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.PaperMedium
import app.spektralab.DeviceProbe
import app.spektralab.SelfHeal
import app.spektralab.engine.FotuFilm
import app.spektralab.engine.SpektraLabEngine
import app.spektracam.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Unified manager for both physical spectral engines:
 * 1) SpektraLab (Vulkan GPU compute, 25 stocks + 9 papers)
 * 2) Fotufilm (Halide AOT CPU, 47 stocks + 14 media)
 */
class DualEngineManager(private val context: Context) {

    companion object {
        private const val TAG = "DualEngineManager"
        private const val ASSETS_VERSION = "1.0.0-r1"

        // Exact 7 stocks from SAINTTaiYi/SpektraLab-Android where hue_correction is pinned off (0.0)
        // because their green spectral drift is opposite to the calibration table.
        private val HUE_FIX_UNSUPPORTED = setOf(
            "kodak_vision3_200t",
            "kodak_vision3_250d",
            "kodak_vision3_500t",
            "kodak_vision3_50d",
            "cinestill_800t",
            "kodak_verita_200d",
            "fujifilm_pro_400h"
        )

        // Legacy-GPU safety fallback map: if an older phone's Vulkan driver (e.g. Mali-G76 / Android 8-11)
        // cannot initialize or runs out of VRAM on a SpektraLab Vulkan stock (like CineStill 800T),
        // transparently fall back to the matching Fotufilm Halide CPU physical spectral stock.
        // Modern phones with working Vulkan NEVER enter this path.
        private val SPEKTRA_TO_FOTU_FALLBACK = mapOf(
            "cinestill_800t" to "cinestill800t",
            "fujifilm_c200" to "c200",
            "fujifilm_neopan_acros_100_ii" to "acros100",
            "fujifilm_pro_400h" to "pro400h",
            "fujifilm_provia_100f" to "provia100f",
            "fujifilm_velvia_100" to "velvia50",
            "fujifilm_xtra_400" to "superia400",
            "ilford_hp5_plus_400" to "hp5plus400",
            "kodak_ektachrome_100" to "ektachromee100",
            "kodak_ektar_100" to "ektar100",
            "kodak_gold_200" to "gold200",
            "kodak_kodachrome_64" to "kodachrome64",
            "kodak_portra_160" to "portra400",
            "kodak_portra_400" to "portra400",
            "kodak_portra_800" to "portra400",
            "kodak_portra_800_push1" to "portra400",
            "kodak_portra_800_push2" to "portra400",
            "kodak_tmax_100" to "tmax100",
            "kodak_tri_x_400" to "trix400",
            "kodak_ultramax_400" to "ultramax400",
            "kodak_verita_200d" to "verita200d",
            "kodak_vision3_200t" to "vision500t",
            "kodak_vision3_250d" to "vision250d",
            "kodak_vision3_500t" to "vision500t",
            "kodak_vision3_50d" to "vision250d"
        )
    }

    private val initMutex = Mutex()
    private val spkRenderMutex = Mutex()
    private val fotuRenderMutex = Mutex()

    @Volatile
    private var spkEngine: SpektraLabEngine? = null
    @Volatile
    private var spkResourcesDir: File? = null
    @Volatile
    private var fotuResourcesDir: File? = null

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _initStatus = MutableStateFlow("Preparing film and color library...")
    val initStatus: StateFlow<String> = _initStatus.asStateFlow()

    private val _stocks = MutableStateFlow<List<FilmStock>>(emptyList())
    val stocks: StateFlow<List<FilmStock>> = _stocks.asStateFlow()

    private val _spkPapers = MutableStateFlow<List<PaperMedium>>(emptyList())
    val spkPapers: StateFlow<List<PaperMedium>> = _spkPapers.asStateFlow()

    private val _fotuStockObjects = mutableMapOf<String, FotuFilm.Stock>()
    private val _engineDiagnostics = MutableStateFlow("")
    val engineDiagnostics: StateFlow<String> = _engineDiagnostics.asStateFlow()

    suspend fun ensureInitialized() {
        if (_ready.value) return
        initMutex.withLock {
            if (_ready.value) return
            withContext(Dispatchers.IO) {
                try {
                    _initStatus.value = "Loading film profiles..."
                    loadCatalogs()

                    _initStatus.value = "Preparing darkroom film assets..."
                    val spkDir = File(context.filesDir, "resources")
                    unpackAssetTree("resources", spkDir, ASSETS_VERSION)
                    spkResourcesDir = spkDir

                    _initStatus.value = "Preparing silver-halide film assets..."
                    val fotuDir = File(context.filesDir, "fotufilm")
                    FotuFilm.unpack(context, fotuDir, ASSETS_VERSION)
                    fotuResourcesDir = fotuDir

                    _initStatus.value = "Starting darkroom develop engine..."
                    val diagBuilder = StringBuilder()
                    try {
                        SpektraLabEngine.prepare(context.applicationInfo.nativeLibraryDir)
                        // Official SpektraLab-Android adaptation: native crash handler + GPU DeviceProbe + SelfHeal + canary
                        runCatching {
                            SpektraLabEngine.installCrashHandler(File(context.filesDir, "native-crash.txt").absolutePath)
                        }
                        val vkLog = File(context.cacheDir, "spk-vk.log").apply { delete() }
                        val created = SpektraLabEngine.create(spkDir.absolutePath, vkLog.absolutePath)
                        spkEngine = created
                        val probe = DeviceProbe.parse(runCatching { created.deviceProfile() }.getOrDefault("{}"))
                        runCatching {
                            SelfHeal.identify(if (probe.valid) probe.device else null, BuildConfig.VERSION_CODE)
                        }
                        // Guard aggressive 504MB startup Vulkan canary probe on older low-RAM phones
                        // (< 2.4GB free RAM) so Mali-G76 / MIUI LMK never drops the Vulkan device on launch.
                        val availMem = queryAvailableRamBytes()
                        if (availMem == 0L || availMem >= 2_400_000_000L) {
                            runCatching {
                                val canaryJson = created.probeCanary(DeviceProbe.CANARY_NEED_BYTES)
                                probe.applyCanary(canaryJson)
                            }
                        } else {
                            AppLogger.i(TAG, "Skipped 504MB Vulkan canary probe on low-RAM device (avail=${availMem / (1024 * 1024)}MB)")
                        }
                        diagBuilder.append("Vulkan: ").append(SpektraLabEngine.buildInfo())
                            .append("\nGPU: ").append(probe.describe())
                    } catch (t: Throwable) {
                        Log.e(TAG, "SpektraLab Vulkan engine init failed", t)
                        diagBuilder.append("Vulkan init error: ${t.message}")
                    }
                    try {
                        diagBuilder.append("\nFotufilm: ").append(FotuFilm.buildInfo(context))
                    } catch (t: Throwable) {
                        Log.e(TAG, "Fotufilm info error", t)
                    }
                    val lastCrash = File(context.filesDir, "last-crash.txt")
                    if (lastCrash.isFile) {
                        diagBuilder.append("\nLast Crash:\n").append(lastCrash.readText().take(600))
                    }
                    val diagText = diagBuilder.toString()
                    _engineDiagnostics.value = diagText
                    AppLogger.setEngineSummary(diagText)
                    AppLogger.i(TAG, "Dual engine initialized (${_stocks.value.size} stocks):\n$diagText")
                    _initStatus.value = "Ready (${_stocks.value.size} styles)"
                    _ready.value = true
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Engine initialization failed", t)
                    _initStatus.value = "Engine init error: ${t.message}"
                }
            }
        }
    }

    fun getStockByUid(uid: String): FilmStock? = _stocks.value.firstOrNull { it.uid == uid }

    fun papersFor(stock: FilmStock): List<PaperMedium> {
        return when (stock.engine) {
            EngineType.OPEN_CAMERA -> OpenDrtCameraEngine.FINISH_MEDIA
            EngineType.CUSTOM_LUT -> CustomLutEngine.FINISH_MEDIA
            EngineType.SPEKTRALAB -> {
                if (stock.isPositive) {
                    listOf(PaperMedium("__scan__", "Reversal scan · no paper", EngineType.SPEKTRALAB))
                } else {
                    val list = _spkPapers.value.toMutableList()
                    list.add(PaperMedium("__scan__", "Digital scan · no paper", EngineType.SPEKTRALAB))
                    list
                }
            }
            EngineType.FOTUFILM -> {
                val fotuStock = _fotuStockObjects[stock.stockId]
                val mediaIds = if (fotuStock != null) {
                    FotuFilm.mediaFor(fotuStock)
                } else {
                    listOf(FotuFilm.defaultMedium(stock.stockId))
                }
                mediaIds.map { id ->
                    PaperMedium(id, FotuFilm.mediumLabel(id), EngineType.FOTUFILM)
                }
            }
        }
    }

    private fun loadCatalogs() {
        val loadedStocks = mutableListOf<FilmStock>()
        val loadedSpkPapers = mutableListOf<PaperMedium>()

        // 0) TRED Studio 3D LUT looks FIRST (from assets/custom_luts/catalog.json)
        loadedStocks.addAll(CustomLutEngine.catalogStocks(context))

        // 1) SpektraLab 25 stocks + 9 papers
        try {
            val jsonText = context.assets.open("resources/stock_catalog.json")
                .bufferedReader().use { it.readText() }
            val root = JSONObject(jsonText)

            val prints = root.optJSONArray("prints")
            if (prints != null) {
                for (i in 0 until prints.length()) {
                    val p = prints.getJSONObject(i)
                    loadedSpkPapers.add(
                        PaperMedium(
                            id = p.getString("id"),
                            name = p.getString("name"),
                            engine = EngineType.SPEKTRALAB
                        )
                    )
                }
            }

            val films = root.optJSONArray("films")
            if (films != null) {
                for (i in 0 until films.length()) {
                    val f = films.getJSONObject(i)
                    val id = f.getString("id")
                    val name = f.getString("name")
                    val type = f.optString("type", "negative")
                    val use = f.optString("use", "still")
                    val targetPrint = f.optString("targetPrint", "kodak_portra_endura")
                    val isPositive = type.equals("positive", ignoreCase = true)
                    val isMono = id.contains("ilford") || id.contains("acros") ||
                        id.contains("trix") || id.contains("tmax") || id.contains("double_x") ||
                        targetPrint.contains("ilford")
                    val brand = inferBrand(name, id)
                    val category = when {
                        isMono -> FilmCategory.BW
                        isPositive -> FilmCategory.SLIDE
                        use.contains("cinema", true) || use.contains("motion", true) ||
                            id.contains("vision") || id.contains("cinestill") || id.contains("2383") -> FilmCategory.CINE
                        else -> FilmCategory.COLOR_NEG
                    }
                    loadedStocks.add(
                        FilmStock(
                            uid = "spk:$id",
                            engine = EngineType.SPEKTRALAB,
                            stockId = id,
                            name = name,
                            brand = brand,
                            subtitle = "$brand · Darkroom Film",
                            category = category,
                            defaultPaperId = if (isPositive) "__scan__" else targetPrint,
                            isPositive = isPositive,
                            isMonochrome = isMono,
                            isReflection = false,
                            accentColorHex = brandColor(brand)
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read SpektraLab catalog", t)
        }

        // 2) Fotufilm 47 stocks
        try {
            val fotuList = FotuFilm.readCatalog(context)
            for (s in fotuList) {
                _fotuStockObjects[s.id] = s
                val category = when {
                    s.reflection -> FilmCategory.INSTANT
                    s.monochrome -> FilmCategory.BW
                    s.reversal -> FilmCategory.SLIDE
                    s.subtitle.contains("motion", true) || s.id.contains("vision") ||
                        s.id.contains("cinestill") || s.id.contains("eterna") -> FilmCategory.CINE
                    else -> FilmCategory.COLOR_NEG
                }
                loadedStocks.add(
                    FilmStock(
                        uid = "fotu:${s.id}",
                        engine = EngineType.FOTUFILM,
                        stockId = s.id,
                        name = s.name,
                        brand = s.brand,
                        subtitle = s.subtitle,
                        category = category,
                        defaultPaperId = authenticFotuDefaultMedium(s.id),
                        isPositive = s.reversal || s.reflection,
                        isMonochrome = s.monochrome,
                        isReflection = s.reflection,
                        accentColorHex = brandColor(s.brand)
                    )
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read Fotufilm catalog", t)
        }

        // 3) TRED OpenDRT Direct Camera Looks (Original Direct + 32 digital styles)
        loadedStocks.addAll(OpenDrtCameraEngine.catalogStocks())

        _spkPapers.value = loadedSpkPapers
        _stocks.value = loadedStocks
    }

    /**
     * Render a small RGB Bitmap through either engine for 3D LUT baking.
     * Grain & halation are disabled so the baked 3D LUT captures pure spectral color science.
     */
    suspend fun renderLutSourceBitmap(
        sourceBitmap: Bitmap,
        recipe: FilmRecipe,
        stock: FilmStock
    ): Bitmap? = withContext(Dispatchers.Default) {
        ensureInitialized()
        // Neutralize warmth/tint during 3D LUT baking because Kelvin WB runs live at 0ms in GLSL shader!
        val neutralRecipe = recipe.copy(
            warmth = 0f,
            tint = 0f,
            grainAmount = 0f,
            halationAmount = 0f,
            rebateEnabled = false,
            whiteBorderEnabled = false,
            dateStampStyle = DateStampStyle.OFF
        )
        when (stock.engine) {
            EngineType.OPEN_CAMERA -> OpenDrtCameraEngine.renderLutChart(sourceBitmap, neutralRecipe, stock)
            EngineType.CUSTOM_LUT -> CustomLutEngine.renderLutChart(context, sourceBitmap, neutralRecipe, stock)
            EngineType.SPEKTRALAB -> {
                val vkResult = renderBitmapWithSpektra(
                    bitmap = sourceBitmap,
                    recipe = neutralRecipe,
                    stock = stock,
                    longEdge = maxOf(800, maxOf(sourceBitmap.width, sourceBitmap.height)),
                    autoExposure = false
                )
                if (vkResult != null) {
                    vkResult
                } else {
                    // Legacy GPU fallback: bake preview 3D LUT via matching Fotufilm Halide CPU twin
                    val fotuTwin = findFotuFallbackStock(stock)
                    if (fotuTwin != null) {
                        AppLogger.w(TAG, "SpektraLab LUT bake fell back to Fotufilm CPU twin (${stock.stockId} -> ${fotuTwin.stockId})")
                        renderBitmapWithFotu(
                            bitmap = sourceBitmap,
                            recipe = neutralRecipe.copy(paperId = fotuTwin.defaultPaperId),
                            stock = fotuTwin,
                            maxEdge = maxOf(sourceBitmap.width, sourceBitmap.height)
                        )
                    } else null
                }
            }
            EngineType.FOTUFILM -> renderBitmapWithFotu(
                bitmap = sourceBitmap,
                recipe = neutralRecipe,
                stock = stock,
                maxEdge = maxOf(sourceBitmap.width, sourceBitmap.height)
            )
        }
    }

    /**
     * Full physical spectral or OpenDRT camera development of a captured RAW DNG or JPEG photo.
     * Writes the finished print to [outputJpegFile].
     */
    suspend fun developPhotoFile(
        sourceFile: File,
        isRaw: Boolean,
        outputJpegFile: File,
        recipe: FilmRecipe,
        stock: FilmStock,
        frameNumber: Int,
        exifSummary: Map<String, String> = emptyMap(),
        digitalZoomCrop: Float = 1.0f,
        captureUserEv: Float = 0f,
        captureAutoBiasEv: Float = 0f,
        wasFlashFired: Boolean = false,
        skipGateCrop: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): Boolean = withContext(Dispatchers.Default) {
        ensureInitialized()
        outputJpegFile.parentFile?.mkdirs()

        return@withContext when (stock.engine) {
            EngineType.OPEN_CAMERA -> developFileWithOpenDrt(
                sourceFile, isRaw, outputJpegFile, recipe, stock, frameNumber,
                exifSummary, digitalZoomCrop, wasFlashFired, skipGateCrop, onProgress
            )
            EngineType.CUSTOM_LUT -> developFileWithCustomLut(
                sourceFile, isRaw, outputJpegFile, recipe, stock, frameNumber,
                exifSummary, digitalZoomCrop, wasFlashFired, skipGateCrop, onProgress
            )
            EngineType.SPEKTRALAB -> {
                val primaryOk = developFileWithSpektra(
                    sourceFile, isRaw, outputJpegFile, recipe, stock, frameNumber,
                    exifSummary, digitalZoomCrop, captureUserEv, captureAutoBiasEv, wasFlashFired, skipGateCrop,
                    legacySafeRetry = false, onProgress = onProgress
                )
                if (primaryOk) {
                    true
                } else {
                    // Legacy GPU safety retry 1: memory-bounded Vulkan retry (handles 128MiB / 4-6GB Mali GPUs)
                    val safeVkOk = if (spkEngine != null) {
                        AppLogger.w(TAG, "SpektraLab full render failed for ${stock.stockId}; retrying memory-safe Vulkan pass")
                        onProgress("Retrying with an older-device VRAM profile...")
                        developFileWithSpektra(
                            sourceFile, isRaw, outputJpegFile, recipe, stock, frameNumber,
                            exifSummary, digitalZoomCrop, captureUserEv, captureAutoBiasEv, wasFlashFired, skipGateCrop,
                            legacySafeRetry = true, onProgress = onProgress
                        )
                    } else false

                    if (safeVkOk) {
                        true
                    } else {
                        // Legacy GPU safety retry 2: seamless Fotufilm Halide CPU spectral twin (zero Vulkan required!)
                        developWithFotuSpectralFallback(
                            sourceFile = sourceFile,
                            isRaw = isRaw,
                            outputJpegFile = outputJpegFile,
                            recipe = recipe,
                            spkStock = stock,
                            frameNumber = frameNumber,
                            exifSummary = exifSummary,
                            digitalZoomCrop = digitalZoomCrop,
                            wasFlashFired = wasFlashFired,
                            skipGateCrop = skipGateCrop,
                            onProgress = onProgress
                        )
                    }
                }
            }
            EngineType.FOTUFILM -> developFileWithFotu(
                sourceFile, isRaw, outputJpegFile, recipe, stock, frameNumber,
                exifSummary, digitalZoomCrop, wasFlashFired, skipGateCrop, onProgress
            )
        }
    }

    private suspend fun developFileWithCustomLut(
        sourceFile: File,
        isRaw: Boolean,
        outputJpegFile: File,
        recipe: FilmRecipe,
        stock: FilmStock,
        frameNumber: Int,
        exifSummary: Map<String, String>,
        digitalZoomCrop: Float,
        wasFlashFired: Boolean,
        skipGateCrop: Boolean,
        onProgress: (String) -> Unit
    ): Boolean {
        return try {
            onProgress("Rendering 3D LUT color...")
            val rawBmp = if (isRaw) {
                DoubleExposureEngine.decodeRawOriginalUpright(sourceFile, maxEdge = 3400)
            } else {
                DoubleExposureEngine.decodeBitmapUpright(sourceFile)
            } ?: return false

            var cropped: Bitmap? = null
            var scaled: Bitmap? = null
            var graded: Bitmap? = null
            var decorated: Bitmap? = null
            try {
                cropped = if (skipGateCrop) rawBmp else FilmBorderRenderer.cropToGate(
                    rawBmp,
                    recipe.gate,
                    digitalZoomCrop.coerceIn(1.0f, 3.8f)
                )
                if (cropped !== rawBmp) rawBmp.recycle()

                val longEdge = maxOf(cropped.width, cropped.height)
                scaled = if (longEdge > 3600) {
                    val s = 3600f / longEdge.toFloat()
                    Bitmap.createScaledBitmap(
                        cropped,
                        (cropped.width * s).roundToInt().coerceAtLeast(16),
                        (cropped.height * s).roundToInt().coerceAtLeast(16),
                        true
                    ).also { if (it !== cropped) cropped!!.recycle(); cropped = null }
                } else {
                    cropped.also { cropped = null }
                }

                val captureIso = ImageQualityDenoiser.parseExifIso(exifSummary)
                if (captureIso >= 400) {
                    onProgress("Optimizing low-light noise reduction...")
                    if (!scaled.isMutable) {
                        val mut = scaled.copy(Bitmap.Config.ARGB_8888, true)
                        scaled.recycle()
                        scaled = mut
                    }
                    ImageQualityDenoiser.denoiseBitmapInPlace(scaled!!, captureIso)
                }

                onProgress("Tetrahedral high-precision lookup and optical rendering...")
                graded = CustomLutEngine.processFullPhoto(
                    context = context,
                    source = scaled!!,
                    recipe = recipe,
                    stock = stock,
                    smartDrActive = recipe.smartExposureEnabled,
                    wasFlashFired = wasFlashFired,
                    captureIso = captureIso
                )
                scaled.recycle()
                scaled = null

                if (recipe.isApplePaletteActive) {
                    onProgress("Applying Apple photographic style palette...")
                    ApplePaletteEngine.applyInPlace(graded!!, recipe)
                }

                if (recipe.tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF) {
                    onProgress("Rendering optical tilt-shift miniature depth of field...")
                    TiltShiftRenderer.applyTiltShiftInPlace(graded!!, recipe, stock.isMonochrome)
                }

                decorated = FilmBorderRenderer.applyGateBorderAndDate(
                    source = graded!!,
                    gate = FilmGate.FULL,
                    rebateEnabled = recipe.activeRebateStyle != app.spektracam.model.FilmRebateStyle.OFF,
                    rebateStyle = recipe.activeRebateStyle,
                    whiteBorderEnabled = recipe.whiteBorderEnabled,
                    whiteBorderExifEnabled = recipe.whiteBorderExifEnabled,
                    whiteBorderSignature = recipe.whiteBorderSignature,
                    whiteBorderExifMask = recipe.whiteBorderExifMask,
                    exifCaption = formatWhiteBorderExifCaption(exifSummary),
                    dateStampStyle = recipe.dateStampStyle,
                    stockLabel = stock.name,
                    frameNumber = frameNumber,
                    digitalZoomCrop = 1.0f
                )
                if (decorated !== graded) {
                    graded.recycle()
                    graded = null
                }

                java.io.BufferedOutputStream(FileOutputStream(outputJpegFile), 65536).use { bos ->
                    decorated.compress(Bitmap.CompressFormat.JPEG, 96, bos)
                }
                AppLogger.i(TAG, "CustomLUT export done: look=${stock.stockId} size=${decorated.width}x${decorated.height}")
                outputJpegFile.isFile && outputJpegFile.length() > 0L
            } finally {
                runCatching { if (!rawBmp.isRecycled) rawBmp.recycle() }
                runCatching { cropped?.let { if (!it.isRecycled) it.recycle() } }
                runCatching { scaled?.let { if (!it.isRecycled) it.recycle() } }
                runCatching { graded?.let { if (!it.isRecycled) it.recycle() } }
                runCatching { decorated?.let { if (!it.isRecycled) it.recycle() } }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "CustomLUT develop failed for ${stock.stockId}", t)
            false
        }
    }

    private suspend fun developFileWithOpenDrt(
        sourceFile: File,
        isRaw: Boolean,
        outputJpegFile: File,
        recipe: FilmRecipe,
        stock: FilmStock,
        frameNumber: Int,
        exifSummary: Map<String, String>,
        digitalZoomCrop: Float,
        wasFlashFired: Boolean,
        skipGateCrop: Boolean,
        onProgress: (String) -> Unit
    ): Boolean {
        return try {
            // Pure No-Filter Direct Camera Mode ("Unfiltered Original · No Filter"):
            // Zero LUT, zero grain, zero halation, zero denoiser wash — exact native camera ISP output!
            if (OpenDrtCameraEngine.isOriginalDirect(stock)) {
                val hasWb = kotlin.math.abs(recipe.warmth) > 0.015f || kotlin.math.abs(recipe.tint) > 0.015f
                val needGateCrop = !skipGateCrop && (recipe.gate != FilmGate.FULL || digitalZoomCrop > 1.01f)
                val needDecoration = recipe.whiteBorderEnabled ||
                    recipe.activeRebateStyle != app.spektracam.model.FilmRebateStyle.OFF ||
                    recipe.dateStampStyle != DateStampStyle.OFF
                if (!isRaw && !needGateCrop && !hasWb && !recipe.isApplePaletteActive &&
                    recipe.tiltShiftMode == app.spektracam.model.TiltShiftMode.OFF && !needDecoration
                ) {
                    onProgress("Lossless original output...")
                    sourceFile.copyTo(outputJpegFile, overwrite = true)
                    return outputJpegFile.isFile && outputJpegFile.length() > 0L
                }
                onProgress("Unfiltered original output...")
                val origBmp = if (isRaw) {
                    DoubleExposureEngine.decodeRawOriginalUpright(sourceFile, maxEdge = 4096)
                } else {
                    DoubleExposureEngine.decodeBitmapUpright(sourceFile)
                } ?: return false
                var cur: Bitmap? = null
                var decorated: Bitmap? = null
                return try {
                    cur = if (skipGateCrop) origBmp else FilmBorderRenderer.cropToGate(
                        origBmp,
                        recipe.gate,
                        digitalZoomCrop.coerceIn(1.0f, 3.8f)
                    )
                    if (cur !== origBmp) origBmp.recycle()

                    val needMut = hasWb || recipe.isApplePaletteActive ||
                        recipe.tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF
                    if (needMut && !cur!!.isMutable) {
                        val mut = cur.copy(Bitmap.Config.ARGB_8888, true)
                        cur.recycle()
                        cur = mut
                    }
                    if (hasWb) {
                        OpenDrtCameraEngine.applyKelvinWhiteBalanceToBitmap(cur!!, recipe.warmth, recipe.tint)
                    }
                    if (recipe.isApplePaletteActive) {
                        onProgress("Applying Apple photographic style palette...")
                        ApplePaletteEngine.applyInPlace(cur!!, recipe)
                    }
                    if (recipe.tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF) {
                        onProgress("Rendering optical tilt-shift miniature depth of field...")
                        TiltShiftRenderer.applyTiltShiftInPlace(cur!!, recipe, false)
                    }
                    decorated = if (needDecoration) {
                        FilmBorderRenderer.applyGateBorderAndDate(
                            source = cur!!,
                            gate = FilmGate.FULL,
                            rebateEnabled = recipe.activeRebateStyle != app.spektracam.model.FilmRebateStyle.OFF,
                            rebateStyle = recipe.activeRebateStyle,
                            whiteBorderEnabled = recipe.whiteBorderEnabled,
                            whiteBorderExifEnabled = recipe.whiteBorderExifEnabled,
                            whiteBorderSignature = recipe.whiteBorderSignature,
                            whiteBorderExifMask = recipe.whiteBorderExifMask,
                            exifCaption = formatWhiteBorderExifCaption(exifSummary),
                            dateStampStyle = recipe.dateStampStyle,
                            stockLabel = stock.name,
                            frameNumber = frameNumber,
                            digitalZoomCrop = 1.0f
                        )
                    } else cur!!
                    if (decorated !== cur) {
                        cur?.recycle()
                        cur = null
                    }
                    java.io.BufferedOutputStream(FileOutputStream(outputJpegFile), 65536).use { bos ->
                        decorated!!.compress(Bitmap.CompressFormat.JPEG, 96, bos)
                    }
                    outputJpegFile.isFile && outputJpegFile.length() > 0L
                } finally {
                    runCatching { cur?.let { if (!it.isRecycled) it.recycle() } }
                    runCatching { decorated?.let { if (!it.isRecycled) it.recycle() } }
                }
            }

            onProgress("Rendering color...")
            val rawBmp = if (isRaw) {
                DoubleExposureEngine.decodeRawOriginalUpright(sourceFile, maxEdge = 3400)
            } else {
                DoubleExposureEngine.decodeBitmapUpright(sourceFile)
            } ?: return false

            var cropped: Bitmap? = null
            var scaled: Bitmap? = null
            var graded: Bitmap? = null
            var decorated: Bitmap? = null
            try {
                cropped = if (skipGateCrop) rawBmp else FilmBorderRenderer.cropToGate(
                    rawBmp,
                    recipe.gate,
                    digitalZoomCrop.coerceIn(1.0f, 3.8f)
                )
                if (cropped !== rawBmp) rawBmp.recycle()

                val longEdge = maxOf(cropped.width, cropped.height)
                scaled = if (longEdge > 3600) {
                    val s = 3600f / longEdge.toFloat()
                    Bitmap.createScaledBitmap(
                        cropped,
                        (cropped.width * s).roundToInt().coerceAtLeast(16),
                        (cropped.height * s).roundToInt().coerceAtLeast(16),
                        true
                    ).also { if (it !== cropped) cropped!!.recycle(); cropped = null }
                } else {
                    cropped.also { cropped = null }
                }

                val captureIso = ImageQualityDenoiser.parseExifIso(exifSummary)
                if (captureIso >= 400) {
                    onProgress("Optimizing low-light noise reduction...")
                    if (!scaled.isMutable) {
                        val mut = scaled.copy(Bitmap.Config.ARGB_8888, true)
                        scaled.recycle()
                        scaled = mut
                    }
                    ImageQualityDenoiser.denoiseBitmapInPlace(scaled!!, captureIso)
                }

                onProgress("Tuning clear skin tones and optical softness...")
                graded = OpenDrtCameraEngine.processFullPhoto(
                    source = scaled!!,
                    recipe = recipe,
                    stock = stock,
                    smartDrActive = recipe.smartExposureEnabled,
                    wasFlashFired = wasFlashFired,
                    captureIso = captureIso
                )
                scaled.recycle()
                scaled = null

                if (recipe.isApplePaletteActive) {
                    onProgress("Applying Apple photographic style palette...")
                    ApplePaletteEngine.applyInPlace(graded!!, recipe)
                }

                if (recipe.tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF) {
                    onProgress("Rendering optical tilt-shift miniature depth of field...")
                    TiltShiftRenderer.applyTiltShiftInPlace(graded!!, recipe, stock.isMonochrome)
                }

                decorated = FilmBorderRenderer.applyGateBorderAndDate(
                    source = graded!!,
                    gate = FilmGate.FULL,
                    rebateEnabled = recipe.activeRebateStyle != app.spektracam.model.FilmRebateStyle.OFF,
                    rebateStyle = recipe.activeRebateStyle,
                    whiteBorderEnabled = recipe.whiteBorderEnabled,
                    whiteBorderExifEnabled = recipe.whiteBorderExifEnabled,
                    whiteBorderSignature = recipe.whiteBorderSignature,
                    whiteBorderExifMask = recipe.whiteBorderExifMask,
                    exifCaption = formatWhiteBorderExifCaption(exifSummary),
                    dateStampStyle = recipe.dateStampStyle,
                    stockLabel = stock.name,
                    frameNumber = frameNumber,
                    digitalZoomCrop = 1.0f
                )
                if (decorated !== graded) {
                    graded.recycle()
                    graded = null
                }

                java.io.BufferedOutputStream(FileOutputStream(outputJpegFile), 65536).use { bos ->
                    decorated.compress(Bitmap.CompressFormat.JPEG, 96, bos)
                }
                AppLogger.i(TAG, "OpenDRT export done: look=${stock.stockId} size=${decorated.width}x${decorated.height}")
                outputJpegFile.isFile && outputJpegFile.length() > 0L
            } finally {
                runCatching { if (!rawBmp.isRecycled) rawBmp.recycle() }
                runCatching { cropped?.let { if (!it.isRecycled) it.recycle() } }
                runCatching { scaled?.let { if (!it.isRecycled) it.recycle() } }
                runCatching { graded?.let { if (!it.isRecycled) it.recycle() } }
                runCatching { decorated?.let { if (!it.isRecycled) it.recycle() } }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "OpenDRT develop failed for ${stock.stockId}", t)
            false
        }
    }

    private suspend fun renderBitmapWithSpektra(
        bitmap: Bitmap,
        recipe: FilmRecipe,
        stock: FilmStock,
        longEdge: Int,
        autoExposure: Boolean
    ): Bitmap? = spkRenderMutex.withLock {
        val engine = spkEngine ?: return@withLock null
        val w = bitmap.width
        val h = bitmap.height
        val bytes = w.toLong() * h.toLong() * 3L * 4L
        val ptr = SpektraLabEngine.allocPixels(bytes)
        if (ptr == 0L) return@withLock null
        try {
            val rowBuf = IntArray(w)
            for (y in 0 until h) {
                bitmap.getPixels(rowBuf, 0, w, 0, y, w, 1)
                SpektraLabEngine.fillRow(ptr, y.toLong() * w.toLong(), rowBuf, w)
            }
            val session = engine.openSession(ptr, w, h, 3, bytes)
            session.use { s ->
                val params = buildSpektraParamsJson(
                    recipe = recipe,
                    stock = stock,
                    isRaw = false,
                    longEdge = longEdge,
                    autoExposure = autoExposure,
                    enableRebate = false,
                    frameNumber = 1,
                    cropRect = floatArrayOf(0f, 0f, 1f, 1f)
                )
                s.setParams(params)
                val dims = s.renderBegin("preview", false)
                try {
                    val outW = dims[0]
                    val outH = dims[1]
                    val argb = IntArray(outW * outH)
                    s.copyArgbRange(argb, 0, outH)
                    return@withLock Bitmap.createBitmap(argb, outW, outH, Bitmap.Config.ARGB_8888)
                } finally {
                    s.renderEnd()
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "SpektraLab bitmap render failed for ${stock.uid}", t)
            null
        } finally {
            SpektraLabEngine.freePixels(ptr)
        }
    }

    private suspend fun developFileWithSpektra(
        sourceFile: File,
        isRaw: Boolean,
        outputJpegFile: File,
        recipe: FilmRecipe,
        stock: FilmStock,
        frameNumber: Int,
        exifSummary: Map<String, String>,
        digitalZoomCrop: Float,
        captureUserEv: Float,
        captureAutoBiasEv: Float,
        wasFlashFired: Boolean,
        skipGateCrop: Boolean,
        legacySafeRetry: Boolean = false,
        onProgress: (String) -> Unit
    ): Boolean = spkRenderMutex.withLock {
        val engine = spkEngine ?: return@withLock false
        var nativePixels = 0L
        var jpegFlashAutoEvTrim = 0f
        try {
            onProgress("Decoding negative data...")
            runCatching { engine.trimPool() }
            val availBytes = queryAvailableRamBytes()
            // Exact v1.0.0 behavior: pass 0 (full native RAW) on normal devices, only guard very low RAM (<1.8GB)
            // or an explicit legacySafeRetry after a Vulkan failure on older GPUs.
            val rawPixelCap = when {
                legacySafeRetry -> 12_000_000
                availBytes in 1L until 1_800_000_000L -> 16_000_000
                else -> 0
            }
            val rawLongEdgeCap = if (legacySafeRetry) 3200 else 0
            val previewLongEdge = if (legacySafeRetry) 1600 else 2048
            // Apply digitalZoomCrop on BOTH RAW and JPEG (supports frameline bright-line crop on any lens!)
            val effectiveZoom = if (skipGateCrop) 1.0f else digitalZoomCrop.coerceIn(1.0f, 3.8f)
            val effectiveGate = if (skipGateCrop) FilmGate.FULL else recipe.gate
            // Use our 1:1 multi-style FilmRebateRenderer uniformly across all 3 engines (disable generic native rebate)
            val activeRebateStyle = recipe.activeRebateStyle
            val effectiveRebate = false

            var srcW = 0
            var srcH = 0
            val captureIso = ImageQualityDenoiser.parseExifIso(exifSummary)
            val session: SpektraLabEngine.Session = if (isRaw) {
                val rawDims = SpektraLabEngine.rawDimensions(sourceFile.absolutePath)
                if (rawDims != null && rawDims.size >= 2) {
                    srcW = rawDims[0]
                    srcH = rawDims[1]
                }
                val initCrop = computeGateCrop(srcW, srcH, effectiveGate, effectiveZoom)
                val initParams = buildSpektraParamsJson(
                    recipe = recipe,
                    stock = stock,
                    isRaw = true,
                    longEdge = previewLongEdge,
                    autoExposure = true,
                    enableRebate = effectiveRebate,
                    frameNumber = frameNumber,
                    cropRect = initCrop,
                    captureUserEv = captureUserEv,
                    captureIso = captureIso
                )
                engine.openRawSession(sourceFile.absolutePath, initParams, rawPixelCap, rawLongEdgeCap)
            } else {
                val decodedBmp = decodeUprightBitmap(sourceFile) ?: return@withLock false
                var bmp = if (legacySafeRetry && maxOf(decodedBmp.width, decodedBmp.height) > 2800) {
                    val scale = 2800f / maxOf(decodedBmp.width, decodedBmp.height).toFloat()
                    Bitmap.createScaledBitmap(
                        decodedBmp,
                        (decodedBmp.width * scale).roundToInt().coerceAtLeast(16),
                        (decodedBmp.height * scale).roundToInt().coerceAtLeast(16),
                        true
                    ).also { if (it !== decodedBmp) decodedBmp.recycle() }
                } else decodedBmp
                try {
                    if (captureIso >= 400) {
                        onProgress("Optimizing low-light noise reduction...")
                        if (!bmp.isMutable) {
                            val mut = bmp.copy(Bitmap.Config.ARGB_8888, true)
                            bmp.recycle()
                            bmp = mut
                        }
                        ImageQualityDenoiser.denoiseBitmapInPlace(bmp, captureIso)
                    }
                    srcW = bmp.width
                    srcH = bmp.height
                    val bytes = srcW.toLong() * srcH.toLong() * 3L * 4L
                    nativePixels = SpektraLabEngine.allocPixels(bytes)
                    if (nativePixels == 0L) return@withLock false
                    val stripRows = 128
                    val stripBuf = IntArray(srcW * stripRows)
                    var lumaSum = 0.0
                    var veryBrightCount = 0L
                    var sampledCount = 0L
                    var yBase = 0
                    while (yBase < srcH) {
                        val rowsHere = minOf(stripRows, srcH - yBase)
                        bmp.getPixels(stripBuf, 0, srcW, 0, yBase, srcW, rowsHere)
                        if (wasFlashFired) {
                            for (ry in 0 until rowsHere) {
                                val y = yBase + ry
                                if ((y and 3) != 0) continue
                                val rOff = ry * srcW
                                var x = 0
                                while (x < srcW) {
                                    val p = stripBuf[rOff + x]
                                    val r = (p shr 16) and 0xFF
                                    val g = (p shr 8) and 0xFF
                                    val b = p and 0xFF
                                    val l = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                                    lumaSum += l
                                    if (maxOf(r, maxOf(g, b)) >= 232) veryBrightCount++
                                    sampledCount++
                                    x += 4
                                }
                            }
                        }
                        val countPx = rowsHere * srcW
                        conditionIspJpegRowRange(stripBuf, countPx, isFlash = wasFlashFired)
                        SpektraLabEngine.fillRow(nativePixels, yBase.toLong() * srcW.toLong(), stripBuf, countPx)
                        yBase += rowsHere
                    }
                    if (wasFlashFired && sampledCount > 0L) {
                        val meanLuma = (lumaSum / sampledCount.toDouble()).toFloat()
                        val brightFrac = veryBrightCount.toFloat() / sampledCount.toFloat()
                        if (meanLuma > 0.56f || brightFrac > 0.24f) {
                            val excess = (meanLuma - 0.50f).coerceAtLeast(0f) * 2.5f +
                                (brightFrac - 0.18f).coerceAtLeast(0f) * 1.35f
                            jpegFlashAutoEvTrim = (-excess).coerceIn(-1.25f, -0.20f)
                        }
                        AppLogger.i(
                            TAG,
                            "Flash JPEG luma check: mean=${"%.2f".format(meanLuma)} brightFrac=${"%.2f".format(brightFrac)} trim=${"%.2f".format(jpegFlashAutoEvTrim)}EV"
                        )
                    }
                    engine.openSession(nativePixels, srcW, srcH, 3, bytes)
                } finally {
                    bmp.recycle()
                }
            }

            session.use { s ->
                val dims = s.dimensions
                if (dims != null && dims.size >= 2 && dims[0] > 0 && dims[1] > 0) {
                    srcW = dims[0]
                    srcH = dims[1]
                }
                val crop = computeGateCrop(srcW, srcH, effectiveGate, effectiveZoom)
                val params = buildSpektraParamsJson(
                    recipe = recipe,
                    stock = stock,
                    isRaw = isRaw,
                    longEdge = previewLongEdge,
                    autoExposure = isRaw,
                    enableRebate = effectiveRebate,
                    frameNumber = frameNumber,
                    cropRect = crop,
                    captureUserEv = captureUserEv,
                    flashAutoEvTrim = jpegFlashAutoEvTrim,
                    captureIso = captureIso
                )
                s.setParams(params)

                // Official SpektraLab RFC-023 Scene-to-Paper Dynamic Range Solver:
                // When Smart Exposure "A" is ON, let the native C++ solver measure the exact
                // highlight/shadow boundaries of this film+paper and this scene.
                // SKIP on direct-flash JPEGs: flash already illuminates the subject cleanly, and lifting
                // shadows on a flash JPEG washes out dark tones into flat milky gray fog!
                if (recipe.smartExposureEnabled && !stock.isPositive && !(wasFlashFired && !isRaw)) {
                    applyOfficialSceneLatitudeFit(s, recipe, isRaw, captureAutoBiasEv, captureIso)
                }

                onProgress("Darkroom developing...")

                SpektraLabEngine.setExportExif(
                    exifSummary["make"] ?: android.os.Build.MANUFACTURER,
                    exifSummary["model"] ?: android.os.Build.MODEL,
                    exifSummary["datetime"] ?: SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date()),
                    exifSummary["shutter"] ?: "",
                    exifSummary["aperture"] ?: "",
                    exifSummary["iso"] ?: "",
                    exifSummary["focal"] ?: ""
                )

                val result = s.exportJpeg(outputJpegFile.absolutePath, 95, 0, "full")
                AppLogger.i(
                    TAG,
                    "SpektraLab export done: stock=${stock.stockId} isRaw=$isRaw flash=$wasFlashFired " +
                        "zoom=${"%.2f".format(effectiveZoom)} smartAE=${recipe.smartExposureEnabled} " +
                        "userEv=${"%.2f".format(captureUserEv)} autoBias=${"%.2f".format(captureAutoBiasEv)} " +
                        "flashTrim=${"%.2f".format(jpegFlashAutoEvTrim)} out=${result?.joinToString()}"
                )
            }

            engine.trimPool()
            if (isRaw) SpektraLabEngine.clearRawCache()

            // Blend filmStrength if < 0.99
            if (recipe.filmStrength < 0.98f && outputJpegFile.isFile && !isRaw) {
                onProgress("Blending film strength...")
                blendWithOriginal(sourceFile, outputJpegFile, recipe.filmStrength, effectiveGate, effectiveZoom)
            }
            // Lossless Single-Pass Post-Processing:
            // Fuses Kelvin WB + Apple Palette + Optical Tilt-Shift + White Border / Black Rebate into
            // ONE single decode & ONE single BufferedOutputStream JPEG write (eliminates up to 4 redundant
            // 12MP JPEG re-compression cycles — both faster AND higher image quality!).
            val needWb = kotlin.math.abs(recipe.warmth) > 0.015f || kotlin.math.abs(recipe.tint) > 0.015f
            val needApple = recipe.isApplePaletteActive
            val needTilt = recipe.tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF
            val needWhiteBorder = recipe.whiteBorderEnabled
            val needRebate = !needWhiteBorder && activeRebateStyle != app.spektracam.model.FilmRebateStyle.OFF
            if (outputJpegFile.isFile && (needWb || needApple || needTilt || needWhiteBorder || needRebate)) {
                val decoded = BitmapFactory.decodeFile(outputJpegFile.absolutePath)
                if (decoded != null) {
                    var working = if (decoded.isMutable) decoded else decoded.copy(Bitmap.Config.ARGB_8888, true).also { decoded.recycle() }
                    try {
                        if (needWb) {
                            onProgress("Calibrating white balance ${recipe.approxKelvin()}K...")
                            OpenDrtCameraEngine.applyKelvinWhiteBalanceToBitmap(working, recipe.warmth, recipe.tint)
                        }
                        if (needApple) {
                            onProgress("Applying Apple photographic style palette...")
                            ApplePaletteEngine.applyInPlace(working, recipe)
                        }
                        if (needTilt) {
                            onProgress("Rendering optical tilt-shift miniature depth of field...")
                            TiltShiftRenderer.applyTiltShiftInPlace(working, recipe, stock.isMonochrome)
                        }
                        if (needWhiteBorder) {
                            onProgress("Building gallery-ready white border...")
                            val framed = FilmBorderRenderer.applyGalleryWhiteBorder(
                                source = working,
                                includeExifPlate = recipe.whiteBorderExifEnabled,
                                stockLabel = stock.name,
                                exifCaption = formatWhiteBorderExifCaption(exifSummary),
                                signature = recipe.whiteBorderSignature,
                                exifMask = recipe.whiteBorderExifMask
                            )
                            if (framed !== working) {
                                working.recycle()
                                working = framed
                            }
                        } else if (needRebate) {
                            onProgress("Printing ${activeRebateStyle.shortLabel} film border...")
                            val rebated = FilmRebateRenderer.applyRebate(
                                source = working,
                                style = activeRebateStyle,
                                stockLabel = stock.name,
                                frameNumber = frameNumber
                            )
                            if (rebated !== working) {
                                working.recycle()
                                working = rebated
                            }
                        }
                        java.io.BufferedOutputStream(FileOutputStream(outputJpegFile), 65536).use { bos ->
                            working.compress(Bitmap.CompressFormat.JPEG, 96, bos)
                        }
                    } finally {
                        runCatching { if (!working.isRecycled) working.recycle() }
                    }
                }
            }
            outputJpegFile.isFile && outputJpegFile.length() > 0
        } catch (t: Throwable) {
            AppLogger.e(TAG, "SpektraLab developPhotoFile failed (isRaw=$isRaw stock=${stock.stockId})", t)
            false
        } finally {
            if (nativePixels != 0L) SpektraLabEngine.freePixels(nativePixels)
        }
    }

    /**
     * Calls official SpektraLab C++ RFC-023 `spk_scene_latitude` solver (exact wire format from
     * SAINTTaiYi/SpektraLab-Android MainActivity.java lines 30638-30684).
     * Automatically measures the medium's true shoulder/toe and the scene's highlight/shadow extremes,
     * pulling blown sky/sunset highlights cleanly into the paper shoulder and lifting dark foreground
     * buildings without any halo rings or fake HDR artifacts.
     */
    private fun applyOfficialSceneLatitudeFit(
        session: SpektraLabEngine.Session,
        recipe: FilmRecipe,
        isRaw: Boolean,
        captureAutoBiasEv: Float,
        captureIso: Int = 0
    ) {
        val (baseHlPull, baseShPull) = when (recipe.dynamicRangeLevel) {
            app.spektracam.model.DynamicRangeLevel.STANDARD -> 2.0 to 1.7
            app.spektracam.model.DynamicRangeLevel.STRONG -> 2.5 to 2.2
            app.spektracam.model.DynamicRangeLevel.EXTREME -> 3.0 to 2.6
        }
        // If live hardware highlight guard pulled EV down strongly (e.g. direct sunset / bright sky),
        // give the solver slightly extra shadow lift room so dark buildings come out balanced like native HDR!
        val extraShadow = if (captureAutoBiasEv <= -0.5f) ((-captureAutoBiasEv) * 0.45).coerceAtMost(0.9) else 0.0
        val hlPull = baseHlPull
        // On high-ISO indoor / night scenes, restrain shadow lift so dark skies & shadows stay rich & clean
        // instead of turning into lifted gray sensor noise! Daylight (ISO <= 350) stays 100% untouched v1.0.0.
        val rawShPull = (baseShPull + extraShadow).coerceAtMost(2.8)
        val shPull = when {
            captureIso > 800 -> rawShPull.coerceAtMost(0.35)
            captureIso > 350 -> (rawShPull * 0.55).coerceAtMost(1.0)
            else -> rawShPull
        }
        try {
            val req = String.format(
                Locale.US,
                "{\"highlight_pull_back\":%.3f,\"shadow_pull_back\":%.3f}",
                hlPull,
                shPull
            )
            val reply = session.sceneLatitude(req)
            if (reply != null && reply.isNotBlank()) {
                val root = JSONObject(reply)
                val fit = root.optJSONObject("fit")
                val delta = fit?.optJSONObject("params_delta")
                if (fit != null && fit.optBoolean("valid", false) && delta != null) {
                    val active = delta.optBoolean("scene_latitude_active", true)
                    val hk = delta.optDouble("scene_latitude_highlight_knee", 0.85)
                    val hr = delta.optDouble("scene_latitude_highlight_room", 0.0)
                    val sk = delta.optDouble("scene_latitude_shadow_knee", -1.2)
                    val sr = delta.optDouble("scene_latitude_shadow_room", 0.0)
                    val patch = String.format(
                        Locale.US,
                        "{\"contrast_mask_active\":false,\"scene_latitude_active\":%s," +
                            "\"scene_latitude_highlight_knee\":%.3f,\"scene_latitude_highlight_room\":%.3f," +
                            "\"scene_latitude_shadow_knee\":%.3f,\"scene_latitude_shadow_room\":%.3f}",
                        if (active) "true" else "false", hk, hr, sk, sr
                    )
                    session.setParams(patch)
                    AppLogger.i(
                        TAG,
                        "RFC-023 sceneLatitude fit OK (isRaw=$isRaw): active=$active hl=$hk/$hr sh=$sk/$sr"
                    )
                    return
                } else {
                    AppLogger.i(TAG, "RFC-023 sceneLatitude refused: ${fit?.optJSONArray("issues")}")
                }
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "RFC-023 sceneLatitude solver failed, using smooth fallback", t)
        }

        // Smooth zero-halo fallback if solver refused on an edge-case frame with strong highlight protection
        if (captureAutoBiasEv <= -0.4f) {
            runCatching {
                val fallback = String.format(
                    Locale.US,
                    "{\"contrast_mask_active\":false,\"scene_latitude_active\":true," +
                        "\"scene_latitude_norm\":\"power\",\"scene_latitude_highlight_knee\":0.70," +
                        "\"scene_latitude_highlight_room\":%.2f,\"scene_latitude_shadow_knee\":-0.80," +
                        "\"scene_latitude_shadow_room\":%.2f,\"scene_latitude_rolloff\":2.0," +
                        "\"scene_latitude_max_lift\":3.2}",
                    hlPull, shPull
                )
                session.setParams(fallback)
            }
        }
    }

    private suspend fun renderBitmapWithFotu(
        bitmap: Bitmap,
        recipe: FilmRecipe,
        stock: FilmStock,
        maxEdge: Int
    ): Bitmap? = fotuRenderMutex.withLock {
        val fotuDir = fotuResourcesDir ?: return@withLock null
        val tmpIn = File(context.cacheDir, "fotu_lut_in.jpg")
        val tmpOut = File(context.cacheDir, "fotu_lut_out.jpg")
        val tableCache = File(context.cacheDir, "fotu_tables").apply { mkdirs() }
        try {
            FileOutputStream(tmpIn).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it) }
            val medium = resolveFotuMedium(stock, recipe.paperId)
            val cfgDir = File(fotuDir, "cfg/${stock.stockId}/$medium")
            if (!cfgDir.isDirectory) return@withLock null
            val screenMedium = FotuFilm.SCREEN == medium
            val paperBin = FotuFilm.mediumBin(medium)
            val rc = FotuFilm.process(
                fotuDir.absolutePath,
                cfgDir.absolutePath + "/",
                tmpIn.absolutePath,
                tmpOut.absolutePath,
                stock.stockId,
                paperBin,
                maxEdge,
                screenMedium,
                recipe.exposureEv,
                0f, 0f, 1.0f, 0f, 0.96f, // saturation=1.0f, quality in [0,1] per fotufilm_codecs.h!
                recipe.warmth * 0.5f,
                recipe.tint * 0.5f,
                0f, 0f, 0f, 0f, 0f,
                tableCache.absolutePath + "/",
                cfgDir.absolutePath + "/",
                0f,
                "grain:0" // Disable stochastic grain during 3D LUT chart baking so 3D LUT is laboratory-smooth!
            )
            if (rc == 0 && tmpOut.isFile) {
                // Fotufilm writes Display P3 ICC profile; decode explicitly to sRGB via Skia CMS
                // so the 3D LUT texture in OpenGL matches fotufilm.com with 0% gamut washout!
                val opts = BitmapFactory.Options().apply {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
                    }
                }
                BitmapFactory.decodeFile(tmpOut.absolutePath, opts)
            } else {
                Log.w(TAG, "FotuFilm LUT render rc=$rc log=${FotuFilm.lastLog()}")
                null
            }
        } catch (t: Throwable) {
            Log.e(TAG, "FotuFilm LUT render error", t)
            null
        } finally {
            tmpIn.delete()
            tmpOut.delete()
        }
    }

    private suspend fun developFileWithFotu(
        sourceFile: File,
        isRaw: Boolean,
        outputJpegFile: File,
        recipe: FilmRecipe,
        stock: FilmStock,
        frameNumber: Int,
        exifSummary: Map<String, String> = emptyMap(),
        digitalZoomCrop: Float,
        wasFlashFired: Boolean,
        skipGateCrop: Boolean,
        onProgress: (String) -> Unit
    ): Boolean = fotuRenderMutex.withLock {
        val fotuDir = fotuResourcesDir ?: return@withLock false
        val tableCache = File(context.cacheDir, "fotu_tables").apply { mkdirs() }
        val tmpOut = File(context.cacheDir, "fotu_dev_${System.nanoTime()}.jpg")
        var tmpCleanIn: File? = null
        try {
            val medium = resolveFotuMedium(stock, recipe.paperId)
            val cfgDir = File(fotuDir, "cfg/${stock.stockId}/$medium")
            if (!cfgDir.isDirectory) {
                Log.e(TAG, "Missing Fotufilm cfg dir: ${cfgDir.absolutePath}")
                return@withLock false
            }
            val captureIso = ImageQualityDenoiser.parseExifIso(exifSummary)
            val fotuInputFile = if (!isRaw && captureIso >= 400) {
                onProgress("Optimizing low-light noise reduction...")
                val dec = decodeUprightBitmap(sourceFile)
                if (dec != null) {
                    val mut = if (dec.isMutable) dec else dec.copy(Bitmap.Config.ARGB_8888, true).also { dec.recycle() }
                    try {
                        ImageQualityDenoiser.denoiseBitmapInPlace(mut, captureIso)
                        val cleaned = File(context.cacheDir, "fotu_clean_${System.nanoTime()}.jpg")
                        FileOutputStream(cleaned).use { mut.compress(Bitmap.CompressFormat.JPEG, 98, it) }
                        tmpCleanIn = cleaned
                        cleaned
                    } finally {
                        mut.recycle()
                    }
                } else sourceFile
            } else sourceFile

            onProgress("Developing silver-halide film...")
            val screenMedium = FotuFilm.SCREEN == medium
            val paperBin = FotuFilm.mediumBin(medium)
            val (rawFotuHi, rawFotuSh) = when {
                wasFlashFired -> -0.18f to 0f // Direct flash: protect highlights without washing out rich shadows
                recipe.smartExposureEnabled -> when (recipe.dynamicRangeLevel) {
                    app.spektracam.model.DynamicRangeLevel.STANDARD -> -0.18f to 0.20f
                    app.spektracam.model.DynamicRangeLevel.STRONG -> -0.35f to 0.38f
                    app.spektracam.model.DynamicRangeLevel.EXTREME -> -0.55f to 0.55f
                }
                else -> 0f to 0f
            }
            // Restrain shadow lifting on high-ISO night shots so dark tones remain clean & punchy
            val fotuHi = rawFotuHi
            val fotuSh = if (captureIso >= 600) rawFotuSh * 0.30f else rawFotuSh
            val fotuLongEdge = if (queryAvailableRamBytes() >= 2_200_000_000L) 3072 else 2560
            val rc = FotuFilm.process(
                fotuDir.absolutePath,
                cfgDir.absolutePath + "/",
                fotuInputFile.absolutePath,
                tmpOut.absolutePath,
                stock.stockId,
                paperBin,
                fotuLongEdge, // Crisp 3072px on modern phones, safe 2560px on low-RAM phones
                screenMedium,
                recipe.exposureEv,
                fotuHi, fotuSh, 1.0f, 0f, 0.96f, // saturation=1.0f, quality in [0,1] per fotufilm_codecs.h!
                0f,
                0f,
                recipe.halationAmount * 0.35f,
                0f, 0f, 0f, 0f,
                tableCache.absolutePath + "/",
                cfgDir.absolutePath + "/",
                0f,
                ""
            )
            if (rc != 0 || !tmpOut.isFile) {
                Log.e(TAG, "FotuFilm develop failed rc=$rc log=${FotuFilm.lastLog()}")
                return@withLock false
            }
            onProgress("Applying gate crop and edge marks...")
            val rawBmp = decodeUprightBitmap(tmpOut) ?: return@withLock false
            try {
                val needMut = kotlin.math.abs(recipe.warmth) > 0.015f ||
                    kotlin.math.abs(recipe.tint) > 0.015f ||
                    recipe.isApplePaletteActive ||
                    recipe.tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF
                val mutableBmp = if (needMut) {
                    (if (rawBmp.isMutable) rawBmp else rawBmp.copy(Bitmap.Config.ARGB_8888, true)).also {
                        if (kotlin.math.abs(recipe.warmth) > 0.015f || kotlin.math.abs(recipe.tint) > 0.015f) {
                            OpenDrtCameraEngine.applyKelvinWhiteBalanceToBitmap(it, recipe.warmth, recipe.tint)
                        }
                        if (recipe.isApplePaletteActive) {
                            onProgress("Applying Apple photographic style palette...")
                            ApplePaletteEngine.applyInPlace(it, recipe)
                        }
                        if (recipe.tiltShiftMode != app.spektracam.model.TiltShiftMode.OFF) {
                            onProgress("Rendering optical tilt-shift miniature depth of field...")
                            TiltShiftRenderer.applyTiltShiftInPlace(it, recipe, stock.isMonochrome)
                        }
                    }
                } else rawBmp
                val processed = FilmBorderRenderer.applyGateBorderAndDate(
                    source = mutableBmp,
                    gate = if (skipGateCrop) FilmGate.FULL else recipe.gate,
                    rebateEnabled = recipe.activeRebateStyle != app.spektracam.model.FilmRebateStyle.OFF,
                    rebateStyle = recipe.activeRebateStyle,
                    whiteBorderEnabled = recipe.whiteBorderEnabled,
                    whiteBorderExifEnabled = recipe.whiteBorderExifEnabled,
                    whiteBorderSignature = recipe.whiteBorderSignature,
                    whiteBorderExifMask = recipe.whiteBorderExifMask,
                    exifCaption = formatWhiteBorderExifCaption(exifSummary),
                    dateStampStyle = recipe.dateStampStyle,
                    stockLabel = stock.name,
                    frameNumber = frameNumber,
                    digitalZoomCrop = if (skipGateCrop) 1.0f else digitalZoomCrop.coerceIn(1.0f, 3.8f)
                )
                try {
                    java.io.BufferedOutputStream(FileOutputStream(outputJpegFile), 65536).use { out ->
                        processed.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    }
                } finally {
                    if (processed !== mutableBmp) processed.recycle()
                    if (mutableBmp !== rawBmp) mutableBmp.recycle()
                }
            } finally {
                rawBmp.recycle()
            }
            outputJpegFile.isFile && outputJpegFile.length() > 0
        } catch (t: Throwable) {
            Log.e(TAG, "FotuFilm developPhotoFile error", t)
            false
        } finally {
            tmpOut.delete()
            runCatching { tmpCleanIn?.delete() }
        }
    }

    private fun queryAvailableRamBytes(): Long = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        mi.availMem
    }.getOrDefault(0L)

    private fun findFotuFallbackStock(spkStock: FilmStock): FilmStock? {
        val mappedId = SPEKTRA_TO_FOTU_FALLBACK[spkStock.stockId] ?: return null
        return _stocks.value.firstOrNull { it.engine == EngineType.FOTUFILM && it.stockId == mappedId }
    }

    private fun formatWhiteBorderExifCaption(exif: Map<String, String>): String {
        val parts = mutableListOf<String>()
        val focal = exif["framelineMm"]?.takeIf { it.isNotBlank() }?.let { "${it}mm" }
            ?: exif["focal"]?.takeIf { it.isNotBlank() }
        if (focal != null) parts.add(focal)
        exif["aperture"]?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        exif["shutter"]?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        exif["iso"]?.takeIf { it.isNotBlank() }?.let { parts.add("ISO $it") }
        return if (parts.isNotEmpty()) {
            parts.joinToString("  ·  ")
        } else {
            SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
        }
    }

    private suspend fun developWithFotuSpectralFallback(
        sourceFile: File,
        isRaw: Boolean,
        outputJpegFile: File,
        recipe: FilmRecipe,
        spkStock: FilmStock,
        frameNumber: Int,
        exifSummary: Map<String, String>,
        digitalZoomCrop: Float,
        wasFlashFired: Boolean,
        skipGateCrop: Boolean,
        onProgress: (String) -> Unit
    ): Boolean {
        val fotuTwin = findFotuFallbackStock(spkStock) ?: return false
        AppLogger.w(TAG, "Falling back to Fotufilm Halide CPU spectral engine: ${spkStock.stockId} -> ${fotuTwin.stockId} (isRaw=$isRaw)")
        onProgress("Auto-switching to CPU spectral develop (${spkStock.name})...")
        var tempRawJpeg: File? = null
        return try {
            val inputForFotu = if (isRaw) {
                val bmp = DoubleExposureEngine.decodeRawOriginalUpright(sourceFile, maxEdge = 3200) ?: return false
                val tmp = File(context.cacheDir, "raw_cpu_fb_${System.nanoTime()}.jpg")
                tempRawJpeg = tmp
                try {
                    FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 96, it) }
                } finally {
                    bmp.recycle()
                }
                tmp
            } else {
                sourceFile
            }
            developFileWithFotu(
                sourceFile = inputForFotu,
                isRaw = false,
                outputJpegFile = outputJpegFile,
                recipe = recipe.copy(paperId = fotuTwin.defaultPaperId),
                stock = fotuTwin,
                frameNumber = frameNumber,
                exifSummary = exifSummary,
                digitalZoomCrop = digitalZoomCrop,
                wasFlashFired = wasFlashFired,
                skipGateCrop = skipGateCrop,
                onProgress = onProgress
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Fotufilm CPU spectral fallback failed for ${spkStock.stockId}", t)
            false
        } finally {
            runCatching { tempRawJpeg?.delete() }
        }
    }

    /**
     * Authentic darkroom paper pairing per Fotufilm emulsion (fotufilm.com) so cinema, portrait,
     * consumer, Fuji, and Lomo stocks each print on their real-world optical paper instead of
     * collapsing every negative onto a single generic Crystal Archive medium.
     */
    private fun authenticFotuDefaultMedium(stockId: String): String = when {
        stockId in FotuFilm.DIRECT_READ -> FotuFilm.SCREEN
        stockId in setOf("vision500t", "vision250d", "cinestill800t", "cinestill400d", "verita200d") -> "vision-2383"
        stockId in setOf("eterna500", "eternavivid500", "f64d", "reala500d") -> "eterna-cp-3521xd"
        stockId in setOf("portra400", "ektar100", "aerocolor2460") -> "endura-premier"
        stockId in setOf("gold200", "ultramax400", "kodacolor100") -> "ektacolor-edge"
        stockId in setOf("lomochromemetropolis", "lomochromepurple", "lomochrometurquoise", "lomocolor100", "phoenix200") -> "agfa-cp30"
        else -> FotuFilm.defaultMedium(stockId)
    }

    private fun resolveFotuMedium(stock: FilmStock, requestedPaper: String): String {
        val valid = papersFor(stock).map { it.id }
        if (requestedPaper in valid) return requestedPaper
        val authentic = authenticFotuDefaultMedium(stock.stockId)
        return if (authentic in valid) authentic else FotuFilm.defaultMedium(stock.stockId)
    }

    private fun buildSpektraParamsJson(
        recipe: FilmRecipe,
        stock: FilmStock,
        isRaw: Boolean,
        longEdge: Int,
        autoExposure: Boolean,
        enableRebate: Boolean,
        frameNumber: Int,
        cropRect: FloatArray,
        captureUserEv: Float = 0f,
        flashAutoEvTrim: Float = 0f,
        captureIso: Int = 0
    ): String {
        val scanMedium = recipe.paperId == "__scan__" || stock.isPositive
        val validPapers = _spkPapers.value.map { it.id }
        val paper = when {
            recipe.paperId in validPapers -> recipe.paperId
            stock.defaultPaperId in validPapers -> stock.defaultPaperId
            else -> "kodak_portra_endura"
        }
        val dateText = SimpleDateFormat("''yy MM dd", Locale.US).format(Date())
        val canRebate = enableRebate && recipe.gate != FilmGate.FULL

        // 100% Verbatim v1.0.0 proven film color science:
        // - RAW ALWAYS uses auto_exposure_method = "protect_highlights" (never "balanced" which clips bright sky!)
        // - If the user manually dragged EV on the viewfinder while shooting RAW, honor a proportional EV offset
        //   inside SpektraLab so auto_exposure never undoes the user's deliberate underexposure on sunsets!
        // - For flash JPEGs that are still slightly hot close-up, apply smooth protective flashAutoEvTrim.
        val useAutoMeter = isRaw && autoExposure
        val rawUserEvCarry = if (isRaw && kotlin.math.abs(captureUserEv) > 0.1f) {
            (captureUserEv * 0.65f).coerceIn(-1.5f, 1.5f)
        } else 0f
        val finalEvComp = (recipe.exposureEv + rawUserEvCarry + flashAutoEvTrim).coerceIn(-2.5f, 2.5f)

        val effectiveHalationActive = if (isRaw) recipe.halationAmount > 0.02f else recipe.halationAmount > 0.35f
        val effectiveHalationAmount = when {
            isRaw && recipe.smartExposureEnabled -> (recipe.halationAmount * 0.45f).toDouble()
            isRaw -> (recipe.halationAmount * 0.8f).toDouble()
            else -> ((recipe.halationAmount - 0.30f).coerceAtLeast(0f) * 0.50f).toDouble()
        }

        val obj = JSONObject().apply {
            put("film_stock", stock.stockId)
            put("print_stock", paper)
            put("input_color_space", if (isRaw) "ProPhoto RGB" else "sRGB")
            put("input_cctf_decoding", !isRaw)
            put("output_color_space", "sRGB")
            put("output_cctf_encoding", true)
            put("scan_film", scanMedium)
            put("auto_exposure", useAutoMeter)
            put("auto_exposure_method", if (useAutoMeter) "protect_highlights" else "balanced")
            put("exposure_compensation_ev", finalEvComp.toDouble())
            put("print_exposure", 1.0)
            put("preview_long_edge", longEdge.coerceIn(800, 4096))
            put("grain_active", recipe.grainAmount > 0.02f)
            val highIsoGrainScale = if (captureIso >= 800) 0.65f else 1.0f
            put("grain_amount", (recipe.grainAmount * 0.7f * highIsoGrainScale).toDouble())
            put("grain_sublayers_active", !stock.isMonochrome)
            put("halation_active", effectiveHalationActive)
            put("halation_amount", effectiveHalationAmount)
            // Keep energy-preserving halation blend & disable synthetic +EV highlight headroom inflation:
            // CineStill 800T is the ONLY stock with antihalation="no" (back_reflection=true), where
            // node_headroom (spk_highlight_headroom) + halation_additive=true synthetically multiplies
            // daytime bright/overcast skies by +4..+6 EV into a giant nuclear white orb! Setting
            // halation_headroom_ev=0.0, halation_boost_ev=0.0, and halation_additive=false preserves
            // 100% of CineStill 800T's Vision3 500T color science and natural physical red halation
            // on genuine bright light sources while keeping daytime skies 100% smooth and unclipped!
            put("halation_additive", false)
            put("halation_headroom_ev", 0.0)
            put("halation_boost_ev", 0.0)
            // Restore 100% pure upstream andreavolpato/spektrafilm emulsion dye chemistry!
            // libspektrafilm_engine.so defaults hue_correction=1.0 which rotates every stock back into one generic sRGB palette.
            put("hue_correction", 0.0)
            put("dir_couplers_active", true)
            put("dir_couplers_amount", 1.0)
            put("scanner_white_correction", !scanMedium)
            put("scanner_black_correction", !scanMedium)
            put("extended_dynamic_range", paper != "ilford_multigrade_iv_rc")
            put("m_filter_shift", 0.0)
            put("y_filter_shift", 0.0)
            put("filter_shift_scale", 1.0)
            put("geometry_crop_x", cropRect[0].toDouble())
            put("geometry_crop_y", cropRect[1].toDouble())
            put("geometry_crop_w", cropRect[2].toDouble())
            put("geometry_crop_h", cropRect[3].toDouble())
            put("overscan_active", canRebate)
            put("overscan_format", recipe.gate.spkGateId)
            put("overscan_edge_text", stock.name.uppercase(Locale.US))
            put("overscan_frame_number", frameNumber.toDouble())
            put("overscan_mode", "strip")
            put("overscan_gate", "auto")
            put("overscan_holes", "white")
            put("overscan_carrier", "none")
            put("date_imprint_active", recipe.dateStampStyle != DateStampStyle.OFF)
            put("date_imprint_text", if (recipe.dateStampStyle != DateStampStyle.OFF) dateText else "")
            put("date_imprint_style", recipe.dateStampStyle.spkStyle)
            put("date_imprint_placement", "frame")
            put("date_imprint_corner", "br")
        }
        return obj.toString()
    }

    /**
     * Pre-emulsion conditioning for 8-bit smartphone ISP JPEGs ONLY (never touches 12-bit RAW):
     * - Daylight / ambient (isFlash = false): pulls back ISP over-saturation (0.87x) and rolls off
     *   0.72..1.0 -> 0.72..0.86 to match v1.0.0 RAW protect_highlights ceiling.
     * - Direct flash (isFlash = true): uses crisp higher knee (0.85) & richer saturation (0.93x) so
     *   flash prints keep snappy contrast and clean whites instead of dull flat gray ceilings.
     */
    private fun conditionIspJpegRow(row: IntArray, isFlash: Boolean = false) {
        conditionIspJpegRowRange(row, row.size, isFlash)
    }

    private fun conditionIspJpegRowRange(row: IntArray, count: Int, isFlash: Boolean = false) {
        val inv255 = 1f / 255f
        val knee = if (isFlash) 0.85f else 0.72f
        val span = 1f - knee
        val satScale = if (isFlash) 0.93f else 0.87f
        for (i in 0 until count) {
            val p = row[i]
            var r = ((p shr 16) and 0xFF) * inv255
            var g = ((p shr 8) and 0xFF) * inv255
            var b = (p and 0xFF) * inv255

            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            r = (luma + (r - luma) * satScale).coerceIn(0f, 1f)
            g = (luma + (g - luma) * satScale).coerceIn(0f, 1f)
            b = (luma + (b - luma) * satScale).coerceIn(0f, 1f)

            val peak = maxOf(r, maxOf(g, b))
            if (peak > knee) {
                val t = (peak - knee) / span
                val newPeak = knee + span * (t / (1f + t))
                val scale = newPeak / peak
                r *= scale
                g *= scale
                b *= scale
            }

            val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
            val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
            val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
            row[i] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }

    private fun computeGateCrop(
        srcW: Int,
        srcH: Int,
        gate: FilmGate,
        digitalZoomCrop: Float = 1.0f
    ): FloatArray {
        val base = if (srcW <= 0 || srcH <= 0 || gate == FilmGate.FULL) {
            floatArrayOf(0f, 0f, 1f, 1f)
        } else {
            val srcRatio = srcW.toFloat() / srcH.toFloat()
            val targetRatio = if (gate.isPanoramic) {
                gate.aspectW / gate.aspectH
            } else if (srcW >= srcH) {
                maxOf(gate.aspectW, gate.aspectH) / minOf(gate.aspectW, gate.aspectH)
            } else {
                minOf(gate.aspectW, gate.aspectH) / maxOf(gate.aspectW, gate.aspectH)
            }
            if (srcRatio > targetRatio) {
                val w = (targetRatio / srcRatio).coerceIn(0.05f, 1f)
                floatArrayOf((1f - w) * 0.5f, 0f, w, 1f)
            } else {
                val h = (srcRatio / targetRatio).coerceIn(0.05f, 1f)
                floatArrayOf(0f, (1f - h) * 0.5f, 1f, h)
            }
        }
        val z = digitalZoomCrop.coerceIn(1.0f, 3.8f)
        if (z <= 1.01f) return base
        val zw = (base[2] / z).coerceIn(0.10f, base[2])
        val zh = (base[3] / z).coerceIn(0.10f, base[3])
        val zx = base[0] + (base[2] - zw) * 0.5f
        val zy = base[1] + (base[3] - zh) * 0.5f
        return floatArrayOf(zx, zy, zw, zh)
    }

    private fun applyKelvinWhiteBalanceToFile(jpegFile: File, warmth: Float, tint: Float) {
        val src = decodeUprightBitmap(jpegFile) ?: return
        val mutable = src.copy(Bitmap.Config.ARGB_8888, true)
        src.recycle()
        try {
            OpenDrtCameraEngine.applyKelvinWhiteBalanceToBitmap(mutable, warmth, tint)
            FileOutputStream(jpegFile).use { fos ->
                mutable.compress(Bitmap.CompressFormat.JPEG, 95, fos)
            }
        } finally {
            mutable.recycle()
        }
    }

    private fun decodeUprightBitmap(file: File): Bitmap? {
        // Explicit sRGB target ensures Display P3 JPEGs (e.g. Fotufilm output & P3 album photos)
        // are properly color-managed by Skia CMS instead of washing out when saved to sRGB JPEG!
        val opts = BitmapFactory.Options().apply {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
            }
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val exif = try { ExifInterface(file.absolutePath) } catch (_: Throwable) { null }
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }

    private fun blendWithOriginal(
        originalFile: File,
        developedFile: File,
        strength: Float,
        gate: FilmGate = FilmGate.FULL,
        digitalZoomCrop: Float = 1.0f
    ) {
        val dev = BitmapFactory.decodeFile(developedFile.absolutePath) ?: return
        val origRaw = decodeUprightBitmap(originalFile) ?: run { dev.recycle(); return }
        val origCropped = FilmBorderRenderer.cropToGate(origRaw, gate, digitalZoomCrop)
        if (origCropped !== origRaw) origRaw.recycle()
        val orig = Bitmap.createScaledBitmap(origCropped, dev.width, dev.height, true)
        if (orig !== origCropped) origCropped.recycle()
        try {
            val w = dev.width
            val h = dev.height
            val dRow = IntArray(w)
            val oRow = IntArray(w)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val s = strength.coerceIn(0f, 1f)
            val inv = 1f - s
            for (y in 0 until h) {
                dev.getPixels(dRow, 0, w, 0, y, w, 1)
                orig.getPixels(oRow, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val dp = dRow[x]
                    val op = oRow[x]
                    val r = (((dp shr 16) and 0xFF) * s + ((op shr 16) and 0xFF) * inv).roundToInt().coerceIn(0, 255)
                    val g = (((dp shr 8) and 0xFF) * s + ((op shr 8) and 0xFF) * inv).roundToInt().coerceIn(0, 255)
                    val b = ((dp and 0xFF) * s + (op and 0xFF) * inv).roundToInt().coerceIn(0, 255)
                    dRow[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                out.setPixels(dRow, 0, w, 0, y, w, 1)
            }
            FileOutputStream(developedFile).use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            out.recycle()
        } finally {
            dev.recycle()
            orig.recycle()
        }
    }

    private fun unpackAssetTree(assetPath: String, destDir: File, version: String) {
        val stamp = File(destDir, ".unpacked-$version")
        if (stamp.isFile && File(destDir, "stock_catalog.json").isFile) return
        copyAssetRecursive(assetPath, destDir)
        stamp.parentFile?.mkdirs()
        stamp.writeText(BuildConfig.VERSION_NAME)
    }

    private fun copyAssetRecursive(assetPath: String, dest: File) {
        val children = context.assets.list(assetPath)
        if (children == null || children.isEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 65536)
                }
            }
            return
        }
        if (!dest.isDirectory) dest.mkdirs()
        for (child in children) {
            copyAssetRecursive("$assetPath/$child", File(dest, child))
        }
    }

    private fun inferBrand(name: String, id: String): String = when {
        name.contains("Kodak", true) || id.contains("kodak") -> "Kodak"
        name.contains("Fuji", true) || id.contains("fuji") -> "Fujifilm"
        name.contains("Ilford", true) || id.contains("ilford") -> "Ilford"
        name.contains("CineStill", true) || id.contains("cinestill") -> "CineStill"
        name.contains("Agfa", true) || id.contains("agfa") -> "Agfa"
        name.contains("Lomo", true) || id.contains("lomo") -> "Lomography"
        name.contains("Harman", true) || id.contains("phoenix") -> "Harman"
        else -> "Classic"
    }

    private fun brandColor(brand: String): Long = when {
        brand.contains("Kodak", true) -> 0xFFF2B705
        brand.contains("Fuji", true) -> 0xFF2FA86E
        brand.contains("Ilford", true) -> 0xFFB8C0CC
        brand.contains("CineStill", true) -> 0xFFE04832
        brand.contains("Lomo", true) -> 0xFFA86BF2
        brand.contains("Agfa", true) -> 0xFFE87A2E
        brand.contains("Harman", true) -> 0xFFE66130
        else -> 0xFFD4A359
    }
}
