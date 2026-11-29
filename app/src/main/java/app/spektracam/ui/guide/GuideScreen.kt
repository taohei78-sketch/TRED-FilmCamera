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
 * Complete up-to-date beginner & pro guide for TRED v2.9.0.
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
                step = "01 · 104 款风格胶卷、星标收藏与配方分享",
                body = "• 点右下角胶卷盒打开风格库，包含数码直出（32 款）、暗房胶片（25 款）与银盐胶卷（47 款）。点击卡片右上角星标即可收藏常用胶卷，在「★ 收藏」分栏一键直达，并自动置顶在复古模式胶卷条最前方。\n" +
                    "• 配方口令与海报卡：点开底部「配方」可微调曝光、色温、颗粒、光晕与相纸；支持一键复制「TRED1:」配方口令、导出 4:5 暗房配方海报卡片发给朋友，或粘贴好友口令一键复刻同款色调。"
            )
            GuideCard(
                step = "02 · 取景器专业手势：长按 AE/AF 锁、半屏分屏对比与控光",
                body = "• 长按 AE/AF 独立锁（v2.9.0）：在取景器任意主体上长按约 0.5 秒（轻震提示），即可独立锁定测光、对焦与白平衡，画面出现金色双线框与顶部「AE/AF LOCK」标识，街拍与逆光二次构图亮度不再乱跳；点顶部金色标识或轻点画面即可解锁。\n" +
                    "• 60fps 半屏分屏对比（v2.9.0）：点击顶部右侧「分屏对比」图标（或在设置中开启），画面实时呈「左原图 / 右胶片」，左右拖拽中间「◀ ▶」圆形滑杆即可对比胶片色彩与高光过渡，绝不会烙印进视频或实况成片。\n" +
                    "• 快捷控光：轻点画面对焦后上下滑动可实时增减曝光；开启「A」高光保护自动兼顾高光与暗部；设置中还可常驻「实时直方图」「构图九宫格」与「电子水平仪」（±0.85° 水平时亮金色并轻震），关闭软件重启均自动记忆。"
            )
            GuideCard(
                step = "03 · 极简焦段栏、徕卡风无级滚轮与多摄说明",
                body = "• 点击下方「XXmm」焦段胶囊可横向滑动点选全部焦段，带有金色小圆点的档位代表当前手机系统已开放的原生光学物理镜头。\n" +
                    "• 徕卡无级焦段滚轮（v2.9.0）：点击焦段胶囊右侧的金色刻度按钮（或长按/再次轻点当前焦段）即可展开移动刻度带；向左滑动拉近焦段、向右滑动拉远，松手时在原生光学焦段附近自动金色磁吸且全程丝滑防抖不卡顿。\n" +
                    "• 焦段取景框：在「设置 → 拍摄与构图」中可开启 28–85mm 旁轴亮线白框，广角构图内所见即所得。\n" +
                    "• 温馨提示：部分品牌旗舰机在系统层对第三方相机设置了潜望长焦白名单限制；遇到未开放物理长焦的机型时，TRED 会自动以高像素主摄无损裁切衔接，保证不黑屏不闪退。"
            )
            GuideCard(
                step = "04 · 照片、1–6 秒实况照片、视频与定时自拍",
                body = "• 快门上方拨盘默认居中在「照片」，左右滑动切换「视频」与「实况」。\n" +
                    "• 实况模式（1s–6s）：点击左上角「LIVE · 2s」或秒数胶囊即可拉出 1–6 秒弹簧滑动尺，按标准 Motion Photo 1.0 与六大厂商格式封装写入 DCIM/Camera。\n" +
                    "• 视频模式：实时套用 104 款风格、色温与柔光直录，支持 720P / 1080P / 4K 与 24 / 30 / 60 帧。\n" +
                    "• 定时自拍：在设置中选择 3s / 5s / 10s 倒计时，按下快门即伴随机械滴答倒数，轻点画面中央可随时取消。"
            )
            GuideCard(
                step = "05 · 相册多图批量导入、多选管理与 35mm 暗房印样",
                body = "• 多图批量导入冲洗（v2.9.0）：进入相册点右上角「导入」，一次可选 1–9 张系统相册旧照，自动以当前胶卷配方排队批量冲洗。\n" +
                    "• 多选批量管理（v2.9.0）：点右上角「多选」或长按任意缩略图进入多选，支持「全选」及底部一站式「批量换卷重冲」「印样 (2–9张)」「批量导出至系统相册」「批量删除」。\n" +
                    "• 沉浸式回看 & 120fps GPU 修图：点开照片左右滑看，轻点画面隐藏全部界面；点底部「编辑」进入 120fps OpenGL 实时修图，支持自由裁剪旋转、光影、8 色相 HSL、5 点曲线与局部明暗。"
            )
            GuideCard(
                step = "06 · 画廊白框自定义摄影师署名、13 款黑边与双重曝光",
                body = "• 自定义 EXIF 铭牌（v2.9.0）：在「设置 → 自动画廊白框」中开启「白框底部 EXIF 胶片铭牌」，可填入专属摄影师署名（留空默认 TRED），并自由勾选显示「胶卷名 / 焦段 / 曝光参数 / 拍摄日期」，上方实时预览效果。\n" +
                    "• 13 款 1:1 胶片黑边：内置柯达/富士/电影卷/伊尔福 135 齿孔、哈苏 6×6 双 V 缺口、玛米亚 120、XPan 宽幅、半格 135、4×5 散页片缺口、暗房手锉黑边与拍立得黑框。\n" +
                    "• 双重曝光：点左上角双圆图标可现场连拍两张叠影、选相册照片当底片①，或点「双图重曝工坊」选两张旧照 5 种光学混合实时合成。"
            )
            GuideCard(
                step = "07 · 极简/复古切换、快门声、更新与社区",
                body = "• 点击右上角「复古 / 极简」无缝切换机身界面，支持音量键盲拍与横屏双手模式。\n" +
                    "• 设置中内置 5 种拟真机械快门声及静音、在线多节点「检测更新」（支持 GitHub 直连与夸克/百度/迅雷三网盘）及官方 QQ 交流群（① 1138185619 / ② 1127530631 / ③ 1130870372）。"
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
