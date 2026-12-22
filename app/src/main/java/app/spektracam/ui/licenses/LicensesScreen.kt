// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.licenses

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import app.spektracam.ui.theme.CamColors

/**
 * Complete Open-Source Licenses & Provenance attribution screen for TRED.
 * Explicitly credits every upstream native engine & color-science reference project.
 */
@Composable
fun LicensesScreen(
    engineDiagnostics: String,
    stockCount: Int,
    onBack: () -> Unit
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
                .background(Color(0xFF101116))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column {
                Text("Open Source Licenses & Engine Info", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("TRED v${BuildConfig.VERSION_NAME} · Upstream open-source credits, fully respected and declared", color = CamColors.SilverMuted, fontSize = 11.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            LicenseCard(
                title = "This project — TRED Film Camera (by Tred0)",
                license = "GPL-3.0-or-later",
                body = "Built on SAINTTaiYi/SpektraLab-Android with independently rewritten Kotlin + Jetpack Compose capture UI, Camera2 multi-lens / flash / RAW pipeline, OpenGL ES 3.0 live viewfinder and recording, double-exposure engine, gallery white border and Live Photo packaging. Released under GPL-3.0-or-later with all upstream copyright and license notices retained."
            )

            LicenseCard(
                title = "Darkroom film Android port — SAINTTaiYi/SpektraLab-Android",
                license = "GPL-3.0-or-later",
                body = "Provides the Android GPU render pipeline, VRAM management, JNI bridge, hue calibration and Fotufilm native host support. Upstream repo: https://github.com/SAINTTaiYi/SpektraLab-Android (the full LICENSE and AI-NOTICE.md are kept in the project root)."
            )

            LicenseCard(
                title = "Native darkroom engine — SpektraLab (Hanze Qiu)",
                license = "GPL-3.0-or-later",
                body = "Rewrites the spektrafilm model as a native C++ / Vulkan / Metal engine and provides measured B&W film profiles. Upstream repo: https://github.com/JamesQiu2005/SpektraLab."
            )

            LicenseCard(
                title = "Film models and spectral data — spektrafilm (Andrea Volpato)",
                license = "CC BY-SA 4.0",
                body = "Provides film sensitivity and darkroom printing models, measured color film profiles and paper look-up tables, distributed under CC BY-SA 4.0 (see LICENSE-SPEKTRAFILM.txt in the project root)."
            )

            LicenseCard(
                title = "Silver-halide film engine — Fotufilm (MUAStudio Inc.)",
                license = "Apache-2.0 (code) / CC BY-SA 4.0 (47 film profiles)",
                body = "Engine code is Apache-2.0; the 47 measured film profiles and paper data are CC BY-SA 4.0. Project home: https://fotufilm.com."
            )

            LicenseCard(
                title = "Physical spectral film LUTs — spectral_film_lut (Jan Lohse)",
                license = "MIT License (Copyright (c) 2026 Jan Lohse)",
                body = "Generates high-precision 33³ 16-bit 3D LUTs by physically simulating manufacturer datasheets (380–780nm spectral sensitivity, D-logH curves and dye absorption spectra), providing TRED with 17 measured profiles including Fuji Natura 1600, FP-100C peel-apart, Eterna Vivid × 3523XD, Kodak 5247 II, EXR 5248/5293, Eastman 5250, Vision 320T/5206/5213/5219, E100D reversal paper, Portra 800 porcelain paper, Vericolor III, Agfa Vista 100 and Fuji Pro 160S/160C. Upstream repo: https://github.com/JanLohse/spectral_film_lut."
            )

            LicenseCard(
                title = "Digital Direct color science references — OpenDRT / darktable / Filmulator / RawTherapee & ART",
                license = "MIT / GPL-3.0 (algorithmic reference, independently rewritten in Kotlin / GLSL)",
                body = "TRED's “Digital Direct” color pipeline references the color science of these well-known open-source photography projects and is independently rewritten in Kotlin and OpenGL ES 3.0 shaders:\n" +
                    "• OpenDRT (Jed Smith, MIT): highlight chroma roll-in and a smooth display rendering curve that keeps bright areas natural without color shifts.\n" +
                    "• darktable (GPL-3.0): Filmic RGB and Color Balance RGB three-zone (shadows / midtones / highlights) grading model.\n" +
                    "• Filmulator (GPL-3.0): soft micro-contrast clarity that simulates local developer exhaustion.\n" +
                    "• RawTherapee & ART (GPL-3.0): per-hue HSL fine tuning (skin brightening, sky and foliage hue control)."
            )

            LicenseCard(
                title = "System components, gallery interaction and multi-brand Live Photo specs — AndroidX / Compose / Motion Photo / Aves & Immich",
                license = "Apache-2.0 / GPL-3.0 (design reference and spec compatibility)",
                body = "The interface and media pipeline are built on AndroidX, Jetpack Compose, OpenGL ES 3.0 and Kotlin Coroutines (Apache-2.0);" +
                    "Multi-brand Live Photo packaging follows the Google Android Motion Photo 1.0 specification (.MP.jpg naming, exact Container:Directory byte lengths and <?xpacket?> wrapping), and is compatible with OPPO/OnePlus ColorOS (EXIF ASCII oplus_10485792 / oplus_8388608 + OpCamera XMP), Xiaomi HyperOS (0x8897 + GCamera V2/V1), vivo OriginOS (full capture-state UserComment + VCamera), Samsung OneUI (MotionPhoto_Data + SEFH/SEFT dual-track trailer) and Honor/Huawei MagicOS (60-byte v6_f / LIVE_ trailer), referencing the open-source LengxiQwQ/live-photo-box, oppo-live-photo-maker and MotionPhotoConverter projects;" +
                    "The gallery's edge-to-edge grid and immersive swipe review draw on the minimal interaction philosophy of the open-source Aves and Immich gallery projects."
            )

            Spacer(Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF14151C))
                    .border(0.8.dp, Color(0xFF262832), RoundedCornerShape(12.dp))
                    .padding(13.dp)
            ) {
                Text("Engine Runtime Summary", color = CamColors.KodakAmber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "TRED v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · $stockCount styles loaded\n" +
                        engineDiagnostics.ifBlank { "Waiting for engine init..." },
                    color = CamColors.SilverMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun LicenseCard(title: String, license: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF14151C))
            .border(0.8.dp, Color(0xFF262832), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Text(title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(3.dp))
        Text(license, color = CamColors.KodakAmber, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Color(0xFFCCCED6), fontSize = 12.sp, lineHeight = 18.sp)
    }
}
