// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.changelog

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

data class ChangelogFeatureItem(
    val id: String,
    val tag: String,
    val title: String,
    val summary: String,
    val howToUse: String,
    val icon: ImageVector,
    val accent: Color
)

data class ChangelogRelease(
    val version: String,
    val dateLabel: String,
    val headline: String,
    val badge: String,
    val features: List<ChangelogFeatureItem>
)

/**
 * Permanent structured changelog history for TRED.
 * Every future version MUST prepend its new ChangelogRelease entry at the top of this list!
 */
val TRED_CHANGELOG_RELEASES: List<ChangelogRelease> = listOf(
    ChangelogRelease(
        version = "v2.10.0",
        dateLabel = "2026.12",
        headline = "Custom 3D LUT · Apple Palette · 4K60 HEVC · native 120Hz",
        badge = "Latest Version",
        features = listOf(
            ChangelogFeatureItem(
                id = "210_custom_lut",
                tag = "127 Styles",
                title = "Fourth color engine “Custom LUT” pinned & one-tap unfiltered original",
                summary = "Adds 22 measured 16-bit 33³ spectral and custom 3D LUTs (Agfa Vista 100, Fuji Natura 1600, FP-100C and more) for 127 styles in total, plus a zero-filter original and remembered film-library position.",
                howToUse = "Tap the film canister at the bottom right and “Custom LUT” is first at the top; the top card switches to “Plain Capture · Unfiltered Original (No Filter)” in one tap. Every film you pick is recorded under “Frequent” and the last scroll position is remembered, so reopening lands straight on your current film.",
                icon = Icons.Default.AutoAwesome,
                accent = Color(0xFFE8B84B)
            ),
            ChangelogFeatureItem(
                id = "210_apple_palette",
                tag = "Photography Styles",
                title = "1:1 Apple Liquid Glass Palette (dedicated screen)",
                summary = "Fully recreates 15 photographic styles (5 base tones + 9 moods + standard), the 9×9 tone/color pad and the bottom palette intensity slider, with every aspect ratio supported and 120fps transitions.",
                howToUse = "Tap “Palette” in the camera quick bar to enter its own screen: swipe left/right through 15 styles, drag the 9×9 pad to fine-tune “Tone (tonal range)” and “Color (vividness)” live, slide the bottom “Palette” slider to control overall intensity, and tap “×” at the bottom left to go back.",
                icon = Icons.Default.Palette,
                accent = Color(0xFFFDA4AF)
            ),
            ChangelogFeatureItem(
                id = "210_tilt_shift",
                tag = "Optical Miniature",
                title = "Linear-light optical tilt-shift (miniature landscape)",
                summary = "Simulates real tilt-shift linear-light circular aperture blur with horizontal / vertical / diagonal axes and natural, clear out-of-focus transitions.",
                howToUse = "Tap “Tilt” at the top of the camera to enable it, choose the horizontal / vertical / diagonal focus-plane direction and adjust the sharp band position, range and blur strength live; tap “Off” to turn it off and collapse the controls.",
                icon = Icons.Default.BlurOn,
                accent = Color(0xFF7DD3FC)
            ),
            ChangelogFeatureItem(
                id = "210_video_120hz",
                tag = "4K60 & High Refresh",
                title = "True hardware 4K 60fps HEVC high-bitrate video & 120Hz across the whole UI",
                summary = "Hardware video encoding was rebuilt with HEVC (H.265) true 4K 60fps encoding by default and maximum or custom bitrates (10–150 Mbps); the system camera's 60Hz cap is lifted so the whole UI runs at 120Hz.",
                howToUse = "Swipe the bottom mode dial to “Video” and pick 4K 60fps, codec (HEVC / H.264) and bitrate tier from the top spec capsule or “Settings → Video Specs” (custom 10–150 Mbps supported); Settings, the film library and the gallery now scroll at full 120Hz.",
                icon = Icons.Default.Videocam,
                accent = Color(0xFF86EFAC)
            ),
            ChangelogFeatureItem(
                id = "210_quality_speed",
                tag = "Quality & Speed",
                title = "Clean night noise reduction, multi-core 4× faster output & rebuilt retro / landscape modes",
                summary = "Low-light hardware MFNR noise reduction cuts color noise in night shots dramatically; multi-core parallelism and single-pass memory fusion make the pipeline 3.5–4.5× faster; the retro body was rebuilt with zero compression and photo/video switching without stretching.",
                howToUse = "Takes effect on update: in good light the original 12-bit RAW film texture is kept, and low light / night turns on hardware multi-frame noise reduction automatically; “Retro” at the top right brings the Leica-style top plate and textured leatherette, and landscape widens the viewfinder considerably.",
                icon = Icons.Default.Speed,
                accent = Color(0xFFF3C653)
            ),
            ChangelogFeatureItem(
                id = "210_spectral_fix",
                tag = "Color & Fixes",
                title = "True spectral color reproduction & CineStill 800T white-blob sky fixed for good",
                summary = "Fixes color silver-halide films turning B&W and Display-P3 washout, restoring native darkroom dye color; and removes the occasional big overexposed white blob when CineStill 800T shoots an overcast sky.",
                howToUse = "Takes effect on update: all 25 darkroom films and 47 silver-halide films look saturated and clear, and CineStill 800T keeps its real physical red halation at night while daytime / overcast sky highlights roll off naturally.",
                icon = Icons.Default.Tune,
                accent = Color(0xFFC4B5FD)
            ),
            ChangelogFeatureItem(
                id = "210_exif_gps",
                tag = "Metadata & Location",
                title = "Full EXIF camera info from every engine & optional photo location",
                summary = "All 4 engines, plus re-developed and edited photos, write model, focal length, aperture, shutter and ISO; adds a privacy-first “Photo location” switch.",
                howToUse = "After you turn on “Settings → Capture & Framing → Photo location” (off by default) and grant location permission, photos and videos show where they were shot — including map footprints — in the system gallery, and it can be turned off any time with one tap.",
                icon = Icons.Default.LocationOn,
                accent = Color(0xFF93C5FD)
            )
        )
    ),
    ChangelogRelease(
        version = "v2.9.0",
        dateLabel = "2026.11",
        headline = "Pro viewfinder control · Leica stepless wheel · faster batch darkroom work",
        badge = "Version History",
        features = listOf(
            ChangelogFeatureItem(
                id = "290_aeaf",
                tag = "Viewfinder Control",
                title = "Long-press AE/AF lock in the viewfinder",
                summary = "When recomposing street shots or backlit portraits, metering and focus stay rock steady instead of jumping around.",
                howToUse = "Long-press about 0.5s on any subject in the frame (with a light haptic tick): a golden double-line lock frame and the top “AE/AF LOCK” badge appear and the lock is set; tap the golden badge or tap the frame to refocus and unlock.",
                icon = Icons.Default.Lock,
                accent = Color(0xFFE8B84B)
            ),
            ChangelogFeatureItem(
                id = "290_split",
                tag = "Live Preview",
                title = "60fps half-screen live split compare (original left / film right)",
                summary = "Pull out a live compare line in one tap while picking a film or tuning white balance to feel the film color and highlight roll-off directly.",
                howToUse = "Tap the “Split Compare” icon at the top right of the camera (or enable it in Settings) and drag the round “◀ ▶” handle in the centre of the frame to compare live; the split line only affects the viewfinder and is never burned into video or Live Photos.",
                icon = Icons.Default.Compare,
                accent = Color(0xFF7DD3FC)
            ),
            ChangelogFeatureItem(
                id = "290_ruler",
                tag = "Focal Wheel",
                title = "Minimal focal bar & Leica-style stepless focal wheel",
                summary = "Redundant buttons removed so nothing is crowded, the stepless wheel is stabilised and buttery smooth, and native optical focal lengths are highlighted in gold.",
                howToUse = "Open the “XXmm” focal capsule at the bottom to pick any focal length (a gold dot marks a true physical optical lens); tap the gold tick button on the right or long-press any focal length to enter the stepless wheel — slide left to zoom in, right to zoom out, and it snaps magnetically to native optical focal lengths when you let go.",
                icon = Icons.Default.Straighten,
                accent = Color(0xFFF3C653)
            ),
            ChangelogFeatureItem(
                id = "290_batch",
                tag = "Gallery Efficiency",
                title = "Multi-select batch management & 1–9 photo batch import",
                summary = "Pick several old photos at once and develop them with the same film; the gallery supports batch re-develop, contact sheets, export and delete.",
                howToUse = "In the gallery, tap “Import” at the top right to pick 1–9 old photos from the system gallery and queue them for developing; tap “Select” at the top right or long-press any photo to select several, then use “Change film”, “Contact sheet (2-9)”, “Export” or “Delete” in the bottom action bar.",
                icon = Icons.Default.Checklist,
                accent = Color(0xFF86EFAC)
            ),
            ChangelogFeatureItem(
                id = "290_exif",
                tag = "Gallery White Border",
                title = "Custom photographer credit on the white-border bottom EXIF plate",
                summary = "Enter your own credit and choose which fields to show, with a live mini plate preview — built to stand out when you share.",
                howToUse = "Open “Settings → Auto Gallery White Border → White border bottom EXIF film plate”, enter your credit in the field below (defaults to TRED when empty), and choose whether to print the film name / focal length / exposure settings / shooting date.",
                icon = Icons.Default.Badge,
                accent = Color(0xFFFDA4AF)
            ),
            ChangelogFeatureItem(
                id = "290_stability",
                tag = "Compatibility Fixes",
                title = "Telephoto and Live Photo compatibility reinforced across brands, core crashes fixed for good",
                summary = "Fixes the crash when the gallery is emptied, all switches such as the composition grid are now remembered permanently, and vivo/iQOO & Honor Live Photo dual protocols are strengthened.",
                howToUse = "Takes effect on update: every enabled grid, histogram, level, aspect ratio and white border is restored after fully closing the app; the original OPPO Live Photo path is untouched, while vivo/iQOO and Honor gain V1+V2 dual protocols with exact 1s–6s durations.",
                icon = Icons.Default.Shield,
                accent = Color(0xFFC4B5FD)
            ),
            ChangelogFeatureItem(
                id = "290_changelog",
                tag = "Release Center",
                title = "Interactive changelog & a new matching guide",
                summary = "Each update automatically shows what's new, and tapping any card gives you step-by-step instructions.",
                howToUse = "Every future major and minor release keeps being archived here; you can revisit past releases any time from “Settings → Changelog” or the top of the Guide screen.",
                icon = Icons.Default.NewReleases,
                accent = Color(0xFFE8B84B)
            )
        )
    ),
    ChangelogRelease(
        version = "v2.8.0",
        dateLabel = "2026.11",
        headline = "Pixel-accurate spotlight tour · darkroom contact sheets · recipe code sharing",
        badge = "Version History",
        features = listOf(
            ChangelogFeatureItem(
                id = "280_spotlight",
                tag = "Onboarding",
                title = "6-step pixel-accurate spotlight demo",
                summary = "Measures the exact screen coordinates of every button on the real device to highlight the core gestures and mode dial with zero offset.",
                howToUse = "Plays automatically on first launch, and can be replayed any time from “Settings → Replay the onboarding tour” or the top of the Guide screen.",
                icon = Icons.Default.AutoAwesome,
                accent = Color(0xFFE8B84B)
            ),
            ChangelogFeatureItem(
                id = "280_import_contact",
                tag = "Contact Sheet",
                title = "Import from the system gallery & 35mm darkroom contact sheets",
                summary = "Import old phone photos into TRED and re-develop them with 104 films, and combine 2–9 finished photos into a 35mm contact sheet page with sprocket holes.",
                howToUse = "Tap “Import” at the top right of the gallery to bring in old photos; select 2–9 finished photos and tap “Contact sheet” to build a 2400px silver-halide contact sheet page and sync it to the system gallery.",
                icon = Icons.Default.GridView,
                accent = Color(0xFF93C5FD)
            ),
            ChangelogFeatureItem(
                id = "280_fav_timer_level",
                tag = "Shooting Tools",
                title = "Favorite films pinned on top, self-timer & electronic level",
                summary = "Star your usual films to keep them on top, with a mechanical-ticking 3s/5s/10s self-timer and a ±0.85° golden level.",
                howToUse = "Tap the star on a card in the film library to favorite it; turn on the electronic level or pick the self-timer delay in “Settings → Capture & Framing”, and tap the centre of the frame to cancel the countdown at any time.",
                icon = Icons.Default.Timer,
                accent = Color(0xFF86EFAC)
            ),
            ChangelogFeatureItem(
                id = "280_recipe_share",
                tag = "Recipe Sharing",
                title = "TRED1 film recipe codes & 4:5 darkroom recipe poster cards",
                summary = "Turn your personal white balance, grain, halation and paper recipe into a code or a handsome poster card for friends to recreate.",
                howToUse = "Tap the “Recipe” icon at the bottom to “Copy recipe code”, “Export recipe poster”, or paste a friend's TRED1 code to apply the same look instantly.",
                icon = Icons.Default.QrCode2,
                accent = Color(0xFFFDA4AF)
            ),
            ChangelogFeatureItem(
                id = "280_whiteborder_exif",
                tag = "Gallery White Border",
                title = "Optional bottom EXIF film plate on the gallery white border",
                summary = "Adapts the gallery margin automatically for 4:3 / 3:2 / 1:1 / XPan, printing the film and shooting settings at the bottom in a very fine monospaced face.",
                howToUse = "Enable “Auto Gallery White Border” and “White border bottom EXIF film plate” in “Settings → Borders & Tools” to print it automatically.",
                icon = Icons.Default.PhotoLibrary,
                accent = Color(0xFFE5E5EA)
            ),
            ChangelogFeatureItem(
                id = "280_legacy_compat",
                tag = "Legacy Device Support",
                title = "Fallback-free support for Android 8–11 / MIUI top bars and old GPUs",
                summary = "Fixes SurfaceView punching through and erasing the top bar on older systems, so even old Mali GPUs and low-memory devices run 800T smoothly.",
                howToUse = "Native auto-probing is built in: new flagships keep the 100% native Vulkan physical color pipeline, while low memory or old drivers switch seamlessly to an equivalent silver-halide CPU recipe as a fallback.",
                icon = Icons.Default.Camera,
                accent = Color(0xFFC4B5FD)
            )
        )
    )
)

/**
 * Editorial Darkroom Interactive Changelog Screen:
 * - Animated 35mm film-perforation hero banner
 * - Spring version timeline selector (v2.9.0 / v2.8.0 / future releases)
 * - Expandable interactive feature cards with step-by-step "How It Works"
 */
@Composable
fun ChangelogScreen(
    onBack: () -> Unit,
    onOpenGuide: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var selectedIdx by remember { mutableIntStateOf(0) }
    val activeRelease = TRED_CHANGELOG_RELEASES.getOrElse(selectedIdx) { TRED_CHANGELOG_RELEASES.first() }
    var expandedId by remember(activeRelease.version) {
        mutableStateOf<String?>(activeRelease.features.firstOrNull()?.id)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Minimalist Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Changelog", color = Color(0xFFF5F5F7), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("New features and interaction guide for every TRED generation", color = Color(0xFF7D7D87), fontSize = 11.sp)
            }
            if (onOpenGuide != null) {
                Row(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF17171B))
                        .border(0.6.dp, Color(0xFF2B2B34), RoundedCornerShape(999.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenGuide()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.MenuBook, contentDescription = null, tint = Color(0xFFE8B84B), modifier = Modifier.size(13.dp))
                    Text("Guide", color = Color(0xFFEAEAEF), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Interactive Version Timeline Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TRED_CHANGELOG_RELEASES.forEachIndexed { idx, rel ->
                val isSel = idx == selectedIdx
                val bg by animateColorAsState(
                    targetValue = if (isSel) Color(0xFFE8B84B) else Color(0xFF141418),
                    animationSpec = tween(180),
                    label = "verTabBg$idx"
                )
                val fg by animateColorAsState(
                    targetValue = if (isSel) Color.Black else Color(0xFFD0D0D8),
                    animationSpec = tween(180),
                    label = "verTabFg$idx"
                )
                val scale by animateFloatAsState(
                    targetValue = if (isSel) 1.03f else 0.97f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                    label = "verTabScale$idx"
                )
                Row(
                    modifier = Modifier
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(RoundedCornerShape(999.dp))
                        .background(bg)
                        .border(
                            0.7.dp,
                            if (isSel) Color(0xFFE8B84B) else Color(0xFF26262E),
                            RoundedCornerShape(999.dp)
                        )
                        .clickable {
                            if (selectedIdx != idx) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedIdx = idx
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = rel.version,
                        color = fg,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    if (idx == 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isSel) Color.Black.copy(alpha = 0.16f) else Color(0xFFE8B84B).copy(alpha = 0.22f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "NEW",
                                color = if (isSel) Color.Black else Color(0xFFE8B84B),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Animated Release Body
        AnimatedContent(
            targetState = activeRelease,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 18 }) togetherWith fadeOut(tween(150))
            },
            label = "releaseContent",
            modifier = Modifier.weight(1f)
        ) { release ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReleaseFilmHeroCard(release = release)

                Text(
                    text = "Tap any card to expand the instructions (${release.features.size} updates in total)",
                    color = Color(0xFF7D7D88),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )

                release.features.forEach { item ->
                    InteractiveChangelogCard(
                        item = item,
                        expanded = expandedId == item.id,
                        onToggle = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            expandedId = if (expandedId == item.id) null else item.id
                        }
                    )
                }

                if (onOpenGuide != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF141418))
                            .border(0.6.dp, Color(0xFF2A2A32), RoundedCornerShape(14.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenGuide()
                            }
                            .padding(horizontal = 15.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Want more detailed instructions?", color = Color(0xFFF2F2F5), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Open the full Guide for every capture and darkroom tip", color = Color(0xFF8A8A94), fontSize = 11.sp)
                        }
                        Text("Open Guide →", color = Color(0xFFE8B84B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun ReleaseFilmHeroCard(release: ChangelogRelease) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF1B1812), Color(0xFF121216), Color(0xFF16151B))
                )
            )
            .border(0.8.dp, Color(0xFFE8B84B).copy(alpha = 0.38f), RoundedCornerShape(16.dp))
    ) {
        // Subtle top 35mm film sprocket strip accent
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .align(Alignment.TopCenter)
        ) {
            val holeW = 10.dp.toPx()
            val holeH = 5.dp.toPx()
            val step = 20.dp.toPx()
            var x = 10.dp.toPx()
            while (x + holeW < size.width - 8.dp.toPx()) {
                drawRoundRect(
                    color = Color(0xFFE8B84B).copy(alpha = 0.16f),
                    topLeft = Offset(x, 6.dp.toPx()),
                    size = Size(holeW, holeH),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
                x += step
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "TRED ${release.version}",
                    color = Color(0xFFF6F4EE),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFE8B84B).copy(alpha = 0.20f))
                        .border(0.6.dp, Color(0xFFE8B84B).copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = release.badge,
                        color = Color(0xFFE8B84B),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = release.dateLabel,
                    color = Color(0xFF8C8C96),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = release.headline,
                color = Color(0xFFCBCBD4),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
    }
}

@Composable
private fun InteractiveChangelogCard(
    item: ChangelogFeatureItem,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val chevronDeg by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "chgChev${item.id}"
    )
    val borderCol by animateColorAsState(
        targetValue = if (expanded) item.accent.copy(alpha = 0.52f) else Color(0xFF23232A),
        animationSpec = tween(200),
        label = "chgBorder${item.id}"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (expanded) Color(0xFF151519) else Color(0xFF111114))
            .border(0.75.dp, borderCol, RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(item.accent.copy(alpha = 0.14f))
                    .border(0.6.dp, item.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.accent,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(item.accent.copy(alpha = 0.16f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = item.tag,
                            color = item.accent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = item.title,
                    color = Color(0xFFF4F4F7),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = Color(0xFF888892),
                modifier = Modifier
                    .size(19.dp)
                    .graphicsLayer { rotationZ = chevronDeg }
            )
        }

        Spacer(Modifier.height(7.dp))

        Text(
            text = item.summary,
            color = Color(0xFFA8A8B4),
            fontSize = 12.sp,
            lineHeight = 18.sp
        )

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(130))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0D0D10))
                    .border(0.5.dp, item.accent.copy(alpha = 0.26f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(item.accent)
                    )
                    Text(
                        text = "How to use",
                        color = item.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = item.howToUse,
                    color = Color(0xFFDCDCE4),
                    fontSize = 11.8.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

/**
 * Sleek One-Time First-Upgrade "What's New" Modal Dialog:
 * Automatically pops up ONCE whenever a user installs/updates to a new version (after onboarding),
 * so users immediately discover every major new feature!
 */
@Composable
fun WhatsNewModalDialog(
    release: ChangelogRelease = TRED_CHANGELOG_RELEASES.first(),
    onOpenFullChangelog: () -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        app.spektracam.ui.util.UnlockHighRefreshRateForCurrentWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF111114))
                .border(0.85.dp, Color(0xFFE8B84B).copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFFE8B84B))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = release.version,
                            color = Color.Black,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(
                        text = "What's new",
                        color = Color(0xFFF5F5F7),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1D1D22))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Off", tint = Color(0xFFB4B4BC), modifier = Modifier.size(15.dp))
                }
            }

            Text(
                text = release.headline,
                color = Color(0xFF9C9CA8),
                fontSize = 11.5.sp
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                release.features.take(6).forEach { feat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0xFF17171C))
                            .border(0.5.dp, Color(0xFF26262E), RoundedCornerShape(11.dp))
                            .padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(feat.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(feat.icon, contentDescription = null, tint = feat.accent, modifier = Modifier.size(15.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(feat.title, color = Color(0xFFF2F2F5), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(feat.summary, color = Color(0xFF94949F), fontSize = 10.8.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color(0xFF1E1E25))
                        .border(0.6.dp, Color(0xFF30303A), RoundedCornerShape(11.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenFullChangelog()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Full log & tips", color = Color(0xFFE8E8EE), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color(0xFFE8B84B))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Get Started", color = Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
