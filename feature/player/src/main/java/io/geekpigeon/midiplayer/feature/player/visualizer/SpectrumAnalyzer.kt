// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.feature.player.visualizer

import io.geekpigeon.midiplayer.core.synth.PcmBlock
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * 自实现基-2 迭代 FFT（Cooley-Tukey，原位，位反转重排）。无第三方依赖。
 * re/im 长度须为 2 的幂且相等。
 */
internal object Fft {
    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        // 位反转置换
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        // 蝶形，逐级合并
        var len = 2
        while (len <= n) {
            val half = len shr 1
            val angStep = (-2.0 * Math.PI / len)
            for (i in 0 until n step len) {
                for (k in 0 until half) {
                    val ang = angStep * k
                    val wr = cos(ang).toFloat()
                    val wi = sin(ang).toFloat()
                    val ur = re[i + k]
                    val ui = im[i + k]
                    val vr = re[i + k + half] * wr - im[i + k + half] * wi
                    val vi = re[i + k + half] * wi + im[i + k + half] * wr
                    re[i + k] = ur + vr
                    im[i + k] = ui + vi
                    re[i + k + half] = ur - vr
                    im[i + k + half] = ui - vi
                }
            }
            len = len shl 1
        }
    }
}

/**
 * 频谱柱状分析器：PCM 交错立体声 → 单声道环形缓冲 → 汉宁窗 + FFT →
 * 对数频率分档柱状幅度，带回滞 AGC 归一。复用全部中间缓冲，push 热路径零分配
 * （返回的 bars 数组亦是复用缓冲，消费方须即时拷贝或同步使用）。
 */
internal class SpectrumAnalyzer(
    private val fftSize: Int = 2048,
    private val barCount: Int = 48,
    private val fMin: Float = 30f,
    private val fMax: Float = 12_000f,
) {
    init {
        require(fftSize >= 16 && fftSize and (fftSize - 1) == 0) { "fftSize must be power of two" }
    }

    private val hop = fftSize / 2
    private val window = FloatArray(fftSize)
    private val ring = FloatArray(fftSize)
    private var ringPos = 0

    private val re = FloatArray(fftSize)
    private val im = FloatArray(fftSize)
    private var filled = false

    private val bars = FloatArray(barCount)
    private var barLoBin = IntArray(barCount)
    private var barHiBin = IntArray(barCount)
    private var sampleRate = 0

    /** 对数分档的每档 bin 范围（依采样率重建）。 */
    private fun rebuildBins(rate: Int) {
        sampleRate = rate
        val nyquist = rate / 2f
        val fHi = fMax.coerceAtMost(nyquist)
        val ratio = (fHi / fMin).pow(1f / barCount)
        for (b in 0 until barCount) {
            val lo = fMin * ratio.pow(b)
            val hi = fMin * ratio.pow(b + 1)
            barLoBin[b] = (lo * fftSize / rate).toInt().coerceIn(1, fftSize / 2 - 1)
            barHiBin[b] = (hi * fftSize / rate).toInt().coerceIn(barLoBin[b], fftSize / 2)
        }
    }

    init {
        for (i in 0 until fftSize) {
            window[i] = (0.5 - 0.5 * cos(2.0 * Math.PI * i / (fftSize - 1))).toFloat()
        }
    }

    private var agcPeak = 1e-4f

    /**
     * 推入一块 PCM；返回 barCount 长度归一化（0..1）幅度数组，无足够新数据时返回 null。
     */
    fun push(block: PcmBlock): FloatArray? {
        if (block.sampleRate != sampleRate) {
            rebuildBins(block.sampleRate)
            ringPos = 0
            filled = false
        }
        // 交错立体声 → 单声道，写入环形缓冲
        val s = block.samples
        val frames = minOf(block.frames, s.size / 2)
        var produced = false
        var i = 0
        while (i < frames) {
            ring[ringPos] = (s[2 * i] + s[2 * i + 1]) * 0.5f
            ringPos = (ringPos + 1) % fftSize
            if (!filled && ringPos == 0) filled = true
            i++
            if (filled) {
                // hop 触发：ringPos 对齐 hop 边界时计算一次（50% 重叠）
                if ((ringPos % hop) == 0) {
                    computeLocked()
                    produced = true
                }
            }
        }
        return if (produced) bars else null
    }

    private fun computeLocked() {
        // 按时间序拷贝到 re（最新样本在尾部），加窗
        for (i in 0 until fftSize) {
            re[i] = ring[(ringPos + i) % fftSize] * window[i]
            im[i] = 0f
        }
        Fft.fft(re, im)
        val half = fftSize / 2
        var framePeak = 1e-6f
        for (b in 0 until barCount) {
            var sum = 0f
            val lo = barLoBin[b]
            val hi = max(barHiBin[b], lo + 1)
            val limit = minOf(hi, half)
            for (k in lo until limit) {
                val m = hypot(re[k], im[k])
                sum += m
            }
            val avg = sum / (limit - lo)
            // sqrt 感知压缩 + 轻对数增强
            val mag = avg.pow(0.5f) * (1f + 0.15f * log10(1f + avg))
            bars[b] = mag
            if (mag > framePeak) framePeak = mag
        }
        // 快攻慢放的 AGC：峰值缓降、瞬时抬升
        if (framePeak > agcPeak) agcPeak = framePeak else agcPeak = max(framePeak, agcPeak * 0.985f)
        val norm = 1f / agcPeak
        for (b in 0 until barCount) bars[b] = (bars[b] * norm).coerceIn(0f, 1f)
    }
}
