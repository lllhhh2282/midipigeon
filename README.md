# MIDIPigeon

[![build](https://github.com/lllhhh2282/midipigeon/actions/workflows/build.yml/badge.svg)](https://github.com/lllhhh2282/midipigeon/actions/workflows/build.yml)
[![native-check](https://github.com/lllhhh2282/midipigeon/actions/workflows/native-check.yml/badge.svg)](https://github.com/lllhhh2282/midipigeon/actions/workflows/native-check.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

现代开源 Android MIDI 文件播放器 —— 基于 **FluidSynth** 与 **Oboe** 原生合成，采用 **Material 3 Expressive** 界面设计，支持自定义 **SoundFont（SF2 / SF3）** 音色库，开箱即播。

无账号、无广告、无跟踪，原生支持 16 KB 页大小设备。

---

## 下载与安装

前往 [GitHub Releases](https://github.com/lllhhh2282/midipigeon/releases) 下载已签名 APK（附 `SHA256SUMS.txt`）：

| 安装包 | 适用设备 | 说明 |
| :--- | :--- | :--- |
| `midipigeon-<tag>-arm64-v8a.apk` | 绝大多数现代 64 位 Android 手机/平板 | **推荐**，体积最小 |
| `midipigeon-<tag>-armeabi-v7a.apk` | 旧款 32 位 ARM 设备 | 32 位兼容 |
| `midipigeon-<tag>-x86_64.apk` | 模拟器 / x86_64 Chromebook | 原生 x86_64 |
| `midipigeon-<tag>-universal.apk` | 全架构通用 | 不确定设备架构时选用 |

- **包名**：`io.geekpigeon.midiplayer`
- **系统要求**：Android 9.0（API 28）及以上

---

## 核心特性

### 播放与音频合成
- **标准 MIDI 解析**：纯 Kotlin SMF 解析器，支持 Format 0 / 1 / 2，提取曲名、歌词、版权、拍号、调号与音轨信息。
- **SoundFont 音色库管理**：内置 MIT 协议的 `FluidR3Mono_GM.sf3` 音色库，支持通过 SAF 导入/切换/管理自定义 `.sf2` / `.sf3` 音色库。
- **实时音频调控**：
  - 变速不变调、变调不变速（默认豁免第 10 通道打击乐，可在设置中切换）。
  - 主音量、16 通道独立混音台（静音 / 独奏 / 音量 / 声像 / 音色覆盖）与混音预设。
  - 10 段均衡器（含预设）以及混响 / 合唱效果。
- **实时可视化**：Piano Roll 音符瀑布、频谱分析、示波器三种视图。
- **离线导出**：通过快照隔离渲染将 MIDI 导出为 **WAV** 或 **OGG** 音频，导出过程不打断当前播放。

### 曲库、播放列表与队列
- **SAF 本地曲库**：基于 Storage Access Framework 递归扫描授权目录（支持 `.mid` / `.midi` / `.kar` / `.rmi` / `.xmf`），无需 `MANAGE_EXTERNAL_STORAGE` 权限；支持直接打开或接收其他应用分享的单个 MIDI 文件。
- **多维浏览与搜索**：按歌曲、专辑、艺术家、文件夹、收藏与最近播放浏览；支持即时搜索、持久化排序、星级评分、全局优先显示文件名选项以及长按多选批量操作。
- **播放列表与队列**：独立播放列表标签页（新建、重命名、删除、排序与撤销移出）以及可展开的实时播放队列。

### 系统集成与 MIDI I/O
- **MIDI I/O**：支持 USB / BLE MIDI 外部输入、向其他应用暴露虚拟 MIDI 音源设备（`MIDIPigeon Synth`）以及播放输出路由（内放 / 仅外发 / 内放+外发）。
- **媒体生态集成**：Media3 媒体通知栏、蓝牙/线控按键、Android Auto 媒体浏览以及 Glance 桌面小部件。
- **16 KB 页对齐**：原生动态库采用 NDK r27+ 编译并通过 16 KB `LOAD` 段对齐校验，兼容新一代 16 KB 页 Android 设备。

---

## 工程结构

```text
midipigeon/
├── app/                 # 应用壳：入口、导航、桌面小部件、调试诊断页与打包配置
├── core/
│   ├── model/           # 纯领域数据模型（无 Android 依赖）
│   ├── midi/            # 纯 Kotlin SMF 解析器、TempoMap 与事件变换
│   ├── synth/           # JNI 引擎桥与 SynthEngine 实现
│   ├── playback/        # 播放控制器、前台服务、Media3 Session 与 Android Auto 浏览
│   ├── data/            # Room 数据库、SAF 扫描与元数据导入
│   ├── midiio/          # 离线 WAV/OGG 导出、USB/BLE/虚拟 MIDI 路由
│   └── ui/              # Material 3 Expressive 主题与共享组件
├── feature/
│   ├── library/         # 曲库浏览、分组页、歌曲详情与播放列表
│   ├── player/          # 播放页、迷你播放条与实时可视化
│   ├── soundfont/       # SoundFont 音色库导入与切换
│   └── settings/        # 音频/EQ、显示与关于设置页
├── native/              # FluidSynth / glib / libsndfile / ogg / vorbis / Oboe 交叉编译与 JNI 桥
├── docs/                # 模块边界契约（docs/CONTRACTS.md）
├── scripts/             # 16KB 对齐检查、Release APK 校验与设备/模拟器冒烟脚本
├── fastlane/            # 应用商店元数据、图标与更新日志
└── fdroid/              # F-Droid 构建元数据草稿
```

模块间数据格式、JNI 边界与原生构建约束详见 [docs/CONTRACTS.md](docs/CONTRACTS.md)。

---

## 本地构建与验证

### 环境依赖
- **JDK 17**
- **Android SDK**：`compileSdk 37`、`build-tools 37.0.0`、`NDK 27.0.12077973`、`CMake 3.22.1`
- **原生交叉编译工具链**（构建 `libmidipigeon.so` 所需）：`gcc`/`build-essential`、`cmake`、`ninja`、`pkg-config`、`meson`、`patch`

> 源码仓库已内置离线依赖压缩包（`native/tarballs/`，含 `SHA256SUMS.txt`），支持无网环境交叉编译；编译产物会输出到 `app/src/main/jniLibs/`（已加入 `.gitignore`）。

### 常用命令

```bash
# 1. 交叉编译全部 3 个 ABI 原生库并安装到 app/src/main/jniLibs/（默认校验 16KB 对齐）
bash native/build_all.sh
python3 scripts/check-16k.py

# 2. 构建调试 APK（默认产出 3 个 ABI 分包 + 1 个 universal 包）
./gradlew :app:assembleDebug

# 3. 运行 JVM 单元测试与 Lint
./gradlew :core:model:test :core:midi:test :app:lintDebug

# 4. 构建发布包（未配置签名环境变量时生成 unsigned APK）
./gradlew :app:assembleRelease
python3 scripts/verify-release-apks.py app/build/outputs/apk/release --allow-unsigned

# 如需禁用 ABI 分包构建单包：
./gradlew :app:assembleDebug -PsplitAbi=false
```

### 发布签名与 CI
- 发布签名可通过环境变量 `MP_KEYSTORE_PATH`、`MP_STORE_PASSWORD`、`MP_KEY_PASSWORD`、`MP_KEY_ALIAS`（或 `~/.gradle/gradle.properties` 中的 `midipigeon.keystorePath` / `storePassword` / `keyPassword`）传入。
- 推送 `v*` 标签或手动触发 `build` 工作流后，CI 会自动交叉编译原生库、运行 16 KB 对齐检查、构建签名分包 APK、执行 [scripts/verify-release-apks.py](scripts/verify-release-apks.py) 校验，并将 4 个 APK 与 `SHA256SUMS.txt` 发布到 GitHub Release。

### 设备冒烟测试

```bash
# 真机/模拟器一键安装调试包并执行 DiagnoseActivity 自检
bash scripts/smoke.sh

# 无头模拟器运行仪器冒烟测试（优先选用 16KB 页系统镜像）
bash scripts/emulator_test.sh
```

---

## 许可证与致谢

本项目采用 **GNU General Public License v3.0 or later（GPL-3.0-or-later）** 开源，详见 [LICENSE](LICENSE)。

内置默认音色库与动态链接原生库的许可证声明见 [NOTICE](NOTICE)：
- **FluidR3Mono_GM.sf3** — MIT
- **FluidSynth** / **GLib** / **libsndfile** — LGPL-2.1-or-later
- **libogg** / **libvorbis** — BSD-3-Clause
- **Oboe** — Apache-2.0
