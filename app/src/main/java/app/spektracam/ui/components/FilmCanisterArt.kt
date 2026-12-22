// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.model.EngineType
import app.spektracam.model.FilmStock
import java.util.Locale

/**
 * Real-world visual livery descriptor for every one of the 72 film stocks:
 * base canister enamel, signature stripe band, secondary accent, text ink, ISO mark,
 * and cassette form factor (35mm canister, cinema cassette, instant pack).
 */
data class FilmCanisterLivery(
    val bodyTop: Color,
    val bodyBottom: Color,
    val bandColor: Color,
    val accentStripe: Color,
    val labelInk: Color,
    val bandInk: Color,
    val brandCode: String,
    val shortTitle: String,
    val isoCode: String,
    val isInstantPack: Boolean = false,
    val isCinemaRoll: Boolean = false,
    val isOpticalLens: Boolean = false,
    val diagonalBand: Boolean = false
)

private data class OctupleLivery(
    val bodyTop: Color,
    val bodyBottom: Color,
    val bandColor: Color,
    val accentStripe: Color,
    val labelInk: Color,
    val bandInk: Color,
    val brandCode: String,
    val isoCode: String
)

object FilmLiveryRegistry {

    fun liveryFor(stock: FilmStock): FilmCanisterLivery {
        val id = stock.stockId.lowercase(Locale.US)
        val name = stock.name
        val iso = extractIso(name, id)

        // Instant packs (Instax Mini / Wide)
        if (stock.isReflection || id.contains("instax")) {
            return FilmCanisterLivery(
                bodyTop = Color(0xFFF6F5F0),
                bodyBottom = Color(0xFFE6E3DA),
                bandColor = Color(0xFF1D1E22),
                accentStripe = Color(0xFFE64565),
                labelInk = Color(0xFF18181C),
                bandInk = Color.White,
                brandCode = "FUJIFILM",
                shortTitle = if (id.contains("wide")) "WIDE" else "MINI",
                isoCode = "800",
                isInstantPack = true
            )
        }

        // Studio-Crafted 3D LUT Looks: Sleek obsidian-and-gold 33^3 studio film canister livery
        if (stock.engine == EngineType.CUSTOM_LUT) {
            val acc = Color(stock.accentColorHex)
            val tag = app.spektracam.engine.CustomLutEngine.shortTagFor(stock.stockId)
            val bandLuma = 0.299f * acc.red + 0.587f * acc.green + 0.114f * acc.blue
            val bandInkColor = if (bandLuma < 0.52f) Color(0xFFF5EFE6) else Color(0xFF141316)
            return FilmCanisterLivery(
                bodyTop = Color(0xFF1E1D24),
                bodyBottom = Color(0xFF101015),
                bandColor = acc,
                accentStripe = Color(0xFFF5EFE6),
                labelInk = Color(0xFFF5EFE6),
                bandInk = bandInkColor,
                brandCode = "TRED LUT",
                shortTitle = tag,
                isoCode = "33"
            )
        }

        // Direct-Shoot Looks: Restored Iconic v1.0 3D Metallic 35mm Film Canister!
        // Every single digital look gets its own tactile brushed-metal cylindrical canister,
        // protruding spool hub, film leader tongue with sprockets, signature stripe & classic typography!
        if (stock.engine == EngineType.OPEN_CAMERA) {
            if (id == app.spektracam.engine.OpenDrtCameraEngine.ORIGINAL_DIRECT_ID) {
                return FilmCanisterLivery(
                    bodyTop = Color(0xFF2B2E36),
                    bodyBottom = Color(0xFF14161B),
                    bandColor = Color(0xFFE6E9EF),
                    accentStripe = Color(0xFF8E96A4),
                    labelInk = Color(0xFFF3F5F8),
                    bandInk = Color(0xFF121418),
                    brandCode = "CAMERA",
                    shortTitle = "Original",
                    isoCode = "0",
                    isCinemaRoll = false,
                    isOpticalLens = false
                )
            }
            val acc = Color(stock.accentColorHex)
            val isLight = stock.category == app.spektracam.model.FilmCategory.CLEAR_AIRY
            val isFuji = stock.category == app.spektracam.model.FilmCategory.FUJI_SIM
            val isCine = stock.category == app.spektracam.model.FilmCategory.CINE_MOOD
            val shortTag = when {
                id.contains("airy_sea") -> "SEA"
                id.contains("ivory") -> "IVORY"
                id.contains("dewy") -> "DEWY"
                id.contains("peach") -> "PEACH"
                id.contains("tokyo") -> "TOKYO"
                id.contains("glass") -> "CYAN"
                id.contains("classic_u") -> "CL-U"
                id.contains("cpm35") -> "CPM35"
                id.contains("sony") -> "CCD"
                id.contains("ixus") -> "IXUS"
                id.contains("grd") -> "GRD"
                id.contains("gr_neg") -> "GR-N"
                id.contains("fqs") -> "FQS"
                id.contains("d_classic") -> "D-CL"
                id.contains("inst_clear") -> "INST"
                id.contains("leica_chrome") -> "M-CH"
                id.contains("leica_eternal") -> "M-ET"
                id.contains("hassel") -> "HNCS"
                id.contains("classic_neg") -> "NC"
                id.contains("classic_chrome") -> "CC"
                id.contains("reala") -> "ACE"
                id.contains("nostalgic") -> "NN"
                id.contains("astia") -> "ASTIA"
                id.contains("pro_neg") -> "PRO-N"
                id.contains("velvia") -> "VELV"
                id.contains("acros") -> "ACROS"
                id.contains("hk_97") -> "HK97"
                id.contains("teal") -> "T&O"
                id.contains("sunset") -> "GOLD"
                id.contains("blue_hour") -> "BLUE"
                id.contains("mist") -> "MIST"
                else -> "MONO"
            }
            val (topCol, botCol, bandCol, stripeCol, lblInk, bndInk, brandTxt, isoTxt) = when {
                isLight -> OctupleLivery(
                    Color(0xFFF3EFE6), Color(0xFFDCD5C5), acc, Color(0xFF1F2226),
                    Color(0xFF1C1B19), Color(0xFF141416), "AIRY", "100"
                )
                isFuji -> OctupleLivery(
                    Color(0xFF1D7E4E), Color(0xFF104F30), Color(0xFFF2F4F0), acc,
                    Color.White, Color(0xFF104F30), "FUJI", "400"
                )
                isCine -> OctupleLivery(
                    Color(0xFF1C2029), Color(0xFF0E1117), acc, Color(0xFFF0C24C),
                    Color(0xFFF2EFE8), Color.White, "CINE", "800"
                )
                else -> OctupleLivery(
                    Color(0xFF28282E), Color(0xFF141418), acc, Color(0xFFF2EDE0),
                    Color(0xFFF4F1E8), Color(0xFF141418), "TRED", "200"
                )
            }
            return FilmCanisterLivery(
                bodyTop = topCol,
                bodyBottom = botCol,
                bandColor = bandCol,
                accentStripe = stripeCol,
                labelInk = lblInk,
                bandInk = bndInk,
                brandCode = brandTxt,
                shortTitle = shortTag,
                isoCode = isoTxt,
                isCinemaRoll = isCine,
                isOpticalLens = false
            )
        }

        return when {
            // Kodak Gold 200
            id.contains("gold") -> FilmCanisterLivery(
                bodyTop = Color(0xFFF6C21A),
                bodyBottom = Color(0xFFD99A08),
                bandColor = Color(0xFF1A1815),
                accentStripe = Color(0xFFD92B21),
                labelInk = Color(0xFF161412),
                bandInk = Color(0xFFF6C21A),
                brandCode = "KODAK",
                shortTitle = "GOLD",
                isoCode = iso.ifEmpty { "200" }
            )
            // Kodak UltraMax 400
            id.contains("ultramax") -> FilmCanisterLivery(
                bodyTop = Color(0xFFF7C61F),
                bodyBottom = Color(0xFFE39E08),
                bandColor = Color(0xFF193C8C),
                accentStripe = Color(0xFFD92B21),
                labelInk = Color(0xFF151518),
                bandInk = Color.White,
                brandCode = "KODAK",
                shortTitle = "ULTRAMAX",
                isoCode = "400"
            )
            // Kodak Portra 160 / 400 / 800
            id.contains("portra") -> FilmCanisterLivery(
                bodyTop = Color(0xFFF4EFE4),
                bodyBottom = Color(0xFFE3D9C6),
                bandColor = Color(0xFFF2B705),
                accentStripe = Color(0xFFD93025),
                labelInk = Color(0xFF1E1C18),
                bandInk = Color(0xFF1E1C18),
                brandCode = "KODAK",
                shortTitle = "PORTRA",
                isoCode = iso.ifEmpty { "400" }
            )
            // Kodak Ektar 100
            id.contains("ektar") -> FilmCanisterLivery(
                bodyTop = Color(0xFFC82820),
                bodyBottom = Color(0xFF8C1410),
                bandColor = Color(0xFFF4BE16),
                accentStripe = Color(0xFF181614),
                labelInk = Color.White,
                bandInk = Color(0xFF181614),
                brandCode = "KODAK",
                shortTitle = "EKTAR",
                isoCode = "100"
            )
            // Kodak Kodacolor / ColorPlus
            id.contains("kodacolor") || id.contains("colorplus") -> FilmCanisterLivery(
                bodyTop = Color(0xFFF2B705),
                bodyBottom = Color(0xFFD48B08),
                bandColor = Color(0xFFC82E22),
                accentStripe = Color(0xFF1C1915),
                labelInk = Color(0xFF1C1915),
                bandInk = Color.White,
                brandCode = "KODAK",
                shortTitle = "KODACOLOR",
                isoCode = iso.ifEmpty { "100" }
            )
            // Kodak Ektachrome E100 (Classic blue & silver slide canister)
            id.contains("ektachrome") -> FilmCanisterLivery(
                bodyTop = Color(0xFF1F5FA8),
                bodyBottom = Color(0xFF123B6E),
                bandColor = Color(0xFFEAECE8),
                accentStripe = Color(0xFFF2B705),
                labelInk = Color.White,
                bandInk = Color(0xFF123B6E),
                brandCode = "KODAK",
                shortTitle = "E100",
                isoCode = "100"
            )
            // Kodak Kodachrome 25 / 64 / 200 (Iconic black/gold/red vintage)
            id.contains("kodachrome") -> FilmCanisterLivery(
                bodyTop = Color(0xFF1E1C1A),
                bodyBottom = Color(0xFF100F0E),
                bandColor = Color(0xFFDC2E24),
                accentStripe = Color(0xFFF2B705),
                labelInk = Color(0xFFF2B705),
                bandInk = Color.White,
                brandCode = "KODAK",
                shortTitle = "KR",
                isoCode = iso.ifEmpty { "64" }
            )
            // Kodak Aerochrome 1443 (Infrared crimson/magenta)
            id.contains("aerochrome") || id.contains("infrared") -> FilmCanisterLivery(
                bodyTop = Color(0xFFB51B4B),
                bodyBottom = Color(0xFF6B0F2E),
                bandColor = Color(0xFF191518),
                accentStripe = Color(0xFFFF4B7A),
                labelInk = Color.White,
                bandInk = Color(0xFFFF7AA2),
                brandCode = "KODAK IR",
                shortTitle = "AERO",
                isoCode = "400",
                diagonalBand = true
            )
            // Kodak Aerocolor 2460
            id.contains("aerocolor") -> FilmCanisterLivery(
                bodyTop = Color(0xFFD68D27),
                bodyBottom = Color(0xFF9C5D14),
                bandColor = Color(0xFF1F2A38),
                accentStripe = Color(0xFFF4C542),
                labelInk = Color.White,
                bandInk = Color(0xFFF4C542),
                brandCode = "KODAK",
                shortTitle = "2460",
                isoCode = "125"
            )
            // Kodak Vision3 50D / 250D / 500T / 5219 / 5207
            id.contains("vision") -> FilmCanisterLivery(
                bodyTop = Color(0xFF1E1E22),
                bodyBottom = Color(0xFF111114),
                bandColor = if (id.contains("500")) Color(0xFF1E64A8) else Color(0xFFE09F18),
                accentStripe = Color(0xFFD93025),
                labelInk = Color(0xFFF2B705),
                bandInk = Color.White,
                brandCode = "VISION3",
                shortTitle = when {
                    id.contains("500") -> "500T"
                    id.contains("250") -> "250D"
                    id.contains("200") -> "200T"
                    else -> "50D"
                },
                isoCode = iso.ifEmpty { "500" },
                isCinemaRoll = true
            )
            // Kodak Double-X 5222 / Tri-X 400 / T-Max 100
            id.contains("doublex") || id.contains("double_x") || id.contains("5222") -> FilmCanisterLivery(
                bodyTop = Color(0xFF28282C),
                bodyBottom = Color(0xFF141416),
                bandColor = Color(0xFFECEAE2),
                accentStripe = Color(0xFFF2B705),
                labelInk = Color.White,
                bandInk = Color(0xFF141416),
                brandCode = "EASTMAN",
                shortTitle = "5222 XX",
                isoCode = "250",
                isCinemaRoll = true
            )
            id.contains("trix") || id.contains("tri_x") -> FilmCanisterLivery(
                bodyTop = Color(0xFF1B1B1E),
                bodyBottom = Color(0xFF0E0E10),
                bandColor = Color(0xFFF2B705),
                accentStripe = Color(0xFFECEAE2),
                labelInk = Color(0xFFECEAE2),
                bandInk = Color(0xFF141416),
                brandCode = "KODAK",
                shortTitle = "TRI-X",
                isoCode = "400"
            )
            id.contains("tmax") || id.contains("t_max") -> FilmCanisterLivery(
                bodyTop = Color(0xFF26262C),
                bodyBottom = Color(0xFF141418),
                bandColor = Color(0xFFD8D6D0),
                accentStripe = Color(0xFFF2B705),
                labelInk = Color(0xFFF2B705),
                bandInk = Color(0xFF141418),
                brandCode = "KODAK",
                shortTitle = "T-MAX",
                isoCode = iso.ifEmpty { "100" }
            )
            // CineStill 800T & 400D (Iconic teal-red tungsten / orange-blue daylight)
            id.contains("cinestill") -> {
                val is800 = id.contains("800")
                FilmCanisterLivery(
                    bodyTop = if (is800) Color(0xFF183652) else Color(0xFFD96424),
                    bodyBottom = if (is800) Color(0xFF0E1F33) else Color(0xFF9C3D12),
                    bandColor = if (is800) Color(0xFFD93226) else Color(0xFF1F5D8C),
                    accentStripe = Color(0xFFF5C142),
                    labelInk = Color.White,
                    bandInk = Color.White,
                    brandCode = "CINESTILL",
                    shortTitle = if (is800) "800T" else "400D",
                    isoCode = if (is800) "800" else "400",
                    isCinemaRoll = true
                )
            }
            // Fujifilm Pro 400H / 160NS (Iconic pastel mint-teal + white)
            id.contains("400h") || id.contains("160ns") -> FilmCanisterLivery(
                bodyTop = Color(0xFF258567),
                bodyBottom = Color(0xFF165743),
                bandColor = Color(0xFFF2F5F3),
                accentStripe = Color(0xFF56C2A3),
                labelInk = Color.White,
                bandInk = Color(0xFF165743),
                brandCode = "FUJIFILM",
                shortTitle = if (id.contains("400")) "PRO 400H" else "160NS",
                isoCode = if (id.contains("400")) "400" else "160"
            )
            // Fujifilm Velvia 50 / 100 (Iconic rich purple/magenta + gold)
            id.contains("velvia") -> FilmCanisterLivery(
                bodyTop = Color(0xFF5C2678),
                bodyBottom = Color(0xFF341247),
                bandColor = Color(0xFF1F8F57),
                accentStripe = Color(0xFFE8B429),
                labelInk = Color.White,
                bandInk = Color.White,
                brandCode = "FUJICHROME",
                shortTitle = "VELVIA",
                isoCode = iso.ifEmpty { "50" }
            )
            // Fujifilm Provia 100F (Deep cobalt blue + silver)
            id.contains("provia") -> FilmCanisterLivery(
                bodyTop = Color(0xFF184A8C),
                bodyBottom = Color(0xFF0E2D57),
                bandColor = Color(0xFFDCE4EC),
                accentStripe = Color(0xFF2FA86E),
                labelInk = Color.White,
                bandInk = Color(0xFF0E2D57),
                brandCode = "FUJICHROME",
                shortTitle = "PROVIA",
                isoCode = "100"
            )
            // Fujifilm Astia 100F (Soft magenta-coral + white)
            id.contains("astia") -> FilmCanisterLivery(
                bodyTop = Color(0xFF9C3864),
                bodyBottom = Color(0xFF631E3E),
                bandColor = Color(0xFFF2EDF0),
                accentStripe = Color(0xFF2FA86E),
                labelInk = Color.White,
                bandInk = Color(0xFF631E3E),
                brandCode = "FUJICHROME",
                shortTitle = "ASTIA",
                isoCode = "100"
            )
            // Fujifilm Acros 100 II (Sleek black & brushed silver)
            id.contains("acros") -> FilmCanisterLivery(
                bodyTop = Color(0xFF1C1E20),
                bodyBottom = Color(0xFF0F1012),
                bandColor = Color(0xFFC8CDD4),
                accentStripe = Color(0xFF2FA86E),
                labelInk = Color.White,
                bandInk = Color(0xFF121416),
                brandCode = "NEOPAN",
                shortTitle = "ACROS II",
                isoCode = "100"
            )
            // Fujifilm Eterna / Reala 500D / F-64D Cinema
            id.contains("eterna") || id.contains("reala") || id.contains("f64d") -> FilmCanisterLivery(
                bodyTop = Color(0xFF185C45),
                bodyBottom = Color(0xFF0E382A),
                bandColor = Color(0xFFD99A26),
                accentStripe = Color(0xFFEAECE8),
                labelInk = Color.White,
                bandInk = Color(0xFF121614),
                brandCode = "FUJIFILM",
                shortTitle = when {
                    id.contains("eterna") -> "ETERNA"
                    id.contains("reala") -> "REALA"
                    else -> "F-64D"
                },
                isoCode = iso.ifEmpty { "500" },
                isCinemaRoll = true
            )
            // Fujifilm C200 / Superia X-TRA 400 / Superia 200 (Classic Fuji green & white)
            id.contains("fuji") || id.contains("c200") || id.contains("superia") || id.contains("xtra") -> FilmCanisterLivery(
                bodyTop = Color(0xFF1F8E52),
                bodyBottom = Color(0xFF115E34),
                bandColor = Color(0xFFF4F6F4),
                accentStripe = Color(0xFFD92B21),
                labelInk = Color.White,
                bandInk = Color(0xFF115E34),
                brandCode = "FUJIFILM",
                shortTitle = when {
                    id.contains("xtra") || id.contains("400") -> "X-TRA"
                    id.contains("superia") -> "SUPERIA"
                    else -> "C200"
                },
                isoCode = iso.ifEmpty { "200" }
            )
            // Ilford HP5 Plus / FP4 Plus / Delta 3200 (Iconic monochrome graphic bands)
            id.contains("ilford") || id.contains("hp5") || id.contains("fp4") || id.contains("delta") -> {
                val accent = when {
                    id.contains("hp5") -> Color(0xFF288C54)
                    id.contains("fp4") -> Color(0xFF1F66A8)
                    else -> Color(0xFFD93226)
                }
                FilmCanisterLivery(
                    bodyTop = Color(0xFFEDEBE6),
                    bodyBottom = Color(0xFFCFCBC2),
                    bandColor = Color(0xFF141416),
                    accentStripe = accent,
                    labelInk = Color(0xFF141416),
                    bandInk = Color.White,
                    brandCode = "ILFORD",
                    shortTitle = when {
                        id.contains("hp5") -> "HP5+"
                        id.contains("fp4") -> "FP4+"
                        else -> "DELTA"
                    },
                    isoCode = iso.ifEmpty { "400" },
                    diagonalBand = true
                )
            }
            // Lomography (LomoChrome Purple / Turquoise / Metropolis / LomoColor)
            id.contains("lomo") -> {
                val (top, bot, band) = when {
                    id.contains("purple") -> Triple(Color(0xFF6B2D8C), Color(0xFF3E1654), Color(0xFF29B87A))
                    id.contains("turquoise") -> Triple(Color(0xFF197A8C), Color(0xFF0E4954), Color(0xFFE89828))
                    id.contains("metropolis") -> Triple(Color(0xFF3D453F), Color(0xFF222723), Color(0xFFD95826))
                    else -> Triple(Color(0xFFE0A81E), Color(0xFFA6740C), Color(0xFF1D1D22))
                }
                FilmCanisterLivery(
                    bodyTop = top,
                    bodyBottom = bot,
                    bandColor = band,
                    accentStripe = Color.White,
                    labelInk = Color.White,
                    bandInk = Color.White,
                    brandCode = "LOMO",
                    shortTitle = when {
                        id.contains("purple") -> "PURPLE"
                        id.contains("turquoise") -> "TURQ"
                        id.contains("metropolis") -> "METRO"
                        else -> "CN100"
                    },
                    isoCode = iso.ifEmpty { "400" },
                    diagonalBand = true
                )
            }
            // Harman Phoenix 200 (Fiery orange-red & black)
            id.contains("phoenix") -> FilmCanisterLivery(
                bodyTop = Color(0xFFD9441E),
                bodyBottom = Color(0xFF8C1E0E),
                bandColor = Color(0xFF161515),
                accentStripe = Color(0xFFF5B224),
                labelInk = Color.White,
                bandInk = Color(0xFFF5B224),
                brandCode = "HARMAN",
                shortTitle = "PHOENIX",
                isoCode = "200"
            )
            // Agfa / Agfachrome (Classic orange-red + silver)
            id.contains("agfa") -> FilmCanisterLivery(
                bodyTop = Color(0xFFD93B22),
                bodyBottom = Color(0xFF962010),
                bandColor = Color(0xFFECEAE4),
                accentStripe = Color(0xFFF29818),
                labelInk = Color.White,
                bandInk = Color(0xFF1B1A18),
                brandCode = "AGFA",
                shortTitle = "RSX II",
                isoCode = iso.ifEmpty { "100" }
            )
            // Generic B&W fallback
            stock.isMonochrome -> FilmCanisterLivery(
                bodyTop = Color(0xFF32343A),
                bodyBottom = Color(0xFF18191D),
                bandColor = Color(0xFFE6E4DE),
                accentStripe = Color(0xFF8C909C),
                labelInk = Color.White,
                bandInk = Color(0xFF16161A),
                brandCode = stock.brand.uppercase(Locale.US).take(7),
                shortTitle = stock.name.take(7).uppercase(Locale.US),
                isoCode = iso.ifEmpty { "400" }
            )
            // Generic Color fallback
            else -> FilmCanisterLivery(
                bodyTop = Color(stock.accentColorHex),
                bodyBottom = Color(stock.accentColorHex).copy(alpha = 0.72f),
                bandColor = Color(0xFF1C1C20),
                accentStripe = Color(0xFFF4F1E8),
                labelInk = Color.White,
                bandInk = Color.White,
                brandCode = stock.brand.uppercase(Locale.US).take(7),
                shortTitle = stock.name.take(8).uppercase(Locale.US),
                isoCode = iso.ifEmpty { "200" }
            )
        }
    }

    private fun extractIso(name: String, id: String): String {
        val m = Regex("(3200|1600|800|500|400|250|200|160|125|100|64|50|25)").find("$name $id")
        return m?.value ?: ""
    }
}

/**
 * Realistic 35mm Film Canister / Instant Pack carousel card for the main camera dock.
 * Renders metallic end-caps, protruding spool core, authentic brand livery, DX code grid,
 * and a brown translucent film leader tongue with sprocket holes.
 */
@Composable
fun RealisticFilmCanisterCard(
    stock: FilmStock,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val livery = FilmLiveryRegistry.liveryFor(stock)
    val liftOffset by animateDpAsState(targetValue = if (selected) (-4).dp else 0.dp, label = "lift")

    Column(
        modifier = modifier
            .padding(top = 4.dp, bottom = 2.dp)
            .width(76.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .offset(y = liftOffset)
                .width(68.dp)
                .height(60.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            RealisticCanisterGraphic(
                livery = livery,
                selected = selected,
                engine = stock.engine,
                width = 66.dp,
                height = 58.dp
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stock.name.replace("Fujifilm ", "").replace("Kodak ", "").replace("Ilford ", ""),
            color = if (selected) Color(0xFFF6C21A) else Color(0xFFDCD9D0),
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = LocalTextStyle.current.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            )
        )
    }
}

/**
 * Compact realistic canister thumbnail for the 72-film catalog sheet.
 */
@Composable
fun RealisticCanisterGraphic(
    livery: FilmCanisterLivery,
    selected: Boolean,
    engine: EngineType,
    width: Dp,
    height: Dp
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height),
        contentAlignment = Alignment.TopStart
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            if (livery.isOpticalLens) {
                // Authentic Vintage 35mm Film Box / Archival Slide Mount (zero AI neon!)
                val boxW = w * 0.84f
                val boxH = h * 0.86f
                val left = (w - boxW) * 0.5f
                val top = h - boxH
                val cr = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                // Matte vintage paperboard / anodized body
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(livery.bodyTop, livery.bodyBottom)),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = cr
                )
                // Top folding box flap crease line
                drawLine(
                    color = Color.Black.copy(alpha = 0.25f),
                    start = Offset(left + 2.dp.toPx(), top + boxH * 0.14f),
                    end = Offset(left + boxW - 2.dp.toPx(), top + boxH * 0.14f),
                    strokeWidth = 0.8.dp.toPx()
                )
                // Classic color identification band across lower third
                drawRect(
                    color = livery.bandColor,
                    topLeft = Offset(left, top + boxH * 0.62f),
                    size = Size(boxW, boxH * 0.22f)
                )
                // Hairline accent rule above color band
                drawRect(
                    color = livery.accentStripe.copy(alpha = 0.8f),
                    topLeft = Offset(left, top + boxH * 0.56f),
                    size = Size(boxW, boxH * 0.04f)
                )
                // Subtle paper/metal edge highlight
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.12f),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = cr,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx())
                )
                if (selected) {
                    drawRoundRect(
                        color = Color(0xFFD4A955),
                        topLeft = Offset(left - 0.8.dp.toPx(), top - 0.8.dp.toPx()),
                        size = Size(boxW + 1.6.dp.toPx(), boxH + 1.6.dp.toPx()),
                        cornerRadius = cr,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx())
                    )
                }
                return@Canvas
            }

            if (livery.isInstantPack) {
                // Polaroid / Instax glossy film cartridge pack
                val packW = w * 0.86f
                val packH = h * 0.88f
                val left = (w - packW) * 0.5f
                val top = h - packH
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(livery.bodyTop, livery.bodyBottom)),
                    topLeft = Offset(left, top),
                    size = Size(packW, packH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
                // Dark ejection slot
                drawRect(
                    color = Color(0xFF141418),
                    topLeft = Offset(left + packW * 0.14f, top + packH * 0.10f),
                    size = Size(packW * 0.72f, packH * 0.08f)
                )
                // Rainbow accent stripe
                val stripeY = top + packH * 0.74f
                val colors = listOf(Color(0xFFE63946), Color(0xFFF4A261), Color(0xFFE9C46A), Color(0xFF2A9D8F), Color(0xFF457B9D))
                val segW = (packW * 0.82f) / colors.size
                colors.forEachIndexed { idx, c ->
                    drawRect(
                        color = c,
                        topLeft = Offset(left + packW * 0.09f + idx * segW, stripeY),
                        size = Size(segW, packH * 0.09f)
                    )
                }
                if (selected) {
                    drawRoundRect(
                        color = Color(0xFFF6C21A),
                        topLeft = Offset(left, top),
                        size = Size(packW, packH),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx())
                    )
                }
                return@Canvas
            }

            // 1) Protruding 35mm film leader tongue on the right with sprocket holes!
            val leaderLeft = w * 0.66f
            val leaderTop = h * 0.25f
            val leaderW = w * 0.32f
            val leaderH = h * 0.62f
            val leaderPath = Path().apply {
                moveTo(leaderLeft, leaderTop)
                lineTo(leaderLeft + leaderW * 0.85f, leaderTop)
                quadraticTo(
                    leaderLeft + leaderW, leaderTop,
                    leaderLeft + leaderW, leaderTop + leaderH * 0.28f
                )
                lineTo(leaderLeft + leaderW * 0.62f, leaderTop + leaderH * 0.56f)
                lineTo(leaderLeft + leaderW * 0.62f, leaderTop + leaderH)
                lineTo(leaderLeft, leaderTop + leaderH)
                close()
            }
            drawPath(
                path = leaderPath,
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFF4A2C1B), Color(0xFF7A482B), Color(0xFF633922))
                )
            )
            // Sprocket holes on leader
            val holeW = w * 0.055f
            val holeH = h * 0.075f
            for (k in 0..2) {
                val hx = leaderLeft + w * 0.06f + k * (w * 0.085f)
                if (hx + holeW < leaderLeft + leaderW * 0.92f) {
                    drawRoundRect(
                        color = Color(0xFF101013),
                        topLeft = Offset(hx, leaderTop + h * 0.045f),
                        size = Size(holeW, holeH),
                        cornerRadius = CornerRadius(1.dp.toPx())
                    )
                }
                if (k < 2) {
                    drawRoundRect(
                        color = Color(0xFF101013),
                        topLeft = Offset(hx, leaderTop + leaderH - h * 0.12f),
                        size = Size(holeW, holeH),
                        cornerRadius = CornerRadius(1.dp.toPx())
                    )
                }
            }

            // 2) Top protruding spool spindle core
            val bodyLeft = w * 0.04f
            val bodyW = w * 0.68f
            val spoolW = bodyW * 0.38f
            val spoolLeft = bodyLeft + (bodyW - spoolW) * 0.5f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFF1A1A1E), Color(0xFF4B4D56), Color(0xFF1C1C20))
                ),
                topLeft = Offset(spoolLeft, 0f),
                size = Size(spoolW, h * 0.13f),
                cornerRadius = CornerRadius(2.dp.toPx())
            )

            // 3) Top & bottom metal crimp caps
            val capH = h * 0.10f
            val bodyTop = h * 0.11f
            val bodyH = h * 0.86f
            val metalCapBrush = Brush.horizontalGradient(
                listOf(Color(0xFF202126), Color(0xFF565963), Color(0xFF2A2B31), Color(0xFF15161A))
            )
            drawRoundRect(
                brush = metalCapBrush,
                topLeft = Offset(bodyLeft - w * 0.02f, bodyTop),
                size = Size(bodyW + w * 0.04f, capH),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
            drawRoundRect(
                brush = metalCapBrush,
                topLeft = Offset(bodyLeft - w * 0.02f, bodyTop + bodyH - capH),
                size = Size(bodyW + w * 0.04f, capH),
                cornerRadius = CornerRadius(2.dp.toPx())
            )

            // 4) Cylindrical canister body with 3D cylindrical specular shading
            val labelTop = bodyTop + capH * 0.85f
            val labelH = bodyH - capH * 1.7f
            drawRect(
                brush = Brush.verticalGradient(listOf(livery.bodyTop, livery.bodyBottom)),
                topLeft = Offset(bodyLeft, labelTop),
                size = Size(bodyW, labelH)
            )

            // Signature stripe band (clean upper enamel zone for brandCode, spacious lower band for title + ISO)
            if (livery.diagonalBand) {
                val p = Path().apply {
                    moveTo(bodyLeft, labelTop + labelH * 0.50f)
                    lineTo(bodyLeft + bodyW, labelTop + labelH * 0.30f)
                    lineTo(bodyLeft + bodyW, labelTop + labelH * 0.72f)
                    lineTo(bodyLeft, labelTop + labelH * 0.90f)
                    close()
                }
                drawPath(p, livery.bandColor)
            } else {
                drawRect(
                    color = livery.bandColor,
                    topLeft = Offset(bodyLeft, labelTop + labelH * 0.43f),
                    size = Size(bodyW, labelH * 0.44f)
                )
            }

            // Crisp thin accent pinstripe strictly BELOW upper brand zone (never slices brand text!)
            drawRect(
                color = livery.accentStripe,
                topLeft = Offset(bodyLeft, labelTop + labelH * 0.375f),
                size = Size(bodyW, labelH * 0.055f)
            )

            // Mini silver DX barcode squares neatly tucked at bottom-right corner below band (never touches ISO text!)
            val dxSize = w * 0.042f
            for (r in 0..1) {
                for (c in 0..1) {
                    drawRect(
                        color = if ((r + c) % 2 == 0) Color(0xFFD5D8DE) else Color(0xFF141418),
                        topLeft = Offset(bodyLeft + bodyW - dxSize * 2.25f + c * dxSize, labelTop + labelH - dxSize * 2.1f + r * dxSize),
                        size = Size(dxSize * 0.85f, dxSize * 0.85f)
                    )
                }
            }

            // Cylindrical highlight + edge shadow overlay for tactile 3D metallic sheen
            drawRect(
                brush = Brush.horizontalGradient(
                    0.0f to Color.Black.copy(alpha = 0.35f),
                    0.22f to Color.White.copy(alpha = 0.22f),
                    0.45f to Color.Transparent,
                    0.82f to Color.Black.copy(alpha = 0.22f),
                    1.0f to Color.Black.copy(alpha = 0.48f)
                ),
                topLeft = Offset(bodyLeft, labelTop),
                size = Size(bodyW, labelH)
            )

            // Selection golden halo around cassette body
            if (selected) {
                drawRoundRect(
                    color = Color(0xFFF6C21A),
                    topLeft = Offset(bodyLeft - w * 0.025f, bodyTop - 1.dp.toPx()),
                    size = Size(bodyW + w * 0.05f, bodyH + 2.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx())
                )
            }
        }

        // Crisp printed typography onto canister / archival film-box face
        if (livery.isOpticalLens) {
            Column(
                modifier = Modifier
                    .padding(start = width * 0.08f, top = height * 0.26f)
                    .width(width * 0.84f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = livery.brandCode,
                    color = livery.labelInk.copy(alpha = 0.72f),
                    fontSize = 6.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    lineHeight = 7.sp
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = livery.shortTitle,
                    color = livery.labelInk,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    lineHeight = 9.sp
                )
            }
        } else {
            val labelWidth = if (livery.isInstantPack) width * 0.84f else width * 0.68f
            val leftStart = if (livery.isInstantPack) width * 0.08f else width * 0.04f
            // Upper brand zone (strictly above pinstripe — aligned TopStart, ZERO clipping or overlap!)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = leftStart, top = height * 0.21f)
                    .width(labelWidth)
                    .height(height * 0.22f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = livery.brandCode,
                    color = livery.labelInk,
                    fontSize = if (width >= 56.dp) 6.sp else 4.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    lineHeight = if (width >= 56.dp) 7.sp else 5.sp,
                    style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
            }
            // Lower color band zone (shortTitle + ISO centered cleanly inside color band — NEVER touches pinstripe or bottom cap!)
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = leftStart, top = height * 0.495f)
                    .width(labelWidth)
                    .height(height * 0.30f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = livery.shortTitle,
                    color = if (livery.isInstantPack) livery.labelInk else livery.bandInk,
                    fontSize = if (width >= 56.dp) 7.sp else 5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    lineHeight = if (width >= 56.dp) 8.sp else 5.5.sp,
                    style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
                if (livery.isoCode.isNotEmpty() && width >= 40.dp) {
                    Text(
                        text = livery.isoCode,
                        color = if (livery.isInstantPack) Color(0xFF55555E) else livery.bandInk.copy(alpha = 0.9f),
                        fontSize = 6.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        lineHeight = 7.sp,
                        style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                }
            }
        }

        // Restrained monochrome archival corner tag — hidden on tiny <42dp mini buttons so text never collides!
        if (width >= 42.dp) {
            val badgeColor = when (engine) {
                EngineType.OPEN_CAMERA -> Color(0xFFD5D2C8)
                EngineType.SPEKTRALAB -> Color(0xFFD4A955)
                EngineType.FOTUFILM -> Color(0xFF8AB89B)
                EngineType.CUSTOM_LUT -> Color(0xFFE5C185)
            }
            val badgeText = engine.shortBadge
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 1.dp, end = 1.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xD9141312))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp)
            ) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 6.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
