// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.midi.MidiManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.geekpigeon.midiplayer.core.midi.EventTransform
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.midi.SmfParser
import io.geekpigeon.midiplayer.core.midi.TempoMap
import io.geekpigeon.midiplayer.core.playback.MediaSessionSelfCheck
import io.geekpigeon.midiplayer.core.playback.PlaybackController
import io.geekpigeon.midiplayer.core.synth.NativeEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.zip.ZipFile
import kotlin.math.log10
import kotlin.math.sqrt

/** T1.6：DiagnoseActivity 非 @AndroidEntryPoint，经 EntryPoint 取 PlaybackController。 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DiagnosePlaybackEntryPoint {
    fun playbackController(): PlaybackController
}

/**
 * Device-side self-diagnose page (plan §13.1) — the only runtime-verification
 * vehicle of the project. Debug builds only (declared in src/debug manifest).
 *
 * Every check prints one single-line JSON to logcat (tag [TAG]):
 * `{"id":"engine_sf2_load","result":"PASS","detail":"rmsDb=-14.2"}`, followed
 * by a final `{"summary":"11/11 PASS"}`. Triggered by activity start or by
 * the broadcast action [ACTION_RUN_ALL] — zero clicks required.
 */
class DiagnoseActivity : ComponentActivity() {

    private data class CheckSpec(
        val id: String,
        val skipReason: String? = null,
        val body: () -> String,
    )

    private data class CheckOutcome(val id: String, val result: String, val detail: String)

    private val executor = Executors.newSingleThreadExecutor()
    private val specs: List<CheckSpec> = buildChecks()
    private val results = mutableStateListOf<CheckOutcome>().apply {
        addAll(specs.map { CheckOutcome(it.id, "PENDING", "") })
    }
    private var summary by mutableStateOf("")

    @Volatile
    private var running = false

    private val runAllReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_RUN_ALL) runAll()
        }
    }

    @Suppress("UnspecifiedRegisterReceiverFlag") // API<33 branch has no flag overload
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DiagnoseScreen() }
        val filter = IntentFilter(ACTION_RUN_ALL)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(runAllReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(runAllReceiver, filter)
        }
        runAll()
    }

    override fun onDestroy() {
        unregisterReceiver(runAllReceiver)
        executor.shutdown()
        super.onDestroy()
    }

    private fun runAll() {
        if (running) return
        running = true
        executor.execute {
            var pass = 0
            var fail = 0
            var skip = 0
            specs.forEachIndexed { index, spec ->
                val (result, detail) = when {
                    spec.skipReason != null -> "SKIP" to spec.skipReason
                    else -> runCatching { spec.body() }.fold(
                        onSuccess = { "PASS" to it },
                        onFailure = { "FAIL" to (it.message ?: it.javaClass.simpleName) },
                    )
                }
                results[index] = CheckOutcome(spec.id, result, detail)
                when (result) {
                    "PASS" -> pass++
                    "FAIL" -> fail++
                    else -> skip++
                }
                Log.i(TAG, "{\"id\":\"${spec.id}\",\"result\":\"$result\",\"detail\":\"${jsonEsc(detail)}\"}")
            }
            val total = pass + fail
            val text = if (skip > 0) "$pass/$total PASS, $skip SKIP" else "$pass/$total PASS"
            summary = text
            Log.i(TAG, "{\"summary\":\"$text\"}")
            running = false
        }
    }

    // ----- checks (plan §13.1 list; additions follow milestone progress) -----

    private fun buildChecks(): List<CheckSpec> = listOf(
        CheckSpec("native_load", body = {
            if (!NativeEngine.mp_engine_init()) error("mp_engine_init returned false")
            "init=ok"
        }),
        CheckSpec("elf_align_16k", body = ::checkElfAlign),
        CheckSpec("fluid_version", body = {
            NativeEngine.mp_fluid_version()
        }),
        CheckSpec("builtin_sf_load", body = {
            val target = File(filesDir, "soundfonts/$BUILTIN_SF")
            target.parentFile?.mkdirs()
            if (!target.exists() || target.length() == 0L) {
                assets.open("soundfonts/$BUILTIN_SF").use { target.writeBytes(it.readBytes()) }
            }
            if (!NativeEngine.mp_load_sf(target.absolutePath)) error("mp_load_sf failed")
            "file=${target.name} sizeBytes=${target.length()}"
        }),
        CheckSpec("smf_parse", body = {
            val f = SmfParser.parse(smfTestBytes())
            check(f.tracks.size == 1) { "tracks=${f.tracks.size}" }
            check(f.meta.title == "DiagTest") { "title=${f.meta.title}" }
            check(f.meta.timeSignature == 4 to 4) { "ts=${f.meta.timeSignature}" }
            val on = f.tracks[0].events.count { it.type == EventType.NOTE_ON }
            val off = f.tracks[0].events.count { it.type == EventType.NOTE_OFF }
            check(on == 2 && off == 2) { "on=$on off=$off" }
            check(f.durationMs in 300..600) { "durMs=${f.durationMs}" }
            "tracks=1 notes=$on durMs=${f.durationMs} ts=4/4 runningStatus=ok"
        }),
        CheckSpec("transform_transpose", body = {
            val base = listOf(
                MidiEvent(1000, EventType.NOTE_ON, 0, 60, 100),
                MidiEvent(1000, EventType.NOTE_ON, 9, 60, 100),
            )
            val tr = EventTransform.transpose(base, 2)
            check(tr[0].p1 == 62) { "melody ch not transposed: ${tr[0]}" }
            check(tr[1].p1 == 60) { "drum ch not exempt: ${tr[1]}" }
            val tempoMap = TempoMap(480, listOf(0L to 500000))
            val scaled = EventTransform.scaleTempo(
                listOf(MidiEvent(1000, EventType.NOTE_ON, 0, 60, 100)), tempoMap, 2f,
            )
            check(scaled[0].absMs == 500L) { "scaleTempo: ${scaled[0].absMs}" }
            "transpose+2=ok drumExempt=ok tempoScaleX2(faster)=ok"
        }),
        CheckSpec("engine_render_rms", body = {
            NativeEngine.mp_submit_events(pack(renderSongEvents()))
            val out = File(filesDir, "diag_render_a.wav")
            if (NativeEngine.mp_render_offline(out.absolutePath, FORMAT_WAV) != 0) {
                error("mp_render_offline rc!=0")
            }
            val rms = wavRmsDb(out)
            check(rms > RMS_THRESHOLD_DB) { "rms=${"%.1f".format(rms)}dB below $RMS_THRESHOLD_DB" }
            "rmsDb=${"%.1f".format(rms)} sizeBytes=${out.length()}"
        }),
        CheckSpec("channel_mute_render", body = {
            val muted = File(filesDir, "diag_render_muted.wav")
            NativeEngine.mp_cc(0, CTL_MUTE, 1)
            val rc = NativeEngine.mp_render_offline(muted.absolutePath, FORMAT_WAV)
            NativeEngine.mp_cc(0, CTL_MUTE, 0)
            if (rc != 0) error("muted render rc=$rc")
            val rms = wavRmsDb(muted)
            check(rms < MUTE_FLOOR_DB) { "muted rms=${"%.1f".format(rms)}dB above $MUTE_FLOOR_DB" }
            "mutedRmsDb=${"%.1f".format(rms)}"
        }),
        CheckSpec("export_roundtrip", body = {
            val a = File(filesDir, "diag_render_a.wav")
            val c = File(filesDir, "diag_render_c.wav")
            // Restart from a pristine engine (fresh reverb/EQ state) so the
            // second render is bit-identical to the first; a live synth keeps
            // decaying-FX state that would legitimately differ at the edges.
            NativeEngine.mp_shutdown()
            if (!NativeEngine.mp_engine_init()) error("re-init failed")
            val sf = File(filesDir, "soundfonts/$BUILTIN_SF")
            if (!NativeEngine.mp_load_sf(sf.absolutePath)) error("reload sf failed")
            NativeEngine.mp_submit_events(pack(renderSongEvents()))
            if (NativeEngine.mp_render_offline(c.absolutePath, FORMAT_WAV) != 0) error("render rc!=0")
            val ha = sha256(a)
            val hc = sha256(c)
            check(ha == hc) { "sha mismatch ${ha.take(8)} != ${hc.take(8)}" }
            "sha256=${ha.take(12)} bytes=${c.length()}"
        }),
        CheckSpec("saf_perms", body = {
            "persistedUriPermissions=${contentResolver.persistedUriPermissions.size}"
        }),
        CheckSpec("midi_devices", body = {
            val mm = getSystemService(Context.MIDI_SERVICE) as MidiManager
            "devices=${mm.devices.size}"
        }),
        CheckSpec("media_key_callback", body = {
            val mid = File(cacheDir, "diag_media_key.mid")
            mid.writeBytes(smfTestBytes())
            val controller = EntryPointAccessors.fromApplication(
                applicationContext,
                DiagnosePlaybackEntryPoint::class.java,
            ).playbackController()
            MediaSessionSelfCheck.run(
                applicationContext,
                controller,
                Uri.fromFile(mid).toString(),
            )
        }),
    )

    /** 16KB LOAD-alignment echo (plan §13.1): parse the ELF header of the
     *  bundled libmidipigeon.so straight from the APK, no readelf on device. */
    private fun checkElfAlign(): String {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: error("no supported ABI")
        val entryName = "lib/$abi/$NATIVE_LIB"
        val head = ZipFile(applicationInfo.sourceDir).use { zip ->
            val e = zip.getEntry(entryName) ?: error("missing $entryName in APK")
            zip.getInputStream(e).use { input ->
                // readNBytes is API 33+; probe with a plain bounded read instead.
                val buf = ByteArray(ELF_PROBE_BYTES)
                var off = 0
                while (off < buf.size) {
                    val n = input.read(buf, off, buf.size - off)
                    if (n < 0) break
                    off += n
                }
                if (off < buf.size) buf.copyOf(off) else buf
            }
        }
        if (head.size < 64 || head[0].toInt() != 0x7F || head[1].toInt() != 'E'.code ||
            head[2].toInt() != 'L'.code || head[3].toInt() != 'F'.code
        ) {
            error("not an ELF file")
        }
        val (phOff, phEntSize, phNum, alignOff, alignBytes) = when (head[4].toInt()) {
            2 -> listOf(le64(head, 0x20).toInt(), le16(head, 0x36), le16(head, 0x38), 48, 8)
            1 -> listOf(le32(head, 0x1C).toInt(), le16(head, 0x2A), le16(head, 0x2C), 28, 4)
            else -> error("bad ELF class ${head[4]}")
        }
        if (phNum == 0xFFFF) error("PN_XNUM not supported in probe")
        val aligns = mutableListOf<Long>()
        for (i in 0 until phNum) {
            val off = phOff + i * phEntSize
            if (off + alignOff + alignBytes > head.size) error("phdr $i beyond probe window")
            if (le32(head, off) != PT_LOAD) continue
            aligns += if (alignBytes == 8) le64(head, off + alignOff) else le32(head, off + alignOff).toLong()
        }
        if (aligns.isEmpty()) error("no PT_LOAD segments")
        val hex = aligns.joinToString(",") { "0x" + it.toString(16) }
        if (aligns.any { it < PAGE_16K }) error("LOAD align below 0x4000: $hex")
        return "abi=$abi loadAlign=$hex"
    }

    // ----- helpers -----

    /** Contract A2 packing: 2 x int64 per event (see docs/CONTRACTS.md). */
    private fun pack(events: List<MidiEvent>): LongArray {
        val a = LongArray(events.size * 2)
        events.forEachIndexed { i, e ->
            a[2 * i] = (e.absMs and ABSMS_MASK) or
                (e.type.ordinal.toLong() shl 48) or
                (e.channel.toLong() shl 56)
            a[2 * i + 1] = (e.p1.toLong() shl 32) or (e.p2.toLong() and UINT32_MASK)
        }
        return a
    }

    /** A tiny C-major arpeggio (~3.6s) exercising program change + notes. */
    private fun renderSongEvents(): List<MidiEvent> = listOf(
        MidiEvent(0, EventType.PROGRAM_CHANGE, 0, 0, 0),
        MidiEvent(0, EventType.NOTE_ON, 0, 60, 110),
        MidiEvent(900, EventType.NOTE_OFF, 0, 60, 0),
        MidiEvent(900, EventType.NOTE_ON, 0, 64, 110),
        MidiEvent(1800, EventType.NOTE_OFF, 0, 64, 0),
        MidiEvent(1800, EventType.NOTE_ON, 0, 67, 110),
        MidiEvent(2700, EventType.NOTE_OFF, 0, 67, 0),
        MidiEvent(2700, EventType.NOTE_ON, 0, 72, 110),
        MidiEvent(3600, EventType.NOTE_OFF, 0, 72, 0),
    )

    /** In-memory SMF (format 1, one track, 480 tpq): track name, tempo,
     *  time signature, program change, two notes (one NOTE_OFF via running
     *  status with velocity 0) — no binary test assets needed. */
    private fun smfTestBytes(): ByteArray {
        val track = ByteArrayOutputStream().apply {
            write(0x00); write(0xFF); write(0x03); write(0x08)
            write("DiagTest".toByteArray(Charsets.US_ASCII))
            write(0x00); write(0xFF); write(0x51); write(0x03); write(0x07); write(0xA1); write(0x20)
            write(0x00); write(0xFF); write(0x58); write(0x04); write(0x04); write(0x02)
            write(0x18); write(0x08)
            write(0x00); write(0xC0); write(0x00)
            write(0x00); write(0x90); write(0x3C); write(0x64)
            writeVlq(192); write(0x80); write(0x3C); write(0x40)
            writeVlq(0); write(0x90); write(0x3E); write(0x64)
            writeVlq(192); write(0x3E); write(0x00) // running status, vel 0 -> NOTE_OFF
            writeVlq(0); write(0xFF); write(0x2F); write(0x00)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("MThd".toByteArray(Charsets.US_ASCII))
            write(u32(6)); write(u16(1)); write(u16(1)); write(u16(480))
            write("MTrk".toByteArray(Charsets.US_ASCII))
            write(u32(track.size)); write(track)
        }.toByteArray()
    }

    /** RMS (dBFS) of the 16-bit PCM payload of a RIFF/WAVE file. */
    private fun wavRmsDb(file: File): Double {
        val b = file.readBytes()
        var pos = 12
        var dataOff = -1
        var dataLen = 0
        while (pos + 8 <= b.size) {
            val id = String(b, pos, 4, Charsets.US_ASCII)
            val sz = le32(b, pos + 4).toInt()
            if (id == "data") {
                dataOff = pos + 8
                dataLen = sz
                break
            }
            pos += 8 + sz + (sz and 1)
        }
        check(dataOff >= 0) { "no data chunk" }
        val end = minOf(dataOff + dataLen, b.size)
        var sum = 0.0
        var n = 0L
        var i = dataOff
        while (i + 1 < end) {
            val s = (b[i].toInt() and 0xFF) or (b[i + 1].toInt() shl 8)
            val v = if (s >= 0x8000) s - 0x10000 else s
            sum += v.toDouble() * v
            n++
            i += 2
        }
        check(n > 0) { "empty PCM payload" }
        val rms = sqrt(sum / n) / 32768.0
        return 10.0 * log10(rms)
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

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

    private fun jsonEsc(s: String): String = buildString {
        s.forEach { c ->
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n', '\r' -> append(' ')
                else -> if (c < ' ') append(' ') else append(c)
            }
        }
    }

    private fun u16(v: Int): ByteArray = byteArrayOf((v shr 8).toByte(), v.toByte())

    private fun u32(v: Int): ByteArray =
        byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    private fun le16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or (b[off + 1].toInt() shl 8)

    private fun le32(b: ByteArray, off: Int): Long =
        (b[off].toInt() and 0xFF).toLong() or
            ((b[off + 1].toInt() and 0xFF).toLong() shl 8) or
            ((b[off + 2].toInt() and 0xFF).toLong() shl 16) or
            ((b[off + 3].toInt() and 0xFF).toLong() shl 24)

    private fun le64(b: ByteArray, off: Int): Long =
        le32(b, off) or (le32(b, off + 4) shl 32)

    // ----- UI (Compose, intentionally theme-free) -----

    @Composable
    private fun DiagnoseScreen() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF121212))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Row {
                Text(
                    "MIDIPigeon Diagnose",
                    color = Color.White,
                    fontSize = 20.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "RUN ALL",
                    color = Color(0xFF80CBC4),
                    fontSize = 16.sp,
                    modifier = Modifier
                        .clickable { runAll() }
                        .padding(4.dp),
                )
            }
            Text(
                if (summary.isEmpty()) "running…" else summary,
                color = Color(0xFFB0BEC5),
                fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            results.forEach { outcome ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(
                        outcome.result,
                        color = when (outcome.result) {
                            "PASS" -> Color(0xFF69F0AE)
                            "FAIL" -> Color(0xFFFF5252)
                            else -> Color(0xFF78909C)
                        },
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.width(64.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(outcome.id, color = Color.White, fontSize = 14.sp)
                        if (outcome.detail.isNotEmpty()) {
                            Text(
                                outcome.detail,
                                color = Color(0xFF90A4AE),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "MidiPigeonDiag"
        const val ACTION_RUN_ALL = "io.geekpigeon.midiplayer.debug.RUN_ALL"
        const val NATIVE_LIB = "libmidipigeon.so"
        const val BUILTIN_SF = "FluidR3Mono_GM.sf3"
        const val FORMAT_WAV = 0
        const val CTL_MUTE = 0x70
        const val PT_LOAD = 1L
        const val PAGE_16K = 0x4000L
        const val ELF_PROBE_BYTES = 1024 * 1024
        const val ABSMS_MASK = 0xFFFFFFFFFFFFL
        const val UINT32_MASK = 0xFFFFFFFFL
        const val RMS_THRESHOLD_DB = -60.0
        const val MUTE_FLOOR_DB = -60.0
    }
}
