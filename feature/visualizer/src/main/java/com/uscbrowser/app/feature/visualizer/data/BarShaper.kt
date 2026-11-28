package com.uscbrowser.app.feature.visualizer.data

import com.uscbrowser.app.feature.visualizer.domain.VisualizerFrame
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Same auto-gain + attack/release + peak-hold shaping as the desktop AudioVisualizerPanel, just
 * fed bars the browser's own AnalyserNode already log-banded in JS (see VisualizerScript) instead
 * of raw FFT magnitudes — WebAudioCaptureController no longer does its own FFT, the AnalyserNode
 * running inside the page replaces that.
 */
class BarShaper(private val barCount: Int = BAR_COUNT) {
    private val barValues = FloatArray(barCount)
    private val barFallSpeed = FloatArray(barCount)
    private val barPeaks = FloatArray(barCount)
    private val boosted = FloatArray(barCount)
    private var gainCeiling = MIN_GAIN_CEILING

    // Real music's energy skews heavily toward bass/low-mid (a pink-noise-like 1/f rolloff), so
    // feeding the log-spaced bars raw leaves the left side doing all the visible moving and the
    // right side looking flat/static instead of reactive — reads as a fixed gradient, not a
    // spectrum. Ramps a boost from 1x at the lowest bar up to ~2.4x at the highest (eased with
    // pow(0.85) so the very top few — mostly hiss/noise — don't get over-amplified) to compensate,
    // the same tilt correction real spectrum analyzers apply to display pink noise as flat.
    private val tiltGain = FloatArray(barCount) { i ->
        val fraction = i.toFloat() / (barCount - 1).coerceAtLeast(1)
        1f + fraction.pow(0.85f) * 1.4f
    }

    fun shape(raw: FloatArray): VisualizerFrame {
        var peakMagnitude = 0f
        for (bar in 0 until barCount) {
            val v = raw.getOrElse(bar) { 0f } * tiltGain[bar]
            boosted[bar] = v
            if (v > peakMagnitude) peakMagnitude = v
        }
        gainCeiling = max(peakMagnitude, gainCeiling * 0.985f)
        gainCeiling = max(gainCeiling, MIN_GAIN_CEILING)

        for (bar in 0 until barCount) {
            var normalized = min(boosted[bar] / gainCeiling, 1f)
            normalized = normalized.pow(0.6f)

            if (normalized >= barValues[bar]) {
                barValues[bar] = normalized
                barFallSpeed[bar] = 0f
            } else {
                barFallSpeed[bar] += 0.006f
                barValues[bar] = max(normalized, barValues[bar] - barFallSpeed[bar])
            }

            barPeaks[bar] = if (normalized > barPeaks[bar]) normalized else max(0f, barPeaks[bar] - 0.022f)
        }

        return VisualizerFrame(bars = barValues.copyOf(), peaks = barPeaks.copyOf())
    }

    fun reset() {
        barValues.fill(0f)
        barFallSpeed.fill(0f)
        barPeaks.fill(0f)
        gainCeiling = MIN_GAIN_CEILING
    }

    companion object {
        const val BAR_COUNT = 48
        const val MIN_GAIN_CEILING = 0.05f
    }
}
