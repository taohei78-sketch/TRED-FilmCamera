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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
            Column {
                Text("上手教程", color = Color(0xFFF5F5F7), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("TRED v${BuildConfig.VERSION_NAME} 完整使用指南", color = Color(0xFF7D7D87), fontSize = 11.sp)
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
                            text = "v${BuildConfig.VERSION_NAME} 新版本更新了什么？",
                            color = Color(0xFFE8B84B),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text("查看动态交互式更新日志与历代版本亮点", color = Color(0xFFB5B5BE), fontSize = 11.sp)
                    }
                    Text("更新日志 →", color = Color(0xFFE8B84B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                        Text("重新播放聚光灯新手引导", color = Color(0xFFF2F2F5), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text("回到相机画面，6 步实景高亮演示核心按键与手势", color = Color(0xFF9494A0), fontSize = 11.sp)
                    }
                    Text("开始演示 →", color = Color(0xFFDCDCE4), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            GuideCard(
                step = "01 · 127 款风格胶卷、特调 LUT 置顶与原图直出",
                body = "• 点右下角胶卷盒打开风格库，涵盖置顶的「特调 LUT」（22 款 16-bit 光谱实测与特调 3D LUT）、「暗房胶片」（25 款）、「银盐胶卷」（47 款）与「数码直出」（33 款），并可在顶部一键切换「普通拍摄 · 原图直出（无滤镜）」。\n" +
                    "• 常用记忆与收藏：自动记住上次使用的胶卷与浏览位置，点击星标即可在「★ 收藏」分栏及复古胶卷条最前方一键直达；点底部「配方」可微调曝光、色温、颗粒、光晕与相纸，并支持「TRED1:」配方口令与 4:5 暗房海报卡片分享。"
            )
            GuideCard(
                step = "02 · 苹果液态玻璃调色盘 & 光学移轴（小人国）",
                body = "• 苹果调色盘（v2.10.0）：点快捷栏「调色盘」无缝进入专属界面，内置 15 款摄影风格（5 底色 + 9 氛围 + 标准）；拖动中间 9×9 点阵调节「色调（明暗反差）」与「颜色（色彩活力）」，滑动底部「调色板」滑块控制整体风格浓度，适配全部画幅。\n" +
                    "• 光学移轴（v2.10.0）：点顶部「移轴」开启线性光微缩景观虚化，支持横 / 竖 / 斜三向焦点带调节，点「关」一键关闭收起。"
            )
            GuideCard(
                step = "03 · 取景器专业手势：长按 AE/AF 锁、半屏对比与控光",
                body = "• 长按 AE/AF 独立锁：在取景器任意主体上长按约 0.5 秒（轻震提示），即可独立锁定测光、对焦与白平衡，画面出现金色双线框与顶部「AE/AF LOCK」标识，点顶部标识或轻点画面解锁。\n" +
                    "• 60fps 半屏分屏对比：点击顶部「分屏对比」图标，画面实时呈「左原图 / 右胶片」，拖动中央滑杆即时对比（绝不烙印进视频或实况）。\n" +
                    "• 快捷控光与夜景纯净降噪：轻点对焦后上下滑可微调曝光；开启「A」高光保护自动兼顾高光与暗部，暗光夜景自动启用硬件多帧 MFNR 降噪；设置中可常驻直方图、九宫格与电子水平仪（±0.85° 金色轻震）。"
            )
            GuideCard(
                step = "04 · 焦段滚轮、4K 60fps HEVC 视频与 1–6 秒实况",
                body = "• 徕卡无级焦段滚轮：点底部「XXmm」焦段胶囊可点选全部焦段（金色圆点代表原生光学镜头），点右侧金色刻度按钮可平滑无级变焦并自动磁吸原生光学焦段；设置中可开启 28–85mm 旁轴亮线取景框。\n" +
                    "• 照片 / 实况 / 视频：快门下方拨盘默认居中在「照片」，左右滑动切换「视频」与「实况」。实况支持 1s–6s 弹簧滑动尺并按 Motion Photo 1.0 六大厂商格式封装写入 DCIM/Camera。\n" +
                    "• 4K 60fps 高码率视频（v2.10.0）：默认硬件 HEVC (H.265) 编码，支持 720P / 1080P / 4K × 24 / 30 / 60 帧、标准/高画质/极清最高及 10–150 Mbps 自定义码率，实时套用全部 127 款风格与调色盘。"
            )
            GuideCard(
                step = "05 · 相册批量导入、多选管理与 120fps GPU 修图",
                body = "• 多图批量导入与多选管理：进入相册点右上角「导入」可一次选 1–9 张旧照排队冲洗；点「多选」或长按缩略图支持批量换卷重冲、生成 2–9 张 35mm 暗房接触印样、批量导出与删除。\n" +
                    "• 沉浸式回看 & 120fps 修图：点开照片左右滑看、轻点隐藏界面；点「编辑」进入 120fps OpenGL 实时修图，支持自由裁剪旋转、光影、8 色相 HSL、5 点曲线与局部明暗。"
            )
            GuideCard(
                step = "06 · 画廊白框署名、13 款黑边、双曝与照片地理位置",
                body = "• 画廊白框 EXIF 铭牌与 13 款黑边：在「设置 → 边框与辅助」中可开启自动白框及自定义摄影师署名铭牌，或选用柯达/富士/电影卷/哈苏 6×6/XPan/4×5 等 13 款 1:1 真实黑边。\n" +
                    "• 双重曝光：点左上角双圆图标可现场连拍叠影、选相册照片当底片①，或打开「双图重曝工坊」5 种光学混合合成。\n" +
                    "• 照片位置信息与完整 EXIF（v2.10.0）：全 4 大引擎均完整保留机型与曝光 EXIF；在「设置 → 拍摄与构图」中可随时开启/关闭「照片位置信息」（默认关闭），开启后照片与视频自动记录拍摄地点。"
            )
            GuideCard(
                step = "07 · 机械复古机身、120Hz 原生高刷、快门声与社区",
                body = "• 点右上角「复古 / 极简」零压缩无缝切换莱卡风金属机械复古机身，支持音量键盲拍、定时自拍（3s/5s/10s）与宽敞横屏双手模式，进入设置/胶卷库/相册全速 120Hz 丝滑流畅。\n" +
                    "• 设置中内置 5 种拟真机械快门声及静音、多节点「检测更新」（支持 GitHub 直连与夸克/百度/迅雷三网盘）及官方 QQ 交流群（① 1138185619 / ② 1127530631 / ③ 1130870372）。"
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
