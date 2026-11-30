# MIDIPigeon — 现代 Android MIDI 播放器 · 工程实施 Plan

> 本文档面向实施 agent。包含技术决策、架构设计、构建要点、里程碑与开放决策点。
> 除非在「开放决策点」章节明确标注为待定，其余内容均为**已确认决策**，请直接执行。

---

## 0. 项目概述

| 项 | 内容 |
|---|---|
| 应用名 | **MIDIPigeon** |
| 包名 | `io.geekpigeon.midiplayer` |
| 一句话定位 | 使用 Material Design 3 的现代开源 MIDI 文件播放器，支持自定义音色库（SoundFont）与专业级播放控制 |
| 缘起 | TiMidity AE 陈旧（targetSdk 28、原生库未做 16KB 页对齐），无法在 2026 年的新设备上运行；现网缺少「现代 + 开源 + 可换音色库」的 MIDI 播放器 |
| 硬性成功标准 | 在 16KB 页大小的设备（小米 17 Pro / Pixel 10 等）上安装运行无异常；能加载 SF2/SF3 音色库高质量播放 |

### 非目标（明确不做）
- 不做 DAW / 序列器 / 编曲（只播不编）
- 不做卡拉OK歌词滚动、AB 循环练琴标记
- 不做在线音色库下载市场、不做多音色库按轨混挂
- 不做账号、云同步、广告、跟踪（无 GMS/Firebase 依赖，F-Droid 可收）

---

## 1. 技术决策汇总（已与项目发起人确认 ✅）

| 类别 | 决策 |
|---|---|
| UI | Kotlin + Jetpack Compose + Material 3（动态取色 Dynamic Color） |
| 合成引擎 | **FluidSynth（自编译）**，NDK r27+，16KB 页对齐，支持 SF2/SF3 |
| 音色库格式 | SF2、SF3、SFZ（见 DP-1）、sfArk 自动解包（见 DP-3） |
| 高级功能 | 变速不变调 / 变调不变速、每轨混音台、EQ + 混响/合唱、Piano Roll 瀑布、频谱/示波器、乐谱显示（见 DP-2） |
| MIDI IO | USB MIDI 输入、BLE MIDI 输入、虚拟 MIDI 音源、MIDI 输出到硬件音源 |
| 导出 | 离线渲染 WAV、OGG |
| 曲库 | 全面 SAF、媒体库扫描 + 专辑/艺术家分类、收藏/最近播放/评分、读取 MIDI 元数据 |
| 系统集成 | MediaSession + 通知栏、蓝牙耳机/线控按键、Android Auto、桌面小部件 |
| minSdk / targetSdk | **28**（Android 9）/ **37**（Android 17，实施时取当时最新 stable） |
| 默认音色库 | 内置一个开箱即用（推荐 FluidR3Mono，MIT 许可证，打包前二次核验） |
| 许可证 | 建议 **GPL-3.0-or-later**（见 DP-2 理由；如放弃移植 MidiSheetMusic 可再议） |

依赖基线（实施时取最新稳定版，写入 `gradle/libs.versions.toml`）：
Kotlin 2.x · AGP 8.x · Compose BOM · Hilt (KSP) · Room · DataStore · **Media3 (session + ui)** · Coroutines/Flow · Oboe (C++, 源码引入) · JUnit5/Robolectric（单测）

---

## 2. 系统架构

```
┌─────────────────────────────────────────────────────┐
│ Compose UI 层 (MD3, 动态取色)                          │
│  播放页 / 曲库 / 文件夹 / 混音台 / 乐谱 / 音色库 / 设置    │
├─────────────────────────────────────────────────────┤
│ 应用核心层 (Kotlin, MVVM + UseCase)                    │
│  PlaybackController · LibraryService · MidiIoRouter   │
│  ExportService · VisualizerFeed · SettingsRepo       │
├─────────────────────────────────────────────────────┤
│ MIDI 核心 (Kotlin)                                    │
│  SmfParser (格式0/1/2) · TempoMap · SequencerClock    │
├──────────────────┬──────────────────────────────────┤
│ 原生引擎 (C/C++, NDK r27+, 16KB 对齐)                  │
│  fluidsynth JNI   │ oboe 音频输出回调                  │
│  libsndfile(解码)  │ 均衡器 biquad · 环形缓冲          │
│  libvorbis(导出)   │                                   │
└──────────────────┴──────────────────────────────────┘
```

### Gradle 模块划分（括号内为 Swarm 所有权轨道，见 §15）
```
:app                 # 壳：Application、Hilt、导航、权限、widget/Auto 入口（orchestrator 直管）
:core:model          # 纯数据模型（Song、Track、Channel、Mixer 状态等）（orchestrator 直管）
:core:midi           # SMF 解析器 + TempoMap + 事件模型（纯 Kotlin，无 Android 依赖）（W-midi）
:core:synth          # 引擎封装：JNI 边界声明、加载音色库、播放控制、FX、渲染导出
                     # （Kotlin 层=W-playback；JNI 具体实现=W-native，按 §15.3 契约对接）
:core:playback       # 播放服务：sequencer 调度、音频焦点、前台服务、MediaSession 粘合（W-playback）
:core:data           # Room、SAF 仓库、扫描器、收藏/评分（W-data）
:core:midiio         # android.media.midi 封装（USB/BLE/虚拟/输出路由）（W-io）
:feature:player      # 播放 UI（含可视化、混音台、乐谱页）（W-ui）
:feature:library     # 曲库/文件夹 UI（W-ui）
:feature:soundfont   # 音色库管理 UI（W-ui）
:feature:settings    # 设置（W-ui）
:core:ui             # 主题、共享组件（W-shell）
```

---

## 3. 原生引擎构建（P0 最高风险，最先验证）

### 3.1 依赖链
| 库 | 版本策略 | 用途 | 许可证 |
|---|---|---|---|
| FluidSynth | 2.4.x | SF2/SF3 合成 | LGPL-2.1（动态链接，OK） |
| glib | ≥ 2.70 | FluidSynth 硬依赖 | LGPL-2.1 |
| libsndfile | 1.2.x（裁剪：仅 ogg/vorbis） | SF3(Ogg Vorbis) 解码 | LGPL-2.1 |
| libogg / libvorbis | 1.3.x / 1.3.7 | SF3 解码 + OGG 导出 | BSD |
| Oboe | 1.x（源码引入） | AAudio 低延迟输出回调 | Apache-2.0 |
| libvorbis(编码) | 同上复用 | OGG 导出 | BSD |
| sfizz | 仅 DP-1 通过时引入 | SFZ | MPL-2.0 |

### 3.2 交叉编译要求（每一条都是硬性验收项）
> **为什么 16KB 对齐没得商量**：带原生库的 app 未对齐时，在 16KB 页设备上**安装阶段即被系统拒绝**（与 Play 政策无关，侧载/F-Droid 一样拒）——TiMidity AE 在新设备上无法安装正是此因，本项目立项就是要跑在这类设备上。纯 Kotlin 应用才不需要；本工程含 FluidSynth 原生库，必须对齐。成本仅一条 cmake flag，无实质负担。
- NDK：**r27 LTS 或更新**（实施时点最新 LTS）
- CMake 工具链参数：`-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`（或链接 `-Wl,-z,max-page-size=16384`）作用于**全部** .so
- `-DANDROID_PLATFORM=android-28`；ABI：`arm64-v8a / armeabi-v7a / x86_64`（qemu 模拟器调试用）
- glib 用 meson cross-file 预编译为静态/动态库后接入 FluidSynth 的 CMake 构建
- FluidSynth 裁剪：关闭 alsa/dbus/jack/pulseaudio/portaudio 等所有桌面后端与 SDL2；打开 `enable-libsndfile`
- **CI 校验脚本**：对每个产出的 .so 执行
  `readelf -lW <lib>.so | grep LOAD | awk '{print $NF}'` —— 所有 LOAD 段对齐须为 `0x4000`(16384)
- 产出统一进 `app/src/main/jniLibs/`，源码树放 `native/` 目录并用 CMake `ExternalProject` 或预编译脚本（`native/build_all.sh`）编排

### 3.3 FluidSynth 使用方式（关键架构决策）
**不使用** `fluid_player`（其 tempo/音高/逐轨控制不足），改为：
- Kotlin 侧 SMF 解析 → 展开为带绝对时间的扁平事件列表 → 经 JNI 一次性送入原生层环形缓冲
- 原生层**自研 sample-accurate sequencer**：时钟源 = Oboe 输出的已播放帧数；按帧时刻把事件喂给 `fluid_synth_noteon/off/program_change/cc` 等实时 API
- 好处：变速/变调/混音台/可视化全部可在统一时钟下精准实现；导出走同一事件源离线快进

---

## 4. MIDI 核心（纯 Kotlin）

### 4.1 SMF 解析器 `:core:midi`
- 支持 Format 0/1/2；running status；SysEx（F0/F7，透传给引擎或记录）
- Meta 事件全量解析：曲名(0x03)、版权(0x02)、轨道名(0x03)、歌词(0x05)、标记(0x06)、速度(0x51)、拍号(0x58)、调号(0x59)、轨道结束(0x2F)
- **TempoMap**：多段变速的 tick→毫秒换算（TempoEvent 列表 + 二分查找）；seek 用事件索引二分
- 输出模型：`MidiFile(tracks[], timeDiv, durationMs, meta)` + `MidiEvent(absTick, absMs, type, channel, data...)`
- 变调：发送层对 NoteOn/Off 做半音移调，**打击乐通道(10)默认豁免**（设置项可改）
- 变速：仅缩放 TempoMap 比例，MIDI 的变速天然不变调
- 单测覆盖：golden 文件（格式0/1、多 tempo、running status、超长 SysEx）+ 边界 seek

### 4.2 可视化数据源
sequencer 每渲染一块 PCM，同步把「该块内触发的音符/包络」写入 lock-free ring buffer 供 UI 读取（Piano Roll、示波器、频谱共用）。

---

## 5. 音频输出与效果

- **输出**：Oboe 回调（AAudio 优先，OpenSL 兜底），采样率跟随设备；float PCM 路径
- **混音台模型**（每 MIDI 通道，最大 16）：
  `mute / solo / volume(0-127) / pan / program 覆盖 / 音色名回显`，与 FluidSynth `fluid_synth_cc(7/10)`、`program_change` 双向同步；solo 逻辑在 Kotlin 侧求值后下发 mute 掩码
- **FX**：
  - 混响/合唱：FluidSynth 内建 `synth.reverb.*` / `synth.chorus.*`
  - EQ：10 段参量 biquad，原生层 PCM 链上实现（拒绝 `DynamicsProcessing`：版本碎片化），预设（平直/流行/古典/低音增强…）
- **音频焦点**：`AudioFocusRequest` 抢占/降级（通话自动暂停、duck 降音量）
- **后台**：前台服务 `foregroundServiceType="mediaPlayback"`（API 34+ 强校验）

---

## 6. 音色库系统

- 加载：SAF 选取 → 复制到 `files/soundfonts/`（避免 URI 失效）→ 引擎 `fluid_synth_sfload`（sf2/sf3 由 libsndfile 自动识别）
- 管理列表：名称/大小/格式/版本信息(soundfont 头)/启用状态；删除/重命名；当前生效库
- **内置默认**：`FluidR3Mono`（MIT，体积小、质量可接受）；打包前再次核验许可证文本随包分发（`NOTICE` 文件）
- **sfArk 自动解包**（DP-3）：JNI 包装 sfArkLib 或自实现解压（Melton 压缩），后台线程 + 进度通知；许可证有模糊地带，作为 P6 拉伸项
- **SFZ**（DP-1）：见决策点；在未定前 UI 不出现 SFZ 选项

---

## 7. 曲库与数据

### 7.1 文件访问（全面 SAF）
- 首次进入引导用户授权根目录（`ACTION_OPEN_DOCUMENT_TREE`），`takePersistableUriPermission`
- 递归扫描：扩展名 `.mid .midi .kar .rmi .xmf` + MIME 兜底（`audio/midi` 等，DocumentsContract 不可靠时按扩展名过滤）
- 支持从「最近使用的文档」「其他应用分享」直接打开单文件
- 不做 `MANAGE_EXTERNAL_STORAGE`，不上传统 READ/WRITE_EXTERNAL_STORAGE

### 7.2 Room Schema
```
Song(uri PK, title, artist?, album?, durationMs, format, trackCount, timeDiv, addedAt, lastPlayedAt, playCount, rating, isFavorite, folderUri, sizeBytes)
Track(songUri, index, name, channelMask, programNums…)
MixerPreset(songUri?, channel, volume, pan, mute, solo, programOverride)  -- songUri 为空=全局默认
SoundFontFile(id, fileName, path, sizeBytes, kind, isActive)
PlayQueue(orderIndex, songUri)
```

### 7.3 元数据
导入时用 `:core:midi` 解析器后台读取：标题(无则回退文件名)、拍号、调号、时长、轨道清单、版权；歌词进入详情页展示（只展示，不做卡拉OK）。

---

## 8. UI/UX（Material Design 3）

- 动态取色（Android 12+ 跟随壁纸），深浅色 + 主题跟随系统；MD3 组件全家桶（NavigationBar、TopAppBar、Card、Slider、ModalBottomSheet…）
- **页面清单**：
  1. 播放页（中心）：封面区（占位艺术）+ 进度条 + 控制 + Tab 切换视图：**Piano Roll 瀑布 / 频谱 / 示波器 / 乐谱**
  2. 每轨混音台：`ModalBottomSheet` 纵向轨道条列表（channel 10 标鼓图标，音色名回显）
  3. 曲库：专辑/艺术家/全部/文件夹 四个 Tab；收藏、最近播放
  4. 音色库管理页
  5. 设置：默认音色库、移调是否作用打击乐、EQ 预设、导出采样率、关于（开源许可证页）
- 动画：播放页转场共享元素、涟漪、瀑布滚动 60fps（Canvas + `withFrameNanos`）

---

## 9. 系统集成

| 项 | 方案 |
|---|---|
| MediaSession/通知/线控/AVRCP | **Media3 `MediaLibraryService`**：自定义 `Player`（继承 `SimpleBasePlayer`）桥接 PlaybackController 状态 → 一套实现同时覆盖通知栏控制、蓝牙按键、锁屏、Auto 浏览 |
| Android Auto | 实现 `MediaLibrarySession` 回调：`onGetLibraryRoot/onGetItem/onGetChildren`，分「最近/收藏/专辑/艺术家」节点；按 Auto 应用质量自查清单 |
| 桌面小部件 | **Glance**：封面占位 + 曲名 + 播放/暂停/上一首/下一首；点击进播放页 |
| MIDI 设备 | `android.media.midi.MidiManager`（系统原生支持 USB 与 BLE MIDI，**无需第三方库**）：<br>· USB：设备插拔监听、权限对话框（USB 权限）<br>· BLE：扫描/连接（API 31+ 需 `BLUETOOTH_CONNECT/SCAN`）<br>· **虚拟音源**：实现 `MidiDeviceService` 对外提供虚拟 MIDI 设备，接收外部 app 事件直接进引擎发声<br>· **MIDI 输出**：播放事件旁路转发到所选输出端口（可同时内放+外发，或仅外发当 MIDI 文件阅读器）<br>· 实时输入优先级：外部 note 事件与文件播放并存时正常混合 |

---

## 10. 导出（离线渲染）

- 入口：播放页菜单「导出为音频」→ 选 WAV / OGG → SAF 选保存位置（`ACTION_CREATE_DOCUMENT`）→ 前台服务执行
- 管线：同一事件源 + 同一引擎，离线模式以最大速度渲染 float PCM → WAV 写 RIFF（自实现，无依赖）/ OGG 走 libvorbis JNI 编码
- 选项：采样率 44.1/48k、是否应用当前混音台/EQ 设置；导出完成发系统通知
- 阻塞点：内存占用上限（超长曲分块写盘）

---

## 11. 权限与兼容矩阵

| 权限/特性 | 条件 | 说明 |
|---|---|---|
| `POST_NOTIFICATIONS` | API 33+ | 播放通知 |
| `BLUETOOTH_CONNECT/SCAN` | API 31+ | BLE MIDI（旧 API 用旧权限声明，targetSdk 37 下用 maxSdkVersion 区分声明） |
| `usb host` | feature | `android.hardware.usb.host`（USB MIDI 必需） |
| `android.hardware.bluetooth_le` | feature required=false | BLE MIDI |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | API 34+ | 后台播放 |
| 16KB 页 | targetSdk 35+ | Google Play 强制；本工程 NDK r27+ 天然满足，仍需 CI 校验 |

---

## 12. 构建与 CI

- Version Catalog 管理依赖；`compileSdk/targetSdk=37`（实施时最新），`minSdk=28`，Java 17
- ABI：arm64-v8a / armeabi-v7a / x86_64；`ndk { abiFilters }` 可配置瘦身
- 签名：F-Droid 模式（无上传密钥，CI 用 debug/self-signed）；发布产物附校验和
- GitHub Actions：
  1. `native-check`：编译原生库 + 16KB LOAD 对齐校验脚本
  2. `build`：assembleDebug + lint + 单测
  3. `device`（`workflow_dispatch` 手动触发，默认不跑，防拖慢 CI）：模拟器（16KB 页系统镜像）跑 androidTest（与 13.3 的 `emulator_test.sh` 同一路线）
  4. 每周 `dependency updates` 机器人（可选）
- 仓库内 `fastlane/` 元数据（F-Droid 上架要求：短描述/长描述/截图位）

---

## 13. 测试策略（最小可行 · 防过度测试）

> 原则：**只写能拦真 bug 的测试**。个人 FOSS 项目 + 子代理实施，测试代码量预算 ≤ 生产代码 15%。
> 全工程测试标准三件套仅此三个，**任何子代理不得自行扩测试**：
> ① `:core:midi` 的 JVM 单测 ② 全工程唯一一个仪器冒烟用例 ③ DiagnoseActivity 运行期自检。

| 保留（仅此三项） | 内容 |
|---|---|
| JVM 单测（仅 `:core:midi`） | SMF 解析（格式0/1、running status）、TempoMap 多段变速、移调/变速事件变换。测试 MIDI 由 **fixture 生成器程序化合成**（写在测试源码里），不手攒二进制资产 |
| 仪器冒烟（全工程唯一 androidTest） | `InstrumentedSmokeTest`：内置 sf + 合成测试 mid → 播 3 秒 → 断言收到 PCM 且 RMS > 阈值。一条用例，禁止扩展 |
| DiagnoseActivity（debug 运行期自检） | 见 13.1，设备侧验证的唯一载体 |

### 明确不做（子代理禁止自行加码）
- ❌ Macrobenchmark / Baseline Profile / 帧率测试
- ❌ MediaSession / SAF / UI 的仪器测试（Diagnose 加「模拟按键回调」检查项即可）
- ❌ GoogleTest 原生层测试
- ❌ 性能基线与 500 曲压测（改为 Diagnose 单次计时**输出数值**，不设断言门槛）
- ❌ 导出哈希比对的单元测试（保留为 Diagnose 的 roundtrip 检查项）
- ❌ 覆盖率门槛等一切流程性要求

### 13.1 设备自检页（DiagnoseActivity）——agent 最好的朋友
- 入口：debug 构建在 设置→关于 显示「运行诊断」；同时支持直达：
  `adb shell am start -n io.geekpigeon.midiplayer/.debug.DiagnoseActivity`
- 每项检查输出**单行 JSON 到 logcat**（tag: `MidiPigeonDiag`）：
  `{"id":"engine_sf2_load","result":"PASS","detail":"rmsDb=-14.2"}`
  最后一行输出汇总：`{"summary":"12/12 PASS"}`
- 检查项（随里程碑逐步增加）：16KB 对齐回显 · FluidSynth 版本 · 内置 sf 加载 + 5s 渲染 RMS · SMF 解析 · SAF 授权状态 · MidiManager 枚举 · 导出 roundtrip 哈希 · 模拟按键回调 · 逐通道静音输出 · 变速/变调变换抽验
- **支持广播触发 = 全程零点击**：
  `adb shell am broadcast -a io.geekpigeon.midiplayer.debug.RUN_ALL`

### 13.2 一键冒烟脚本 `scripts/smoke.sh`
```bash
adb install -r app-debug.apk
adb shell am start -n io.geekpigeon.midiplayer/.debug.DiagnoseActivity
adb shell am broadcast -a io.geekpigeon.midiplayer.debug.RUN_ALL
sleep 60
adb logcat -d -s MidiPigeonDiag | tail -50    # 直接看 PASS/FAIL 汇总
adb uninstall io.geekpigeon.midiplayer
```

### 13.3 实机/模拟器策略
- **必要实机最低只需 1 台**（用户自己的主力机）：跑 `scripts/smoke.sh` 全 PASS + **人工确认"出声"一次**（全工程唯一无法机器断言的环节）
- Android 9（minSdk 边界）用模拟器 API 28 镜像覆盖，不再需要专门的老机器；第二台真机纯属加信心，可选
- 模拟器即测试机（默认路线，不需要任何常开真机）：agent 用 `scripts/emulator_test.sh` 自助完成——`sdkmanager` 装 cmdline-tools + **16KB 页系统镜像**（API 35+ 官方提供 16KB image）→ `avdmanager` 建 AVD → headless 启动 → `connectedDebugAndroidTest` → 关闭。Oboe/AAudio 模拟器可用，且测试断言的是**内存 PCM 缓冲**而非出声，headless 全通过
- CI 同款：GitHub Actions 用 `android-emulator-runner`（Linux runner 需 KVM 可用，或 macos runner）跑同一 16KB 镜像，回传 JUnit XML——零人工交互
- 物理 MIDI 外设（P4）仅保留 4 条极简手测：①USB 键盘发声 ②虚拟口被外部 app 识别 ③输出到硬件音源 ④BLE 键盘配对——只确认"通"，不做深入断言

---

## 14. 任务分解与里程碑（Swarm 版）

> 每个 P 阶段 = 一个「并行批 + 阶段门」。**同批内无依赖的任务同时派给多个子代理**；orchestrator 按依赖列调度；全部任务交付且阶段门达成后进入下一批。
> 任务 ID 规则 `T<阶段>.<序号>`；Owner 对应 §15.1 轨道；「依赖」列为前置任务 ID。

### P0 · 骨架与引擎管线（并行批：T0.1 / T0.2 / T0.3 三轨同时起跑）
| ID | 任务 | Owner | 依赖 | 交付物 / 任务级 DoD |
|---|---|---|---|---|
| T0.1 | Gradle 骨架 + version catalog + Compose MD3 主题 + 导航空壳 | W-shell | — | app 编译运行；主题与导航可用 |
| T0.2 | `native/build_all.sh` 交叉编译 fluidsynth/glib/libsndfile/ogg/vorbis/oboe + 16KB CI 校验 | W-native | — | 全部 .so 产出，LOAD 对齐 = 0x4000 |
| T0.3 | `:core:midi` SMF 解析器 + TempoMap + JVM 单测 | W-midi | — | 单测全绿（§13 范围） |
| T0.4 | `DiagnoseActivity` 骨架 + `scripts/smoke.sh` | W-shell | T0.1 | 16KB 回显 + 引擎加载两项可跑 |
| T0.5 | JNI demo：Kotlin 加载测试 sf2 → noteon 出声 | W-native | T0.1, T0.2 | 模拟器/真机可闻（人工一步） |

**阶段门 DoD：16KB 页真机 `smoke.sh` 全 PASS + 人工确认出声（全工程唯一一次人耳验收）**

### P1 · 核心播放（T1.2 落地后 T1.3 / T1.4 / T1.5 / T1.6 齐发）
| ID | 任务 | Owner | 依赖 | 交付物 / 任务级 DoD |
|---|---|---|---|---|
| T1.1 | `:core:synth`：按契约 B 实现 `SynthEngine` Kotlin 封装 | W-playback | T0.5 + 契约 B | 接口编译通过（薄封装免单测） |
| T1.2 | `:core:playback`：sequencer 粘合（sample-accurate 调度在 native，见 §3.3）+ PlaybackController + 前台服务 + 音频焦点 | W-playback | T1.1, T0.3 | play/pause/seek/上下曲全通 |
| T1.3 | `InstrumentedSmokeTest`（全工程唯一仪器用例） | W-playback | T1.2 | PCM 非静音断言通过 |
| T1.4 | 播放页基础 UI（控制 + 进度；视图区先占位） | W-ui | T0.1 + 契约 B | 控件与 `positionMs` 状态流联通 |
| T1.5 | SAF 单文件打开 → 播放全链路 | W-playback | T1.2 | 端到端可播 |
| T1.6 | Media3 `MediaLibraryService` + 通知 + 线控 | W-int | T1.2 | Diagnose「模拟按键」项 PASS |
| — | 调度提示：T2.1 无依赖，orchestrator 可在本阶段插入 W-data 提前开工，避免空转 | orchestrator | — | — |

**阶段门 DoD：`InstrumentedSmokeTest` 通过；DiagnoseActivity 检查项 ≥5 且全 PASS；MediaSession 控制由「模拟按键」Diagnose 项覆盖**

### P2 · 曲库
| ID | 任务 | Owner | 依赖 | 交付物 / 任务级 DoD |
|---|---|---|---|---|
| T2.1 | `:core:data`：树授权 + 后台扫描 + Room + 增量更新 | W-data | — | DAO 层就绪（免单测，见 §13） |
| T2.2 | 曲库 UI：专辑/艺术家/全部/文件夹 四 Tab | W-ui | T1.4, T2.1 | 浏览/点播联通 |
| T2.3 | 收藏/最近/评分 + 元数据详情页 | W-data, W-ui | T2.1, T2.2 | 增删改查正确 + UI 回显 |

**阶段门 DoD：500 曲导入实测无 ANR 且 <60s（Diagnose 计时项输出数值，不设硬断言）**

### P3 · 高级播放功能（T3.1–T3.5 互相独立，五路并发）
| ID | 任务 | Owner | 依赖 | 交付物 / 任务级 DoD |
|---|---|---|---|---|
| T3.1 | 变速不变调 / 变调不变速（含打击乐豁免开关） | W-playback | T1.2 | 事件变换正确（Diagnose 抽验项） |
| T3.2 | 每轨混音台引擎侧（mute/solo/vol/pan/program 覆盖） | W-playback | T1.2 | cc 下发正确 |
| T3.3 | 10 段 EQ（原生 biquad）+ 混响/合唱参数面 | W-native + W-playback | T1.2 | 参数实时生效 |
| T3.4 | 可视化：Piano Roll 瀑布 + 频谱 + 示波器 | W-ui | T1.2（`pcmFeed` 契约） | 三视图随播放滚动 |
| T3.5 | WAV/OGG 离线导出 | W-io | T1.2 | SAF 写出成功 |
| T3.6 | 混音台 UI（ModalBottomSheet 轨道条） | W-ui | T3.2 | 与引擎双向同步 |
| T3.7 | Diagnose 增量检查项（逐通道静音输出 / 导出 vs 实时哈希） | W-int | T3.2, T3.5 | 两项 PASS |

**阶段门 DoD：Diagnose 新增两项全 PASS（不做成单元测试）**

### P4 · MIDI IO（T4.1–T4.3 三路并发）
| ID | 任务 | Owner | 依赖 | 交付物 / 任务级 DoD |
|---|---|---|---|---|
| T4.1 | USB / BLE MIDI 输入 | W-io | T3.1 | 外部 note 与文件播放混音正常 |
| T4.2 | 虚拟音源 `MidiDeviceService` | W-io | T1.2 | 外部 app 可枚举并驱动发声 |
| T4.3 | MIDI 输出路由（内放/外发/仅外发） | W-io | T1.2 | 三模式切换正确 |
| T4.4 | 物理外设 4 条极简手测 | orchestrator + 发起人 | T4.1–T4.3 | 只确认"通"（见 §13.3） |

**阶段门 DoD：虚拟口/输出路由由 Diagnose 检查项覆盖；手测 4 条通过**

### P5 · 乐谱显示（依赖 DP-2 先拍板）
| ID | 任务 | Owner | 依赖 | 交付物 / 任务级 DoD |
|---|---|---|---|---|
| T5.1 | 乐谱渲染 + 播放位置联动高亮（按 DP-2 路线） | W-ui（必要时 W-playback 支援） | DP-2 + T1.4 | 任意导入曲渲染可读谱面 |

### P6 · 集成、打磨与上架（T6.1 / T6.2 / T6.3 三路并发）
| ID | 任务 | Owner | 依赖 | 交付物 / 任务级 DoD |
|---|---|---|---|---|
| T6.1 | Android Auto 浏览 + 播放（MediaLibrary 节点） | W-int | T1.6, T2.2 | Auto 媒体浏览器可点播 |
| T6.2 | Glance 桌面小部件 | W-int | T1.6 | 控制按钮生效 |
| T6.3 | 设置收尾 + 关于页/开源许可证页 | W-ui | — | 全部设置项生效 |
| T6.4 | sfArk 解包（仅 DP-3 通过时做） | W-io | DP-3 | 解包入音色库目录 |
| T6.5 | fastlane + F-Droid 元数据 + 发布 tag | orchestrator | 全部 | F-Droid 数据检查可构建 |

**阶段门 DoD：CI（native-check + build 两 workflow）全绿 + 实机 `smoke.sh` 全 PASS + 唯一一次人工出声确认**

---

## 15. Swarm 多子代理协作约定

> 本文档将被一个 orchestrator + 多个 worker 子代理集群消费。模块划分（§2）即工作划分，契约（§15.3）即协作协议。

### 15.1 轨道分工与并行起点
| 轨道 | 负责范围 | 可并行开工点 | 关键依赖 |
|---|---|---|---|
| W-native | `native/` 构建脚本、FluidSynth/glib/libvorbis 交叉编译、JNI、Oboe、16KB 校验 | P0 | 无 |
| W-midi | `:core:midi` 解析器 + TempoMap + JVM 单测 | P0（零依赖，最优先开工） | 无 |
| W-shell | app 骨架、Gradle catalog、Compose MD3 主题、导航 | P0 | 无 |
| W-playback | `:core:synth` Kotlin 封装 + `:core:playback`（sequencer 粘合、前台服务、音频焦点） | P1 | §15.3 契约 |
| W-ui | `:feature:*` 全部界面 + 可视化 | P1 | §15.3 契约（先对着假数据开发） |
| W-data | `:core:data`（SAF 授权、扫描、Room） | P1 | 无（与 W-ui 并行） |
| W-io | MIDI IO + 导出 | P3 | W-playback |
| W-int | Media3/通知/Auto/widget/集成 | P3 | W-playback + W-ui |

### 15.2 铁律（防 swarm 翻车）
1. **模块唯一所有权**：任一 Gradle 模块同一时刻只有一个 owner 子代理可写；跨模块调用只准走 §15.3 冻结契约
2. **契约优先**：契约视为已冻结。要改契约 → 先改 plan 的 §15.3 + `docs/CONTRACTS.md` → 通知所有依赖轨道后才准动手
3. **共享文件最小化**：`libs.versions.toml`、`AndroidManifest.xml`、Application 类由 orchestrator 统一看管，子代理**只准追加、禁删改他人行**
4. **禁止顺手重构**：非本模块代码一律不碰；格式化/lint 只作用于本模块
5. **子任务交付标准**：本模块编译通过 + 所属 DoD 通过 + Diagnose 相关项 PASS；跨模块集成测试统一留给 orchestrator 收尾阶段

### 15.3 冻结契约（并行开发的锚点，改动需走 15.2-2 流程）
**A. 数据模型**（`:core:midi`，字段以 §4.1 为准，定稿于 `docs/CONTRACTS.md`）：
`MidiFile(timeDiv, durationMs, tracks, meta)` / `MidiEvent(absMs, type, channel, p1, p2)` / `TempoMap`

**B. 引擎桥 Kotlin API**（`:core:synth` 暴露，W-playback 实现、W-ui 消费）：
```kotlin
interface SynthEngine {
    fun loadSoundfont(path: String): Result<Unit>
    fun unloadSoundfont()
    fun prepare(events: List<MidiEvent>)      // 扁平事件序列（含移调/变速已变换）
    fun play(); fun pause(); fun seekTo(ms: Long)
    fun setTempoScale(x: Float)
    fun setTranspose(semitones: Int)          // 打击乐豁免在事件变换层做
    fun setTransposePolicy(applyToDrums: Boolean)  // 【P6 新增】设置项「移调作用打击乐」，默认 false
    fun sendLiveEvent(event: MidiEvent)       // 【P4 新增】实时注入（MIDI IO 输入），立即生效
    fun setChannel(ch: Int, mute: Boolean, solo: Boolean, volume: Int, pan: Int, programOverride: Int?)
    fun setReverb(room: Float, damp: Float, level: Float)
    fun setChorus(voices: Int, level: Float)
    fun setEq(bands: FloatArray)              // 10 段增益
    fun setMasterVolume(volume: Float)        // 【P6 新增】主音量 0..2（1=原始电平）
    fun renderOffline(outPath: String, format: RenderFormat)  // WAV | OGG
    fun renderOfflineIsolated(events: List<MidiEvent>, outPath: String, format: RenderFormat)  // 【P6 新增】快照隔离渲染，不打断实时播放
    val positionMs: StateFlow<Long>
    val pcmFeed: Flow<PcmBlock>                 // 可视化数据源（PcmBlock: FloatArray + 起始帧）
}
```

**C. JNI 边界**（`native/midipigeon_bridge`，W-native 实现）：
```c
jboolean mp_engine_init();                     // synth + oboe 初始化
jstring  mp_fluid_version();                   // 【P0 新增】FluidSynth 版本字符串
jboolean mp_load_sf(const char* path);
void mp_submit_events(const int64_t* packed, int count);  // 打包事件流，位格式见 CONTRACTS.md
void mp_play(); void mp_pause(); void mp_seek_ms(int64_t ms);
void mp_set_tempo_scale(float x);
void mp_all_notes_off();                       // 【P0 新增】暂停/切歌原子静音
void mp_submit_live(const int64_t* packed, int count);  // 【P4 新增】实时事件注入（契约 A2 打包，立即执行）
void mp_cc(int ch, int ctl, int val);          // mixer/FX 实时参数（cc 编号空间含自定义扩展）
void mp_set_master_gain(float gain);           // 【P6 新增】主输出增益 0..2（PCM 链上乘算）
jint mp_read_pcm(jfloat* out, jint maxFrames); // 【P0 新增】可视化环形缓冲读取，返回帧数
jlong mp_get_position_ms();                    // 【P0 新增】已播放毫秒
jint mp_render_offline(const char* outPath, jint format);
jint mp_render_offline_isolated(const int64_t* packed, int count, const char* outPath, jint format);  // 【P6 新增】快照隔离离线渲染
void mp_shutdown();
```

**D. 打包事件格式**：每事件 = 2×int64（`absMs | type<<48 | ch<<40` + `p1<<32 | p2`），由 W-midi 生成、W-native 消费，位定义以 `docs/CONTRACTS.md` 为准。

---

## 16. 开放决策点（需项目发起人拍板）

| # | 问题 | 选项 | 建议 |
|---|---|---|---|
| DP-1 | **SFZ 支持路线** | A. 集成 sfizz（MPL-2.0，全功能但构建重、包体 +20~40MB）<br>B. 放弃原生 SFZ，提供「sfz→sf2 提示页」引导 PC 转换（Polyphone）<br>C. 完全砍掉 SFZ | **B（P3 后再评估 A）**——SFZ 与 SF2 是两套生态，首版不值得为它背构建债务 |
| DP-2 | **乐谱显示路线**（影响全局许可证） | A. 移植 MidiSheetMusic 渲染核心（成熟，但引入 GPL-2.0 代码 → 全项目必须 GPL，建议直接 GPL-3.0-or-later）<br>B. 自研简化渲染（Compose Canvas，仅单谱表、无复杂连谱号，工作量大但许可自由） | **A**——乐谱排版是深坑，MidiSheetMusic 在桌面验证过 10+ 年；GPL 对 F-Droid 项目反而是加分项 |
| DP-3 | **sfArk 解包** | sfArkLib 许可证非标准 OSI；A. 接受风险引入 B. 放弃 C. 逆向格式自研（工作量爆炸） | **B**（P6 拉伸），sfArk 存量占比很小 |
| DP-4 | **OGG 导出编码** | A. libvorbis JNI（经典 .ogg）B. libopus（更优，但容器是 .opus/.ogg 兼容性杂） | **A**，与 SF3 解码共用 libvorbis 构建产物，省一条依赖链 |
| DP-5 | **内置默认音色库** | 候选：FluidR3Mono(MIT) / TimGM6mb(许可证需核) / MuseScore_General(sf3, CC 系) | **FluidR3Mono**；打包前许可证文本入 `NOTICE` |

---

## 17. 风险清单

| 风险 | 等级 | 缓解 |
|---|---|---|
| glib Android 交叉编译踩坑 | 🔴 高 | P0 第一周完成 spike；失败退路：fluidlite（MIT、零依赖，但**不支持 SF3**，与需求冲突，故为最后手段） |
| Media3 自定义 Player 适配复杂度 | 🟡 中 | 先最小实现 `SimpleBasePlayer`（play/pause/seek/getCurrentMediaItem），Auto 节点放 P6 |
| 乐谱排版质量 | 🟡 中 | DP-2 选 A 移植成熟实现；自研则降级为「钢琴卷帘式简化谱」 |
| FluidSynth 多实例/加载大 SF 内存 | 🟡 中 | 单实例 + 换库先 unload；大库（>200MB）给出警告 |
| 16KB 对齐遗漏某个三方 .so | 🟢 低 | CI `readelf` 强制校验，失败即红 |
| HyperOS 后台限制 | 🟡 中 | 前台服务 + 用户引导加自启动白名单提示（不申请特殊厂商权限，保持 FOSS 纯净） |

---

*Plan 版本：v1.4 · 2026-11-28 · 按项目发起人反馈修订：①§14 重写为 Swarm 任务表（任务 ID / Owner 轨道 / 依赖 / 任务级 DoD，标注并行批）；②§2 模块树标注所有权轨道；③修正 P4 DoD 与 §13 测试策略的一致性（androidTest → Diagnose 项）*

*v1.3 · 2026-11-28 · ①测试策略收敛为"最小可行三件套"并列出禁止事项；②新增 §15 Swarm 多子代理协作约定（轨道分工/铁律/冻结契约）；③CI device workflow 改为手动触发；④移除文档中的角色扮演用语*

*v1.2 · 2026-11-28 · 测试全面转向模拟器（16KB 页镜像），废弃常开真机方案；16KB 对齐补充"为什么必须"说明；真机需求降至最低 1 台*

*v1.1 · 2026-11-28 · 实机人测大幅瘦身，验收判据全面机器可断言（自检诊断页 + logcat JSON + smoke.sh）*

*v1.0 · 2026-11-26 · 初始版本，由项目发起人确认*
