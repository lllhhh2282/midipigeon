// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.SmfParser
import io.geekpigeon.midiplayer.core.synth.EventPacker
import io.geekpigeon.midiplayer.core.synth.NativeEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 全工程唯一仪器冒烟用例（plan §13 / T1.3，W-int）。
 *
 * 单条用例覆盖引擎管线的最小闭环：
 * 内置 assets 音色库复制 → NativeEngine 初始化（契约 C）→ 程序化合成
 * C 大调音阶测试 SMF（复用 DiagnoseActivity 的 fixture 思路，无二进制资产）
 * → SmfParser 解析 → EventPacker 打包（契约 A2）→ mp_submit_events → mp_play
 * → 循环 mp_read_pcm 3 秒 → 断言总帧数 > 0 且 RMS > -60dB。
 *
 * 断言的是内存 PCM 缓冲而非出声，headless 模拟器可全通过（plan §13.3）。
 * 进度与结果以 [TAG] 输出到 logcat，scripts/emulator_test.sh 会抓取。
 */
class InstrumentedSmokeTest {

    @Test
    fun playbackOfSynthesizedSmfProducesAudiblePcm() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        // 1. 内置音色库复制到 files/soundfonts/（同 DiagnoseActivity builtin_sf_load）。
        val sfDir = File(context.filesDir, "soundfonts").apply { mkdirs() }
        val sf = File(sfDir, BUILTIN_SF)
        if (!sf.exists() || sf.length() == 0L) {
            context.assets.open("soundfonts/$BUILTIN_SF").use { sf.writeBytes(it.readBytes()) }
        }
        Log.i(TAG, "soundfont copied: ${sf.absolutePath} bytes=${sf.length()}")

        // 2. 引擎初始化 + 加载音色库。
        assertTrue("mp_engine_init returned false", NativeEngine.mp_engine_init())
        assertTrue("mp_load_sf failed", NativeEngine.mp_load_sf(sf.absolutePath))
        Log.i(TAG, "engine ready: fluidSynth=${NativeEngine.mp_fluid_version()}")

        // 3. 程序化合成 C 大调音阶 SMF → 解析 → 打包 → 提交 → 播放。
        val midi = SmfParser.parse(cMajorScaleSmf())
        val events = midi.tracks.flatMap { it.events }.filter { it.type != EventType.SYSEX }
        val noteOns = events.count { it.type == EventType.NOTE_ON }
        assertTrue("fixture should yield 8 NOTE_ON, got $noteOns", noteOns == 8)
        Log.i(TAG, "smf parsed: notes=$noteOns durationMs=${midi.durationMs}")
        NativeEngine.mp_submit_events(EventPacker.pack(events))
        NativeEngine.mp_play()

        // 4. 循环读 PCM 3 秒，统计总帧数与能量。
        val buf = FloatArray(2 * CHUNK_FRAMES)
        var frames = 0L
        var sumSq = 0.0
        val deadline = System.currentTimeMillis() + PLAY_MS
        try {
            while (System.currentTimeMillis() < deadline) {
                val n = NativeEngine.mp_read_pcm(buf)
                if (n > 0) {
                    frames += n
                    for (i in 0 until n * 2) sumSq += buf[i].toDouble() * buf[i].toDouble()
                }
                Thread.sleep(POLL_MS)
            }
        } finally {
            NativeEngine.mp_pause()
            NativeEngine.mp_all_notes_off()
            NativeEngine.mp_shutdown()
        }

        // 5. 断言：有帧且非静音。RMS 约定与 DiagnoseActivity 一致
        // （归一化幅值的 10*log10），-60dB 阈值两边同判。
        assertTrue("no PCM frames read in ${PLAY_MS}ms", frames > 0)
        val rmsDb = 10.0 * log10(sqrt(sumSq / (frames * 2)) + 1e-12)
        Log.i(TAG, "pcm frames=$frames rmsDb=${"%.1f".format(rmsDb)}")
        assertTrue("rms=${"%.1f".format(rmsDb)}dB below $RMS_THRESHOLD_DB dB", rmsDb > RMS_THRESHOLD_DB)
    }

    /** 程序化合成 SMF（format 0，480 tpq）：轨名、速度 120bpm、4/4、program 0，
     *  C4..C5 八个四分音符（NOTE_OFF 全部走 running status + velocity 0，
     *  复用 DiagnoseActivity fixture 的构造思路）。总时长 ≈ 4s。 */
    private fun cMajorScaleSmf(): ByteArray {
        val track = ByteArrayOutputStream().apply {
            write(0x00); write(0xFF); write(0x03); write(0x05)
            write("Smoke".toByteArray(Charsets.US_ASCII))
            write(0x00); write(0xFF); write(0x51); write(0x03); write(0x07); write(0xA1); write(0x20)
            write(0x00); write(0xFF); write(0x58); write(0x04); write(0x04); write(0x02)
            write(0x18); write(0x08)
            write(0x00); write(0xC0); write(0x00)
            write(0x00); write(0x90); write(SCALE[0]); write(0x64)
            for ((i, note) in SCALE.withIndex()) {
                writeVlq(QUARTER_TICKS)
                write(note); write(0x00) // running status (0x90), vel 0 -> NOTE_OFF
                if (i < SCALE.lastIndex) {
                    write(0x00); write(SCALE[i + 1]); write(0x64) // running status -> NOTE_ON
                }
            }
            write(0x00); write(0xFF); write(0x2F); write(0x00)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("MThd".toByteArray(Charsets.US_ASCII))
            write(u32(6)); write(u16(0)); write(u16(1)); write(u16(QUARTER_TICKS))
            write("MTrk".toByteArray(Charsets.US_ASCII))
            write(u32(track.size)); write(track)
        }.toByteArray()
    }

    private fun ByteArrayOutputStream.writeVlq(value: Int) {
        var v = value
        val groups = mutableListOf<Int>()
        do {
            groups.add(v and 0x7F)
            v = v shr 7
        } while (v > 0)
        groups.asReversed().forEachIndexed { i, g ->
            write(if (i < groups.lastIndex) g or 0x80 else g)
        }
    }

    private fun u16(v: Int): ByteArray = byteArrayOf((v shr 8).toByte(), v.toByte())

    private fun u32(v: Int): ByteArray =
        byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    private companion object {
        const val TAG = "MidiPigeonSmoke"
        const val BUILTIN_SF = "FluidR3Mono_GM.sf3"
        const val QUARTER_TICKS = 480
        val SCALE = intArrayOf(60, 62, 64, 65, 67, 69, 71, 72)
        const val PLAY_MS = 3000L
        const val POLL_MS = 10L
        const val CHUNK_FRAMES = 2048
        const val RMS_THRESHOLD_DB = -60.0
    }
}
