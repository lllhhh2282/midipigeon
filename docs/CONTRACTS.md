# MIDIPigeon 冻结契约（Frozen Contracts）

> 本文档是 §15.3 冻结契约的**定稿实现细节**。所有轨道据此并行开发。
> 修改本文档任何已冻结条目，必须先修订 plan §15.3 并通知全部依赖轨道（plan §15.2-2）。
>
> 本文档中的「新增」段为 orchestrator 在 P0 基线建立时对 §15.3 的**正式补充**，
> 已与 plan §15.3 同步修订，视为同等冻结。

包名根：`io.geekpigeon.midiplayer`

---

## 契约 A — 数据模型（`:core:midi`，纯 Kotlin JVM，无 Android 依赖）

```kotlin
package io.geekpigeon.midiplayer.core.midi

enum class EventType {
    NOTE_OFF,        // p1=note(0..127)        p2=velocity(0..127)
    NOTE_ON,         // p1=note                p2=velocity（velocity=0 视为 NOTE_OFF，解析层已归一）
    POLY_AFTERTOUCH, // p1=note                p2=pressure
    CC,              // p1=controller(0..127)  p2=value(0..127)
    PROGRAM_CHANGE,  // p1=program(0..127)     p2=unused(=0)
    CHANNEL_AFTERTOUCH, // p1=pressure         p2=unused(=0)
    PITCH_BEND,      // p1=lsb p2=msb → value = (msb<<7)|lsb (0..16383, 8192=center)
    SYSEX,           // v1 引擎不消费；p1/p2 保留为 0，数据仅存于解析产物（见下）
}

data class MidiEvent(
    val absMs: Long,          // 绝对时间（毫秒，按原速 TempoMap 换算）
    val type: EventType,
    val channel: Int,         // 0..15（SYSEX/META 无关通道时 = 0）
    val p1: Int = 0,
    val p2: Int = 0,
)

data class MidiTrack(
    val index: Int,
    val name: String?,
    val events: List<MidiEvent>,   // 已按 absMs 稳定排序
    val channelMask: Int,          // 使用到的通道位掩码（bit0..bit15）
)

data class MidiMeta(
    val title: String? = null,
    val copyright: String? = null,
    val trackNames: List<String?> = emptyList(),
    val lyrics: List<String> = emptyList(),   // 按出现顺序的完整歌词行
    val markers: List<String> = emptyList(),
    val timeSignature: Pair<Int,Int>? = null, // (分子, 分母)
    val keySignature: Pair<Int,Boolean>? = null, // (升/降号数, 大调=true)
    val programs: Map<Int, Int> = emptyMap(),    // channel → program（首个 PROGRAM_CHANGE）
)

data class MidiFile(
    val timeDiv: Int,              // SMPTE 负值编码亦支持；对外暴露 tick/帧信息由 timeDiv 原始值承载
    val durationMs: Long,
    val tracks: List<MidiTrack>,
    val meta: MidiMeta,
)

class TempoMap(
    val timeDiv: Int,
    tempoEvents: List<Pair<Long, Int>>,  // (absTick, microsecondsPerQuarter)
) {
    fun tickToMs(tick: Long): Double
    fun msToTick(ms: Long): Long
    fun durationMs(lastTick: Long): Long
    fun scaled(scale: Float): TempoMap     // 变速：只缩 tempo 比例，天然不变调
}
```

补充（冻结）：
- **SysEx**：解析层保留原始字节于 `MidiFile` 之外的 `SysexBlock(absMs, data: ByteArray)` 列表（由 `SmfParser.parseWithSysex()` 返回或挂到 track 事件流之外）。**v1 提交给引擎的事件流不含 SYSEX**；`MidiEvent(SYSEX)` 仅作为解析产物的占位，打包层丢弃。
- **打击乐豁免**：移调变换层（`:core:midi` 的 `EventTransform.transpose`）对 `channel==9` 默认豁免，参数可覆盖（设置项「移调作用打击乐」默认 false）。
- **变速变换**：`EventTransform.scaleTempo(events, tempoMap, scale)` 返回按 `tempoMap.scaled(scale)` 重算 absMs 的事件列表。

## 契约 A2 — 引擎输入打包格式（契约 D，W-midi 生成 / W-native 消费）

每个引擎事件 = **2 × int64**（JNI 以 `long[]` 传输，小端语义，纯位打包）：

```
word0 = absMs( bits 0..47 ) | type( bits 48..55 ) << 48 | channel( bits 56..63 ) << 56
word1 = p1( bits 32..63 ) << 32 | p2( bits 0..31 )
```

- `absMs`：0..2^48-1（约 8.9 亿毫秒 ≈ 10 天，远超实际曲目）。
- `type`：`EventType.ordinal()`（0..7）。
- `channel`：0..15。
- `p1/p2`：各自以无符号 32 位承载，MIDI 数据均 ≤0x7F。
- `long[]` 长度 = 事件数 × 2。Kotlin 侧由 `:core:synth` 的打包器生成，**打包器属 W-playback 的 `:core:synth` 职责**（`:core:midi` 只产出 `MidiEvent`）。
- 事件必须按 `absMs` 非降序提交。

## 契约 B — 引擎桥 Kotlin API（`:core:synth` 暴露；W-playback 实现，W-ui 消费）

```kotlin
package io.geekpigeon.midiplayer.core.synth

enum class RenderFormat { WAV, OGG }

data class PcmBlock(
    val samples: FloatArray,   // 交错立体声（2×frames）
    val frames: Int,
    val startFrame: Long,      // 自播放起算的绝对帧号（可视化横轴时钟）
    val sampleRate: Int,
)

interface SynthEngine {
    fun loadSoundfont(path: String): Result<Unit>
    fun unloadSoundfont()
    fun prepare(events: List<MidiEvent>)       // 扁平事件序列（移调/变速已变换、SYSEX 已剔除）
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun setTempoScale(x: Float)
    fun setTranspose(semitones: Int)           // 打击乐豁免在事件变换层做
    fun setTransposePolicy(applyToDrums: Boolean)  // 【P6 新增】设置项「移调作用打击乐」，默认 false
    /**
     * 【P4 新增】实时注入单个通道事件（MIDI IO 输入轨），不经 sequencer 定时，
     * 立即交给合成器发声/生效。仅供外部设备/虚拟口输入；SYSEX 忽略。
     */
    fun sendLiveEvent(event: MidiEvent)
    fun setChannel(ch: Int, mute: Boolean, solo: Boolean, volume: Int, pan: Int, programOverride: Int?)
    fun setReverb(room: Float, damp: Float, level: Float)
    fun setChorus(voices: Int, level: Float)
    fun setEq(bands: FloatArray)               // 10 段增益，dB 值（-12..+12）
    fun setMasterVolume(volume: Float)       // 【P6 新增】主音量 0..2（1=原始电平）
    fun renderOffline(outPath: String, format: RenderFormat): Result<Unit>
    /** 【P6 新增】快照隔离渲染：渲染给定事件流，调用前后活跃事件流/位置/通道状态一致（导出不打断播放）。 */
    fun renderOfflineIsolated(events: List<MidiEvent>, outPath: String, format: RenderFormat): Result<Unit>
    val positionMs: StateFlow<Long>
    val pcmFeed: Flow<PcmBlock>
}
```

实现事实（冻结）：
- 单例引擎（`@Singleton` Hilt 提供）；换音色库先 `unloadSoundfont()` 再 `loadSoundfont()`。
- `positionMs` 由 native 已播放帧数换算，Kotlin 侧轮询 `mp_get_position_ms()`（≥10Hz）后 `MutableStateFlow` 发布。
- `pcmFeed` 通过 `mp_read_pcm` 轮询（UI 60fps）从 native 环形缓冲取块。
- 渲染/播放同一事件源；离线渲染走同一 sequencer 的快进模式（plan §3.3）。

## 契约 C — JNI 边界（`libmidipigeon.so`，W-native 实现）

```c
jboolean mp_engine_init();                       // synth + oboe 初始化（可重复调用，幂等）
jstring  mp_fluid_version();                     // 【新增】FluidSynth 版本字符串
jboolean mp_load_sf(const char* path);
void     mp_submit_events(const int64_t* packed, int count);  // 契约 A2 格式
void     mp_play();
void     mp_pause();
void     mp_seek_ms(int64_t ms);
void     mp_set_tempo_scale(float x);
void     mp_all_notes_off();                     // 【新增】暂停/切歌时原子静音
void     mp_submit_live(const int64_t* packed, int count);  // 【P4 新增】实时事件注入（契约 A2 打包，立即执行）
void     mp_cc(int ch, int ctl, int val);        // mixer/FX 实时参数（扩展编号空间见下表）
jint     mp_read_pcm(jfloat* out, jint maxFrames);           // 【新增】可视化环形缓冲读取，返回帧数
jlong    mp_get_position_ms();                   // 【新增】已播放毫秒
jint     mp_render_offline(const char* outPath, jint format); // 0=OK；format: 0=WAV 1=OGG
jint     mp_render_offline_isolated(const int64_t* packed, int count, const char* outPath, jint format); // 【P6 新增】快照隔离离线渲染（渲染给定事件流，活跃状态快照/恢复）
void     mp_shutdown();
```

`mp_cc` 扩展控制号空间（冻结；标准 GM CC 7/10 等继续走原编号）：

| ctl | 含义 | val 编码 |
|---|---|---|
| 0x70 | MUTE | 0/1 |
| 0x71 | PROGRAM_OVERRIDE | 0..127 生效；255 取消覆盖 |
| 0x72 | REVERB_ROOM | 0..127 ↔ 0.0..1.0 |
| 0x73 | REVERB_DAMP | 0..127 ↔ 0.0..1.0 |
| 0x74 | REVERB_LEVEL | 0..127 ↔ 0.0..1.0 |
| 0x75 | CHORUS_VOICES | 0..127（引擎裁剪到合法范围） |
| 0x76 | CHORUS_LEVEL | 0..127 ↔ 0.0..1.0 |
| 0x80+band | EQ 增益 | band 0..9；val 0..127 ↔ -12..+12 dB |

SOLO 逻辑不求值于 native：Kotlin 侧求值 effective mute 后仅下发 MUTE（plan §5）。

### 契约 C 实现约定（T0.2 落地后补记，冻结）

- Kotlin 侧声明：`io.geekpigeon.midiplayer.core.synth.NativeEngine`（object，`System.loadLibrary("midipigeon")`），
  static external 方法名与 mp_* 一一对应；`JNI_OnLoad` 通过 `RegisterNatives` 绑定到该类，
  该类必须在加载时存在（缺失不报错、仅告警，故声明文件先行落地）。
- C 边界中 `mp_fluid_version` 返回 `const char*`（`mp_fluid_version_cstr`，静态存储）；
  JNI 侧正常返回 jstring。Kotlin 只经 `NativeEngine.mp_fluid_version()` 访问。
- `mp_submit_events` JNI 签名为 `([J)V`：事件数 = 数组长度 / 2，按契约 A2 位打包。
- `mp_read_pcm` JNI 签名为 `([F)I`：数组容量 = 2 × maxFrames（交错立体声），返回实际帧数。

## 契约 E — 原生构建产物（W-native → 全轨）

- 产物：`native/dist/<abi>/libmidipigeon.so` → 复制进 `app/src/main/jniLibs/<abi>/`
- ABI：arm64-v8a / armeabi-v7a / x86_64
- 16KB 对齐：`readelf -lW libmidipigeon.so | grep LOAD` 每行对齐值 == `0x4000`
- NDK r27+，`-DANDROID_PLATFORM=android-28`，`-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`

---

*契约版本：v1.0 · 2026-11-28 · orchestrator 定稿（含 §15.3 新增四函数：mp_fluid_version / mp_all_notes_off / mp_read_pcm / mp_get_position_ms）*
