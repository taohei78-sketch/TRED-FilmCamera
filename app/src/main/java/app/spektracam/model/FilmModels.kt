// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.model

import java.util.UUID

enum class EngineType(val displayName: String, val shortBadge: String) {
    OPEN_CAMERA("数码直出", "直出"),
    SPEKTRALAB("暗房胶片", "暗房"),
    FOTUFILM("银盐胶卷", "银盐")
}

enum class FilmCategory(val label: String) {
    RECOMMENDED("精选推荐"),
    ALL("全部"),
    CLEAR_AIRY("清透日常"),
    RETRO_CAM("经典相机"),
    FUJI_SIM("富士色彩"),
    CINE_MOOD("电影光影"),
    COLOR_NEG("彩色负片"),
    BW("黑白"),
    SLIDE("反转片"),
    CINE("电影卷"),
    INSTANT("拍立得")
}

/**
 * Curated Recommended Looks order — CineStill 800T & Fujifilm C200 always lead at #1 and #2!
 */
object RecommendedLookCatalog {
    val ORDERED_UIDS: List<String> = listOf(
        "spk:cinestill_800t",
        "spk:fujifilm_c200",
        "drt:gloam_airy_sea",
        "drt:fuji_classic_neg",
        "spk:kodak_gold_200",
        "drt:ccd_sony_2006",
        "drt:gloam_ivory_milk",
        "spk:kodak_portra_400",
        "drt:ricoh_grd_positive",
        "drt:gloam_peach_mist",
        "drt:fuji_reala_ace",
        "drt:cine_golden_sunset",
        "drt:dazz_classic_u",
        "spk:fujifilm_pro_400h",
        "fotu:vision250d",
        "spk:ilford_hp5_plus_400"
    )
}

enum class ShootingMode(val label: String, val shortLabel: String) {
    PHOTO("照片", "拍照"),
    LIVE_PHOTO("实况", "实况"),
    VIDEO("视频", "视频")
}

enum class ShutterTimerOption(val seconds: Int, val label: String) {
    OFF(0, "关"),
    SEC_3(3, "3s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s")
}

enum class ShutterSoundProfile(
    val label: String,
    val subtitle: String,
    val isSilent: Boolean = false
) {
    LEICA_M("旁轴布帘", "轻脆低沉，接近旁轴布帘快门"),
    SLR_FM2("经典单反", "清亮干脆，带反光板回弹质感"),
    MEDIUM_FORMAT("中画幅镜间", "浑厚扎实，中画幅镜间快门手感"),
    COMPACT_GR("口袋街拍", "极短利落，适合街拍快抓"),
    RETRO_CCD("复古卡片", "轻巧清脆，老式数码卡片机提示音"),
    SILENT("静音", "关闭快门声，安静拍摄", isSilent = true)
}

enum class VideoResolution(
    val label: String,
    val longEdgePx: Int,
    val baseBitrate30Fps: Int
) {
    HD_720("720P", 1280, 5_500_000),
    FHD_1080("1080P", 1920, 12_000_000),
    UHD_4K("4K", 3840, 26_000_000);

    fun bitrateFor(fps: VideoFrameRate): Int {
        val factor = when (fps) {
            VideoFrameRate.FPS_24 -> 0.90f
            VideoFrameRate.FPS_30 -> 1.00f
            VideoFrameRate.FPS_60 -> 1.48f
        }
        return (baseBitrate30Fps * factor).toInt()
    }
}

enum class VideoFrameRate(val label: String, val shortLabel: String, val fps: Int) {
    FPS_24("24帧 · 电影感", "24", 24),
    FPS_30("30帧 · 标准", "30", 30),
    FPS_60("60帧 · 流畅", "60", 60)
}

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
    FULL("full", "135", "全幅 3:4", "3:4", 3f, 4f),
    GATE_135("135", "135", "135 全画幅 2:3", "135", 2f, 3f),
    GATE_6X6("120_6x6", "120_6x6", "120 6×6 方幅", "6×6", 1f, 1f),
    GATE_6X7("120_6x7", "120_6x7", "120 6×7 中幅", "6×7", 6f, 7f),
    GATE_XPAN("135_xpan", "135_xpan", "XPan 宽幅 65:24", "XPAN", 65f, 24f, isPanoramic = true),
    GATE_HALF("135_half", "135_half", "135 半格 3:4", "HALF", 3f, 4f)
}

enum class CapturePipelineMode(val label: String, val shortLabel: String) {
    SPECTRAL_RAW("RAW 无损底片", "RAW"),
    FAST_LUT("JPEG 快速直出", "JPG")
}

enum class CameraUiStyle(val label: String, val shortLabel: String) {
    RANGEFINDER("极简界面", "极简"),
    SKEUOMORPHIC("复古相机", "复古")
}

enum class DateStampStyle(val id: String, val spkStyle: String, val label: String) {
    OFF("off", "lcd", "关闭"),
    LCD("lcd", "lcd", "电子数字"),
    DOT("dot", "dot", "点阵日期")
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
    OFF("off", "关闭黑边", "关", "无黑边，完整画面输出"),
    KODAK_35MM("kodak_35mm", "柯达 135 齿孔", "柯达135", "真实 35mm KS-1870 齿孔、琥珀橙卷标与 DX 边码"),
    FUJI_35MM("fuji_35mm", "富士 135 齿孔", "富士135", "真实富士翠绿边码、135 齿孔与帧号标识"),
    CINESTILL_ECN2("cinestill_ecn2", "电影卷 ECN-2", "电影35", "BH 电影齿孔、Keykode 红橙胶片编号与片基微晕"),
    ILFORD_BW("ilford_bw", "伊尔福黑白 135", "伊尔福", "经典黑白银盐 135 齿孔与洁白边码印记"),
    HASSELBLAD_6X6("hasselblad_6x6", "哈苏 V 型缺口", "哈苏6×6", "1:1 复原哈苏 A12 后背左侧双 V 型经典定位缺口"),
    MAMIYA_6X7("mamiya_6x7", "玛米亚 120 中画幅", "120中幅", "无齿孔 120 中画幅黑边与经典三角形帧号"),
    XPAN_PANO("xpan_pano", "XPan 双格齿孔", "XPan", "65×24 超宽全景连续双倍 35mm 齿孔片条"),
    HALF_FRAME_135("half_frame_135", "半格机 135", "半格135", "经典半格竖幅两侧齿孔与双半格编号"),
    LARGE_FORMAT_4X5("large_format_4x5", "4×5 大画幅散页", "4×5散页", "大画幅片盒四角压片卡扣凹口与暗房手感缺口代码"),
    DARKROOM_FILED("darkroom_filed", "暗房手锉粗黑边", "手锉黑边", "致敬马格南手工锉削片夹的粗粝自然毛糙黑边"),
    POLAROID_BLACK("polaroid_black", "拍立得哑光黑框", "拍立得黑", "1:1 复原 Polaroid 600 宽下巴纯黑哑光相纸框"),
    CONTACT_SHEET("contact_sheet", "暗房印样条", "印样条", "经典暗房接触印样片条、卷号与选片红蜡笔角标")
}

enum class FlashMode(val label: String) {
    OFF("关"),
    AUTO("自动闪光"),
    ON("强制闪光"),
    TORCH("常亮补光")
}

enum class DynamicRangeLevel(val tierIndex: Int, val label: String) {
    STANDARD(1, "标准"),
    STRONG(2, "较强"),
    EXTREME(3, "大光比")
}

enum class DoubleExposureMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val desc: String,
    val shaderIndex: Int
) {
    ADDITIVE("additive", "胶片加光", "加光", "模拟胶片二次感光叠加，高光过渡自然", 0),
    SCREEN("screen", "剪影滤色", "剪影", "暗部轮廓里透出第二张画面，适合人像叠景", 1),
    BRIGHT("bright", "高光透叠", "高光", "保留两张照片较亮的部分，适合夜景与灯光", 2),
    DARK("dark", "暗影压叠", "暗影", "保留较暗的轮廓纹理，适合树影与建筑剪影", 3),
    AVERAGE("average", "柔和融合", "融合", "按比例均匀叠化两张画面，层次温和细腻", 4)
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
    val dynamicRangeLevel: DynamicRangeLevel = DynamicRangeLevel.STANDARD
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
    val progressMessage: String = "等待冲洗...",
    val errorMessage: String? = null,
    val exifSummary: String = "",
    val mediaStoreUri: String? = null,
    val durationMs: Long = 0L
) {
    val isDoubleExposure: Boolean
        get() = !secondSourcePath.isNullOrBlank() && doubleExposureMode != null

    val isLivePhoto: Boolean
        get() = !isVideo && !motionVideoPath.isNullOrBlank()
}
