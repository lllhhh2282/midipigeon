// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.synth.PcmBlock
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveConnectedButtonGroup
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeAvatar
import io.geekpigeon.midiplayer.core.ui.components.ExpressiveShapeKind
import io.geekpigeon.midiplayer.core.ui.theme.ExpressiveShapes
import io.geekpigeon.midiplayer.feature.player.visualizer.DRUM_CHANNEL
import io.geekpigeon.midiplayer.feature.player.visualizer.NoteBar
import io.geekpigeon.midiplayer.feature.player.visualizer.SpectrumAnalyzer
import io.geekpigeon.midiplayer.feature.player.visualizer.buildNoteBars
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn

/** 可视化内容区默认高度（Tab 内容共用）。 */
private val DEFAULT_VISUALIZER_HEIGHT = 264.dp

/** Piano Roll：播放线上方的可视未来窗与下方拖尾。 */
private const val PIANO_ROLL_FUTURE_MS = 5_000L
private const val PIANO_ROLL_PAST_MS = 1_200L

/** 音符条按起始时间分桶（ms），逐帧只扫可见桶 + 长音列表，避免全表遍历。 */
private const val NOTE_BUCKET_MS = 1_000L

/** 示波器时域窗（采样点数，约 80–170ms）。 */
private const val OSCILLOSCOPE_WINDOW = 8192

/**
 * 播放页可视化区（plan §8）：M3E 互联切换按钮组 + tonal `shape-xl` 舞台容器。
 * 只 compose 选中模式的分支——未选中视图的 flow 订阅随组合退出而取消（电量友好）。
 */
@Composable
internal fun VisualizerSection(
    events: List<MidiEvent>,
    positionMs: Long,
    isPlaying: Boolean,
    tempoScale: Float,
    pcmFeed: Flow<PcmBlock>,
    modifier: Modifier = Modifier,
    stageHeight: Dp = DEFAULT_VISUALIZER_HEIGHT,
) {
    val tabs = listOf(
        stringResource(R.string.player_tab_piano_roll),
        stringResource(R.string.player_tab_spectrum),
        stringResource(R.string.player_tab_oscilloscope),
    )
    // rememberSaveable 可能带着旧版 4-Tab 的选中索引（乐谱 Tab 已删除），钳位防越界。
    var selectedTabRaw by rememberSaveable { mutableIntStateOf(0) }
    val selectedTab = selectedTabRaw.coerceIn(0, tabs.lastIndex)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpressiveConnectedButtonGroup(
            options = tabs,
            selectedIndex = selectedTab,
            onSelect = { selectedTabRaw = it },
        )
        when (selectedTab) {
            0 -> PianoRollView(events, positionMs, isPlaying, tempoScale, stageHeight)
            1 -> SpectrumView(pcmFeed, stageHeight)
            else -> OscilloscopeView(pcmFeed, stageHeight)
        }
    }
}

/** 视图共用的 M3E `shape-xl` 톤容器（无边框线条，以表面色阶区分层级）。 */
@Composable
internal fun VisualizerSurface(
    stageHeight: Dp = DEFAULT_VISUALIZER_HEIGHT,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = ExpressiveShapes.extraLarge,
        modifier = Modifier
            .fillMaxWidth()
            .height(stageHeight),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

@Composable
private fun VisualizerEmptyState(
    message: String,
    icon: ImageVector,
    stageHeight: Dp,
) {
    VisualizerSurface(stageHeight = stageHeight) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveShapeAvatar(
                shape = ExpressiveShapeKind.Clover4,
                size = 56.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * (a) Piano Roll 瀑布：`withFrameNanos` 60fps，未来 N 秒音符条自上而下滚向播放线。
 * positionMs（引擎 ≥10Hz）作为锚点，帧间按 tempoScale 外推，滚动平滑无 10Hz 跳变。
 * 暂停时不跑帧循环，仅随 positionMs 重组合重绘。
 */
@Composable
private fun PianoRollView(
    events: List<MidiEvent>,
    positionMs: Long,
    isPlaying: Boolean,
    tempoScale: Float,
    stageHeight: Dp,
) {
    if (events.isEmpty()) {
        VisualizerEmptyState(
            message = stringResource(R.string.player_visualizer_empty_events),
            icon = Icons.Filled.MusicNote,
            stageHeight = stageHeight,
        )
        return
    }

    val indexed = remember(events) { NoteIndex(buildNoteBars(events)) }
    val smoother = remember { PositionSmoother() }
    val playingState by rememberUpdatedState(isPlaying)
    val scaleState by rememberUpdatedState(tempoScale)

    var smoothedPosMs by remember { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs) {
        smoother.sync(positionMs)
        if (!isPlaying) smoothedPosMs = positionMs
    }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            smoothedPosMs = positionMs
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { nanos -> smoothedPosMs = smoother.onFrame(nanos, playingState, scaleState) }
        }
    }

    val playheadColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant
    val drumColorHue = 28f
    VisualizerSurface(stageHeight = stageHeight) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val posMs = smoothedPosMs
            val pxPerMs = h / (PIANO_ROLL_FUTURE_MS + PIANO_ROLL_PAST_MS).toFloat()
            val playheadY = PIANO_ROLL_FUTURE_MS * pxPerMs
            fun yOf(ms: Long) = playheadY - (ms - posMs) * pxPerMs

            // 八度网格线（C 音）
            val noteWidth = w / 128f
            for (octave in 0..10) {
                val x = octave * 12 * noteWidth
                drawLine(
                    color = gridColor.copy(alpha = 0.09f),
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1f,
                )
            }
            // 秒网格线（自上而下，时间流向下方）
            val gridStepMs = 1_000L
            val firstGrid = ((posMs - PIANO_ROLL_PAST_MS) / gridStepMs + 1) * gridStepMs
            var t = firstGrid
            while (t <= posMs + PIANO_ROLL_FUTURE_MS) {
                val y = yOf(t)
                drawLine(
                    color = gridColor.copy(alpha = 0.06f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f,
                )
                t += gridStepMs
            }

            // 音符条：只在 [pos-past, pos+future] 窗内绘制
            val windowStart = posMs - PIANO_ROLL_PAST_MS
            val windowEnd = posMs + PIANO_ROLL_FUTURE_MS
            indexed.forEachVisible(windowStart, windowEnd) { bar ->
                val yStart = yOf(bar.startMs)
                val yEnd = yOf(bar.endMs)
                val top = maxOf(yEnd, 0f)
                val bottom = minOf(yStart, h)
                if (bottom <= top) return@forEachVisible
                val active = posMs in bar.startMs until bar.endMs
                val proximity = if (bar.startMs >= posMs) {
                    (1f - (bar.startMs - posMs).toFloat() / 1_500f).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val hue = if (bar.channel == DRUM_CHANNEL) drumColorHue else (bar.channel * 47) % 360f
                val light = (0.36f + 0.40f * bar.velocity / 127f + if (active) 0.20f else 0f).coerceAtMost(0.92f)
                val alpha = if (active) 1f else 0.34f + 0.56f * proximity
                val x = bar.note * noteWidth
                drawRoundRect(
                    color = Color.hsl(hue, 0.70f, light, alpha),
                    topLeft = Offset(x + noteWidth * 0.08f, top),
                    size = Size(noteWidth * 0.84f, bottom - top),
                    cornerRadius = CornerRadius(noteWidth * 0.4f),
                )
            }

            // 播放位置线（圆角胶囊线）
            val lineH = 3.dp.toPx()
            drawRoundRect(
                color = playheadColor,
                topLeft = Offset(0f, playheadY - lineH / 2f),
                size = Size(w, lineH),
                cornerRadius = CornerRadius(lineH / 2f),
            )
        }
    }
}

/** 按起始时间分桶的音符条索引：长音（跨桶）单列，逐帧免全表扫描。 */
private class NoteIndex(bars: List<NoteBar>) {
    private val bucketMs = NOTE_BUCKET_MS
    private val buckets: ArrayList<ArrayList<NoteBar>>
    private val longNotes: List<NoteBar>

    init {
        val maxStart = bars.lastOrNull()?.startMs ?: 0L
        val count = (maxStart / bucketMs).toInt() + 1
        buckets = ArrayList(count)
        for (i in 0 until count) buckets.add(ArrayList())
        val longs = ArrayList<NoteBar>()
        for (bar in bars) {
            val idx = (bar.startMs / bucketMs).toInt()
            if (bar.endMs - bar.startMs > bucketMs) longs.add(bar) else buckets[idx].add(bar)
        }
        longNotes = longs
    }

    inline fun forEachVisible(windowStart: Long, windowEnd: Long, action: (NoteBar) -> Unit) {
        for (bar in longNotes) {
            if (bar.endMs >= windowStart && bar.startMs <= windowEnd) action(bar)
        }
        val from = (windowStart / bucketMs).toInt().coerceAtLeast(0)
        val to = (windowEnd / bucketMs).toInt().coerceAtMost(buckets.size - 1)
        for (i in from..to) {
            for (bar in buckets[i]) {
                if (bar.endMs >= windowStart && bar.startMs <= windowEnd) action(bar)
            }
        }
    }
}

/** 位置外推器：positionMs 更新时打重锚标记，下一帧以该帧时刻精确锚定后外推。 */
private class PositionSmoother {
    private var anchorMs = 0L
    private var anchorNanos = 0L
    private var resyncPending = true

    fun sync(positionMs: Long) {
        anchorMs = positionMs
        resyncPending = true
    }

    fun onFrame(frameNanos: Long, playing: Boolean, tempoScale: Float): Long {
        if (resyncPending) {
            anchorNanos = frameNanos
            resyncPending = false
        }
        if (!playing) return anchorMs
        val deltaMs = ((frameNanos - anchorNanos) / 1_000_000f * tempoScale).toLong().coerceAtLeast(0L)
        return anchorMs + deltaMs
    }
}

/**
 * (b) 频谱：pcmFeed 交错立体声 → [SpectrumAnalyzer]（基-2 FFT）→ 对数分档圆角柱状。
 * 仅在选中本模式时（组合中存在）才订阅 pcmFeed。
 */
@Composable
private fun SpectrumView(pcmFeed: Flow<PcmBlock>, stageHeight: Dp) {
    val analyzer = remember { SpectrumAnalyzer() }
    var bars by remember { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(pcmFeed) {
        pcmFeed.flowOn(Dispatchers.Default).collect { block ->
            analyzer.push(block)?.let { bars = it.copyOf() }
        }
    }
    val spectrum = bars
    if (spectrum == null) {
        VisualizerEmptyState(
            message = stringResource(R.string.player_visualizer_empty_pcm),
            icon = Icons.Filled.GraphicEq,
            stageHeight = stageHeight,
        )
        return
    }

    val lowColor = MaterialTheme.colorScheme.primary
    val highColor = MaterialTheme.colorScheme.tertiary
    val baseColor = MaterialTheme.colorScheme.outlineVariant
    VisualizerSurface(stageHeight = stageHeight) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val count = spectrum.size
            val barWidth = w / count
            val gap = barWidth * 0.28f
            val minH = 4.dp.toPx()
            for (i in 0 until count) {
                val v = spectrum[i].coerceIn(0f, 1f)
                val bh = (v * h).coerceAtLeast(minH)
                val freqT = if (count > 1) i.toFloat() / (count - 1) else 0f
                val barTint = lerp(lowColor, highColor, freqT * 0.65f)
                val radius = (barWidth - gap) / 2f
                drawRoundRect(
                    color = barTint.copy(alpha = 0.35f + 0.65f * v),
                    topLeft = Offset(i * barWidth + gap / 2f, h - bh),
                    size = Size(barWidth - gap, bh),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
            drawLine(
                color = baseColor.copy(alpha = 0.5f),
                start = Offset(0f, h),
                end = Offset(w, h),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
    }
}

/**
 * (c) 示波器：pcmFeed 最近 [OSCILLOSCOPE_WINDOW] 个单声道采样点的圆滑折线，Y 轴自动增益。
 */
@Composable
private fun OscilloscopeView(pcmFeed: Flow<PcmBlock>, stageHeight: Dp) {
    val window = remember { OscilloscopeWindow(OSCILLOSCOPE_WINDOW) }
    var snapshot by remember { mutableStateOf<OscilloscopeSnapshot?>(null) }
    LaunchedEffect(pcmFeed) {
        pcmFeed.flowOn(Dispatchers.Default).collect { block ->
            if (window.push(block)) snapshot = window.snapshot()
        }
    }
    val snap = snapshot
    if (snap == null) {
        VisualizerEmptyState(
            message = stringResource(R.string.player_visualizer_empty_pcm),
            icon = Icons.AutoMirrored.Filled.ShowChart,
            stageHeight = stageHeight,
        )
        return
    }

    val lineColor = MaterialTheme.colorScheme.primary
    val axisColor = MaterialTheme.colorScheme.outlineVariant
    VisualizerSurface(stageHeight = stageHeight) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 8.dp, vertical = 12.dp),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val centerY = h / 2f
            val gain = (snap.maxAbs * 1.15f).coerceAtLeast(0.02f)

            drawLine(
                color = axisColor.copy(alpha = 0.5f),
                start = Offset(0f, centerY),
                end = Offset(w, centerY),
                strokeWidth = 1.dp.toPx(),
            )

            val data = snap.samples
            val n = data.size
            val path = Path()
            val step = (n / w).toInt().coerceAtLeast(1)
            var i = 0
            var x = 0f
            var first = true
            while (i < n) {
                val next = minOf(i + step, n)
                var best = data[i]
                var bestAbs = abs(best)
                for (k in i + 1 until next) {
                    val a = abs(data[k])
                    if (a > bestAbs) {
                        bestAbs = a
                        best = data[k]
                    }
                }
                val y = centerY - (best / gain) * centerY * 0.90f
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += w * step / n
                i = next
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

private class OscilloscopeSnapshot(val samples: FloatArray, val maxAbs: Float)

/** 单声道环形窗：交错立体声混合后覆盖写入，[push] 满一窗后返回 true。 */
private class OscilloscopeWindow(private val capacity: Int) {
    private val ring = FloatArray(capacity)
    private var pos = 0
    private var filled = false

    fun push(block: PcmBlock): Boolean {
        val s = block.samples
        val frames = minOf(block.frames, s.size / 2)
        for (i in 0 until frames) {
            ring[pos] = (s[2 * i] + s[2 * i + 1]) * 0.5f
            pos++
            if (pos == capacity) {
                pos = 0
                filled = true
            }
        }
        return filled
    }

    fun snapshot(): OscilloscopeSnapshot {
        var maxAbs = 0f
        val out = FloatArray(capacity)
        for (i in 0 until capacity) {
            val v = ring[(pos + i) % capacity]
            out[i] = v
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        return OscilloscopeSnapshot(out, maxAbs)
    }
}
