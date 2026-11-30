package io.geekpigeon.midiplayer.feature.player.score

import android.graphics.Paint as NativePaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.geekpigeon.midiplayer.core.midi.EventType
import io.geekpigeon.midiplayer.core.midi.MidiEvent
import io.geekpigeon.midiplayer.core.ui.theme.MidiPigeonTheme
import io.geekpigeon.midiplayer.feature.player.R
import io.geekpigeon.midiplayer.feature.player.VisualizerSurface
import kotlin.math.roundToInt

/** 播放位置两侧各取的可见小节数（窗口 = ±2 小节）。 */
private const val WINDOW_RADIUS = 2

private data class ScoreColors(
    val ink: Color,
    val staffLine: Color,
    val active: Color,
    val playhead: Color,
)

/**
 * 乐谱 Tab 首版（T5.1）：钢琴大谱表（高音+低音，每系统两行谱表）。
 * 数据来自 [io.geekpigeon.midiplayer.feature.player.PlayerViewModel.currentEvents]，
 * 窗口随 positionMs（引擎 ≥10Hz 刷新）平移；60fps 滚动不要求。
 */
@Composable
internal fun ScoreView(events: List<MidiEvent>, positionMs: Long) {
    val piece = remember(events) { ScorePiece.build(events) }
    if (piece == null) {
        VisualizerSurface {
            Text(
                text = stringResource(R.string.player_visualizer_empty_score),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val window = remember(piece, positionMs) { piece.window(positionMs, WINDOW_RADIUS) }
    val colors = ScoreColors(
        ink = MaterialTheme.colorScheme.onSurface,
        staffLine = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        active = MaterialTheme.colorScheme.primary,
        playhead = MaterialTheme.colorScheme.error,
    )
    VisualizerSurface {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawScore(window, positionMs, colors)
        }
    }
}

private fun DrawScope.drawScore(window: ScoreWindow, posMs: Long, colors: ScoreColors) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val braceW = 8.dp.toPx()
    val clefW = 24.dp.toPx()
    val tsW = 14.dp.toPx()
    val sysGap = 18.dp.toPx()
    val vPad = 10.dp.toPx()
    val minMeasureW = 52.dp.toPx()
    val measurePad = 7.dp.toPx()

    val availFirst = (w - braceW - clefW - tsW).coerceAtLeast(minMeasureW)
    val availRest = (w - braceW - clefW).coerceAtLeast(minMeasureW)
    val maxPerSystem = (availRest / minMeasureW).toInt().coerceAtLeast(1)
    val systemCount = (window.measures.size + maxPerSystem - 1) / maxPerSystem
    // 行距按系统数反解，保证总高不溢出 280dp 视口。
    val lineGap = ((h - 2 * vPad - (systemCount - 1) * sysGap) / (systemCount * 11f))
        .coerceIn(4.5.dp.toPx(), 9.dp.toPx())
    val halfGap = lineGap / 2
    val staffGap = 3f * lineGap
    val systemH = 11f * lineGap
    val headW = lineGap * 1.22f
    val headH = lineGap * 0.95f

    var measureCursor = 0
    var systemTop = vPad
    repeat(systemCount) { s ->
        val count = window.measures.size / systemCount + if (s < window.measures.size % systemCount) 1 else 0
        val availW = if (s == 0) availFirst else availRest
        val measureW = availW / count
        val xStart = braceW + clefW + if (s == 0) tsW else 0f
        val trebleTop = systemTop
        val trebleBottom = trebleTop + 4 * lineGap
        val bassTop = trebleBottom + staffGap
        val bassBottom = bassTop + 4 * lineGap

        // 谱表线（贯通整个系统宽）
        for (i in 0..4) {
            drawLine(colors.staffLine, Offset(xStart, trebleTop + i * lineGap), Offset(w - 2f, trebleTop + i * lineGap), strokeWidth = 1.2f)
            drawLine(colors.staffLine, Offset(xStart, bassTop + i * lineGap), Offset(w - 2f, bassTop + i * lineGap), strokeWidth = 1.2f)
        }
        // 大括号 + 系统起始小节线 + 谱号标签（v1 用 G/F 字母简谱号）
        drawBrace(2f, trebleTop, bassBottom, braceW, colors.ink)
        drawLine(colors.staffLine, Offset(xStart, trebleTop), Offset(xStart, bassBottom), strokeWidth = 2f)
        drawClefLabel("G", xStart - clefW * 0.55f, trebleTop + 2 * lineGap, 4.2f * lineGap, colors.ink)
        drawClefLabel("F", xStart - clefW * 0.55f, bassTop + 2 * lineGap, 3.6f * lineGap, colors.ink)
        if (s == 0) {
            drawTimeSignature(xStart - tsW * 0.62f, trebleTop, lineGap, colors.ink)
            drawTimeSignature(xStart - tsW * 0.62f, bassTop, lineGap, colors.ink)
        }

        for (k in 0 until count) {
            val m = window.measures[measureCursor++]
            val mLeft = xStart + k * measureW
            drawMeasure(m, mLeft + measurePad, mLeft + measureW - measurePad, trebleTop, bassTop, halfGap, headW, headH, lineGap, posMs, colors)
            val isLast = measureCursor == window.measures.size
            drawLine(
                colors.staffLine,
                Offset(mLeft + measureW, trebleTop),
                Offset(mLeft + measureW, bassBottom),
                strokeWidth = if (isLast) 3f else 1.6f,
            )
        }

        // 播放位置红色竖线（覆盖在本系统之上）
        for (k in 0 until count) {
            val m = window.measures[measureCursor - count + k]
            if (m.index == window.posMeasureIndex) {
                val mLeft = xStart + k * measureW
                val x = mLeft + measurePad + window.posInMeasure.toFloat() * (measureW - 2 * measurePad)
                drawLine(colors.playhead, Offset(x, trebleTop - 6f), Offset(x, bassBottom + 6f), strokeWidth = 3f)
            }
        }

        systemTop += systemH + sysGap
    }
}

private fun DrawScope.drawMeasure(
    m: ScoreMeasure,
    innerLeft: Float,
    innerRight: Float,
    trebleTop: Float,
    bassTop: Float,
    halfGap: Float,
    headW: Float,
    headH: Float,
    lineGap: Float,
    posMs: Long,
    colors: ScoreColors,
) {
    val chords = m.chords
    if (chords.isEmpty()) return
    val innerW = innerRight - innerLeft
    // 水平位置按小节内 1/16 槽位映射（节奏保真）；按和弦序号等分会把
    // 密集小节压成一团不可读的黑块。
    fun slotX(slot: Int) = innerLeft + innerW * (slot + 0.5f) / ScorePiece.SLOTS_PER_MEASURE

    // 符杠（先画，垫在符头之下）
    for (b in m.beams) {
        val top = if (b.staff == StaffKind.TREBLE) trebleTop else bassTop
        val tip1 = stemTip(chords[b.startSlot], b.staff, slotX(chords[b.startSlot].slot), top, halfGap, lineGap)
        val tip2 = stemTip(chords[b.endSlot], b.staff, slotX(chords[b.endSlot].slot), top, halfGap, lineGap)
        drawBeam(tip1, tip2, chords[b.startSlot].stemDown(b.staff), lineGap, colors.ink, b.sixteenth)
    }

    for (chord in chords) {
        val x = slotX(chord.slot)
        for (staff in StaffKind.entries) {
            val notes = chord.notes.filter { it.staff == staff }
            if (notes.isEmpty()) continue
            val top = if (staff == StaffKind.TREBLE) trebleTop else bassTop
            drawStaffChord(notes, chord.stemDown(staff), x, top, halfGap, headW, headH, lineGap, posMs, colors)
        }
    }
}

/** 画一个声部内的一组和弦音符：符干 + 加线 + 符头。 */
private fun DrawScope.drawStaffChord(
    notes: List<ScoreNote>,
    stemDown: Boolean,
    x: Float,
    staffTop: Float,
    halfGap: Float,
    headW: Float,
    headH: Float,
    lineGap: Float,
    posMs: Long,
    colors: ScoreColors,
) {
    fun yOf(steps: Double) = staffTop + (8.0 - steps).toFloat() * halfGap

    val stemX = x + if (stemDown) -headW * 0.45f else headW * 0.45f
    val anchorSteps = if (stemDown) notes.maxOf { it.steps } else notes.minOf { it.steps }
    val anchorY = yOf(anchorSteps)
    val stemLen = lineGap * 3.5f
    val tipY = if (stemDown) anchorY + stemLen else anchorY - stemLen
    drawLine(
        colors.ink,
        Offset(stemX, anchorY),
        Offset(stemX, tipY),
        strokeWidth = (lineGap * 0.16f).coerceAtLeast(1.4f),
    )

    for (n in notes) {
        val s = n.steps.roundToInt()
        drawLedgers(s, x, { step -> yOf(step.toDouble()) }, headW * 0.78f, colors.ink, (lineGap * 0.14f).coerceAtLeast(1.2f))
    }
    for (n in notes) {
        val active = posMs in n.startMs until n.endMs
        val color = if (active) {
            colors.active
        } else {
            colors.ink.copy(alpha = 0.6f + 0.4f * n.velocity / 127f)
        }
        // 全音符/二分音符空心，四分及以下实心。
        drawNotehead(x, yOf(n.steps), filled = n.beats < 1.75, headW, headH, lineGap, color)
    }
}

/** 越界音符的加线：谱表线位为偶数线步，按奇偶收拢到最近的线。 */
private fun DrawScope.drawLedgers(
    s: Int,
    cx: Float,
    yOfStep: (Int) -> Float,
    halfW: Float,
    color: Color,
    stroke: Float,
) {
    if (s < 0) {
        val limit = if (s % 2 == 0) s else s + 1
        var e = -2
        while (e >= limit) {
            val y = yOfStep(e)
            drawLine(color, Offset(cx - halfW, y), Offset(cx + halfW, y), strokeWidth = stroke)
            e -= 2
        }
    } else if (s > 8) {
        val limit = if (s % 2 == 0) s else s - 1
        var e = 10
        while (e <= limit) {
            val y = yOfStep(e)
            drawLine(color, Offset(cx - halfW, y), Offset(cx + halfW, y), strokeWidth = stroke)
            e += 2
        }
    }
}

private fun DrawScope.stemTip(
    chord: ScoreChord,
    staff: StaffKind,
    x: Float,
    staffTop: Float,
    halfGap: Float,
    lineGap: Float,
): Offset {
    val notes = chord.notes.filter { it.staff == staff }
    val down = chord.stemDown(staff)
    val anchorSteps = if (down) notes.maxOf { it.steps } else notes.minOf { it.steps }
    val anchorY = staffTop + (8.0 - anchorSteps).toFloat() * halfGap
    val tipY = if (down) anchorY + lineGap * 3.5f else anchorY - lineGap * 3.5f
    return Offset(x, tipY)
}

/** 符杠：主梁 + 可选十六分第二梁；down=符干向下时梁在杆尖之下。 */
private fun DrawScope.drawBeam(p1: Offset, p2: Offset, down: Boolean, lineGap: Float, color: Color, sixteenth: Boolean) {
    val t = lineGap * 0.5f
    val base = if (down) 0f else -t
    val extra = if (down) t * 1.8f else -t * 1.8f
    fun quad(off: Float, thick: Float): Path {
        val path = Path()
        path.moveTo(p1.x, p1.y + off)
        path.lineTo(p2.x, p2.y + off)
        path.lineTo(p2.x, p2.y + off + thick)
        path.lineTo(p1.x, p1.y + off + thick)
        path.close()
        return path
    }
    drawPath(quad(base, t), color, style = Fill)
    if (sixteenth) drawPath(quad(base + extra, t * 0.75f), color, style = Fill)
}

/** 符头：-22° 斜置椭圆；filled=实心（四分及以下）。 */
private fun DrawScope.drawNotehead(
    cx: Float,
    cy: Float,
    filled: Boolean,
    headW: Float,
    headH: Float,
    lineGap: Float,
    color: Color,
) {
    withTransform({
        rotate(degrees = -22f, pivot = Offset(cx, cy))
    }) {
        val topLeft = Offset(cx - headW / 2, cy - headH / 2)
        val size = Size(headW, headH)
        if (filled) {
            drawOval(color, topLeft = topLeft, size = size)
        } else {
            drawOval(color, topLeft = topLeft, size = size, style = Stroke(width = (lineGap * 0.18f).coerceAtLeast(1.6f)))
        }
    }
}

/** 大谱表花括号（简化贝塞尔 "{")。 */
private fun DrawScope.drawBrace(x: Float, top: Float, bottom: Float, w: Float, color: Color) {
    val mid = (top + bottom) / 2
    val path = Path()
    path.moveTo(x + w * 0.7f, top)
    path.cubicTo(x + w * 1.35f, top + (mid - top) * 0.35f, x + w * 1.35f, mid - (mid - top) * 0.3f, x + w * 0.35f, mid)
    path.cubicTo(x + w * 1.35f, mid + (bottom - mid) * 0.3f, x + w * 1.35f, bottom - (bottom - mid) * 0.35f, x + w * 0.7f, bottom)
    drawPath(path, color, style = Stroke(width = (w * 0.22f).coerceAtLeast(1.6f)))
}

private fun DrawScope.makeTextPaint(color: Color, sizePx: Float): NativePaint =
    NativePaint().apply {
        this.color = color.toArgb()
        textSize = sizePx
        textAlign = NativePaint.Align.CENTER
        isAntiAlias = true
    }

private fun DrawScope.drawClefLabel(text: String, cx: Float, cy: Float, sizePx: Float, color: Color) {
    val paint = makeTextPaint(color, sizePx)
    val baseline = cy - (paint.ascent() + paint.descent()) / 2
    drawContext.canvas.nativeCanvas.drawText(text, cx, baseline, paint)
}

/** 拍号 4/4：上下两个 "4" 数字（v1 固定 4/4）。 */
private fun DrawScope.drawTimeSignature(cx: Float, staffTop: Float, lineGap: Float, color: Color) {
    val paint = makeTextPaint(color, 2.4f * lineGap)
    val baseline1 = staffTop + 1.35f * lineGap - (paint.ascent() + paint.descent()) / 2
    val baseline2 = staffTop + 2.65f * lineGap - (paint.ascent() + paint.descent()) / 2
    drawContext.canvas.nativeCanvas.drawText("4", cx, baseline1, paint)
    drawContext.canvas.nativeCanvas.drawText("4", cx, baseline2, paint)
}

@Preview(showBackground = true)
@Composable
private fun ScoreViewPreview() {
    MidiPigeonTheme {
        Box(modifier = Modifier.fillMaxWidth()) {
            ScoreView(events = previewScoreEvents(), positionMs = 4 * 1_920L + 700L)
        }
    }
}

/** 预览用：C 大调 8 小节，右手八分音符旋律 + 左手二分音符低音。 */
private fun previewScoreEvents(): List<MidiEvent> {
    val beat = 480L
    val measure = beat * 4
    val melody = intArrayOf(60, 62, 64, 65, 67, 69, 71, 72)
    val bassLine = intArrayOf(36, 41, 43, 36)
    val events = ArrayList<MidiEvent>(8 * 20)
    for (m in 0 until 8) {
        for (b in 0 until 8) {
            val t = m * measure + b * (measure / 8)
            val p = melody[(m * 3 + b) % melody.size] + if (m % 2 == 1) 12 else 0
            events.add(MidiEvent(t, EventType.NOTE_ON, 0, p, 92))
            events.add(MidiEvent(t + measure / 8 - 40, EventType.NOTE_OFF, 0, p, 0))
        }
        val bass = bassLine[m % bassLine.size]
        events.add(MidiEvent(m * measure, EventType.NOTE_ON, 0, bass, 100))
        events.add(MidiEvent(m * measure + 2 * beat, EventType.NOTE_OFF, 0, bass, 0))
        events.add(MidiEvent(m * measure + 2 * beat, EventType.NOTE_ON, 0, bass + 7, 88))
        events.add(MidiEvent(m * measure + 4 * beat - 30, EventType.NOTE_OFF, 0, bass + 7, 0))
    }
    return events.sortedBy { it.absMs }
}
