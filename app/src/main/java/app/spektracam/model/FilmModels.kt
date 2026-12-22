// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.model

import java.util.UUID

enum class EngineType(val displayName: String, val shortBadge: String) {
    OPEN_CAMERA("Digital Direct", "Direct"),
    SPEKTRALAB("Darkroom Film", "Darkroom"),
    FOTUFILM("Silver-Halide Film", "Silver"),
    CUSTOM_LUT("Custom LUT", "LUT");

    val isDirectDigital: Boolean
        get() = this == OPEN_CAMERA || this == CUSTOM_LUT
}

enum class FilmCategory(val label: String) {
    RECOMMENDED("Featured"),
    ALL("All"),
    CLEAR_AIRY("Clear Everyday"),
    RETRO_CAM("Classic Camera"),
    FUJI_SIM("Fuji Color"),
    CINE_MOOD("Cine Light"),
    COLOR_NEG("Color Negative"),
    BW("B&W"),
    SLIDE("Reversal"),
    CINE("Cine Film"),
    INSTANT("Instant")
}

/**
 * Curated Recommended Looks order — led by flagship CineStill 800T & Fujifilm C200,
 * followed by top datasheet-measured Spectral 3D LUTs (Agfa Vista 100, Natura 1600, FP-100C, etc.)
 * and classic physical spectral darkroom & silver-halide film stocks.
 */
object RecommendedLookCatalog {
    val ORDERED_UIDS: List<String> = listOf(
        // Flagship Physical Darkroom Classics (#1 & #2)
        "spk:cinestill_800t",
        "spk:fujifilm_c200",
        // Top Datasheet-Measured Spectral 3D LUTs
        "lut:sfl_agfa_vista_100",
        "lut:sfl_fuji_natura_1600",
        "lut:sfl_fuji_fp100c",
        "lut:sfl_portra800_duraflex",
        "lut:sfl_vision3_3513di",
        "lut:sfl_fuji_pro_160s",
        "lut:sfl_eterna_vivid_3523",
        "lut:sfl_ektachrome_radiance",
        "lut:sfl_kodak_5277_320t",
        "lut:sfl_kodak_vericolor_iii",
        // Classic Physical Spectral Darkroom & Silver-Halide Stocks
        "spk:kodak_portra_400",
        "spk:kodak_gold_200",
        "spk:kodak_vision3_200t",
        "spk:fujifilm_pro_400h",
        "fotu:vision250d",
        "spk:ilford_hp5_plus_400"
    )
}

enum class ShootingMode(val label: String, val shortLabel: String) {
    PHOTO("Photo", "Capture"),
    LIVE_PHOTO("Live", "Live"),
    VIDEO("Video", "Video")
}

enum class ShutterTimerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC_3(3, "3s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s")
}

enum class ShutterSoundProfile(
    val label: String,
    val subtitle: String,
    val isSilent: Boolean = false
) {
    LEICA_M("Rangefinder cloth", "Light, low and close to a rangefinder cloth shutter"),
    SLR_FM2("Classic SLR", "Bright and crisp with mirror-slap character"),
    MEDIUM_FORMAT("Medium-format leaf", "Deep and solid, like a medium-format leaf shutter"),
    COMPACT_GR("Pocket street", "Very short and tight for quick street shots"),
    RETRO_CCD("Retro compact", "Light and crisp, like an old compact camera beep"),
    SILENT("Silent", "Shutter sound off for quiet shooting", isSilent = true)
}

enum class VideoCodecFormat(
    val label: String,
    val shortLabel: String,
    val mimeType: String
) {
    HEVC("HEVC (H.265 · Recommended)", "HEVC", "video/hevc"),
    AVC("AVC (H.264 · Wide compatibility)", "H.264", "video/avc")
}

enum class VideoBitratePreset(
    val label: String,
    val shortLabel: String,
    val scaleFactor: Float
) {
    STANDARD("Standard", "Standard", 1.0f),
    HIGH("High Quality", "High Quality", 1.50f),
    MAX("Ultra Max", "Ultra", 2.20f),
    CUSTOM("Custom", "Custom", 1.0f)
}

enum class VideoResolution(
    val label: String,
    val longEdgePx: Int,
    val baseBitrate30Fps: Int
) {
    HD_720("720P", 1280, 12_000_000),
    FHD_1080("1080P", 1920, 24_000_000),
    UHD_4K("4K", 3840, 55_000_000);

    fun bitrateFor(
        fps: VideoFrameRate,
        preset: VideoBitratePreset = VideoBitratePreset.MAX,
        customMbps: Int = 60
    ): Int {
        if (preset == VideoBitratePreset.CUSTOM) {
            return customMbps.coerceIn(10, 150) * 1_000_000
        }
        val fpsFactor = when (fps) {
            VideoFrameRate.FPS_24 -> 0.90f
            VideoFrameRate.FPS_30 -> 1.00f
            VideoFrameRate.FPS_60 -> 1.48f
        }
        return (baseBitrate30Fps * fpsFactor * preset.scaleFactor).toInt()
            .coerceIn(8_000_000, 150_000_000)
    }
}

enum class VideoFrameRate(val label: String, val shortLabel: String, val fps: Int) {
    FPS_24("24fps · Cinematic", "24", 24),
    FPS_30("30fps · Standard", "30", 30),
    FPS_60("60fps · Smooth", "60", 60)
}

data class FilmCatalogMemory(
    val engineFilter: EngineType? = null,
    val categoryFilter: FilmCategory = FilmCategory.RECOMMENDED,
    val favoritesOnly: Boolean = false,
    val recentsOnly: Boolean = false,
    val hasUserVisited: Boolean = false
)

data class FilmStock(
    val uid: String,           // "drt:<id>", "spk:<id>", or "fotu:<id>"
    val engine: EngineType,
    val stockId: String,       // engine-native id
    val name: String,
    val brand: String,
    val subtitle: String,
    val category: FilmCategory,
    val defaultPaperId: String,
    val isPositive: Boolean,
    val isMonochrome: Boolean,
    val isReflection: Boolean,
    val accentColorHex: Long
)

data class PaperMedium(
    val id: String,
    val name: String,
    val engine: EngineType
)

enum class FilmGate(
    val id: String,
    val spkGateId: String,
    val label: String,
    val shortLabel: String,
    val aspectW: Float,
    val aspectH: Float,
    val isPanoramic: Boolean = false
) {
    FULL("full", "135", "Full 3:4", "3:4", 3f, 4f),
    GATE_135("135", "135", "135 Full-frame 2:3", "135", 2f, 3f),
    GATE_6X6("120_6x6", "120_6x6", "120 6×6 Square", "6×6", 1f, 1f),
    GATE_6X7("120_6x7", "120_6x7", "120 6×7 Medium", "6×7", 6f, 7f),
    GATE_XPAN("135_xpan", "135_xpan", "XPan Wide 65:24", "XPAN", 65f, 24f, isPanoramic = true),
    GATE_HALF("135_half", "135_half", "135 Half-frame 3:4", "HALF", 3f, 4f)
}

enum class CapturePipelineMode(val label: String, val shortLabel: String) {
    SPECTRAL_RAW("RAW Lossless Negative", "RAW"),
    FAST_LUT("Fast JPEG Output", "JPG")
}

enum class CameraUiStyle(val label: String, val shortLabel: String) {
    RANGEFINDER("Minimal UI", "Minimal"),
    SKEUOMORPHIC("Retro Camera", "Retro")
}

enum class DateStampStyle(val id: String, val spkStyle: String, val label: String) {
    OFF("off", "lcd", "Off"),
    LCD("lcd", "lcd", "Digital"),
    DOT("dot", "dot", "Dot-matrix date")
}

/**
 * 1:1 Authentic Archival Film Rebate & Black Border Library (v2.4.0):
 * Covers every iconic real-world 35mm, 120 medium-format, XPan panoramic, half-frame,
 * 4x5 large-format sheet film, hand-filed darkroom negative carrier, Polaroid matte black,
 * and contact-sheet rebate!
 */
enum class FilmRebateStyle(
    val id: String,
    val label: String,
    val shortLabel: String,
    val desc: String
) {
    OFF("off", "No Border", "Off", "No border — full frame output"),
    KODAK_35MM("kodak_35mm", "Kodak 135 Sprockets", "Kodak135", "True 35mm KS-1870 sprockets, amber-orange edge print and DX edge codes"),
    FUJI_35MM("fuji_35mm", "Fuji 135 Sprockets", "Fuji135", "True Fuji emerald edge codes, 135 sprockets and frame numbers"),
    CINESTILL_ECN2("cinestill_ecn2", "Cine ECN-2", "Cine35", "BH cine sprockets, red-orange Keykode numbers and base halation"),
    ILFORD_BW("ilford_bw", "Ilford B&W 135", "Ilford", "Classic B&W silver-halide 135 sprockets with white edge marks"),
    HASSELBLAD_6X6("hasselblad_6x6", "Hasselblad V-Notch", "Hasselblad6×6", "1:1 recreation of the classic twin V notches on the left side of a Hasselblad A12 back"),
    MAMIYA_6X7("mamiya_6x7", "Mamiya 120 Medium Format", "120Medium", "Borderless 120 medium-format edge with classic triangular frame numbers"),
    XPAN_PANO("xpan_pano", "XPan Twin-Sprocket", "XPan", "65×24 ultra-wide panoramic strip with doubled 35mm sprockets"),
    HALF_FRAME_135("half_frame_135", "Half-frame 135", "Half135", "Classic half-frame vertical sprockets with twin half-frame numbers"),
    LARGE_FORMAT_4X5("large_format_4x5", "4×5 Sheet Film", "4×5Sheet", "Large-format holder corner notches and darkroom notch codes"),
    DARKROOM_FILED("darkroom_filed", "Hand-Filed Darkroom Border", "Hand-filed", "A rough, natural border in tribute to hand-filed Magnum carriers"),
    POLAROID_BLACK("polaroid_black", "Polaroid Matte Black Frame", "Polaroid black", "1:1 recreation of the Polaroid 600 wide-chin matte black paper frame"),
    CONTACT_SHEET("contact_sheet", "Contact Sheet Strip", "Sheet strip", "Classic darkroom contact strip with roll number and red grease-pencil select marks")
}

enum class FlashMode(val label: String) {
    OFF("Off"),
    AUTO("Auto Flash"),
    ON("Fill Flash"),
    TORCH("Torch On")
}

enum class DynamicRangeLevel(val tierIndex: Int, val label: String) {
    STANDARD(1, "Standard"),
    STRONG(2, "Brighter"),
    EXTREME(3, "High Contrast Scene")
}

enum class DoubleExposureMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val desc: String,
    val shaderIndex: Int
) {
    ADDITIVE("additive", "Film Add Light", "Add Light", "Simulates a second film exposure with natural highlight roll-off", 0),
    SCREEN("screen", "Silhouette Screen", "Silhouette", "The second image shows through dark silhouettes — good for portraits", 1),
    BRIGHT("bright", "Highlight Screen", "Highlights", "Keeps the brighter parts of both frames — good for night scenes and lights", 2),
    DARK("dark", "Shadow Multiply", "Shadow", "Keeps darker contours and textures — good for foliage shadows and building silhouettes", 3),
    AVERAGE("average", "Soft Blend", "Blend", "Blends both frames evenly by weight with gentle gradation", 4)
}

data class DoubleExposureState(
    val enabled: Boolean = false,
    val firstFramePath: String? = null,
    val firstFrameCropZoom: Float = 1.0f,
    val firstFrameFromGallery: Boolean = false,
    val mode: DoubleExposureMode = DoubleExposureMode.ADDITIVE,
    val balance: Float = 0.50f,
    val flipFirstHorizontal: Boolean = false
) {
    val hasFirstFrame: Boolean get() = firstFramePath != null
}

data class CameraLensOption(
    val id: String,
    val label: String,
    val cameraId: String,
    val zoomRatio: Float,
    val focalEqMm: Int,
    val physicalCameraId: String? = null,
    val isOpticalNative: Boolean = false
)

enum class TiltShiftMode(
    val label: String,
    val shortLabel: String,
    val shaderIndex: Int
) {
    OFF("Off", "Off", 0),
    HORIZONTAL("Horizontal Tilt", "H", 1),
    VERTICAL("Vertical Tilt", "V", 2),
    RADIAL("Ring Focus", "Ring", 3)
}

/**
 * 1:1 Apple iPhone 16/17 Photographic Styles Presets (5 Undertones + 9 Moods + Standard).
 * Coordinates use normalized [-1..+1] (displayed as -100..+100) and Palette [0..1] (0..100).
 */
enum class AppleStylePreset(
    val label: String,
    val group: String,
    val defaultTone: Float,
    val defaultColor: Float,
    val defaultPalette: Float,
    val swatchHex: Long,
    val isMono: Boolean = false
) {
    STANDARD("Standard", "Default", 0.00f, 0.00f, 0.00f, 0xFF9E9EA6),
    // Undertones (base tones)
    COOL_ROSE("Cool Rose", "Base Tone", 0.08f, -0.06f, 0.55f, 0xFFE5A4B4),
    NEUTRAL("Neutral", "Base Tone", 0.04f, -0.08f, 0.50f, 0xFFD2D4DA),
    ROSE_GOLD("Rose Gold", "Base Tone", 0.05f, 0.08f, 0.55f, 0xFFE6B19A),
    GOLD("Gold", "Base Tone", 0.02f, 0.14f, 0.55f, 0xFFE5C175),
    AMBER("Amber", "Base Tone", -0.06f, 0.22f, 0.60f, 0xFFD9954E),
    // Moods (moods)
    VIBRANT("Vivid", "Mood", 0.06f, 0.34f, 0.60f, 0xFFFF8C42),
    NATURAL("Natural", "Mood", -0.04f, 0.04f, 0.50f, 0xFF7CB48C),
    LUMINOUS("Bright", "Mood", 0.28f, 0.08f, 0.60f, 0xFFF3E2B3),
    DRAMATIC("Dramatic", "Mood", -0.34f, 0.12f, 0.65f, 0xFF5B6B82),
    QUIET("Quiet", "Mood", -0.18f, -0.26f, 0.60f, 0xFF6B7F8E),
    COZY("Cozy", "Mood", 0.08f, 0.10f, 0.60f, 0xFFD6A87C),
    ETHEREAL("Ethereal", "Mood", 0.38f, -0.18f, 0.65f, 0xFFDCE4F2),
    MUTED_BW("Soft B&W", "Mood", 0.10f, 0.00f, 0.85f, 0xFF9A9AA0, isMono = true),
    STARK_BW("Punchy B&W", "Mood", -0.26f, 0.00f, 0.90f, 0xFF3E3E44, isMono = true)
}

data class FilmRecipe(
    val stockUid: String = "spk:cinestill_800t",
    val paperId: String = "kodak_2383",
    val exposureEv: Float = 0f,           // -2.0 .. +2.0
    val warmth: Float = 0f,               // -1.0 (2500K cool) .. +1.0 (8500K warm), 0.0 = 5500K
    val tint: Float = 0f,                 // -1.0 (green) .. +1.0 (magenta)
    val grainAmount: Float = 0.45f,       // Exact v1.0.0 calibrated default
    val halationAmount: Float = 0.25f,    // Exact v1.0.0 calibrated default
    val filmStrength: Float = 1.0f,       // 0.0 .. 1.0
    val gate: FilmGate = FilmGate.GATE_135,
    val rebateEnabled: Boolean = false,
    val rebateStyle: FilmRebateStyle = FilmRebateStyle.OFF,
    val whiteBorderEnabled: Boolean = false,
    val whiteBorderExifEnabled: Boolean = false,
    val whiteBorderSignature: String = "",
    val whiteBorderExifMask: Int = EXIF_PLATE_DEFAULT,
    val dateStampStyle: DateStampStyle = DateStampStyle.OFF,
    val captureMode: CapturePipelineMode = CapturePipelineMode.SPECTRAL_RAW,
    val smartExposureEnabled: Boolean = true,
    val dynamicRangeLevel: DynamicRangeLevel = DynamicRangeLevel.STANDARD,
    // Studio Optical Tilt-Shift Miniature ("Miniature") controls
    val tiltShiftMode: TiltShiftMode = TiltShiftMode.OFF,
    val tiltShiftCenter: Float = 0.50f,
    val tiltShiftBandWidth: Float = 0.22f,
    val tiltShiftBlur: Float = 0.72f,
    // 1:1 Apple Photographic Styles Control Pad ("Apple Palette")
    val appleStylePreset: AppleStylePreset = AppleStylePreset.STANDARD,
    val appleTone: Float = 0f,            // Y-axis: -1.0 (-100) .. +1.0 (+100)
    val appleColor: Float = 0f,           // X-axis: -1.0 (-100) .. +1.0 (+100)
    val applePalette: Float = 0f          // Bottom bar: 0.0 (0) .. 1.0 (100) — style/richness intensity
) {
    companion object {
        const val EXIF_PLATE_STOCK = 1 shl 0
        const val EXIF_PLATE_FOCAL = 1 shl 1
        const val EXIF_PLATE_EXPOSURE = 1 shl 2
        const val EXIF_PLATE_DATE = 1 shl 3
        const val EXIF_PLATE_DEFAULT = EXIF_PLATE_STOCK or EXIF_PLATE_FOCAL or EXIF_PLATE_EXPOSURE
    }

    val activeRebateStyle: FilmRebateStyle
        get() = when {
            whiteBorderEnabled -> FilmRebateStyle.OFF
            rebateStyle != FilmRebateStyle.OFF -> rebateStyle
            rebateEnabled -> FilmRebateStyle.KODAK_35MM
            else -> FilmRebateStyle.OFF
        }

    val isApplePaletteActive: Boolean
        get() = appleStylePreset != AppleStylePreset.STANDARD ||
            kotlin.math.abs(appleTone) > 0.01f ||
            kotlin.math.abs(appleColor) > 0.01f ||
            applePalette > 0.01f

    fun approxKelvin(): Int = (5500f + warmth.coerceIn(-1f, 1f) * 3000f).toInt()
}

data class CustomPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val stockName: String,
    val recipe: FilmRecipe,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class DevelopStatus {
    QUEUED,
    DEVELOPING,
    DONE,
    FAILED
}

data class DevelopJob(
    val id: String = UUID.randomUUID().toString(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val frameNumber: Int = 1,
    val sourcePath: String,
    val isRaw: Boolean,
    val originalPreviewPath: String? = null,
    val digitalZoomCrop: Float = 1.0f,
    val secondSourcePath: String? = null,
    val secondDigitalZoomCrop: Float = 1.0f,
    val doubleExposureMode: DoubleExposureMode? = null,
    val doubleExposureBalance: Float = 0.50f,
    val doubleExposureFlipFirstH: Boolean = false,
    val motionVideoPath: String? = null,
    val isVideo: Boolean = false,
    val videoDurationMs: Long = 0L,
    val captureUserEv: Float = 0f,
    val captureAutoBiasEv: Float = 0f,
    val wasFlashFired: Boolean = false,
    val outputPath: String? = null,
    val recipe: FilmRecipe,
    val stockName: String,
    val engineType: EngineType,
    val status: DevelopStatus = DevelopStatus.QUEUED,
    val progressMessage: String = "Waiting to develop...",
    val errorMessage: String? = null,
    val exifSummary: String = "",
    val mediaStoreUri: String? = null,
    val durationMs: Long = 0L,
    val gpsLatitude: Double? = null,
    val gpsLongitude: Double? = null,
    val gpsAltitude: Double? = null
) {
    val isDoubleExposure: Boolean
        get() = !secondSourcePath.isNullOrBlank() && doubleExposureMode != null

    val isLivePhoto: Boolean
        get() = !isVideo && !motionVideoPath.isNullOrBlank()
}
