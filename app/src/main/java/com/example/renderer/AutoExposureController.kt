package com.example.renderer

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Physically grounded HDR Auto Exposure controller using center-weighted, outlier-trimmed
 * log-luminance metering with asymmetric temporal adaptation.
 */
class AutoExposureController {
    companion object {
        const val MIN_LOG_LUMA = -7.5f
        const val MAX_LOG_LUMA = 4.5f
        const val MIN_EXPOSURE = 0.26f   // ~ -1.94 EV (prevents bright sunlit planets & solar photosphere clipping)
        const val MAX_EXPOSURE = 2.45f   // ~ +1.29 EV (reveals faint nebulae without greying space)
        const val DEFAULT_EXPOSURE = 1.04f
    }

    var currentExposure: Float = DEFAULT_EXPOSURE
        private set

    val currentEv: Float
        get() = (ln(currentExposure.coerceAtLeast(1e-4f)) / ln(2f))

    // Pre-allocated scratch arrays for zero per-frame GC allocation on the GL thread
    private val tileLogLuma = FloatArray(16)
    private val tileWeight = FloatArray(16)
    private val sortedTiles = FloatArray(16)

    /**
     * Updates [currentExposure] from a 4x4 RGBA8 downsampled luminance buffer (`64` bytes),
     * where R encodes normalized log2-luminance in [MIN_LOG_LUMA .. MAX_LOG_LUMA]
     * and G encodes the fraction of near-clipping bright highlights (`luma >= 0.85`).
     */
    fun updateFromRgba4x4(
        rgbaBytes: ByteArray,
        dtSeconds: Float,
        autoEnabled: Boolean,
        manualEv: Float,
        isFastTraveling: Boolean
    ): Float {
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        if (!autoEnabled) {
            return updateWithoutMetering(dt, autoEnabled = false, manualEv = manualEv)
        }

        if (rgbaBytes.size < 64) {
            return currentExposure
        }

        var count = 0
        var weightedBrightSum = 0f
        var brightWeightTotal = 0f
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                val idx = (y * 4 + x) * 4
                val rNorm = (rgbaBytes[idx].toInt() and 0xFF) / 255f
                val gBright = (rgbaBytes[idx + 1].toInt() and 0xFF) / 255f
                val logL = MIN_LOG_LUMA + rNorm * (MAX_LOG_LUMA - MIN_LOG_LUMA)
                val isCenter = (x in 1..2) && (y in 1..2)
                val w = if (isCenter) 2.2f else 1.0f
                tileLogLuma[count] = logL
                tileWeight[count] = w
                sortedTiles[count] = logL
                weightedBrightSum += gBright * w
                brightWeightTotal += w
                count++
            }
        }

        // Insertion sort 16 elements (tiny, zero-alloc) to find outlier-resistant trimmed thresholds
        for (i in 1 until 16) {
            val key = sortedTiles[i]
            var j = i - 1
            while (j >= 0 && sortedTiles[j] > key) {
                sortedTiles[j + 1] = sortedTiles[j]
                j--
            }
            sortedTiles[j + 1] = key
        }
        // Winsorize top 2 bright outliers (e.g. a single dazzling star or photon ring)
        // and bottom 1 deepest void outlier so exposure tracks real scene content smoothly.
        val lowCap = sortedTiles[1]
        val highCap = sortedTiles[13]

        var weightedLogSum = 0f
        var weightTotal = 0f
        for (i in 0 until 16) {
            val clampedLog = tileLogLuma[i].coerceIn(lowCap, highCap)
            val w = tileWeight[i]
            weightedLogSum += clampedLog * w
            weightTotal += w
        }

        val avgLog2Luma = if (weightTotal > 0f) weightedLogSum / weightTotal else -3.0f
        val avgLuma = 2f.pow(avgLog2Luma).coerceIn(0.0005f, 16.0f)
        val avgBrightFrac = if (brightWeightTotal > 0f) weightedBrightSum / brightWeightTotal else 0f

        // Deep-space floor awareness + highlight-knee protection when bright planetary disks/glints fill view
        val keyValue = 0.138f + 0.082f * (avgLuma / (avgLuma + 0.45f))
        val highlightTrim = 1f / (1f + (avgBrightFrac - 0.09f).coerceAtLeast(0f) * 3.1f)
        val targetExposure = ((keyValue / max(avgLuma, 0.048f)) * highlightTrim).coerceIn(MIN_EXPOSURE, MAX_EXPOSURE)

        // Asymmetric temporal adaptation: darken faster when bright planet fills view,
        // brighten more gently when entering deep space; damp further during fast travel.
        val baseTau = if (targetExposure < currentExposure) 0.48f else 1.35f
        val tau = if (isFastTraveling) baseTau * 2.2f else baseTau
        val alpha = 1f - exp(-dt / tau)

        currentExposure += (targetExposure - currentExposure) * alpha
        currentExposure = currentExposure.coerceIn(MIN_EXPOSURE, MAX_EXPOSURE)
        return currentExposure
    }

    fun updateWithoutMetering(
        dtSeconds: Float,
        autoEnabled: Boolean,
        manualEv: Float
    ): Float {
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        val target = if (autoEnabled) {
            DEFAULT_EXPOSURE
        } else {
            (2f.pow(manualEv.coerceIn(-2.5f, 2.5f))).coerceIn(0.18f, 5.6f)
        }
        val alpha = 1f - exp(-dt / 0.16f)
        currentExposure += (target - currentExposure) * alpha
        return currentExposure
    }

    fun reset(exposure: Float = DEFAULT_EXPOSURE) {
        currentExposure = exposure.coerceIn(MIN_EXPOSURE, MAX_EXPOSURE)
    }
}
