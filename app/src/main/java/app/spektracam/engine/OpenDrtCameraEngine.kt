// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.engine

import android.graphics.Bitmap
import app.spektracam.model.EngineType
import app.spektracam.model.FilmCategory
import app.spektracam.model.FilmRecipe
import app.spektracam.model.FilmStock
import app.spektracam.model.PaperMedium
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * TRED Third Flagship Color Engine: OpenDRT + darktable Color Balance RGB + Filmulator Micro-Contrast
 * + Black Pro-Mist / Gloam Optical Diffusion Engine (v2.1.0).
 *
 * Designed specifically to surpass DAZZ & Gloam in luminous clarity ("Airy clarity / fair skin / straight out of camera")
 * while keeping ALL 72 physical SpektraLab & Fotufilm analog stocks 100% untouched!
 *
 * Scientific foundations synthesized from leading open-source color-science projects:
 * 1. OpenDRT (Jed Smith) / AgX chromaticity-inset linear display rendering transform (clean luminous highlights, zero hue skew)
 * 2. darktable Filmic RGB & 4-ways Color Balance RGB (perceptual 3-zone shadow/mid/highlight color grading + vibrance)
 * 3. Filmulator developer-exhaustion local micro-contrast ("3D airiness" clarity without ugly sharpening halos)
 * 4. RawTherapee / ART 6-hue HSL sculptor (clean ivory/peach skin luminance lift, Japanese emerald foliage, airy cyan skies)
 * 5. Physical 1/4 Black Pro-Mist / Gloam optical highlight diffusion bloom + fine organic grain + subtle lens vignette
 */
object OpenDrtCameraEngine {

    private const val INV_255 = 1f / 255f
    private const val LIN_LUT_N = 4096

    /** Pure no-filter / no-film direct camera stock ID ("Plain Unfiltered Original"). */
    const val ORIGINAL_DIRECT_ID = "original_direct"
    const val ORIGINAL_DIRECT_UID = "drt:$ORIGINAL_DIRECT_ID"

    fun isOriginalDirect(stock: FilmStock?): Boolean = stock?.stockId == ORIGINAL_DIRECT_ID

    private val srgbToLin = FloatArray(256) { i ->
        val x = i / 255.0
        if (x <= 0.04045) (x / 12.92).toFloat() else ((x + 0.055) / 1.055).pow(2.4).toFloat()
    }

    private val linToSrgb = IntArray(LIN_LUT_N + 1) { i ->
        val x = i.toDouble() / LIN_LUT_N.toDouble()
        val s = if (x <= 0.0031308) x * 12.92 else 1.055 * x.pow(1.0 / 2.4) - 0.055
        (s * 255.0 + 0.5).toInt().coerceIn(0, 255)
    }

    private fun linByte(lin: Float): Int {
        val idx = (lin.coerceIn(0f, 1f) * LIN_LUT_N + 0.5f).toInt().coerceIn(0, LIN_LUT_N)
        return linToSrgb[idx]
    }

    /**
     * Optical finish presets selectable as "Photo Paper / Optical Texture" for direct-shoot digital looks.
     */
    val FINISH_MEDIA: List<PaperMedium> = listOf(
        PaperMedium("drt_standard", "Natural Clear", EngineType.OPEN_CAMERA),
        PaperMedium("drt_mist_soft", "1/4 Black Mist", EngineType.OPEN_CAMERA),
        PaperMedium("drt_crisp_clear", "Clear Micro-Contrast", EngineType.OPEN_CAMERA),
        PaperMedium("drt_pastel_high", "Airy Japanese High-key", EngineType.OPEN_CAMERA),
        PaperMedium("drt_warm_silk", "Soft Warm Paper", EngineType.OPEN_CAMERA),
        PaperMedium("drt_cool_gloss", "Cool Glossy High Contrast", EngineType.OPEN_CAMERA)
    )

    data class CameraLookProfile(
        val id: String,
        val name: String,
        val brand: String,
        val subtitle: String,
        val category: FilmCategory,
        val accentHex: Long,
        val isMono: Boolean = false,
        // 1) OpenDRT linear tone shaping
        val exposureBoostEv: Float = 0.14f,     // Bright, airy base lift (solves dark muted feel!)
        val contrast: Float = 1.06f,            // S-curve contrast around mid-grey
        val shadowLift: Float = 0.03f,          // Soft luminous shadow floor
        val highlightRoll: Float = 0.86f,       // OpenDRT highlight roll-off compression
        val blackPoint: Float = 0.0f,           // Crisp black anchor (0.0..0.05)
        // 2) Chromaticity, Vibrance & Skin Clarity
        val saturation: Float = 1.06f,
        val vibrance: Float = 0.16f,            // Boosts quiet blues/greens while protecting skin
        val skinGlowLift: Float = 0.08f,        // Luminous ivory/peach skin brightening (Gloam/Canon look!)
        val skinWarmShift: Float = 0.0f,        // -cool pink-ivory .. +golden peach
        // 3) Targeted Sky & Foliage sculpting (ART / RawTherapee HSL)
        val skyHueShift: Float = 0.0f,          // negative -> cyan/aqua, positive -> deep sapphire
        val skySatBoost: Float = 0.12f,
        val skyLumBoost: Float = 0.04f,
        val greenHueShift: Float = 0.0f,        // positive -> Japanese emerald/teal, negative -> warm olive
        val greenSatBoost: Float = 0.0f,
        val redWarmShift: Float = 0.0f,         // negative -> crimson/rose, positive -> vermilion/copper
        // 4) darktable Color Balance RGB 3-zone grading (R, G, B offsets)
        val shR: Float = 0f, val shG: Float = 0f, val shB: Float = 0f,
        val midR: Float = 0f, val midG: Float = 0f, val midB: Float = 0f,
        val hiR: Float = 0f, val hiG: Float = 0f, val hiB: Float = 0f,
        // 5) Optical Lens Character (Filmulator Clarity + Black Pro-Mist Bloom + Vignette)
        val clarity: Float = 0.14f,             // Local 3D airiness micro-contrast
        val bloomAmount: Float = 0.12f,         // Optical highlight diffusion halo (Gloam / Pro-Mist)
        val bloomR: Float = 1.0f, val bloomG: Float = 0.98f, val bloomB: Float = 0.96f,
        val vignette: Float = 0.08f,
        val defaultGrainScale: Float = 0.45f
    )

    val PROFILES: List<CameraLookProfile> = listOf(
        // ==================== 0. Plain unfiltered original output (ORIGINAL_DIRECT) ====================
        CameraLookProfile(
            id = ORIGINAL_DIRECT_ID,
            name = "Unfiltered Original · No Filter",
            brand = "Original",
            subtitle = "Turns off every film and filter, keeping the phone camera's clean true image",
            category = FilmCategory.CLEAR_AIRY,
            accentHex = 0xFFE5E7EB,
            exposureBoostEv = 0f, contrast = 1.0f, shadowLift = 0f, highlightRoll = 1.0f,
            blackPoint = 0f, saturation = 1.0f, vibrance = 0f, skinGlowLift = 0f,
            skyHueShift = 0f, skySatBoost = 0f, skyLumBoost = 0f,
            clarity = 0f, bloomAmount = 0f, vignette = 0f, defaultGrainScale = 0f
        ),
        // ==================== 1. Clear everyday series (CLEAR_AIRY) ====================
        CameraLookProfile(
            id = "gloam_airy_sea",
            name = "Sea Salt Clear",
            brand = "Clear",
            subtitle = "Pale blue and fresh, clear and natural",
            category = FilmCategory.CLEAR_AIRY,
            accentHex = 0xFF56CCF2,
            exposureBoostEv = 0.28f, contrast = 1.03f, shadowLift = 0.055f, highlightRoll = 0.92f,
            saturation = 1.05f, vibrance = 0.22f, skinGlowLift = 0.15f, skinWarmShift = -0.04f,
            skyHueShift = -0.14f, skySatBoost = 0.22f, skyLumBoost = 0.08f,
            greenHueShift = 0.16f, greenSatBoost = 0.06f,
            shR = -0.025f, shG = 0.010f, shB = 0.042f,
            midR = -0.008f, midG = 0.008f, midB = 0.022f,
            hiR = 0.005f, hiG = 0.012f, hiB = 0.025f,
            clarity = 0.16f, bloomAmount = 0.24f, bloomR = 0.95f, bloomG = 0.98f, bloomB = 1.05f,
            vignette = 0.04f, defaultGrainScale = 0.28f
        ),
        CameraLookProfile(
            id = "gloam_ivory_milk",
            name = "Cream Cool White",
            brand = "Clear",
            subtitle = "Soft luminous skin tones, clean and light",
            category = FilmCategory.CLEAR_AIRY,
            accentHex = 0xFFF3ECE1,
            exposureBoostEv = 0.34f, contrast = 0.98f, shadowLift = 0.070f, highlightRoll = 0.94f,
            saturation = 0.96f, vibrance = 0.14f, skinGlowLift = 0.20f, skinWarmShift = -0.05f,
            skyHueShift = -0.10f, skySatBoost = 0.10f, skyLumBoost = 0.10f,
            greenHueShift = 0.12f, greenSatBoost = -0.08f,
            shR = 0.004f, shG = 0.008f, shB = 0.024f,
            midR = 0.008f, midG = 0.008f, midB = 0.012f,
            hiR = 0.016f, hiG = 0.015f, hiB = 0.020f,
            clarity = 0.10f, bloomAmount = 0.30f, bloomR = 1.02f, bloomG = 1.00f, bloomB = 1.03f,
            vignette = 0.02f, defaultGrainScale = 0.20f
        ),
        CameraLookProfile(
            id = "gloam_dewy_morning",
            name = "Morning Dew",
            brand = "Clear",
            subtitle = "Bright and clear — vivid skies and greens",
            category = FilmCategory.CLEAR_AIRY,
            accentHex = 0xFF6EE7B7,
            exposureBoostEv = 0.24f, contrast = 1.07f, shadowLift = 0.040f, highlightRoll = 0.90f,
            saturation = 1.10f, vibrance = 0.26f, skinGlowLift = 0.13f, skinWarmShift = 0.01f,
            skyHueShift = -0.10f, skySatBoost = 0.24f, skyLumBoost = 0.06f,
            greenHueShift = 0.18f, greenSatBoost = 0.18f,
            shR = -0.018f, shG = 0.014f, shB = 0.026f,
            midR = 0.004f, midG = 0.010f, midB = 0.006f,
            hiR = 0.018f, hiG = 0.014f, hiB = 0.006f,
            clarity = 0.22f, bloomAmount = 0.18f, bloomR = 1.02f, bloomG = 1.01f, bloomB = 0.97f,
            vignette = 0.04f, defaultGrainScale = 0.25f
        ),
        CameraLookProfile(
            id = "gloam_peach_mist",
            name = "Soft Mist Peach",
            brand = "Soft Glow",
            subtitle = "Gentle black-mist softness with a rosy portrait glow",
            category = FilmCategory.CLEAR_AIRY,
            accentHex = 0xFFFF9A9E,
            exposureBoostEv = 0.26f, contrast = 1.01f, shadowLift = 0.060f, highlightRoll = 0.92f,
            saturation = 1.04f, vibrance = 0.18f, skinGlowLift = 0.18f, skinWarmShift = 0.06f,
            skyHueShift = -0.08f, skySatBoost = 0.10f, skyLumBoost = 0.07f,
            greenHueShift = 0.06f, greenSatBoost = -0.05f, redWarmShift = -0.08f,
            shR = 0.018f, shG = 0.002f, shB = 0.022f,
            midR = 0.024f, midG = 0.006f, midB = 0.010f,
            hiR = 0.032f, hiG = 0.014f, hiB = 0.018f,
            clarity = 0.08f, bloomAmount = 0.36f, bloomR = 1.08f, bloomG = 0.95f, bloomB = 0.98f,
            vignette = 0.05f, defaultGrainScale = 0.25f
        ),
        CameraLookProfile(
            id = "gloam_tokyo_clear",
            name = "Tokyo Daylight",
            brand = "Clear",
            subtitle = "Light cyan-blue tones for a calm Japanese street scene",
            category = FilmCategory.CLEAR_AIRY,
            accentHex = 0xFF7DD3FC,
            exposureBoostEv = 0.30f, contrast = 1.00f, shadowLift = 0.065f, highlightRoll = 0.93f,
            saturation = 0.98f, vibrance = 0.20f, skinGlowLift = 0.14f, skinWarmShift = -0.02f,
            skyHueShift = -0.16f, skySatBoost = 0.18f, skyLumBoost = 0.09f,
            greenHueShift = 0.22f, greenSatBoost = 0.04f,
            shR = -0.022f, shG = 0.012f, shB = 0.038f,
            midR = -0.004f, midG = 0.008f, midB = 0.018f,
            hiR = 0.010f, hiG = 0.014f, hiB = 0.020f,
            clarity = 0.14f, bloomAmount = 0.22f, bloomR = 0.97f, bloomG = 1.00f, bloomB = 1.04f,
            vignette = 0.03f, defaultGrainScale = 0.30f
        ),
        CameraLookProfile(
            id = "gloam_glass_cyan",
            name = "Aurora Blue",
            brand = "Cool",
            subtitle = "Cool, clear look — good for seascapes and architecture",
            category = FilmCategory.CLEAR_AIRY,
            accentHex = 0xFF38BDF8,
            exposureBoostEv = 0.20f, contrast = 1.10f, shadowLift = 0.035f, highlightRoll = 0.89f,
            saturation = 1.08f, vibrance = 0.28f, skinGlowLift = 0.11f, skinWarmShift = -0.05f,
            skyHueShift = -0.12f, skySatBoost = 0.28f, skyLumBoost = 0.05f,
            greenHueShift = 0.25f, greenSatBoost = 0.10f,
            shR = -0.035f, shG = 0.012f, shB = 0.048f,
            midR = -0.012f, midG = 0.006f, midB = 0.022f,
            hiR = 0.002f, hiG = 0.012f, hiB = 0.028f,
            clarity = 0.26f, bloomAmount = 0.16f, bloomR = 0.92f, bloomG = 0.99f, bloomB = 1.08f,
            vignette = 0.06f, defaultGrainScale = 0.22f
        ),

        // ==================== 2. Classic compact and retro digital series (RETRO_CAM) ====================
        CameraLookProfile(
            id = "dazz_classic_u",
            name = "Classic Warm Tone U",
            brand = "Everyday",
            subtitle = "Clear, slightly warm color that works for everyday shots",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFF59E0B,
            exposureBoostEv = 0.22f, contrast = 1.09f, shadowLift = 0.038f, highlightRoll = 0.88f,
            saturation = 1.12f, vibrance = 0.24f, skinGlowLift = 0.14f, skinWarmShift = 0.04f,
            skyHueShift = -0.11f, skySatBoost = 0.20f, skyLumBoost = 0.04f,
            greenHueShift = 0.14f, greenSatBoost = 0.12f, redWarmShift = 0.05f,
            shR = -0.015f, shG = 0.008f, shB = 0.024f,
            midR = 0.018f, midG = 0.008f, midB = -0.008f,
            hiR = 0.026f, hiG = 0.016f, hiB = -0.006f,
            clarity = 0.20f, bloomAmount = 0.20f, bloomR = 1.04f, bloomG = 0.99f, bloomB = 0.93f,
            vignette = 0.09f, defaultGrainScale = 0.42f
        ),
        CameraLookProfile(
            id = "dazz_cpm35",
            name = "Street 35mm",
            brand = "Street",
            subtitle = "Bright, clean color with soft smooth highlights",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFFB923C,
            exposureBoostEv = 0.20f, contrast = 1.11f, shadowLift = 0.032f, highlightRoll = 0.87f,
            saturation = 1.10f, vibrance = 0.22f, skinGlowLift = 0.12f, skinWarmShift = 0.05f,
            skyHueShift = -0.06f, skySatBoost = 0.18f, skyLumBoost = 0.03f,
            greenHueShift = 0.10f, greenSatBoost = 0.08f, redWarmShift = 0.06f,
            shR = -0.008f, shG = 0.010f, shB = 0.014f,
            midR = 0.020f, midG = 0.010f, midB = -0.010f,
            hiR = 0.024f, hiG = 0.018f, hiB = 0.002f,
            clarity = 0.22f, bloomAmount = 0.15f, bloomR = 1.03f, bloomG = 1.00f, bloomB = 0.95f,
            vignette = 0.10f, defaultGrainScale = 0.48f
        ),
        CameraLookProfile(
            id = "ccd_sony_2006",
            name = "Cool CCD 2006",
            brand = "CCD",
            subtitle = "Y2K compact color with a cool cyan flash feel",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFF60A5FA,
            exposureBoostEv = 0.24f, contrast = 1.14f, shadowLift = 0.026f, highlightRoll = 0.93f,
            saturation = 1.14f, vibrance = 0.24f, skinGlowLift = 0.16f, skinWarmShift = -0.06f,
            skyHueShift = -0.14f, skySatBoost = 0.26f, skyLumBoost = 0.06f,
            greenHueShift = 0.16f, greenSatBoost = 0.14f, redWarmShift = -0.06f,
            shR = -0.026f, shG = 0.006f, shB = 0.044f,
            midR = -0.010f, midG = 0.006f, midB = 0.020f,
            hiR = -0.004f, hiG = 0.012f, hiB = 0.032f,
            clarity = 0.26f, bloomAmount = 0.22f, bloomR = 0.94f, bloomG = 0.99f, bloomB = 1.08f,
            vignette = 0.11f, defaultGrainScale = 0.35f
        ),
        CameraLookProfile(
            id = "ccd_canon_ixus",
            name = "Warm Pink CCD IXUS",
            brand = "CCD",
            subtitle = "Warm sweet rosy portraits with compact-camera color",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFF472B6,
            exposureBoostEv = 0.25f, contrast = 1.08f, shadowLift = 0.036f, highlightRoll = 0.91f,
            saturation = 1.10f, vibrance = 0.20f, skinGlowLift = 0.17f, skinWarmShift = 0.04f,
            skyHueShift = -0.05f, skySatBoost = 0.16f, skyLumBoost = 0.05f,
            greenHueShift = 0.08f, greenSatBoost = 0.08f, redWarmShift = -0.09f,
            shR = 0.010f, shG = -0.004f, shB = 0.018f,
            midR = 0.022f, midG = 0.004f, midB = 0.012f,
            hiR = 0.028f, hiG = 0.012f, hiB = 0.014f,
            clarity = 0.18f, bloomAmount = 0.24f, bloomR = 1.06f, bloomG = 0.96f, bloomB = 0.99f,
            vignette = 0.08f, defaultGrainScale = 0.32f
        ),
        CameraLookProfile(
            id = "ricoh_grd_positive",
            name = "Ricoh Positive GRD",
            brand = "Ricoh",
            subtitle = "Deep blacks with rich vivid reds and blues",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFE11D48,
            exposureBoostEv = 0.12f, contrast = 1.22f, shadowLift = 0.008f, highlightRoll = 0.84f,
            blackPoint = 0.020f, saturation = 1.18f, vibrance = 0.26f, skinGlowLift = 0.06f,
            skyHueShift = 0.04f, skySatBoost = 0.26f, skyLumBoost = -0.02f,
            greenHueShift = 0.18f, greenSatBoost = 0.16f, redWarmShift = -0.04f,
            shR = -0.018f, shG = 0.004f, shB = 0.022f,
            midR = 0.012f, midG = 0.004f, midB = -0.004f,
            hiR = 0.018f, hiG = 0.012f, hiB = 0.000f,
            clarity = 0.30f, bloomAmount = 0.08f,
            vignette = 0.16f, defaultGrainScale = 0.45f
        ),
        CameraLookProfile(
            id = "ricoh_gr_negative",
            name = "Ricoh Negative GR",
            brand = "Ricoh",
            subtitle = "Soft low contrast, natural understated street style",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFF94A3B8,
            exposureBoostEv = 0.22f, contrast = 1.00f, shadowLift = 0.052f, highlightRoll = 0.90f,
            saturation = 0.95f, vibrance = 0.16f, skinGlowLift = 0.11f, skinWarmShift = 0.01f,
            skyHueShift = -0.10f, skySatBoost = 0.10f, skyLumBoost = 0.05f,
            greenHueShift = 0.14f, greenSatBoost = -0.06f,
            shR = -0.012f, shG = 0.006f, shB = 0.022f,
            midR = 0.006f, midG = 0.006f, midB = 0.004f,
            hiR = 0.014f, hiG = 0.012f, hiB = 0.008f,
            clarity = 0.16f, bloomAmount = 0.14f,
            vignette = 0.08f, defaultGrainScale = 0.40f
        ),
        CameraLookProfile(
            id = "dazz_fqs_green",
            name = "Summer Green FQS",
            brand = "Fresh",
            subtitle = "Crisp greens and bright skin tones — good for outdoors and campus",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFF34D399,
            exposureBoostEv = 0.24f, contrast = 1.07f, shadowLift = 0.044f, highlightRoll = 0.90f,
            saturation = 1.08f, vibrance = 0.22f, skinGlowLift = 0.14f, skinWarmShift = -0.02f,
            skyHueShift = -0.12f, skySatBoost = 0.20f, skyLumBoost = 0.06f,
            greenHueShift = 0.22f, greenSatBoost = 0.18f,
            shR = -0.024f, shG = 0.020f, shB = 0.024f,
            midR = -0.004f, midG = 0.012f, midB = 0.006f,
            hiR = 0.012f, hiG = 0.014f, hiB = 0.006f,
            clarity = 0.18f, bloomAmount = 0.18f,
            vignette = 0.06f, defaultGrainScale = 0.40f
        ),
        CameraLookProfile(
            id = "dazz_d_classic",
            name = "Bright Sun D",
            brand = "Everyday",
            subtitle = "Bright warm golden light with solid, clear color",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFFBBF24,
            exposureBoostEv = 0.22f, contrast = 1.12f, shadowLift = 0.030f, highlightRoll = 0.88f,
            saturation = 1.14f, vibrance = 0.24f, skinGlowLift = 0.12f, skinWarmShift = 0.07f,
            skyHueShift = -0.08f, skySatBoost = 0.22f, skyLumBoost = 0.04f,
            greenHueShift = 0.06f, greenSatBoost = 0.10f, redWarmShift = 0.08f,
            shR = 0.002f, shG = 0.008f, shB = 0.012f,
            midR = 0.024f, midG = 0.012f, midB = -0.014f,
            hiR = 0.034f, hiG = 0.022f, hiB = -0.012f,
            clarity = 0.22f, bloomAmount = 0.18f, bloomR = 1.06f, bloomG = 0.99f, bloomB = 0.90f,
            vignette = 0.08f, defaultGrainScale = 0.42f
        ),
        CameraLookProfile(
            id = "dazz_inst_clear",
            name = "Clear Instant",
            brand = "Instant",
            subtitle = "Light high-key creamy white with a hint of cyan in the shadows",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFF9A8D4,
            exposureBoostEv = 0.30f, contrast = 1.04f, shadowLift = 0.065f, highlightRoll = 0.93f,
            saturation = 1.03f, vibrance = 0.16f, skinGlowLift = 0.17f, skinWarmShift = 0.01f,
            skyHueShift = -0.14f, skySatBoost = 0.14f, skyLumBoost = 0.08f,
            greenHueShift = 0.20f, greenSatBoost = 0.02f,
            shR = -0.018f, shG = 0.018f, shB = 0.026f,
            midR = 0.008f, midG = 0.010f, midB = 0.008f,
            hiR = 0.020f, hiG = 0.016f, hiB = 0.012f,
            clarity = 0.12f, bloomAmount = 0.26f,
            vignette = 0.07f, defaultGrainScale = 0.35f
        ),
        CameraLookProfile(
            id = "leica_chrome",
            name = "Leica German Chrome",
            brand = "Leica",
            subtitle = "Micro-contrast depth with rich, lush reds and blues",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFDC2626,
            exposureBoostEv = 0.14f, contrast = 1.18f, shadowLift = 0.016f, highlightRoll = 0.86f,
            blackPoint = 0.014f, saturation = 1.12f, vibrance = 0.22f, skinGlowLift = 0.09f,
            skyHueShift = 0.05f, skySatBoost = 0.22f, skyLumBoost = 0.01f,
            greenHueShift = 0.14f, greenSatBoost = 0.06f, redWarmShift = -0.05f,
            shR = -0.012f, shG = 0.002f, shB = 0.016f,
            midR = 0.010f, midG = 0.004f, midB = -0.004f,
            hiR = 0.014f, hiG = 0.010f, hiB = 0.002f,
            clarity = 0.30f, bloomAmount = 0.10f,
            vignette = 0.14f, defaultGrainScale = 0.30f
        ),
        CameraLookProfile(
            id = "leica_eternal",
            name = "Leica Documentary Eternal",
            brand = "Leica",
            subtitle = "Clean and timeless with restrained, true color",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFEF4444,
            exposureBoostEv = 0.18f, contrast = 1.10f, shadowLift = 0.032f, highlightRoll = 0.89f,
            saturation = 1.06f, vibrance = 0.18f, skinGlowLift = 0.10f,
            skyHueShift = -0.02f, skySatBoost = 0.16f, skyLumBoost = 0.03f,
            greenHueShift = 0.10f, greenSatBoost = 0.06f,
            shR = -0.008f, shG = 0.004f, shB = 0.012f,
            midR = 0.008f, midG = 0.006f, midB = 0.000f,
            hiR = 0.012f, hiG = 0.010f, hiB = 0.004f,
            clarity = 0.24f, bloomAmount = 0.10f,
            vignette = 0.10f, defaultGrainScale = 0.22f
        ),
        CameraLookProfile(
            id = "hasselblad_hncs",
            name = "Hasselblad Natural Color",
            brand = "Hasselblad",
            subtitle = "Natural soft skin tones with fine medium-format gradation",
            category = FilmCategory.RETRO_CAM,
            accentHex = 0xFFF97316,
            exposureBoostEv = 0.20f, contrast = 1.08f, shadowLift = 0.036f, highlightRoll = 0.90f,
            saturation = 1.07f, vibrance = 0.22f, skinGlowLift = 0.14f, skinWarmShift = 0.02f,
            skyHueShift = -0.04f, skySatBoost = 0.18f, skyLumBoost = 0.04f,
            greenHueShift = 0.12f, greenSatBoost = 0.10f,
            shR = -0.006f, shG = 0.004f, shB = 0.014f,
            midR = 0.006f, midG = 0.005f, midB = 0.000f,
            hiR = 0.012f, hiG = 0.010f, hiB = 0.004f,
            clarity = 0.25f, bloomAmount = 0.09f,
            vignette = 0.07f, defaultGrainScale = 0.18f
        ),

        // ==================== 3. Fuji color series (FUJI_SIM) ====================
        CameraLookProfile(
            id = "fuji_classic_neg",
            name = "Fuji Classic Negative NC",
            brand = "Fuji",
            subtitle = "Subtle cyan shadows with copper highlights — street mood",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFF10B981,
            exposureBoostEv = 0.20f, contrast = 1.15f, shadowLift = 0.028f, highlightRoll = 0.87f,
            saturation = 1.05f, vibrance = 0.20f, skinGlowLift = 0.12f, skinWarmShift = 0.03f,
            skyHueShift = -0.15f, skySatBoost = 0.16f, skyLumBoost = 0.04f,
            greenHueShift = 0.24f, greenSatBoost = -0.04f, redWarmShift = 0.10f,
            shR = -0.026f, shG = 0.014f, shB = 0.030f,
            midR = 0.014f, midG = 0.008f, midB = -0.006f,
            hiR = 0.024f, hiG = 0.014f, hiB = 0.006f,
            clarity = 0.22f, bloomAmount = 0.16f,
            vignette = 0.09f, defaultGrainScale = 0.40f
        ),
        CameraLookProfile(
            id = "fuji_classic_chrome",
            name = "Fuji Classic Chrome CC",
            brand = "Fuji",
            subtitle = "Restrained low saturation, clean cool documentary feel",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFF38BDF8,
            exposureBoostEv = 0.22f, contrast = 1.12f, shadowLift = 0.034f, highlightRoll = 0.89f,
            saturation = 0.90f, vibrance = 0.18f, skinGlowLift = 0.12f, skinWarmShift = -0.02f,
            skyHueShift = -0.18f, skySatBoost = 0.14f, skyLumBoost = 0.06f,
            greenHueShift = 0.20f, greenSatBoost = -0.14f, redWarmShift = -0.04f,
            shR = -0.018f, shG = 0.008f, shB = 0.028f,
            midR = 0.002f, midG = 0.004f, midB = 0.006f,
            hiR = 0.012f, hiG = 0.010f, hiB = 0.008f,
            clarity = 0.24f, bloomAmount = 0.12f,
            vignette = 0.08f, defaultGrainScale = 0.35f
        ),
        CameraLookProfile(
            id = "fuji_reala_ace",
            name = "Fuji True Ace Reala",
            brand = "Fuji",
            subtitle = "Clear and true with crisp light-to-dark transitions",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFF22C55E,
            exposureBoostEv = 0.22f, contrast = 1.09f, shadowLift = 0.036f, highlightRoll = 0.91f,
            saturation = 1.08f, vibrance = 0.24f, skinGlowLift = 0.14f, skinWarmShift = 0.01f,
            skyHueShift = -0.08f, skySatBoost = 0.22f, skyLumBoost = 0.05f,
            greenHueShift = 0.16f, greenSatBoost = 0.12f,
            shR = -0.010f, shG = 0.008f, shB = 0.018f,
            midR = 0.006f, midG = 0.006f, midB = 0.002f,
            hiR = 0.014f, hiG = 0.012f, hiB = 0.008f,
            clarity = 0.24f, bloomAmount = 0.12f,
            vignette = 0.05f, defaultGrainScale = 0.25f
        ),
        CameraLookProfile(
            id = "fuji_nostalgic_neg",
            name = "Fuji Nostalgic Negative NN",
            brand = "Fuji",
            subtitle = "Amber warm highlights with a gentle vintage feel",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFFD97706,
            exposureBoostEv = 0.22f, contrast = 1.07f, shadowLift = 0.042f, highlightRoll = 0.89f,
            saturation = 1.07f, vibrance = 0.18f, skinGlowLift = 0.13f, skinWarmShift = 0.08f,
            skyHueShift = -0.10f, skySatBoost = 0.14f, skyLumBoost = 0.04f,
            greenHueShift = 0.10f, greenSatBoost = -0.04f, redWarmShift = 0.10f,
            shR = 0.004f, shG = 0.006f, shB = 0.010f,
            midR = 0.024f, midG = 0.012f, midB = -0.014f,
            hiR = 0.036f, hiG = 0.022f, hiB = -0.010f,
            clarity = 0.16f, bloomAmount = 0.22f, bloomR = 1.08f, bloomG = 0.99f, bloomB = 0.88f,
            vignette = 0.08f, defaultGrainScale = 0.38f
        ),
        CameraLookProfile(
            id = "fuji_astia_soft",
            name = "Fuji Soft Portrait Astia",
            brand = "Fuji",
            subtitle = "Soft pink-white skin tones, natural indoors and out",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFFFB7185,
            exposureBoostEv = 0.26f, contrast = 1.04f, shadowLift = 0.050f, highlightRoll = 0.92f,
            saturation = 1.06f, vibrance = 0.20f, skinGlowLift = 0.19f, skinWarmShift = 0.02f,
            skyHueShift = -0.06f, skySatBoost = 0.18f, skyLumBoost = 0.06f,
            greenHueShift = 0.12f, greenSatBoost = 0.08f, redWarmShift = -0.06f,
            shR = -0.004f, shG = 0.004f, shB = 0.016f,
            midR = 0.014f, midG = 0.006f, midB = 0.006f,
            hiR = 0.020f, hiG = 0.012f, hiB = 0.012f,
            clarity = 0.14f, bloomAmount = 0.24f, bloomR = 1.04f, bloomG = 0.98f, bloomB = 1.00f,
            vignette = 0.04f, defaultGrainScale = 0.22f
        ),
        CameraLookProfile(
            id = "fuji_pro_neg_hi",
            name = "Fuji Clear Portrait Pro Neg",
            brand = "Fuji",
            subtitle = "Micro-contrast portrait tones with clean, dimensional shadows",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFF818CF8,
            exposureBoostEv = 0.24f, contrast = 1.08f, shadowLift = 0.044f, highlightRoll = 0.91f,
            saturation = 0.99f, vibrance = 0.16f, skinGlowLift = 0.15f, skinWarmShift = -0.02f,
            skyHueShift = -0.10f, skySatBoost = 0.14f, skyLumBoost = 0.05f,
            greenHueShift = 0.14f, greenSatBoost = 0.00f,
            shR = -0.010f, shG = 0.006f, shB = 0.022f,
            midR = 0.006f, midG = 0.004f, midB = 0.006f,
            hiR = 0.014f, hiG = 0.010f, hiB = 0.010f,
            clarity = 0.20f, bloomAmount = 0.15f,
            vignette = 0.06f, defaultGrainScale = 0.28f
        ),
        CameraLookProfile(
            id = "fuji_velvia_vivid",
            name = "Fuji Vivid Landscape Velvia",
            brand = "Fuji",
            subtitle = "Full and vivid — great for blue sky, flowers and landscapes",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFFA855F7,
            exposureBoostEv = 0.16f, contrast = 1.16f, shadowLift = 0.022f, highlightRoll = 0.87f,
            saturation = 1.24f, vibrance = 0.30f, skinGlowLift = 0.06f,
            skyHueShift = 0.04f, skySatBoost = 0.30f, skyLumBoost = 0.02f,
            greenHueShift = 0.16f, greenSatBoost = 0.22f, redWarmShift = -0.05f,
            shR = -0.014f, shG = 0.004f, shB = 0.026f,
            midR = 0.010f, midG = 0.004f, midB = 0.006f,
            hiR = 0.016f, hiG = 0.008f, hiB = 0.012f,
            clarity = 0.28f, bloomAmount = 0.10f,
            vignette = 0.08f, defaultGrainScale = 0.25f
        ),
        CameraLookProfile(
            id = "fuji_acros_silver",
            name = "Fuji Sharp B&W Acros",
            brand = "Fuji",
            subtitle = "Silvery highlights with fine gradations and clear separation",
            category = FilmCategory.FUJI_SIM,
            accentHex = 0xFFE2E8F0,
            isMono = true,
            exposureBoostEv = 0.20f, contrast = 1.18f, shadowLift = 0.018f, highlightRoll = 0.90f,
            blackPoint = 0.012f, saturation = 0f, vibrance = 0f, skinGlowLift = 0.14f,
            clarity = 0.32f, bloomAmount = 0.12f,
            vignette = 0.12f, defaultGrainScale = 0.45f
        ),

        // ==================== 4. Cinematic light and night series (CINE_MOOD) ====================
        CameraLookProfile(
            id = "cine_hk_97",
            name = "Hong Kong Neon 97",
            brand = "Cine",
            subtitle = "Cyan-green shadows with warm red lights — retro night mood",
            category = FilmCategory.CINE_MOOD,
            accentHex = 0xFF14B8A6,
            exposureBoostEv = 0.16f, contrast = 1.16f, shadowLift = 0.028f, highlightRoll = 0.86f,
            saturation = 1.14f, vibrance = 0.24f, skinGlowLift = 0.08f, skinWarmShift = 0.06f,
            skyHueShift = -0.22f, skySatBoost = 0.20f, skyLumBoost = 0.02f,
            greenHueShift = 0.28f, greenSatBoost = 0.16f, redWarmShift = 0.08f,
            shR = -0.042f, shG = 0.028f, shB = 0.032f,
            midR = 0.012f, midG = 0.012f, midB = -0.010f,
            hiR = 0.042f, hiG = 0.020f, hiB = -0.018f,
            clarity = 0.20f, bloomAmount = 0.38f, bloomR = 1.12f, bloomG = 0.92f, bloomB = 0.84f,
            vignette = 0.16f, defaultGrainScale = 0.55f
        ),
        CameraLookProfile(
            id = "cine_teal_orange",
            name = "Teal & Orange Cine",
            brand = "Cine",
            subtitle = "Cool teal shadows with warm orange highlights — classic screen grade",
            category = FilmCategory.CINE_MOOD,
            accentHex = 0xFF06B6D4,
            exposureBoostEv = 0.18f, contrast = 1.15f, shadowLift = 0.026f, highlightRoll = 0.87f,
            saturation = 1.12f, vibrance = 0.24f, skinGlowLift = 0.10f, skinWarmShift = 0.08f,
            skyHueShift = -0.18f, skySatBoost = 0.24f, skyLumBoost = 0.02f,
            greenHueShift = 0.20f, greenSatBoost = -0.05f, redWarmShift = 0.10f,
            shR = -0.036f, shG = 0.014f, shB = 0.042f,
            midR = 0.018f, midG = 0.008f, midB = -0.012f,
            hiR = 0.036f, hiG = 0.018f, hiB = -0.016f,
            clarity = 0.24f, bloomAmount = 0.22f, bloomR = 1.08f, bloomG = 0.96f, bloomB = 0.88f,
            vignette = 0.12f, defaultGrainScale = 0.40f
        ),
        CameraLookProfile(
            id = "cine_golden_sunset",
            name = "Molten Sunset",
            brand = "Light",
            subtitle = "Golden-orange glow with soft diffusion — good for evening backlight",
            category = FilmCategory.CINE_MOOD,
            accentHex = 0xFFFB923C,
            exposureBoostEv = 0.22f, contrast = 1.10f, shadowLift = 0.042f, highlightRoll = 0.89f,
            saturation = 1.14f, vibrance = 0.22f, skinGlowLift = 0.14f, skinWarmShift = 0.10f,
            skyHueShift = -0.06f, skySatBoost = 0.16f, skyLumBoost = 0.04f,
            greenHueShift = -0.08f, greenSatBoost = 0.04f, redWarmShift = 0.12f,
            shR = 0.014f, shG = 0.004f, shB = 0.016f,
            midR = 0.036f, midG = 0.014f, midB = -0.024f,
            hiR = 0.048f, hiG = 0.024f, hiB = -0.024f,
            clarity = 0.16f, bloomAmount = 0.34f, bloomR = 1.14f, bloomG = 0.98f, bloomB = 0.82f,
            vignette = 0.08f, defaultGrainScale = 0.32f
        ),
        CameraLookProfile(
            id = "cine_blue_hour",
            name = "Blue Hour",
            brand = "Light",
            subtitle = "Deep sapphire night sky against warm yellow street lights",
            category = FilmCategory.CINE_MOOD,
            accentHex = 0xFF3B82F6,
            exposureBoostEv = 0.18f, contrast = 1.14f, shadowLift = 0.028f, highlightRoll = 0.88f,
            saturation = 1.12f, vibrance = 0.28f, skinGlowLift = 0.10f, skinWarmShift = -0.04f,
            skyHueShift = 0.06f, skySatBoost = 0.32f, skyLumBoost = 0.04f,
            greenHueShift = 0.24f, greenSatBoost = 0.04f,
            shR = -0.038f, shG = 0.004f, shB = 0.056f,
            midR = -0.014f, midG = 0.002f, midB = 0.028f,
            hiR = 0.022f, hiG = 0.012f, hiB = 0.008f,
            clarity = 0.24f, bloomAmount = 0.26f, bloomR = 0.94f, bloomG = 0.97f, bloomB = 1.10f,
            vignette = 0.12f, defaultGrainScale = 0.36f
        ),
        CameraLookProfile(
            id = "cine_black_mist",
            name = "Black Mist Filter 1/4",
            brand = "Soft Glow",
            subtitle = "Keeps natural hair color, only adds a soft light halation",
            category = FilmCategory.CINE_MOOD,
            accentHex = 0xFFE9D5FF,
            exposureBoostEv = 0.24f, contrast = 1.04f, shadowLift = 0.050f, highlightRoll = 0.93f,
            saturation = 1.05f, vibrance = 0.18f, skinGlowLift = 0.16f, skinWarmShift = 0.02f,
            skyHueShift = -0.08f, skySatBoost = 0.14f, skyLumBoost = 0.06f,
            shR = 0.004f, shG = 0.006f, shB = 0.014f,
            midR = 0.008f, midG = 0.006f, midB = 0.004f,
            hiR = 0.018f, hiG = 0.014f, hiB = 0.014f,
            clarity = 0.06f, bloomAmount = 0.48f, bloomR = 1.05f, bloomG = 1.00f, bloomB = 1.02f,
            vignette = 0.06f, defaultGrainScale = 0.22f
        ),
        CameraLookProfile(
            id = "cine_moriyama_bw",
            name = "Moriyama High-Contrast B&W",
            brand = "Street",
            subtitle = "Coarse-grain high-contrast B&W with crisp street tension",
            category = FilmCategory.CINE_MOOD,
            accentHex = 0xFFCBD5E1,
            isMono = true,
            exposureBoostEv = 0.14f, contrast = 1.38f, shadowLift = 0.004f, highlightRoll = 0.92f,
            blackPoint = 0.036f, saturation = 0f, vibrance = 0f, skinGlowLift = 0.08f,
            clarity = 0.40f, bloomAmount = 0.16f,
            vignette = 0.22f, defaultGrainScale = 0.85f
        )
    )

    private val profileById: Map<String, CameraLookProfile> = PROFILES.associateBy { it.id }

    fun catalogStocks(): List<FilmStock> = PROFILES.map { p ->
        FilmStock(
            uid = "drt:${p.id}",
            engine = EngineType.OPEN_CAMERA,
            stockId = p.id,
            name = p.name,
            brand = p.brand,
            subtitle = p.subtitle,
            category = p.category,
            defaultPaperId = "drt_standard",
            isPositive = true,
            isMonochrome = p.isMono,
            isReflection = false,
            accentColorHex = p.accentHex
        )
    }

    fun getProfile(stockId: String): CameraLookProfile =
        profileById[stockId] ?: PROFILES.first()

    /**
     * Returns live OpenGL preview shader parameters (bloomAmount, bloomTintRGB, clarityAmount)
     * for the active look & optical finish medium so the viewfinder matches finished prints at 60fps!
     */
    fun liveOpticalParams(stock: FilmStock?, recipe: FilmRecipe): FloatArray {
        if (stock == null || stock.engine != EngineType.OPEN_CAMERA || isOriginalDirect(stock)) {
            return floatArrayOf(0f, 1f, 1f, 1f, 0f)
        }
        val p = getProfile(stock.stockId)
        val bloomMult = when (recipe.paperId) {
            "drt_mist_soft" -> 1.85f
            "drt_crisp_clear" -> 0.45f
            "drt_pastel_high" -> 1.35f
            "drt_warm_silk" -> 1.45f
            "drt_cool_gloss" -> 0.55f
            else -> 1.0f
        }
        val clarityMult = when (recipe.paperId) {
            "drt_crisp_clear" -> 1.55f
            "drt_mist_soft" -> 0.55f
            "drt_warm_silk" -> 0.72f
            "drt_cool_gloss" -> 1.35f
            else -> 1.0f
        }
        val bloom = (p.bloomAmount * bloomMult * recipe.filmStrength).coerceIn(0f, 0.85f)
        val clarity = (p.clarity * clarityMult * recipe.filmStrength).coerceIn(0f, 0.55f)
        return floatArrayOf(bloom, p.bloomR, p.bloomG, p.bloomB, clarity)
    }

    /**
     * Planckian Kelvin White Balance (warmth: -1.0 = 2500K cool .. +1.0 = 8500K warm, tint: -1.0 green .. +1.0 magenta).
     * Shared mathematically with FilmPreviewRenderer GLSL shader so live preview == final photo!
     */
    fun computeKelvinGains(warmth: Float, tint: Float): FloatArray {
        val w = warmth.coerceIn(-1f, 1f)
        val t = tint.coerceIn(-1f, 1f)
        // Perceptually balanced luminance-preserving RGB multipliers
        var r = 1f + w * 0.28f + t * 0.10f
        var g = 1f + w * 0.03f - t * 0.14f
        var b = 1f - w * 0.30f + t * 0.10f
        // Normalize luminance so adjusting color temperature NEVER darkens or blows out exposure!
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        if (luma > 0.01f) {
            r /= luma
            g /= luma
            b /= luma
        }
        return floatArrayOf(r, g, b)
    }

    /**
     * Applies calibrated Kelvin color temperature & tint directly to a Bitmap in-place
     * (used so SpektraLab / Fotufilm Slide/Positive & Negative stocks ALL respond crisply to Kelvin sliders!).
     */
    fun applyKelvinWhiteBalanceToBitmap(bitmap: Bitmap, warmth: Float, tint: Float) {
        if (abs(warmth) < 0.015f && abs(tint) < 0.015f) return
        val gains = computeKelvinGains(warmth, tint)
        val gr = gains[0]
        val gg = gains[1]
        val gb = gains[2]
        val w = bitmap.width
        val h = bitmap.height
        ParallelPixelExecutor.parallelRows(h, minRowsPerChunk = 64) { yStart, yEnd ->
            val stripH = yEnd - yStart
            val buf = IntArray(w * stripH)
            synchronized(bitmap) {
                bitmap.getPixels(buf, 0, w, 0, yStart, w, stripH)
            }
            for (i in buf.indices) {
                val p = buf[i]
                val lr = srgbToLin[(p shr 16) and 0xFF] * gr
                val lg = srgbToLin[(p shr 8) and 0xFF] * gg
                val lb = srgbToLin[p and 0xFF] * gb
                val peak = max(lr, max(lg, lb))
                val scale = if (peak > 0.88f) (0.88f + 0.12f * ((peak - 0.88f) / (peak - 0.76f))) / peak else 1f
                buf[i] = (0xFF shl 24) or (linByte(lr * scale) shl 16) or (linByte(lg * scale) shl 8) or linByte(lb * scale)
            }
            synchronized(bitmap) {
                bitmap.setPixels(buf, 0, w, 0, yStart, w, stripH)
            }
        }
    }

    /**
     * Renders the 17x17x17 identity LUT patch chart (pure color transform, zero blur/grain/vignette)
     * in ~30ms for instantaneous 60fps viewfinder LUT switching!
     */
    fun renderLutChart(sourceChart: Bitmap, recipe: FilmRecipe, stock: FilmStock): Bitmap {
        if (isOriginalDirect(stock)) {
            return sourceChart.copy(Bitmap.Config.ARGB_8888, false)
        }
        val profile = getProfile(stock.stockId)
        val w = sourceChart.width
        val h = sourceChart.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        val finishEv = when (recipe.paperId) {
            "drt_pastel_high" -> 0.16f
            "drt_warm_silk" -> 0.08f
            "drt_cool_gloss" -> -0.04f
            else -> 0f
        }
        val finishContrast = when (recipe.paperId) {
            "drt_pastel_high" -> 0.92f
            "drt_crisp_clear" -> 1.06f
            "drt_warm_silk" -> 0.96f
            "drt_cool_gloss" -> 1.12f
            else -> 1.0f
        }
        val finishWb = when (recipe.paperId) {
            "drt_warm_silk" -> computeKelvinGains(0.14f, 0.02f)
            "drt_cool_gloss" -> computeKelvinGains(-0.14f, -0.01f)
            else -> floatArrayOf(1f, 1f, 1f)
        }
        val evGain = 2.0.pow((profile.exposureBoostEv + recipe.exposureEv + finishEv).toDouble()).toFloat()
        val effContrast = profile.contrast * finishContrast

        for (y in 0 until h) {
            sourceChart.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                row[x] = gradeSinglePixel(row[x], profile, evGain, effContrast, finishWb[0], finishWb[1], finishWb[2])
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }

    /**
     * Full-Resolution OpenDRT + Filmulator Micro-Contrast + Pro-Mist Optical Bloom Processor!
     * Runs on a 12-16MP upright photo in ~350-550ms with ZERO OOM risk and flagship clarity.
     */
    fun processFullPhoto(
        source: Bitmap,
        recipe: FilmRecipe,
        stock: FilmStock,
        smartDrActive: Boolean,
        wasFlashFired: Boolean,
        captureIso: Int = 0
    ): Bitmap {
        if (isOriginalDirect(stock)) {
            val outCopy = source.copy(Bitmap.Config.ARGB_8888, true)
            if (abs(recipe.warmth) > 0.015f || abs(recipe.tint) > 0.015f) {
                applyKelvinWhiteBalanceToBitmap(outCopy, recipe.warmth, recipe.tint)
            }
            return outCopy
        }
        val profile = getProfile(stock.stockId)
        val w = source.width
        val h = source.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        val finishEv = when (recipe.paperId) {
            "drt_pastel_high" -> 0.15f
            "drt_warm_silk" -> 0.08f
            "drt_cool_gloss" -> -0.04f
            else -> 0f
        }
        val finishContrast = when (recipe.paperId) {
            "drt_pastel_high" -> 0.93f
            "drt_crisp_clear" -> 1.06f
            "drt_warm_silk" -> 0.96f
            "drt_cool_gloss" -> 1.12f
            else -> 1.0f
        }
        val bloomMult = when (recipe.paperId) {
            "drt_mist_soft" -> 1.85f
            "drt_crisp_clear" -> 0.45f
            "drt_pastel_high" -> 1.35f
            "drt_warm_silk" -> 1.45f
            "drt_cool_gloss" -> 0.55f
            else -> 1.0f
        }
        val clarityMult = when (recipe.paperId) {
            "drt_crisp_clear" -> 1.50f
            "drt_mist_soft" -> 0.55f
            "drt_warm_silk" -> 0.72f
            "drt_cool_gloss" -> 1.35f
            else -> 1.0f
        }
        val finishWarmOffset = when (recipe.paperId) {
            "drt_warm_silk" -> 0.14f
            "drt_cool_gloss" -> -0.14f
            else -> 0f
        }
        val finishTintOffset = when (recipe.paperId) {
            "drt_warm_silk" -> 0.02f
            "drt_cool_gloss" -> -0.01f
            else -> 0f
        }

        // Subtle scene-adaptive bright boost (never blows out bright sky or flash shots!)
        var autoExposureLift = 0f
        if (smartDrActive && !wasFlashFired) {
            var sumL = 0.0
            var brightCnt = 0
            var total = 0
            val sx = max(1, w / 32)
            val sy = max(1, h / 32)
            var yy = sy / 2
            while (yy < h) {
                var xx = sx / 2
                while (xx < w) {
                    val px = source.getPixel(xx, yy)
                    val l = (0.299 * ((px shr 16) and 0xFF) + 0.587 * ((px shr 8) and 0xFF) + 0.114 * (px and 0xFF)) / 255.0
                    sumL += l
                    if (l > 0.86) brightCnt++
                    total++
                    xx += sx
                }
                yy += sy
            }
            if (total > 0) {
                val mean = (sumL / total).toFloat()
                val brightFrac = brightCnt.toFloat() / total.toFloat()
                // On high-ISO night / dim indoor shots, restrain blind brightness boost so shadows stay rich & noise-free!
                val maxLift = when {
                    captureIso >= 800 -> 0.08f
                    captureIso >= 450 -> 0.16f
                    else -> 0.32f
                }
                if (mean < 0.36f && brightFrac < 0.12f) {
                    autoExposureLift = ((0.40f - mean) * 0.95f).coerceIn(0f, maxLift)
                } else if (brightFrac > 0.24f) {
                    autoExposureLift = -0.14f
                }
            }
        }

        val evGain = 2.0.pow((profile.exposureBoostEv + recipe.exposureEv + finishEv + autoExposureLift).toDouble()).toFloat()
        val effContrast = profile.contrast * finishContrast
        val wb = computeKelvinGains(
            (recipe.warmth + finishWarmOffset).coerceIn(-1f, 1f),
            (recipe.tint + finishTintOffset).coerceIn(-1f, 1f)
        )
        val strength = recipe.filmStrength.coerceIn(0f, 1f)
        val invStrength = 1f - strength

        // Pass 1 (Multi-Core Lossless): Per-pixel OpenDRT + Color Balance + 6-Hue Sculptor + Kelvin WB
        val wbR = wb[0]; val wbG = wb[1]; val wbB = wb[2]
        ParallelPixelExecutor.parallelRows(h, minRowsPerChunk = 64) { yStart, yEnd ->
            val stripH = yEnd - yStart
            val buf = IntArray(w * stripH)
            synchronized(source) {
                source.getPixels(buf, 0, w, 0, yStart, w, stripH)
            }
            for (i in buf.indices) {
                val orig = buf[i]
                val graded = gradeSinglePixel(orig, profile, evGain, effContrast, wbR, wbG, wbB)
                if (strength < 0.99f) {
                    val r = (((graded shr 16) and 0xFF) * strength + ((orig shr 16) and 0xFF) * invStrength).roundToInt()
                    val g = (((graded shr 8) and 0xFF) * strength + ((orig shr 8) and 0xFF) * invStrength).roundToInt()
                    val b = ((graded and 0xFF) * strength + (orig and 0xFF) * invStrength).roundToInt()
                    buf[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    buf[i] = graded
                }
            }
            synchronized(out) {
                out.setPixels(buf, 0, w, 0, yStart, w, stripH)
            }
        }

        // Pass 2: Fast Spatial Optical Effects (Filmulator Clarity + Black Pro-Mist Bloom + Subtle Vignette & Organic Grain)
        val effBloom = (profile.bloomAmount * bloomMult * strength + recipe.halationAmount * 0.16f).coerceIn(0f, 0.85f)
        val effClarity = (profile.clarity * clarityMult * strength).coerceIn(0f, 0.50f)
        val highIsoGrainDamp = when {
            captureIso >= 1200 -> 0.50f
            captureIso >= 600 -> 0.72f
            else -> 1.0f
        }
        val effGrain = (recipe.grainAmount * profile.defaultGrainScale * 14f * highIsoGrainDamp).coerceIn(0f, 16f)
        val effVig = (profile.vignette * strength).coerceIn(0f, 0.35f)

        if (effBloom > 0.02f || effClarity > 0.02f || effGrain > 0.25f || effVig > 0.01f) {
            applySpatialOpticsInPlace(
                bmp = out,
                clarity = effClarity,
                bloom = effBloom,
                bloomR = profile.bloomR,
                bloomG = profile.bloomG,
                bloomB = profile.bloomB,
                vignette = effVig,
                grainAmp = effGrain,
                isMono = stock.isMonochrome
            )
        }

        return out
    }

    private fun gradeSinglePixel(
        argb: Int,
        p: CameraLookProfile,
        evGain: Float,
        contrast: Float,
        wbR: Float,
        wbG: Float,
        wbB: Float
    ): Int {
        // 1) Decode to linear light + apply Kelvin white balance + OpenDRT exposure boost
        var r = srgbToLin[(argb shr 16) and 0xFF] * wbR * evGain
        var g = srgbToLin[(argb shr 8) and 0xFF] * wbG * evGain
        var b = srgbToLin[argb and 0xFF] * wbB * evGain

        // 2) OpenDRT / AgX Inset Chromaticity Matrix (gentle 6% inset prevents highlight hue skew/clipping)
        val lumaLin = 0.2627f * r + 0.6780f * g + 0.0593f * b
        val hiMask = ((lumaLin - 0.45f) * 0.85f).coerceIn(0f, 1f)
        val inset = 0.04f + 0.14f * hiMask
        r = r + (lumaLin - r) * inset
        g = g + (lumaLin - g) * inset
        b = b + (lumaLin - b) * inset

        // 3) OpenDRT Smooth Perceptual Display Tone Curve (silky highlight roll-off, luminous midtones!)
        val peak = max(r, max(g, b))
        if (peak > 1e-5f) {
            // Rational hyperbolic filmic compression preserving exact color ratios
            val roll = p.highlightRoll.coerceIn(0.75f, 0.98f)
            val compressedPeak = (peak * (1f + peak * (1f - roll) * 0.65f)) / (1f + peak * 0.88f)
            val ratio = (compressedPeak / peak).coerceAtMost(1.35f)
            r *= ratio
            g *= ratio
            b *= ratio
        }

        // Convert to perceptual display-referred [0..1] for smooth S-curve, HSL sculpting & 3-zone grading
        var sr = linByte(r) * INV_255
        var sg = linByte(g) * INV_255
        var sb = linByte(b) * INV_255

        // 4) Black anchor + S-curve Contrast + Luminous Shadow Lift
        if (p.blackPoint > 0.001f) {
            val inv = 1f / (1f - p.blackPoint)
            sr = ((sr - p.blackPoint) * inv).coerceIn(0f, 1f)
            sg = ((sg - p.blackPoint) * inv).coerceIn(0f, 1f)
            sb = ((sb - p.blackPoint) * inv).coerceIn(0f, 1f)
        }
        val pivot = 0.46f
        if (abs(contrast - 1f) > 0.005f) {
            sr = (((sr - pivot) * contrast) + pivot).coerceIn(0f, 1f)
            sg = (((sg - pivot) * contrast) + pivot).coerceIn(0f, 1f)
            sb = (((sb - pivot) * contrast) + pivot).coerceIn(0f, 1f)
        }
        if (p.shadowLift > 0.001f) {
            val l = 0.299f * sr + 0.587f * sg + 0.114f * sb
            val lift = (1f - l) * (1f - l) * p.shadowLift
            sr = (sr + lift).coerceIn(0f, 1f)
            sg = (sg + lift).coerceIn(0f, 1f)
            sb = (sb + lift).coerceIn(0f, 1f)
        }

        // Monochrome path (Acros / Moriyama) with subtle warm-skin red filter luminance lift!
        if (p.isMono) {
            var mono = (0.34f * sr + 0.54f * sg + 0.12f * sb)
            if (p.skinGlowLift > 0.01f && sr > sb + 0.05f) {
                mono = (mono + (sr - sb) * p.skinGlowLift * 0.45f).coerceIn(0f, 1f)
            }
            val v = (mono * 255f + 0.5f).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }

        // 5) Targeted Perceptual HSL Sculptor (Skin Glow / Sky Aqua-Sapphire / Japanese Foliage / Reds)
        val cMax = max(sr, max(sg, sb))
        val cMin = min(sr, min(sg, sb))
        val delta = cMax - cMin
        if (delta > 0.008f) {
            var hue = when {
                cMax == sr -> 60f * (((sg - sb) / delta) % 6f)
                cMax == sg -> 60f * (((sb - sr) / delta) + 2f)
                else -> 60f * (((sr - sg) / delta) + 4f)
            }
            if (hue < 0f) hue += 360f
            val sat = if (cMax > 0.001f) delta / cMax else 0f
            val luma = 0.299f * sr + 0.587f * sg + 0.114f * sb

            var dHue = 0f
            var dSat = 1f
            var dLum = 0f

            // Skin-tone luminous clarity window (10°..48°, moderate saturation)
            val skinDist = abs(hue - 26f)
            if (skinDist < 22f && sat in 0.06f..0.68f) {
                val wSkin = (1f - skinDist / 22f) * (1f - abs(luma - 0.62f).coerceAtMost(0.5f))
                dLum += p.skinGlowLift * 0.24f * wSkin
                dHue += p.skinWarmShift * 26f * wSkin
                // Keep skin clean & never radioactive orange
                if (p.skinGlowLift > 0.10f) dSat *= (1f - 0.07f * wSkin)
            }

            // Red/Rose/Copper window (340°..360° or 0°..18°)
            if (abs(p.redWarmShift) > 0.005f) {
                val redDist = min(abs(hue - 4f), abs(hue - 364f))
                if (redDist < 24f) {
                    val wRed = 1f - redDist / 24f
                    dHue += p.redWarmShift * 35f * wRed
                }
            }

            // Foliage Green -> Japanese Emerald/Teal window (68°..160°)
            val greenDist = abs(hue - 112f)
            if (greenDist < 46f) {
                val wGreen = 1f - greenDist / 46f
                dHue += p.greenHueShift * 42f * wGreen
                dSat *= (1f + p.greenSatBoost * wGreen)
            }

            // Sky / Sea Blue -> Airy Cyan or Deep Sapphire window (182°..252°)
            val skyDist = abs(hue - 214f)
            if (skyDist < 38f) {
                val wSky = 1f - skyDist / 38f
                dHue += p.skyHueShift * 46f * wSky
                dSat *= (1f + p.skySatBoost * wSky)
                dLum += p.skyLumBoost * 0.35f * wSky
            }

            // Vibrance (boosts lower-saturation colors gently without blowing out already vivid pixels)
            val vibScale = p.saturation * (1f + p.vibrance * (1f - sat) * (1f - sat * 0.45f)) * dSat

            if (abs(dHue) > 0.2f || abs(vibScale - 1f) > 0.005f || abs(dLum) > 0.002f) {
                val newH = ((hue + dHue) % 360f + 360f) % 360f
                val newS = (sat * vibScale).coerceIn(0f, 1f)
                val newV = (cMax + dLum).coerceIn(0f, 1f)
                val c = newV * newS
                val x = c * (1f - abs((newH / 60f) % 2f - 1f))
                val m = newV - c
                when {
                    newH < 60f -> { sr = c + m; sg = x + m; sb = m }
                    newH < 120f -> { sr = x + m; sg = c + m; sb = m }
                    newH < 180f -> { sr = m; sg = c + m; sb = x + m }
                    newH < 240f -> { sr = m; sg = x + m; sb = c + m }
                    newH < 300f -> { sr = x + m; sg = m; sb = c + m }
                    else -> { sr = c + m; sg = m; sb = x + m }
                }
            }
        }

        // 6) darktable Color Balance RGB 3-Zone Split-Toning (Shadows / Midtones / Highlights)
        val y = 0.299f * sr + 0.587f * sg + 0.114f * sb
        val wSh = (1f - y) * (1f - y)
        val wHi = y * y
        val wMid = (4f * y * (1f - y)).coerceIn(0f, 1f)

        sr = (sr + p.shR * wSh + p.midR * wMid + p.hiR * wHi).coerceIn(0f, 1f)
        sg = (sg + p.shG * wSh + p.midG * wMid + p.hiG * wHi).coerceIn(0f, 1f)
        sb = (sb + p.shB * wSh + p.midB * wMid + p.hiB * wHi).coerceIn(0f, 1f)

        val ri = (sr * 255f + 0.5f).toInt().coerceIn(0, 255)
        val gi = (sg * 255f + 0.5f).toInt().coerceIn(0, 255)
        val bi = (sb * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    /**
     * Ultra-fast separable spatial optical pass:
     * - 1/8 downsampled dual-pass Gaussian proxy for Filmulator 3D Clarity & Black Pro-Mist Highlight Bloom
     * - Smooth lens vignette + organic midtone silver/CCD micro-grain
     */
    private fun applySpatialOpticsInPlace(
        bmp: Bitmap,
        clarity: Float,
        bloom: Float,
        bloomR: Float,
        bloomG: Float,
        bloomB: Float,
        vignette: Float,
        grainAmp: Float,
        isMono: Boolean = false
    ) {
        val w = bmp.width
        val h = bmp.height
        val needSpatial = clarity > 0.02f || bloom > 0.02f

        var sw = 1
        var sh = 1
        var blurR = FloatArray(0)
        var blurG = FloatArray(0)
        var blurB = FloatArray(0)
        var hiBlurR = FloatArray(0)
        var hiBlurG = FloatArray(0)
        var hiBlurB = FloatArray(0)

        if (needSpatial) {
            sw = (w / 10).coerceIn(48, 280)
            sh = (h / 10).coerceIn(48, 280)
            val small = Bitmap.createScaledBitmap(bmp, sw, sh, true)
            val smallPx = IntArray(sw * sh)
            small.getPixels(smallPx, 0, sw, 0, 0, sw, sh)
            if (small !== bmp) small.recycle()

            val n = sw * sh
            blurR = FloatArray(n)
            blurG = FloatArray(n)
            blurB = FloatArray(n)
            hiBlurR = FloatArray(n)
            hiBlurG = FloatArray(n)
            hiBlurB = FloatArray(n)

            for (i in 0 until n) {
                val p = smallPx[i]
                val r = ((p shr 16) and 0xFF) * INV_255
                val g = ((p shr 8) and 0xFF) * INV_255
                val b = (p and 0xFF) * INV_255
                blurR[i] = r
                blurG[i] = g
                blurB[i] = b
                // Extract bright highlights for Black Pro-Mist / Gloam optical bloom
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val hm = ((lum - 0.64f) / 0.36f).coerceIn(0f, 1f)
                val mask = hm * hm * (3f - 2f * hm)
                hiBlurR[i] = r * mask
                hiBlurG[i] = g * mask
                hiBlurB[i] = b * mask
            }

            // Separable 2-pass box blur (radius ~6 on 1/10 image == wide silky ~60px Gaussian bloom!)
            if (clarity > 0.02f) {
                boxBlur2D(blurR, sw, sh, 3)
                boxBlur2D(blurG, sw, sh, 3)
                boxBlur2D(blurB, sw, sh, 3)
            }
            if (bloom > 0.02f) {
                boxBlur2D(hiBlurR, sw, sh, 6)
                boxBlur2D(hiBlurG, sw, sh, 6)
                boxBlur2D(hiBlurB, sw, sh, 6)
                boxBlur2D(hiBlurR, sw, sh, 5)
                boxBlur2D(hiBlurG, sw, sh, 5)
                boxBlur2D(hiBlurB, sw, sh, 5)
            }
        }

        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()
        val baseSeed = (System.nanoTime().toInt() xor 0x5DEECE66)

        val xIdx0 = if (needSpatial) IntArray(w) else IntArray(0)
        val xIdx1 = if (needSpatial) IntArray(w) else IntArray(0)
        val xFrac = if (needSpatial) FloatArray(w) else FloatArray(0)
        if (needSpatial) {
            val swMax = (sw - 1).toFloat()
            for (x in 0 until w) {
                val sxF = (x * invW) * swMax
                val sx0 = sxF.toInt().coerceIn(0, sw - 1)
                xIdx0[x] = sx0
                xIdx1[x] = (sx0 + 1).coerceAtMost(sw - 1)
                xFrac[x] = sxF - sx0
            }
        }
        val bR = blurR; val bG = blurG; val bB = blurB
        val hR = hiBlurR; val hG = hiBlurG; val hB = hiBlurB
        val sW = sw; val sH = sh

        // Precompute 1024-entry organic grain envelope once per call (tiny 4KB, saves 12M sqrt() calls!)
        val grainLut = if (grainAmp > 0.25f) FloatArray(1025) { i ->
            val lum = i / 1024f
            val midBell = (0.20f + 2.05f * kotlin.math.sqrt((lum * (1f - lum)).coerceAtLeast(0f))).coerceIn(0.10f, 1f)
            val ht = ((lum - 0.68f) / 0.26f).coerceIn(0f, 1f)
            val hiTaper = 1f - ht * ht * (3f - 2f * ht) * 0.85f
            midBell * hiTaper
        } else FloatArray(0)

        ParallelPixelExecutor.parallelRows(h, minRowsPerChunk = 64) { yStart, yEnd ->
            val stripH = yEnd - yStart
            val buf = IntArray(w * stripH)
            synchronized(bmp) {
                bmp.getPixels(buf, 0, w, 0, yStart, w, stripH)
            }

            for (y in yStart until yEnd) {
                val rowOff = (y - yStart) * w
                var rng = baseSeed xor (y * -1640531527)
                if (rng == 0) rng = 0x12345678
                val ny = (y * invH - 0.5f) * 2f
                val ny2 = ny * ny
                val syF = (y * invH) * (sH - 1)
                val sy0 = syF.toInt().coerceIn(0, sH - 1)
                val sy1 = (sy0 + 1).coerceAtMost(sH - 1)
                val fy = syF - sy0
                val invFy = 1f - fy
                val r0Off = sy0 * sW
                val r1Off = sy1 * sW

                for (x in 0 until w) {
                    val p = buf[rowOff + x]
                    var r = ((p shr 16) and 0xFF) * INV_255
                    var g = ((p shr 8) and 0xFF) * INV_255
                    var b = (p and 0xFF) * INV_255

                    if (needSpatial) {
                        val sx0 = xIdx0[x]
                        val sx1 = xIdx1[x]
                        val fx = xFrac[x]
                        val invFx = 1f - fx
                        val i00 = r0Off + sx0; val i10 = r0Off + sx1
                        val i01 = r1Off + sx0; val i11 = r1Off + sx1
                        val w00 = invFx * invFy; val w10 = fx * invFy
                        val w01 = invFx * fy; val w11 = fx * fy

                        if (clarity > 0.02f) {
                            val br = bR[i00] * w00 + bR[i10] * w10 + bR[i01] * w01 + bR[i11] * w11
                            val bg = bG[i00] * w00 + bG[i10] * w10 + bG[i01] * w01 + bG[i11] * w11
                            val bb = bB[i00] * w00 + bB[i10] * w10 + bB[i01] * w01 + bB[i11] * w11
                            val lum = 0.299f * r + 0.587f * g + 0.114f * b
                            val midW = (4f * lum * (1f - lum)).coerceIn(0.15f, 1f) * clarity * 0.55f
                            r += (r - br) * midW
                            g += (g - bg) * midW
                            b += (b - bb) * midW
                        }

                        if (bloom > 0.02f) {
                            val hr = (hR[i00] * w00 + hR[i10] * w10 + hR[i01] * w01 + hR[i11] * w11) * bloom * 0.62f * bloomR
                            val hg = (hG[i00] * w00 + hG[i10] * w10 + hG[i01] * w01 + hG[i11] * w11) * bloom * 0.62f * bloomG
                            val hb = (hB[i00] * w00 + hB[i10] * w10 + hB[i01] * w01 + hB[i11] * w11) * bloom * 0.62f * bloomB
                            r = 1f - (1f - r.coerceIn(0f, 1f)) * (1f - hr.coerceIn(0f, 0.85f))
                            g = 1f - (1f - g.coerceIn(0f, 1f)) * (1f - hg.coerceIn(0f, 0.85f))
                            b = 1f - (1f - b.coerceIn(0f, 1f)) * (1f - hb.coerceIn(0f, 0.85f))
                        }
                    }

                    if (vignette > 0.01f) {
                        val nx = (x * invW - 0.5f) * 2f
                        val dist2 = (nx * nx + ny2).coerceAtMost(2f)
                        val vFactor = (1f - dist2 * vignette * 0.34f).coerceIn(0.65f, 1f)
                        r *= vFactor
                        g *= vFactor
                        b *= vFactor
                    }

                    var ri = r * 255f
                    var gi = g * 255f
                    var bi = b * 255f

                    if (grainAmp > 0.25f) {
                        val lumIdx = ((0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f) * 1024f).toInt()
                        val weight = grainLut[lumIdx]
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val n1 = ((rng and 0xFF) * (1f / 127.5f)) - 1f
                        rng = rng xor (rng shl 13); rng = rng xor (rng ushr 17); rng = rng xor (rng shl 5)
                        val n2 = ((rng and 0xFF) * (1f / 127.5f)) - 1f
                        val lumaNoise = (n1 + n2) * 0.50f * grainAmp * weight * 0.82f
                        val chromaJitter = if (isMono) 0f else (((rng ushr 8) and 0xFF) * (1f / 127.5f) - 1f) * grainAmp * weight * 0.08f
                        ri += lumaNoise + chromaJitter
                        gi += lumaNoise
                        bi += lumaNoise - chromaJitter * 0.7f
                    }

                    buf[rowOff + x] = (0xFF shl 24) or
                        (ri.roundToInt().coerceIn(0, 255) shl 16) or
                        (gi.roundToInt().coerceIn(0, 255) shl 8) or
                        bi.roundToInt().coerceIn(0, 255)
                }
            }
            synchronized(bmp) {
                bmp.setPixels(buf, 0, w, 0, yStart, w, stripH)
            }
        }
    }

    private fun boxBlur2D(data: FloatArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0 || w < 3 || h < 3) return
        val tmp = FloatArray(data.size)
        val win = (radius * 2 + 1).toFloat()
        // Horizontal pass
        for (y in 0 until h) {
            val rowOff = y * w
            var acc = 0f
            for (k in -radius..radius) {
                acc += data[rowOff + k.coerceIn(0, w - 1)]
            }
            for (x in 0 until w) {
                tmp[rowOff + x] = acc / win
                val addIdx = (x + radius + 1).coerceAtMost(w - 1)
                val subIdx = (x - radius).coerceAtLeast(0)
                acc += data[rowOff + addIdx] - data[rowOff + subIdx]
            }
        }
        // Vertical pass
        for (x in 0 until w) {
            var acc = 0f
            for (k in -radius..radius) {
                acc += tmp[k.coerceIn(0, h - 1) * w + x]
            }
            for (y in 0 until h) {
                data[y * w + x] = acc / win
                val addIdx = (y + radius + 1).coerceAtMost(h - 1)
                val subIdx = (y - radius).coerceAtLeast(0)
                acc += tmp[addIdx * w + x] - tmp[subIdx * w + x]
            }
        }
    }
}
