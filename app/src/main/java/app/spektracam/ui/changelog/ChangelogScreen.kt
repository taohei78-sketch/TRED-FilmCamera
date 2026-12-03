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
        headline = "特调 3D LUT · 苹果调色盘 · 4K60 HEVC · 120Hz 原生高刷",
        badge = "最新版本",
        features = listOf(
            ChangelogFeatureItem(
                id = "210_custom_lut",
                tag = "127 款风格",
                title = "第四色彩引擎「特调 LUT」置顶 & 一键原图直出",
                summary = "新增 22 款 16-bit 33³ 光谱实测与特调 3D LUT（爱克发 Vista 100、富士 Natura 1600、FP-100C 等），全库达 127 款；新增零滤镜原图直出与常用胶卷位置记忆。",
                howToUse = "点击右下角胶卷盒即可在顶部首位看到「特调 LUT」，顶部卡片可一键开启「普通拍摄 · 原图直出（无滤镜）」；每次选过的胶卷会自动记录在「常用」并记住上次浏览位置，重开软件直接定位到当前胶卷。",
                icon = Icons.Default.AutoAwesome,
                accent = Color(0xFFE8B84B)
            ),
            ChangelogFeatureItem(
                id = "210_apple_palette",
                tag = "摄影风格",
                title = "1:1 苹果液态玻璃调色盘（独立专属界面）",
                summary = "完整复刻 15 款摄影风格（5 底色 + 9 氛围 + 标准）、9×9 色调/颜色点阵与底部调色板浓度滑块，支持全画幅自适应与 120fps 丝滑转场。",
                howToUse = "点击相机快捷栏「调色盘」无缝进入专属界面：左右滑动切换 15 款风格，拖动中间 9×9 点阵实时微调「色调（明暗层次）」与「颜色（饱和活力）」，滑动底部「调色板」滑块控制整体风格浓度，点左下角「×」丝滑返回。",
                icon = Icons.Default.Palette,
                accent = Color(0xFFFDA4AF)
            ),
            ChangelogFeatureItem(
                id = "210_tilt_shift",
                tag = "光学微缩",
                title = "线性光光学移轴（小人国微缩景观）",
                summary = "模拟真实移轴镜头线性光圆形光圈虚化，支持水平 / 竖直 / 斜向三轴控制，上下焦外过渡自然通透。",
                howToUse = "点击相机顶部「移轴」按钮开启，可选择「横 / 竖 / 斜」焦平面方向并实时调节清晰带位置、范围与虚化强度；点击「关」即可一键关闭并自动收起控制栏。",
                icon = Icons.Default.BlurOn,
                accent = Color(0xFF7DD3FC)
            ),
            ChangelogFeatureItem(
                id = "210_video_120hz",
                tag = "4K60 & 高刷",
                title = "真硬件 4K 60fps HEVC 高码率视频 & 全界面 120Hz 解锁",
                summary = "重构硬件视频编码管线，默认启用 HEVC (H.265) 真 4K 60fps 硬件编码与最高/自定义码率（10–150 Mbps）；解除系统相机 60Hz 限制，全界面流畅 120Hz。",
                howToUse = "底部模式拨盘滑至「视频」，点击顶部规格胶囊或在「设置 → 视频规格」选择 4K 60帧、编码格式（HEVC / H.264）与码率档位（支持 10–150 Mbps 自定义）；进入设置、胶卷库与相册现已全速 120Hz 丝滑滚动。",
                icon = Icons.Default.Videocam,
                accent = Color(0xFF86EFAC)
            ),
            ChangelogFeatureItem(
                id = "210_quality_speed",
                tag = "画质与提速",
                title = "夜景纯净降噪、多核 4× 加速出图 & 复古/横屏重构",
                summary = "低光智能硬件 MFNR 降噪大幅减少夜景杂色噪点；全流程多核并行与单次内存融合提速 3.5–4.5×；复古机身零压缩重构、照片/视频切换零拉伸。",
                howToUse = "升级即生效：光线充足时自动保留原汁原味 12-bit RAW 胶片质感，暗光与夜景自动开启硬件多帧降噪；右上角切换「复古」拥有莱卡风独立机顶与压纹饰皮，横屏取景器视野大幅拓宽。",
                icon = Icons.Default.Speed,
                accent = Color(0xFFF3C653)
            ),
            ChangelogFeatureItem(
                id = "210_spectral_fix",
                tag = "色彩与修复",
                title = "纯正光谱色彩还原 & CineStill 800T 天空白球彻底修复",
                summary = "彻底修复银盐彩卷误变黑白与 Display-P3 褪色，释放原生暗房染料显色；彻底根除 CineStill 800T 拍阴天天空偶发白色过曝大圆球。",
                howToUse = "升级即生效：全部 25 款暗房胶片与 47 款银盐胶卷色彩饱和通透，CineStill 800T 在保留夜景真实物理红光晕的同时，白天/阴天天空高光过渡完全自然柔顺。",
                icon = Icons.Default.Tune,
                accent = Color(0xFFC4B5FD)
            ),
            ChangelogFeatureItem(
                id = "210_exif_gps",
                tag = "参数与位置",
                title = "全引擎完整 EXIF 相机信息 & 可选照片地理位置",
                summary = "全 4 大引擎与重冲/编辑成片均完整写入机型、焦段、光圈、快门与 ISO；新增隐私优先的「照片位置信息」独立开关。",
                howToUse = "打开「设置 → 拍摄与构图 → 照片位置信息」（默认关闭）并授权定位后，拍摄的照片与视频即可在系统相册中正常显示拍摄地点与地图足迹，随时可一键关闭。",
                icon = Icons.Default.LocationOn,
                accent = Color(0xFF93C5FD)
            )
        )
    ),
    ChangelogRelease(
        version = "v2.9.0",
        dateLabel = "2026.11",
        headline = "专业取景操控 · 徕卡无级滚轮 · 批量暗房效率升级",
        badge = "历史版本",
        features = listOf(
            ChangelogFeatureItem(
                id = "290_aeaf",
                tag = "取景操控",
                title = "长按取景器 AE/AF 独立锁",
                summary = "街拍与逆光人像二次构图时，测光与焦点稳如磐石不再乱跳。",
                howToUse = "在取景画面任意主体上长按约 0.5 秒（伴随轻震反馈），出现金色双线锁定框与顶部「AE/AF LOCK」标识即完成锁定；再次点击顶部金色标识或轻点画面重新对焦即可解锁。",
                icon = Icons.Default.Lock,
                accent = Color(0xFFE8B84B)
            ),
            ChangelogFeatureItem(
                id = "290_split",
                tag = "实时预览",
                title = "60fps 半屏实时分屏对比（左原图 / 右胶片）",
                summary = "挑胶卷或调色温时一键拉出实时对比线，直观感受胶片色彩与高光过渡。",
                howToUse = "点击相机顶部右侧「分屏对比」图标（或在设置中开启），左右拖动画面中央的「◀ ▶」圆形滑杆即可实时对比；分屏线仅作用于取景器，绝不会烙印进视频或实况成片。",
                icon = Icons.Default.Compare,
                accent = Color(0xFF7DD3FC)
            ),
            ChangelogFeatureItem(
                id = "290_ruler",
                tag = "焦段滚轮",
                title = "极简焦段栏 & 徕卡风无级焦段滚轮",
                summary = "精简冗余按钮告别拥挤，无级滚轮滑动防抖顺滑不卡顿，原生光学焦段金色高亮。",
                howToUse = "点开底部「XXmm」焦段胶囊可一键点选全部焦段（金色圆点代表真物理光学镜头）；点击右侧金色刻度按钮或长按任意焦段进入无级滚轮，左滑拉近、右滑拉远，松手时自动磁吸至原生光学焦段。",
                icon = Icons.Default.Straighten,
                accent = Color(0xFFF3C653)
            ),
            ChangelogFeatureItem(
                id = "290_batch",
                tag = "相册效率",
                title = "相册多选批量管理 & 1–9 张多图批量导入",
                summary = "一次选多张旧图批量冲成同款胶卷，相册内支持批量换卷重冲、印样、导出与删除。",
                howToUse = "进入相册点击右上角「导入」可一次勾选 1–9 张系统旧图自动排队冲洗；点击右上角「多选」或长按任意照片即可勾选多张，在底部操作栏一键「批量换卷」「印样(2-9张)」「批量导出」或「删除」。",
                icon = Icons.Default.Checklist,
                accent = Color(0xFF86EFAC)
            ),
            ChangelogFeatureItem(
                id = "290_exif",
                tag = "画廊白框",
                title = "白框底部 EXIF 铭牌自定义摄影师署名",
                summary = "自由填写个人署名并勾选显示项，自带实时微型铭牌预览，发朋友圈/小红书辨识度拉满。",
                howToUse = "打开「设置 → 自动画廊白框 → 白框底部 EXIF 胶片铭牌」，在下方输入框填入自定义署名（留空默认 TRED），并自由点选是否印制「胶卷名 / 焦段 / 曝光参数 / 拍摄日期」。",
                icon = Icons.Default.Badge,
                accent = Color(0xFFFDA4AF)
            ),
            ChangelogFeatureItem(
                id = "290_stability",
                tag = "兼容修复",
                title = "全品牌长焦、实况兼容加固与核心闪退彻底修复",
                summary = "彻底修复删空相册报错闪退、九宫格构图线等全部开关永久记忆、强化 vivo/iQOO & 荣耀实况双协议。",
                howToUse = "升级即生效：所有已开启的构图线、直方图、水平仪、画幅与白框在彻底关闭软件后重启均自动保留；OPPO 实况原版完好不变，同时为 vivo/iQOO 与荣耀补充 V1+V2 双协议与 1s–6s 精确时长写入。",
                icon = Icons.Default.Shield,
                accent = Color(0xFFC4B5FD)
            ),
            ChangelogFeatureItem(
                id = "290_changelog",
                tag = "版本中心",
                title = "交互式版本更新日志 & 全新同步上手教程",
                summary = "每次升级自动展示新版本核心亮点，点开每条卡片即可查看手把手操作方法。",
                howToUse = "后续每一次大/小版本更新都会持续归档在此页面，你随时可以在「设置 → 版本更新日志」或「上手教程」顶部回看历代版本更新内容。",
                icon = Icons.Default.NewReleases,
                accent = Color(0xFFE8B84B)
            )
        )
    ),
    ChangelogRelease(
        version = "v2.8.0",
        dateLabel = "2026.11",
        headline = "像素级聚光灯引导 · 暗房印样 · 配方口令分享",
        badge = "历史版本",
        features = listOf(
            ChangelogFeatureItem(
                id = "280_spotlight",
                tag = "新手引导",
                title = "像素级光学聚光灯 6 步交互演示",
                summary = "实时测量真机每个按键的精确屏幕坐标，0 偏移高亮演示核心手势与模式拨盘。",
                howToUse = "首次打开自动播放，随时可在「设置 → 重新播放新手引导动画」或「上手教程」顶部一键重播。",
                icon = Icons.Default.AutoAwesome,
                accent = Color(0xFFE8B84B)
            ),
            ChangelogFeatureItem(
                id = "280_import_contact",
                tag = "暗房印样",
                title = "系统相册导入冲洗 & 35mm 暗房接触印样",
                summary = "把手机旧图导入 TRED 重冲 104 款胶卷，还能将 2–9 张成片拼成带齿孔的 35mm 接触印样页。",
                howToUse = "在相册右上角点「导入」导入旧照；勾选 2–9 张成片后点「印样」自动生成 2400px 银盐接触印样页并同步至系统相册。",
                icon = Icons.Default.GridView,
                accent = Color(0xFF93C5FD)
            ),
            ChangelogFeatureItem(
                id = "280_fav_timer_level",
                tag = "拍摄工具",
                title = "胶卷收藏置顶、定时自拍 & 电子水平仪",
                summary = "常用胶卷一键星标置顶，支持 3s/5s/10s 机械滴答倒计时自拍与 ±0.85° 金色水平仪。",
                howToUse = "在胶卷库点卡片星标收藏；在「设置 → 拍摄与构图」中开启电子水平仪或选择定时自拍秒数，倒计时时轻点画面中央可随时取消。",
                icon = Icons.Default.Timer,
                accent = Color(0xFF86EFAC)
            ),
            ChangelogFeatureItem(
                id = "280_recipe_share",
                tag = "配方分享",
                title = "TRED1 胶片配方口令 & 4:5 暗房配方海报卡片",
                summary = "把你的独门色温、颗粒、光晕与相纸配方一键生成口令或高颜值海报卡发给好友复刻。",
                howToUse = "点开底部「配方」图标，即可一键「复制配方口令」「导出配方海报」或粘贴好友的 TRED1 口令立即应用同款色调。",
                icon = Icons.Default.QrCode2,
                accent = Color(0xFFFDA4AF)
            ),
            ChangelogFeatureItem(
                id = "280_whiteborder_exif",
                tag = "画廊白框",
                title = "画廊白框可选底部 EXIF 胶片铭牌",
                summary = "按 4:3 / 3:2 / 1:1 / XPan 自动适配画廊留白，底部以极细等宽字体印制胶卷与拍摄参数。",
                howToUse = "在「设置 → 边框与辅助」中开启「自动画廊白框」与「白框底部 EXIF 胶片铭牌」即可自动印制。",
                icon = Icons.Default.PhotoLibrary,
                accent = Color(0xFFE5E5EA)
            ),
            ChangelogFeatureItem(
                id = "280_legacy_compat",
                tag = "老机兼容",
                title = "Android 8–11 / MIUI 顶栏与老旧 GPU 零回退兼容",
                summary = "修复老系统 SurfaceView 穿透擦除顶栏问题，老旧 Mali GPU / 低内存机型也能流畅跑 800T。",
                howToUse = "内置底层自动探测：新旗舰机型保持 100% 原生 Vulkan 物理色彩管线，低内存或老旧驱动自动无缝切换银盐 CPU 等效配方兜底。",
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
 * - Expandable interactive feature cards with step-by-step "操作指引"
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("版本更新日志", color = Color(0xFFF5F5F7), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("每一代 TRED 的新功能与交互指南", color = Color(0xFF7D7D87), fontSize = 11.sp)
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
                    Text("上手教程", color = Color(0xFFEAEAEF), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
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
                    text = "点击任意卡片展开操作方法（共 ${release.features.size} 项更新）",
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
                            Text("想看更详细的使用方法？", color = Color(0xFFF2F2F5), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("前往完整「上手教程」查看全部拍照与暗房技巧", color = Color(0xFF8A8A94), fontSize = 11.sp)
                        }
                        Text("去教程 →", color = Color(0xFFE8B84B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                contentDescription = if (expanded) "收起" else "展开",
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
                        text = "怎么用",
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
                        text = "新版本更新亮点",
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
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color(0xFFB4B4BC), modifier = Modifier.size(15.dp))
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
                    Text("完整日志与玩法", color = Color(0xFFE8E8EE), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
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
                    Text("立即体验", color = Color.Black, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
