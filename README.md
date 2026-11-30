# MIDIPigeon

[![build](https://github.com/lllhhh2282/midipigeon/actions/workflows/build.yml/badge.svg)](https://github.com/lllhhh2282/midipigeon/actions/workflows/build.yml)
[![native-check](https://github.com/lllhhh2282/midipigeon/actions/workflows/native-check.yml/badge.svg)](https://github.com/lllhhh2282/midipigeon/actions/workflows/native-check.yml)

现代开源 Android MIDI 文件播放器 — Material Design 3、FluidSynth 合成、可换音色库（SF2/SF3）。

- 仓库：https://github.com/lllhhh2282/midipigeon
- 包名：`io.geekpigeon.midiplayer`
- minSdk 28 / targetSdk 37，16KB 页设备原生兼容（NDK r27+ 对齐）
- 许可证：GPL-3.0-or-later（见 LICENSE；捆绑资源声明见 NOTICE）
- 正式版 tag（如 `v1.0.0`）由 CI 构建签名 APK（Actions → release 工件）

## 构建

```bash
./gradlew assembleDebug          # APK（需要 native 产物时先跑 native/build_all.sh）
native/build_all.sh              # 交叉编译 libmidipigeon.so（16KB 页对齐）
scripts/smoke.sh                 # 设备安装 + 诊断页零点击自检
```

## 工程结构

- `app/` 壳：导航、权限、入口（orchestrator 直管）
- `core/midi/` SMF 解析器 + TempoMap（纯 Kotlin JVM）
- `core/synth/` 引擎桥（JNI 边界契约见 `docs/CONTRACTS.md`）
- `core/playback/` 播放服务 / `core/data/` 曲库 / `core/midiio/` MIDI IO
- `native/` FluidSynth/glib/libsndfile/ogg/vorbis/Oboe 交叉编译
- `docs/CONTRACTS.md` 冻结契约（多轨并行开发的协作锚点）

实施计划与任务分解见 `MIDIPigeon_plan.md`。
