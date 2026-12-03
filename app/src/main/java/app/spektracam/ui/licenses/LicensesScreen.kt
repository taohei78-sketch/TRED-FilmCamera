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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
            Column {
                Text("开源许可与引擎信息", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("TRED v${BuildConfig.VERSION_NAME} · 尊重并完整声明上游开源致谢", color = CamColors.SilverMuted, fontSize = 11.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            LicenseCard(
                title = "本项目 — TRED 胶片相机 (by Tred0)",
                license = "GPL-3.0-or-later",
                body = "基于 SAINTTaiYi/SpektraLab-Android 二次开发，独立重写了 Kotlin + Jetpack Compose 拍摄界面、Camera2 多镜头/闪光/RAW 管线、OpenGL ES 3.0 实时取景与录像、双重曝光引擎、画廊白框与实况照片封装模块。遵循 GPL-3.0-or-later 开源条款，保留全部上游版权与许可声明。"
            )

            LicenseCard(
                title = "暗房胶片 Android 移植 — SAINTTaiYi/SpektraLab-Android",
                license = "GPL-3.0-or-later",
                body = "提供 Android 端 GPU 渲染管线、显存管理、JNI 桥接、色相校正标定以及 Fotufilm 原生宿主支持。上游仓库：https://github.com/SAINTTaiYi/SpektraLab-Android（完整 LICENSE 与 AI-NOTICE.md 保留于项目根目录）。"
            )

            LicenseCard(
                title = "原生暗房引擎 — SpektraLab (Hanze Qiu)",
                license = "GPL-3.0-or-later",
                body = "将 spektrafilm 模型重写为 C++ / Vulkan / Metal 原生引擎，并提供实测黑白胶片档案。上游仓库：https://github.com/JamesQiu2005/SpektraLab。"
            )

            LicenseCard(
                title = "胶片模型与光谱数据 — spektrafilm (Andrea Volpato)",
                license = "CC BY-SA 4.0",
                body = "提供胶片感光与暗房扩印模型、实测彩色胶片档案与相纸查找表，按 CC BY-SA 4.0 协议分发（详见项目根目录 LICENSE-SPEKTRAFILM.txt）。"
            )

            LicenseCard(
                title = "银盐胶卷引擎 — Fotufilm (MUAStudio Inc.)",
                license = "Apache-2.0（代码）/ CC BY-SA 4.0（47 支胶片档案）",
                body = "引擎代码遵循 Apache-2.0 协议，47 支实测胶片档案与相纸数据遵循 CC BY-SA 4.0 协议。项目主页：https://fotufilm.com。"
            )

            LicenseCard(
                title = "物理光谱胶片查表 — spectral_film_lut (Jan Lohse)",
                license = "MIT License (Copyright (c) 2026 Jan Lohse)",
                body = "基于原厂胶片技术手册（380–780nm 光谱灵敏度、D-logH 特性曲线与染料吸收光谱）物理模拟生成高精度 33³ 16-bit 3D LUT，为 TRED 提供富士 Natura 1600、FP-100C 撕拉片、Eterna 鲜艳×3523XD、柯达 5247 II、EXR 5248/5293、伊士曼 5250、Vision 320T/5206/5213/5219、E100D 反转相纸、Portra 800 瓷面相纸、Vericolor III、爱克发 Vista 100 及富士 Pro 160S/160C 等 17 款光谱实测胶片档案。上游仓库：https://github.com/JanLohse/spectral_film_lut。"
            )

            LicenseCard(
                title = "数码直出色彩科学参考 — OpenDRT / darktable / Filmulator / RawTherapee & ART",
                license = "MIT / GPL-3.0（算法思路参考，Kotlin / GLSL 独立重写）",
                body = "TRED 的「数码直出」色彩管线参考了以下著名开源摄影项目的色彩科学原理并独立以 Kotlin 与 OpenGL ES 3.0 着色器重写实现：\n" +
                    "• OpenDRT (Jed Smith, MIT)：高光色度内收与平滑显示渲染曲线，保证高亮区域色彩自然不偏色。\n" +
                    "• darktable (GPL-3.0)：Filmic RGB 与 Color Balance RGB 三区（阴影/中间调/高光）分级调色模型。\n" +
                    "• Filmulator (GPL-3.0)：模拟显影药水局部消耗的柔和微反差通透算法。\n" +
                    "• RawTherapee & ART (GPL-3.0)：分色相 HSL 精细调校（肤色提亮、天空与绿植色相控制）。"
            )

            LicenseCard(
                title = "系统组件、相册交互与多品牌实况规范 — AndroidX / Compose / Motion Photo / Aves & Immich",
                license = "Apache-2.0 / GPL-3.0（设计参考与规范兼容）",
                body = "界面与多媒体能力基于 AndroidX、Jetpack Compose、OpenGL ES 3.0 与 Kotlin Coroutines（Apache-2.0）；" +
                    "多品牌实况照片封装严格遵循 Google Android Motion Photo 1.0 官方规范（.MP.jpg 标准命名、Container:Directory 精确字节长度与 <?xpacket?> 封装），并兼容 OPPO/一加 ColorOS（EXIF ASCII oplus_10485792 / oplus_8388608 + OpCamera XMP）、小米 HyperOS（0x8897 + GCamera V2/V1）、vivo OriginOS（完整 capture-state UserComment + VCamera）、三星 OneUI（MotionPhoto_Data + SEFH/SEFT 双轨尾挂）及荣耀/华为 MagicOS（60 字节 v6_f / LIVE_ 尾标），参考开源项目 LengxiQwQ/live-photo-box、oppo-live-photo-maker 与 MotionPhotoConverter；" +
                    "相册无边界网格与沉浸式滑动回看体验借鉴了开源相册项目 Aves 与 Immich 的极简交互理念。"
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
                Text("引擎运行摘要", color = CamColors.KodakAmber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "TRED v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · 已加载 $stockCount 款风格\n" +
                        engineDiagnostics.ifBlank { "等待引擎初始化..." },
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
