package dev.heyshaquib.melodrift.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/**
 * Pure-Kotlin ITU-R BS.1770-4 / EBU R128 integrated loudness estimator and
 * gain calculator.
 *
 * Uses BS.1770-4 K-weighting filters (stage-1 acoustic high-shelf + stage-2 RLB
 * high-pass), 400 ms gating blocks stepped every 100 ms (75% overlap), -70 LUFS
 * absolute gate, and -10 LU relative gate while tracking true sample peak for
 * clipping-safe normalization.
 */
class EbuR128Loudness(
    val sampleRateHz: Int,
    val channelCount: Int,
) {
    data class Measurement(
        val integratedLufs: Float,
        val peakLinear: Float,
        val recommendedGainDb: Float,
        val gatedBlockCount: Int,
    )

    private class Biquad(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double,
    ) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private val clampedChannels = channelCount.coerceIn(1, 8)
    private val stage1 = Array(clampedChannels) { createStage1(sampleRateHz.coerceAtLeast(8_000)) }
    private val stage2 = Array(clampedChannels) { createStage2(sampleRateHz.coerceAtLeast(8_000)) }
    private val channelWeights = DoubleArray(clampedChannels) { ch ->
        when {
            // BS.1770-4 channel weighting: L/R/C = 1.0, LFE (idx 3 in 5.1) = 0.0, Ls/Rs = 1.41 (+1.5 dB).
            clampedChannels >= 6 && ch == 3 -> 0.0
            clampedChannels >= 5 && (ch == clampedChannels - 2 || ch == clampedChannels - 1) -> 1.4125375446227544
            else -> 1.0
        }
    }

    private val subBlockFrames = (sampleRateHz.coerceAtLeast(8_000) / 10).coerceAtLeast(1) // 100 ms
    private val subBlockEnergy = DoubleArray(clampedChannels)
    private var framesInSubBlock = 0

    private val ringSubEnergies = DoubleArray(4)
    private var ringCount = 0
    private var ringCursor = 0

    private val blockMeanPowers = ArrayList<Double>(2048)
    var peakLinear: Float = 0f
        private set

    fun processMono(samples: FloatArray, count: Int = samples.size) {
        val len = count.coerceIn(0, samples.size)
        for (i in 0 until len) {
            val s = samples[i].toDouble()
            val absVal = abs(samples[i])
            if (absVal > peakLinear) peakLinear = absVal

            var totalWeightedSq = 0.0
            // When decoding downmixed mono into mono instance, treat directly as channel 0.
            // If caller configured multi-channel, distribute identically per channel 0..1.
            val active = if (clampedChannels == 1) 1 else min(clampedChannels, 2)
            for (ch in 0 until active) {
                val filtered = stage2[ch].process(stage1[ch].process(s))
                subBlockEnergy[ch] += filtered * filtered
                totalWeightedSq += filtered * filtered * channelWeights[ch]
            }
            @Suppress("UNUSED_VARIABLE")
            val _ignore = totalWeightedSq
            framesInSubBlock++
            if (framesInSubBlock >= subBlockFrames) {
                commitSubBlock()
            }
        }
    }

    fun processInterleaved(samples: FloatArray, frameCount: Int) {
        val maxFrames = (samples.size / clampedChannels).coerceAtMost(frameCount)
        var idx = 0
        for (f in 0 until maxFrames) {
            for (ch in 0 until clampedChannels) {
                val sample = samples[idx++]
                val absVal = abs(sample)
                if (absVal > peakLinear) peakLinear = absVal
                val filtered = stage2[ch].process(stage1[ch].process(sample.toDouble()))
                subBlockEnergy[ch] += filtered * filtered
            }
            framesInSubBlock++
            if (framesInSubBlock >= subBlockFrames) {
                commitSubBlock()
            }
        }
    }

    private fun commitSubBlock() {
        var subPower = 0.0
        for (ch in 0 until clampedChannels) {
            subPower += channelWeights[ch] * (subBlockEnergy[ch] / framesInSubBlock)
            subBlockEnergy[ch] = 0.0
        }
        framesInSubBlock = 0
        ringSubEnergies[ringCursor] = subPower
        ringCursor = (ringCursor + 1) % 4
        if (ringCount < 4) ringCount++
        if (ringCount == 4) {
            val mean400Ms = (ringSubEnergies[0] + ringSubEnergies[1] + ringSubEnergies[2] + ringSubEnergies[3]) / 4.0
            blockMeanPowers += mean400Ms
        }
    }

    fun measure(targetLufs: Float = DEFAULT_TARGET_LUFS): Measurement? {
        if (framesInSubBlock > 0 && framesInSubBlock >= subBlockFrames / 2 && blockMeanPowers.isEmpty()) {
            commitSubBlock()
        }
        if (blockMeanPowers.isEmpty()) return null

        val absThresholdPower = 10.0.pow((-70.0 + 0.691) / 10.0)
        var absSum = 0.0
        var absCount = 0
        for (i in 0 until blockMeanPowers.size) {
            val p = blockMeanPowers[i]
            if (p > absThresholdPower) {
                absSum += p
                absCount++
            }
        }
        if (absCount == 0 || absSum <= 0.0) return null

        val relativeThresholdLufs = (-0.691 + 10.0 * log10(absSum / absCount)) - 10.0
        val relThresholdPower = 10.0.pow((relativeThresholdLufs.coerceAtLeast(-70.0) + 0.691) / 10.0)

        var gatedSum = 0.0
        var gatedCount = 0
        for (i in 0 until blockMeanPowers.size) {
            val p = blockMeanPowers[i]
            if (p > relThresholdPower) {
                gatedSum += p
                gatedCount++
            }
        }
        if (gatedCount == 0 || gatedSum <= 0.0) return null

        val integrated = (-0.691 + 10.0 * log10(gatedSum / gatedCount)).toFloat()
        if (!integrated.isFinite()) return null
        val safePeak = peakLinear.coerceAtLeast(1e-6f)
        val recommended = computeSafeGainDb(integrated, safePeak, targetLufs)
        return Measurement(
            integratedLufs = integrated,
            peakLinear = peakLinear,
            recommendedGainDb = recommended,
            gatedBlockCount = gatedCount,
        )
    }

    companion object {
        const val DEFAULT_TARGET_LUFS = -14.0f
        const val REPLAY_GAIN_REFERENCE_LUFS = -18.0f
        const val R128_REFERENCE_LUFS = -23.0f
        const val ITUNES_SOUNDCHECK_REFERENCE_LUFS = -16.0f
        private const val PEAK_HEADROOM_DB = -1.0f
        private const val MIN_GAIN_DB = -18.0f
        private const val MAX_GAIN_DB = 12.0f

        fun computeSafeGainDb(
            trackLufs: Float,
            peakLinear: Float?,
            targetLufs: Float = DEFAULT_TARGET_LUFS,
        ): Float {
            val rawGain = targetLufs - trackLufs
            val peakLimited = if (peakLinear != null && peakLinear > 0f) {
                val peakDb = (20.0 * log10(peakLinear.toDouble())).toFloat()
                val maxCleanBoost = PEAK_HEADROOM_DB - peakDb
                min(rawGain, maxCleanBoost)
            } else {
                rawGain
            }
            return peakLimited.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        }

        private fun createStage1(fs: Int): Biquad {
            val db = 3.999843853973347
            val f0 = 1681.974450955533
            val q = 0.7071752369554196
            val k = tan(PI * f0 / fs)
            val vh = 10.0.pow(db / 20.0)
            val vb = vh.pow(0.4996667741545416)
            val a0 = 1.0 + k / q + k * k
            val b0 = (vh + vb * k / q + k * k) / a0
            val b1 = 2.0 * (k * k - vh) / a0
            val b2 = (vh - vb * k / q + k * k) / a0
            val a1 = 2.0 * (k * k - 1.0) / a0
            val a2 = (1.0 - k / q + k * k) / a0
            return Biquad(b0, b1, b2, a1, a2)
        }

        private fun createStage2(fs: Int): Biquad {
            val f0 = 38.13547087602444
            val q = 0.5003270373238773
            val k = tan(PI * f0 / fs)
            val a0 = 1.0 + k / q + k * k
            // Match ITU-R BS.1770-4 Table 2 numerator normalization (unit high-frequency passband).
            val b0 = 1.0
            val b1 = -2.0
            val b2 = 1.0
            val a1 = 2.0 * (k * k - 1.0) / a0
            val a2 = (1.0 - k / q + k * k) / a0
            return Biquad(b0, b1, b2, a1, a2)
        }
    }
}
