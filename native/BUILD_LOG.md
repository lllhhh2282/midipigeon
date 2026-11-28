# T0.2 native 构建台账（W-native）

> 每次推进后追加本文件。中断恢复时先读本文件 + `build/<abi>.log` 尾部。

## DoD
- `native/dist/{arm64-v8a,armeabi-v7a,x86_64}/libmidipigeon.so` 存在
- 全部 .so 16KB LOAD 对齐校验 PASS（`readelf -lW | grep LOAD | awk '{print $NF}'` == 0x4000）
- 产物已拷入 `app/src/main/jniLibs/<abi>/`
- `./gradlew :app:assembleDebug` 回归通过

## 交付文件
- `native/build_all.sh` — 主编排（含 setup_tools 自愈）
- `native/check_align.sh` — 16KB LOAD 对齐校验（契约 E / plan §3.2）
- `native/meson_android.cross.in` — meson 交叉模板（target 必须带 API 级，如 aarch64-linux-android28）
- `native/stub-libintl/` — glib `dependency('intl')` 的 proxy-libintl 等价物
- `native/midipigeon_bridge/` — 契约 C JNI 全量实现（engine.h/cpp + jni_bridge.cpp + CMakeLists.txt + include/midipigeon_jni.h）
- `app/src/main/jniLibs/<abi>/` — 最终产物

## 环境事实（踩坑记录，勿重蹈）
- 无 GNU make → `native/tools/msys-make/` 为自抽取的迷你 cygwin root（MSYS2 make 包 + coreutils + env/bash + msys DLL + etc/fstab）。MinGW make 无法 stat `/d/...`；MSYS make 的 `/bin`=`/usr/bin`（sh.exe 须放 usr/bin）。
- cygwin sh 只认 POSIX `/c/...` 风格 PATH；cmake/meson 由 Git Bash 自动转换环境。
- meson 在 Windows 宿主 + posix host_machine 下 `--prefix` 校验必败 → glib 不用 `meson install`，改 `meson compile` 后手动收集 so/头文件并自写 glib 家族 .pc（见 install_glib_manual）。
- NDK clang `--target` 必须含 API 级，否则找不到 per-API crtbegin（如 aarch64-linux-android28）。
- glib gio CLI 工具 `-Werror=format-security` 会挂 → cross 文件 c_args 加 `-Wno-error=format-nonliteral -Wno-error=format-security`。
- autotools：`make install` 不隐含 `all`；libffi/libiconv 的 man 安装在本工具链下会炸 → `make -k install || true` + 断言关键产物。
- 版本：libffi 3.4.6 / pcre2 10.44 / libiconv 1.17 / glib 2.80.5 / ogg 1.3.5 / vorbis 1.3.7 / sndfile 1.2.2 / fluidsynth 2.4.3 / oboe 1.11.2。

## 进度
- [done] 环境探测、8 个 tarball 下载并解压到 native/src/（libiconv 已加入）
- [done] build_all.sh / check_align.sh / cross 模板 / stub-libintl / bridge 源码 全部写完
- [done] v7 修复：--target 带 API 级；v8 修复：格式诊断豁免 + c_args 迁至 [built-in options]
- [进行中] v8 全量构建在 glib 阶段被会话超时打断（静态依赖 libffi/libiconv/stub-intl/pcre2 三 ABI 已 OK）
- [待做] glib 编译完 → ogg/vorbis/sndfile/fluidsynth/oboe/bridge → collect → jniLibs → 对齐校验 → assembleDebug

## 下一步
1. 看 `build/<abi>/glib-compile.log` 尾部确认 glib 是否已编过；
2. 重跑 `./native/build_all.sh`（后台），轮询 `build/*.log`；
3. 完成后跑对齐校验 + assembleDebug 回归。

## 进展追加（v17-v24）
- v17-v19: sndfile 完成 vorbis-only 补丁（SndFileChecks 门控 + FLAC/Opus 链接 TARGET_EXISTS + ogg_opus.c/flac.c 守卫收紧）
- v21-v23: gentables 宿主编译（FLUID_HOST_COMPILER=ucrt64 gcc + 该步骤内 ucrt64 前置 PATH + Windows TEMP；NDK 的 libwinpthread 与 ucrt64 冲突）
- v24: glib 头文件布局改为规范结构（include/glib-2.0/{glib,gobject,gio}/*.h + 顶层 glib.h/glib-object.h/gio.h/gmodule.h + lib/glib-2.0/include/glibconfig.h）

## 完成（v37 全绿）
- [done] 3 ABI × 12 .so 全部产出（glib/gobject/gmodule/gthread/gio/fluidsynth/sndfile/ogg/vorbis/vorbisenc/vorbisfile/midipigeon）
- [done] 16KB 对齐：check_align.sh 72/72 PASS；scripts/check-16k.py 72/72 PASS（246 LOAD 段）
- [done] libmidipigeon.so 契约 C 符号全部导出（mp_* + JNI_OnLoad + Java_NativeEngine_*）
- [done] SONAME/DT_NEEDED 一致；libsndfile 链 vorbis（SF3 可用）
- [done] app-debug.apk 打入全部 36 个 .so；:app:assembleDebug BUILD SUCCESSFUL
- 调试开关：MP_DEBUG_ENV=1 可在 fluidsynth 步骤前转储环境

## 进展追加（P4 · T4.1 mp_submit_live）
- [done] bridge 新增契约 C `mp_submit_live`：engine.h/cpp `Engine::submitLive`（持 `m_` 锁按提交序立即 `dispatchEvent`，absMs 忽略、SYSEX 走 default 丢弃）；jni_bridge.cpp C 符号 + JNI `Java_NativeEngine_mp_1submit_1live`（`([J)V`）+ RegisterNatives 注册；include/midipigeon_jni.h 补声明
- [done] `SKIP_LIBS=1 ./native/build_all.sh` 重建 3 ABI（仅 bridge 重编 + collect + jniLibs + check_align）
- [done] check_align.sh 72/72 PASS；`scripts/check-16k.py` 72 libraries / 246 LOAD segments PASS（exit=0）
- [done] llvm-readelf 确认 `mp_submit_live` 与 `Java_NativeEngine_mp_1submit_1live` 导出（arm64-v8a）
