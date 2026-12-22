// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.BuildConfig

/**
 * Complete up-to-date beginner & pro guide for TRED v2.10.0.
 * Always kept synchronized with every new release in TRED_CHANGELOG_RELEASES.
 */
@Composable
fun GuideScreen(
    onBack: () -> Unit,
    onReplayOnboarding: (() -> Unit)? = null,
    onOpenChangelog: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column {
                Text("Guide", color = Color(0xFFF5F5F7), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("TRED v${BuildConfig.VERSION_NAME} Complete Guide", color = Color(0xFF7D7D87), fontSize = 11.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            // Dual quick-action banners: Version Changelog + Spotlight Walkthrough
            if (onOpenChangelog != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A1812))
                        .border(0.8.dp, Color(0xFFE8B84B).copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable { onOpenChangelog() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "What's new in v${BuildConfig.VERSION_NAME}?",
                            color = Color(0xFFE8B84B),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text("Browse the interactive changelog and highlights from every release", color = Color(0xFFB5B5BE), fontSize = 11.sp)
                    }
                    Text("Changelog →", color = Color(0xFFE8B84B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (onReplayOnboarding != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF141418))
                        .border(0.7.dp, Color(0xFF2C2C36), RoundedCornerShape(12.dp))
                        .clickable { onReplayOnboarding() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Replay the spotlight onboarding tour", color = Color(0xFFF2F2F5), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text("Back to the camera — 6 spotlighted steps show the key buttons and gestures", color = Color(0xFF9494A0), fontSize = 11.sp)
                    }
                    Text("Start tour →", color = Color(0xFFDCDCE4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            GuideCard(
                step = "01 · 127 film styles, Custom LUT pinned on top and unfiltered original",
                body = "• Tap the film canister at the bottom right to open the style library: the pinned “Custom LUT” (22 measured 16-bit spectral and custom 3D LUTs), “Darkroom Film” (25), “Silver-Halide Film” (47) and “Digital Direct” (33), plus a one-tap switch at the top for “Plain Capture · Unfiltered Original”.\n" +
                    "• Memory and favorites: the last used film and scroll position are remembered automatically; tap the star to pin it in the “★ Favorites” tab and at the front of the retro film strip. Tap “Recipe” at the bottom to fine-tune exposure, white balance, grain, halation and paper, and share “TRED1:” recipe codes or a 4:5 darkroom poster card."
            )
            GuideCard(
                step = "02 · Apple Liquid Glass Palette & Optical Tilt-Shift (Miniature)",
                body = "• Apple Palette (v2.10.0): tap “Palette” in the quick bar to open its dedicated screen with 15 photographic styles (5 base tones + 9 moods + standard); drag the 9×9 pad to adjust “Tone (contrast)” and “Color (vividness)”, and slide the bottom “Palette” slider to control overall style intensity. Works with every aspect ratio.\n" +
                    "• Optical Tilt-Shift (v2.10.0): tap “Tilt” at the top to switch on linear-light miniature blur; adjust the focus band horizontally / vertically / diagonally, and tap “Off” to close it."
            )
            GuideCard(
                step = "03 · Pro viewfinder gestures: long-press AE/AF lock, split compare and light control",
                body = "• Independent AE/AF lock: long-press about 0.5s on any subject in the viewfinder (with a light haptic tick) to lock metering, focus and white balance independently; a golden double-line frame and the top “AE/AF LOCK” badge appear, and tapping the badge or the frame unlocks.\n" +
                    "• 60fps half-screen split compare: tap the “Split Compare” icon at the top to show the original on the left and the film on the right; drag the centre handle to compare instantly (never burned into video or Live Photos).\n" +
                    "• Quick light control and clean night noise reduction: tap to focus, then swipe up/down to fine-tune exposure; “A” Highlight Protect balances highlights and shadows automatically, and low light turns on hardware multi-frame MFNR noise reduction; the histogram, composition grid and electronic level (±0.85° golden tick) can stay on from Settings."
            )
            GuideCard(
                step = "04 · Focal wheel, 4K 60fps HEVC video and 1–6s Live Photos",
                body = "• Leica stepless focal wheel: tap the “XXmm” focal capsule at the bottom to pick any focal length (a gold dot marks a native optical lens), or tap the gold tick button on the right for smooth stepless zoom that snaps magnetically to native focal lengths; a 28–85mm rangefinder frameline can be enabled in Settings.\n" +
                    "• Photo / Live / Video: the dial under the shutter starts centred on Photo — swipe left or right for Video and Live. Live Photos support a 1s–6s spring-loaded scale and are packaged as Motion Photo 1.0 in six major brands' formats into DCIM/Camera.\n" +
                    "• 4K 60fps high-bitrate video (v2.10.0): hardware HEVC (H.265) by default, with 720P / 1080P / 4K × 24 / 30 / 60fps, Standard / High Quality / Ultra Max and a custom 10–150 Mbps bitrate, applying all 127 styles and the palette in real time."
            )
            GuideCard(
                step = "05 · Gallery batch import, multi-select and 120fps GPU editing",
                body = "• Batch import and multi-select: tap “Import” at the top right of the gallery to queue 1–9 old photos for developing; tap “Select” or long-press a thumbnail for batch re-develop with another film, a 2–9 frame 35mm contact sheet, batch export and delete.\n" +
                    "• Immersive review & 120fps editing: open a photo and swipe left/right, tap to hide the UI; tap “Edit” for 120fps OpenGL editing with free crop and rotate, light, 8-hue HSL, 5-point curves and local brightness."
            )
            GuideCard(
                step = "06 · Gallery white-border credit, 13 film borders, double exposure and photo location",
                body = "• Gallery white border EXIF plate and 13 film borders: in “Settings → Borders & Tools” you can enable the auto white border with a custom photographer credit plate, or pick one of 13 1:1 film borders such as Kodak / Fuji / Cine / Hasselblad 6×6 / XPan / 4×5.\n" +
                    "• Double exposure: tap the double-circle icon at the top left to shoot overlapping frames on the spot, pick a gallery photo as negative ①, or open “Double Exposure Studio” for 5 optical blends.\n" +
                    "• Photo location and full EXIF (v2.10.0): all 4 engines keep model and exposure EXIF; “Photo location” can be toggled any time in “Settings → Capture & Framing” (off by default), and once enabled photos and videos record where they were taken."
            )
            GuideCard(
                step = "07 · Mechanical retro body, native 120Hz, shutter sounds and community",
                body = "• Tap “Retro / Minimal” at the top right to switch to the Leica-style metal mechanical body with zero compression and no black screen; volume-key blind shooting, self-timer (3s/5s/10s) and a roomy landscape two-handed mode are supported, and Settings / film library / gallery all scroll at full 120Hz.\n" +
                    "• Settings includes 5 realistic mechanical shutter sounds plus silent, a multi-node “Check for updates” (GitHub direct plus Quark / Baidu / Xunlei mirrors) and the official QQ groups (① 1138185619 / ② 1127530631 / ③ 1130870372)."
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun GuideCard(step: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF121215))
            .border(0.6.dp, Color(0xFF222228), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Text(step, color = Color(0xFFF2F2F4), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Default)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Color(0xFFB5B5BE), fontSize = 12.5.sp, lineHeight = 19.5.sp)
    }
}
