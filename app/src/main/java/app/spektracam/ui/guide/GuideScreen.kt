// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spektracam.BuildConfig

/**
 * Up-to-date beginner guide for TRED v2.3.0 written in plain, concise Chinese.
 */
@Composable
fun GuideScreen(
    onBack: () -> Unit,
    onReplayOnboarding: (() -> Unit)? = null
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
                Text("TRED v${BuildConfig.VERSION_NAME} 使用说明", color = Color(0xFF7D7D87), fontSize = 11.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            if (onReplayOnboarding != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A1812))
                        .border(0.8.dp, Color(0xFFE8B84B).copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable { onReplayOnboarding() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("重新播放交互式聚光灯新手引导", color = Color(0xFFE8B84B), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text("回到相机画面逐一高亮演示每个核心按键与手势", color = Color(0xFFB5B5BE), fontSize = 11.sp)
                    }
                    Text("开始演示 →", color = Color(0xFFE8B84B), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            GuideCard(
                step = "01 · 挑选风格与胶卷",
                body = "点右下角胶卷盒即可打开风格库，共 104 款风格分为三类：\n" +
                    "• 数码直出（32 款）：海盐清透、奶油冷白、富士 NC、冷调 CCD、理光正片、落日熔金等，明亮清透、按下即出片。\n" +
                    "• 暗房胶片（25 款）与银盐胶卷（47 款）：保留经典实测胶卷色彩；「精选推荐」默认把 CineStill 800T 与 Fujifilm C200 排在前两位。"
            )
            GuideCard(
                step = "02 · 拍照、实况照片与视频",
                body = "快门上方的滑动拨盘默认居中在「照片」，左右滑动或点击即可切换「视频」与「实况」：\n" +
                    "• 实况模式：切换至「实况」后，点击左上角「LIVE · 2s」或快捷栏秒数胶囊即可拉出 1s–6s 弹簧滑动尺，支持点击或单指左右拖动自由决定拍摄 1–6 秒动态画面，拍摄时同步显示实时计时与金色环形进度，并严格按 Android 官方 Motion Photo 1.0 规范及各品牌封装写入系统相册（DCIM/Camera）。\n" +
                    "• 视频模式：实时套用当前胶卷、色温与柔光效果直录，支持 720P / 1080P / 4K 与 24 / 30 / 60 帧切换。"
            )
            GuideCard(
                step = "03 · 无缝变焦、色温、直方图与高光保护",
                body = "• 取景框下方排列了「色温」「焦段」「曝光 A」三个胶囊，点开即可实时调节；14mm–200mm 同镜头焦段内置 60fps 对数平滑变焦，跨物理镜头切换自动启用双纹理 GPU 瞬态柔白光幕叠化衔接，彻底告别卡顿与糊帧。\n" +
                    "• 在设置中可开启「实时直方图」，取景画面左下角会同步显示红/绿/蓝与亮度分布曲线，帮助精准控制曝光不过曝、不死黑。\n" +
                    "• 点击画面对焦后上下滑动可快速调亮暗；开启「A」高光保护可在大光比场景下兼顾亮部与暗部。"
            )
            GuideCard(
                step = "04 · 焦段取景框与双重曝光",
                body = "• 焦段取景框：点开焦段胶囊中的「框」图标，广角画面中会出现对应 28mm–85mm 焦段的白框，支持双指捏合缩放，拍完即裁出白框内画面。\n" +
                    "• 双重曝光：点击顶部双圆图标，可现场连拍两张、从手机相册选第 1 张底片叠拍，或进入「双图重曝工坊」直接选两张相册照片实时预览合成。"
            )
            GuideCard(
                step = "05 · 沉浸式相册、GPU 实时修图与 13 款胶片黑边",
                body = "• 沉浸式滑动回看：在相册点开任意照片即可左右滑动切换，顶部居中显示当前张数（如 1 / 12）；轻点画面一下隐藏上下全部图标进入纯欣赏模式。\n" +
                    "• GPU 实时修图与裁剪：点击底部「编辑」，采用 OpenGL ES 3.0 GPU 着色器实时渲染，拖动曝光、光感、对比度、色温、8 色相 HSL、5 点 RGB 曲线、四周/中心/上下左右局部明暗、水平校正等滑块时画面指哪跟哪即时响应，无需松手等待。\n" +
                    "• 13 款 1:1 真实胶片黑边：在设置或暗房配方中自由挑选柯达/富士/电影卷/伊尔福 135 齿孔、哈苏 6×6 双 V 型缺口、玛米亚 120 中画幅、XPan 宽幅双格、半格 135、4×5 大画幅散页片卡扣+手感缺口、暗房手锉粗黑边、拍立得哑光黑框与暗房印样条，拍摄直出或相册重冲均支持。"
            )
            GuideCard(
                step = "06 · 极简/复古无缝切换、快门声与社区",
                body = "• 点击主界面右上角「复古 / 极简」按钮即可无黑屏无缝切换机身界面，支持横屏双手拍摄与音量键盲拍。\n" +
                    "• 设置中提供 5 种不同质感快门声音及静音、自动画廊白框、在线「检测更新」，以及 QQ 交流群（① 1138185619 / ② 1127530631 / ③ 1130870372）一键复制或直达加群。"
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
        Text(step, color = Color(0xFFF2F2F4), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Color(0xFFB5B5BE), fontSize = 12.5.sp, lineHeight = 19.5.sp)
    }
}
