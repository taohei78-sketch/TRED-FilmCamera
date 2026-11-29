<div align="center">

<img src="./docs/img/tred-icon.png" alt="TRED Icon" width="128" height="128" />

# TRED

**Physical Spectral Film Camera for Android // 安卓直拍物理光谱胶片相机**

[![GitHub release](https://img.shields.io/github/v/release/taohei78-sketch/TRED-FilmCamera?style=flat-square&label=release&color=D4A955)](https://github.com/taohei78-sketch/TRED-FilmCamera/releases)
[![License](https://img.shields.io/github/license/taohei78-sketch/TRED-FilmCamera?style=flat-square&color=2563EB)](LICENSE)
[![GitHub stars](https://img.shields.io/github/stars/taohei78-sketch/TRED-FilmCamera?style=social)](https://github.com/taohei78-sketch/TRED-FilmCamera/stargazers)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(arm64--v8a)-18181B?style=flat-square&logo=android&logoColor=3DDC84)](#快速下载与安装)
[![Engines](https://img.shields.io/badge/Engines-Vulkan%20%2B%20Halide%20%2B%20OpenDRT-27272A?style=flat-square)](#三引擎色彩与渲染架构)
[![Looks](https://img.shields.io/badge/Film%20%26%20Looks-104%20Styles-C94A38?style=flat-square)](#104-款三引擎风格与胶卷库)

[快速下载](#快速下载与安装)
·
[界面展示](#界面展示)
·
[实拍样片](#实拍样片)
·
[核心亮点](#核心亮点一览)
·
[三引擎架构](#三引擎色彩与渲染架构)
·
[全品牌实况](#全品牌实况照片与-1s6s-动态拨尺)
·
[胶片黑边](#13-款-11-真实物理胶片黑边)
·
[交流群](#交流社区)
·
[开源许可](#开源许可与上游致谢)

</div>

---

## 项目简介

**TRED** 是一款专为 Android 打造的**原生直拍物理光谱胶片相机**（非修图导入套壳）。

不同于传统滤镜相机单纯套用 2D 调色，TRED 将 **SpektraLab Vulkan GPU**、**Fotufilm Halide CPU** 两套真实 81 波长物理光谱胶片引擎与自研 **OpenDRT 光影数码直出引擎**直接接入 **Camera2 12-bit RAW + OpenGL ES 3.0 60/120fps 实时取景管线**，配合后台非阻塞暗房冲洗队列、**全品牌兼容 1s–6s 实况照片（Motion Photo 1.0）**、**先叠光后显影物理双重曝光**、**120fps GPU 实时专业暗房修图**与 **13 款 1:1 真实物理冲扫胶片黑边**，实现抬手即拍、所见即所得、按下快门即刻出片。

## 快速下载与安装

> [!TIP]
> - **GitHub**：前往 [Latest Release](https://github.com/taohei78-sketch/TRED-FilmCamera/releases/latest) 获取最新 Android 安装包（支持 Android 8.0+ / `arm64-v8a`）。
> - **国内网盘**：[夸克网盘](https://pan.quark.cn/s/a8e7d3a99c0d) · [百度网盘](https://pan.baidu.com/s/1l9oqalVzudltzAp-PXvTTg?pwd=TRED)（提取码 `TRED`）· [迅雷云盘](https://pan.xunlei.com/s/VP7YYbcSBL7s6ZdEhH6ZaLehA1?pwd=uc4g)（提取码 `uc4g`），适合国内网络直接下载。
> - **应用内更新**：在相机「设置 → 检测更新」中支持实时检测 GitHub 新版本并一键跳转下载；也可加入下方 [交流社区](#交流社区) 获取内测更新与胶片配方。
> - **自行编译**：支持使用 JDK 17 + Android SDK 35 + Gradle 8.13 从源码完整构建，见下方 [从源码构建](#从源码构建)。

---

## 界面展示

<table>
  <tr>
    <td width="25%" align="center">
      <img src="./docs/img/ui-retro-live.jpg" alt="复古机身 · 1s-6s实况拨尺与40mm焦段取景框" width="100%" />
    </td>
    <td width="25%" align="center">
      <img src="./docs/img/ui-double-exposure.jpg" alt="先叠光后显影 · 实时双重曝光" width="100%" />
    </td>
    <td width="25%" align="center">
      <img src="./docs/img/ui-kelvin-dial.jpg" alt="复古机身 · 0ms 普朗克色温光谱尺" width="100%" />
    </td>
    <td width="25%" align="center">
      <img src="./docs/img/ui-de-studio.jpg" alt="双图重曝工坊" width="100%" />
    </td>
  </tr>
  <tr>
    <td align="center"><strong>复古机身 · 1s–6s 实况拨尺 &amp; 40mm 亮线取景框</strong></td>
    <td align="center"><strong>实时物理双重曝光（5 模式 + 权重滑块）</strong></td>
    <td align="center"><strong>0ms 实时色温光谱尺 &amp; 3D 金属胶卷筒</strong></td>
    <td align="center"><strong>双图重曝工坊（相册双图实时合成）</strong></td>
  </tr>
</table>

> [!NOTE]
> TRED 坚持克制的纯黑工业相机视觉语言（灵感源自 Leica / Ricoh GR / Aves / Immich），主界面右上角一键在 **极简** 与 **复古** 机身之间共享同一取景管线零黑屏无缝切换，所有高频操作均排布在取景框外独立胶囊栏中，任何片门画幅下均零遮挡。

---

## 实拍样片

以下样片均为 **TRED 物理光谱直拍直出**：

<table>
  <tr>
    <td width="33.3%" align="center">
      <img src="./docs/img/sample-autumn-trees.jpg" alt="TRED 实拍样片 · 秋日水杉光影" width="100%" />
    </td>
    <td width="33.3%" align="center">
      <img src="./docs/img/sample-autumn-path.jpg" alt="TRED 实拍样片 · 暖阳林荫小径" width="100%" />
    </td>
    <td width="33.3%" align="center">
      <img src="./docs/img/sample-sunset-lake.jpg" alt="TRED 实拍样片 · 落日垂柳湖面" width="100%" />
    </td>
  </tr>
  <tr>
    <td align="center"><strong>秋日水杉 · 暖调高光滚降</strong></td>
    <td align="center"><strong>林荫逆光 · 胶片暗部层次</strong></td>
    <td align="center"><strong>落日垂柳 · 物理微光晕与金波</strong></td>
  </tr>
</table>

---

## 核心亮点一览

| 模块 | 核心特性与工程亮点 |
| --- | --- |
| **三引擎 104 款风格库 & 星标收藏** | 完整保留 **25 支 SpektraLab 暗房胶片** + **47 支 Fotufilm 银盐胶卷**，并新增 **32 款 OpenDRT 数码直出风格**（清透直出 / 经典相机 / 富士配方 / 电影夜色），内置「精选推荐」（`CineStill 800T`、`Fujifilm C200` 领衔）、**★ 星标收藏置顶**与自定义配方预设库。 |
| **像素级光学聚光灯新手引导** | 首次进入相机自动播放 6 步暗房聚光灯导览，实时测量每个真实按钮坐标零偏移精准高亮，内含取景器对焦/调曝光与模式拨盘动态手势演示，可随时跳过或在设置中重播。 |
| **胶片配方口令 & 4:5 暗房配方卡片** | 支持将当前胶卷、相纸、色温、曝光、颗粒、光晕与边框一键复制为 `TRED1:` 短口令，或导出 **1080×1350 4:5 暗房齿孔配方海报卡片**分享给好友/小红书，粘贴整段文案即可一键复刻同款色彩。 |
| **定时自拍 · 电子水平仪 · 老机型深度兼容** | 内置 `3s / 5s / 10s` 延迟倒计时（带合成机械滴答声）与极细居中电子水平仪（±0.85° 水平亮暖金轻震）；深度兼容 Android 8–11（MIUI 等老系统）与老旧 Mali GPU 自动无缝兜底至纯 CPU 物理光谱显影。 |
| **AE/AF 独立锁 · 60fps 半屏实时对比 · 交互式更新日志** | 长按取景器 0.5 秒锁定对焦/测光/白平衡（金色双线框 + 顶部一键解锁）；OpenGL 60fps 半屏实时分屏对比（左原图 / 右胶片，可拖拽分割线且绝不烙印进录像与实况）；内置动态交互式版本更新日志与首次升级亮点弹窗。 |
| **相册 1–9 张批量导入 · 多选管理 · 35mm 接触印样** | 内置暗房相册支持**一次导入 1–9 张系统旧图**批量冲胶片，长按或点「多选」支持**批量换卷重冲 / 批量导出 / 批量删除 / 2–9 张 `2400px` 35mm 齿孔接触印样**；画廊白框底部 **EXIF 胶片铭牌**支持自定义摄影师署名与自由勾选显示项（胶卷名/焦段/曝光/日期）。 |
| **全品牌实况照片 + 1s–6s 动态拨尺** | 严格遵循 Android 官方 **Motion Photo 1.0**（`.MP.jpg` 命名、`Container:Directory`、`<?xpacket?>` 封装）并针对 **OPPO / 一加 / 小米 / vivo / 荣耀 / 华为 / 三星 / Google** 做真机协议分流；独创 **1s–6s 弹簧滑动拨尺**（点按 + 单指拖动 + 实时倒计时），系统相册直接识别播放。 |
| **极简 / 复古零卡顿双机身** | 纯黑 `#000000` 旁轴极简机身 & 金属复古胶片机身（配 3D 金属 35mm 胶卷筒滚轮与绿色 LED 计数窗），共享同一持久 `GLSurfaceView` 与 Camera2 会话，纯 GPU `Canvas` 弹簧变形，**切机身、切画幅全程零黑屏零掉帧**，支持横屏双手拍摄与音量键盲拍。 |
| **14mm–200mm 徕卡无级滚轮 & 无缝切镜** | 极简通透焦段栏搭配右侧旁轴取景框开关，**长按任意焦段**即刻呼出居中指针无级滚轮（原生光学焦段金色高亮磁吸 + 拖动期零重建防抖）；同镜头 200ms 60fps 对数硬件变焦，跨物理镜头启用双纹理快照 FBO 柔白光幕交叉叠化，支持多摄物理长焦与 OIS。 |
| **先叠光后显影 · 物理双重曝光** | 5 种光学混光模式（胶片加光 / 剪影滤色 / 高光透叠 / 暗影压叠 / 梦境融合），在进入 81 波长胶片乳剂显影**之前**先于线性光空间完成真实双层叠光（共享统一颗粒与光晕）；支持 60fps 实时重影预览、比例滑块、水平镜像、从系统相册选底片①，以及独立「**双图重曝工坊**」。 |
| **旁轴焦段取景框（Bright-Line OVF）** | 致敬 Leica M / Fujifilm X100 光学取景亮线框：在广角画面中实时叠加 120fps 弹簧白框（`24mm–85mm`），支持双指捏合与 1mm 精密游标，框内微快门闪黑，拍完即按白框所见精准出片。 |
| **120fps GPU 实时专业暗房修图** | 内置全功能修图器基于 **OpenGL ES 3.0 单 Pass 着色器**实现真正零延迟跟手拖拽：支持 10 种比例自由裁剪/旋转/翻转/水平校正、光影 8 项、色彩 6 项、**8 色相 HSL**、**5 点 RGB/单通道单调样条曲线**、**中心/边缘/上下左右局部布光**与质感/褪色/柔光/颗粒。 |
| **13 款 1:1 真实物理胶片黑边 & 画廊白框** | 参照真实诺日士/魔术手冲扫比例重制 13 款黑边（柯达/富士/电影卷/伊尔福 135 齿孔、哈苏 6×6 双 V 缺口、玛米亚 120、XPan 双格、半格、4×5 散页卡扣+手感缺口、手锉粗黑边、拍立得哑光黑框、暗房印样条），支持外侧窄体光学曝光边码、双轨 DX 条码与自动比例适配画廊白框。 |
| **0ms 色温调节 · 实时直方图 · 6 种机械快门声** | 普朗克色温 `2500K–8500K` + 青/品色调在 GPU 着色器中 0ms 实时生效；零 GC 24×24 FBO 同步驱动无闪烁高光保护（A）与实时 RGB/亮度直方图；预合成 44.1kHz **6 档机械快门音色**（旁轴布帘 / 经典单反 / 中画幅镜间 / 口袋街拍 / 复古卡片 / 静音）。 |
| **沉浸式暗房相册 & 专业诊断中心** | 无边界 3 列暗房胶卷墙 + `HorizontalPager` 全屏左右滑动回看 + 单击隐藏全部 UI 纯欣赏 + 长按对比无损原图（含 12-bit RAW FBO 原图快照）+ 非破坏性换卷重冲；内置硬件/编解码自检、智能故障归因与崩溃独立进程恢复页。 |

---

## 三引擎色彩与渲染架构

```mermaid
flowchart LR
    A["Camera2 Pro\n12-bit RAW DNG / 16MP JPEG\n多摄物理镜头 + 2阶闪光测光"] --> B["OpenGL ES 3.0 实时取景器\n17³ 3D LUT + 0ms 色温 + 柔光\n双纹理快照 FBO 无缝切焦"]
    B --> C{"拍摄模式"}
    C -- "照片 / 重曝" --> D["三色彩引擎后台暗房队列"]
    C -- "实况 1s-6s" --> E["MediaCodec GPU 30fps MP4\n+ Motion Photo 1.0 6品牌封装"]
    C -- "滤镜视频" --> F["MediaCodec GPU H.264 + AAC\n720P/1080P/4K · 24/30/60fps"]
    D --> D1["SpektraLab Vulkan GPU\n25 支暗房胶片 · 9 种相纸 · RFC-023"]
    D --> D2["Fotufilm Halide CPU\n47 支实测银盐胶卷 · 14 种媒介"]
    D --> D3["OpenDRT 光影相机引擎\n32 款数码直出 · 6 种光学质感"]
    D1 & D2 & D3 --> G["13 款 1:1 胶片黑边 / 画廊白框\n& 系统相册 MediaStore 同步"]
    E --> G
```

### 104 款三引擎风格与胶卷库

- **数码直出（32 款 · OpenDRT 光影引擎）**：融合 OpenDRT 高光色度内收、darktable 三区色彩平衡、Filmulator 局部空气感微反差、RawTherapee/ART 肤色天空 HSL 塑形与真实 `1/4 黑柔雾` 光晕扩散：
  - **清透直出**：海盐清透、奶油冷白、晨光水感、柔雾蜜桃、东京日和、极光透蓝
  - **经典相机**：Classic U、CPM35、冷调 CCD、复古卡片 IXUS、理光正片 GRD、理光负片、FQS、D Classic、清透拍立得、徕卡德味 Chrome、徕卡纪实 Eternal、哈苏自然色彩 HNCS
  - **富士配方**：Classic Neg (NC)、Classic Chrome (CC)、Reala Ace、Nostalgic Neg、Astia 柔美、Pro Neg Hi、Velvia 鲜艳、Acros 黑白
  - **电影夜色**：港风王家卫、青橙电影、落日熔金、蓝调时刻、黑柔夜色、森山大道
- **暗房胶片（25 款 · SpektraLab Vulkan GPU）**：含 `CineStill 800T`、`Kodak Gold 200`、`Portra 400`、`Ektar 100`、`Tri-X 400` 等经典彩色负片与实测黑白卷，配合 9 种相纸与 C++ RFC-023 `sceneLatitude` 宽容度求解器。
- **银盐胶卷（47 款 · Fotufilm Halide CPU）**：含 `Fujifilm C200`、`Superia 400`、`Pro 400H`、`Velvia 50`、`Ilford HP5`、`Instax` 一次成像、电影卷与红外片，配合 14 种输出媒介。

---

## 全品牌实况照片与 1s–6s 动态拨尺

TRED 内置独立实现的 `MotionPhotoMuxer`，严格遵循 [Android 官方 Motion Photo 1.0 规范](https://developer.android.com/media/platform/motion-photo-format)（`.MP.jpg` 标准命名、`Container:Directory` 精确字节偏移、`<?xpacket?>` 封装、无违规 MPF/次项 Padding），并针对主流安卓手机相册协议自动适配：

| 手机品牌 / 系统 | 封装与校验策略 | 输出目录与扫描 |
| --- | --- | --- |
| **OPPO / 一加 / 真我 (ColorOS / OxygenOS)** | EXIF 2.32 `ASCII\0\0\0` 写入 `oplus_10485792`（ColorOS 15/16）或 `oplus_8388608`（ColorOS 14）+ `OpCamera` 完整命名空间 | `DCIM/Camera/MVIMG_*.MP.jpg` + `MediaScannerConnection` |
| **小米 / 红米 / POCO (HyperOS / MIUI)** | EXIF 精确尺寸 + 厂商标签 `0x8897 = 1` + `GCamera` V2 `Container:Directory` 与 V1 `MicroVideo` 双兼容 | `DCIM/Camera/MVIMG_*.MP.jpg` + `MediaScannerConnection` |
| **vivo / iQOO (OriginOS)** | 完整实测拍摄状态 EXIF `UserComment` + `VCamera:VMotionPhotoVersion="1"` / `VMotionPhotoSource="1"` | `DCIM/Camera/MVIMG_*.MP.jpg` + `MediaScannerConnection` |
| **荣耀 / 华为 (MagicOS / HarmonyOS)** | 精确 60 字节 ASCII 空格填充尾标（`v6_f0`、`0:NN`、`LIVE_<mp4Size+20>`）+ 兼容 V2 XMP | `DCIM/Camera/MVIMG_*.MP.jpg` + `MediaScannerConnection` |
| **三星 (OneUI)** | 双轨 `MotionPhoto_Data`（24B 头）+ MP4 + `MotionPhoto_Version`（`mpv3`）+ `SEFH` v107 / `SEFT` 尾挂 + `Primary Padding="24"` | `DCIM/Camera/MVIMG_*.MP.jpg` + `MediaScannerConnection` |
| **Google Pixel / 通用安卓** | 纯官方 Motion Photo 1.0 格式（`Camera:MotionPhoto="1"`，MP4 精准止于文件尾 0 尾字节） | `DCIM/Camera/MVIMG_*.MP.jpg` + `MediaScannerConnection` |

- **1s–6s 动态时长拨尺**：在实况模式下点击左上角 `LIVE · 2s` 或底部快捷栏秒数胶囊即可展开弹簧滑动尺，支持点按与单指左右滑选 `1s / 2s / 3s / 4s / 5s / 6s`，录制中同步实时倒计时，封装后自动执行 `ExifInterface` 与 `ftyp` 精确偏移自检。

---

## 13 款 1:1 真实物理胶片黑边

所有 135 胶片黑边均按真实物理冲扫结构绘制——**窄体光学曝光原厂英文乳剂边码与 ISO-1007 双轨 DX 条码严格位于齿孔外侧 `2.0mm` 边缘带**，内侧为精确 `2.80mm × 1.98mm` KS-1870 / BH-1866 暖光观片台齿孔与微圆角金属片门：

- **135 齿孔系列**：柯达 135 齿孔 · 富士 135 齿孔 · 电影卷 ECN-2 · 伊尔福黑白 135 · XPan 宽幅双格 · 半格机 135
- **中大画幅与暗房系列**：哈苏 6×6（经典左侧双 V 缺口）· 玛米亚 120 中画幅 · 4×5 大画幅散页（四角片夹卡扣 + 暗房手感缺口）· 暗房手锉粗黑边 · 拍立得哑光黑框 · 暗房印样条（含红蜡笔选片角标）
- **画廊白框 & EXIF 铭牌**：独立开关，按画幅自动适配最佳博物馆装裱比例（4:3/3:2 横图 → 1:1 方框；3:4/2:3 竖图 → 4:5 画廊比例；XPan → 4:3 影院白框），并支持可选底部 `TRED · 胶卷名 · 焦段/快门/ISO` 极细等宽参数铭牌。

---

## 从源码构建

### 环境要求
- **JDK**：17（推荐 JetBrains Runtime 17 或 Temurin 17）
- **Android SDK**：Compile SDK 35 / Target SDK 35 / Min SDK 26
- **Gradle**：8.13（见 `gradle/wrapper/gradle-wrapper.properties`）

### 构建步骤

```bash
# 1. 克隆仓库
git clone https://github.com/taohei78-sketch/TRED-FilmCamera.git
cd TRED-FilmCamera

# 2. 配置本机 Android SDK 路径（如未设置 ANDROID_HOME）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# 3. 编译 Debug APK
gradle assembleDebug
```

编译产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

---

## 交流社区

欢迎加入 **TRED 官方 QQ 交流群**分享样片、交流胶片配方、获取新版内测包与反馈机型适配问题（应用内「设置 → 交流社区」亦支持一键复制群号与直达加群）：

- **QQ 交流群 ①**：`1138185619`
- **QQ 交流群 ②**：`1127530631`
- **QQ 交流群 ③**：`1130870372`

---

## 开源许可与上游致谢

> [!IMPORTANT]
> 本项目基于 **[SAINTTaiYi/SpektraLab-Android](https://github.com/SAINTTaiYi/SpektraLab-Android)**（`GPL-3.0-or-later`）二次开发，保留其双物理光谱引擎原生库、JNI 门面与 `upstream-native/` 补丁源码，全新重写了 Kotlin + Jetpack Compose 相机架构、Camera2 多摄/RAW/闪光灯管线、OpenGL ES 3.0 实时取景与 GPU 修图器、全品牌实况封装及双机身界面。
>
> **对外分发本项目及任何修改版 APK 时，请严格遵守 GPL-3.0-or-later 与 CC BY-SA 4.0，公开完整对应源码并保留 `LICENSE`、`LICENSE-SPEKTRAFILM.txt`、`AI-NOTICE.md`、`upstream-native/` 与应用内「开源许可与致谢」页。**

| 上游项目 / 参考规范 | 作者 / 组织 | 许可协议 | 说明 |
| --- | --- | --- | --- |
| [SAINTTaiYi/SpektraLab-Android](https://github.com/SAINTTaiYi/SpektraLab-Android) | SAINTTaiYi | `GPL-3.0-or-later` | Android 端双引擎原生库、Vulkan 适配、JNI 门面与上游补丁 |
| [JamesQiu2005/SpektraLab](https://github.com/JamesQiu2005/SpektraLab) | Hanze Qiu | `GPL-3.0-or-later` | C++ / Vulkan / Metal 原生暗房引擎与实测黑白胶片档案 |
| [andreavolpato/spektrafilm](https://github.com/andreavolpato/spektrafilm) | Andrea Volpato | `CC BY-SA 4.0` | 物理胶片感光/扩印模型、彩色胶片档案与相纸数据（见 [`LICENSE-SPEKTRAFILM.txt`](LICENSE-SPEKTRAFILM.txt)） |
| [Fotufilm](https://fotufilm.com) | MUAStudio Inc. | `Apache-2.0` / `CC BY-SA 4.0` | 第二物理光谱引擎代码（Apache-2.0）与 47 支实测胶片档案（CC BY-SA 4.0） |
| OpenDRT / darktable / Filmulator / RawTherapee & ART | Jed Smith & 开源摄影社区 | `MIT` / `GPL-3.0` | 「数码直出」色彩科学原理参考（Kotlin / GLSL 独立重写） |
| [Android Motion Photo 1.0](https://developer.android.com/media/platform/motion-photo-format) & [LengxiQwQ/live-photo-box](https://github.com/LengxiQwQ/live-photo-box) | Google & 开源社区 | 规范参考 | 实况照片 `.MP.jpg` 容器格式与 6 大安卓厂商兼容协议参考 |
| Aves / Immich | 开源相册社区 | `BSD` / `AGPL-3.0` | 暗房无边界网格相册与沉浸式滑动回看交互灵感 |

本项目新增相机层代码以 **[GPL-3.0-or-later](LICENSE)** 许可证开源，详见 [`LICENSE`](LICENSE) 与 [`AI-NOTICE.md`](AI-NOTICE.md)。
