package com.uscbrowser.app.feature.visualizer.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlin.math.min

/**
 * Spectrum bars floating over the bottom of the WebView, shown only when the user has enabled the
 * visualizer in settings AND turned it on via BrowserScreen's BottomToolbar button (the on/off
 * switch that used to live in this panel's own header moved there instead — a single show/hide
 * control makes more sense next to the other toolbar buttons than a switch buried in the overlay
 * it controls). Reads audio straight from the page's own Web Audio graph (see
 * VisualizerScript) — no OS permission or screen-share consent needed. Must be placed inside the
 * same Box as WebViewContainer (aligned to the bottom) rather than as a Column sibling: a
 * weight()-based Column doesn't reliably reflow the WebView (an AndroidView) when this
 * composable's height changes asynchronously — e.g. isEnabledInSettings flipping true a frame
 * after DataStore's first emission — the WebView keeps its full-height box and this row ends up
 * painted over its top edge instead of docked at the bottom.
 *
 * The panel background can't do a true backdrop blur of the page behind it — WebView renders on
 * its own hardware surface outside Compose's draw tree, the same reason it used to paint over this
 * overlay before it was docked inside the WebView's Box (see above). Modifier.blur only blurs
 * content Compose itself drew, so the "glass" look here blurs a gradient scrim of our own instead.
 */
@Composable
fun VisualizerOverlay(
    modifier: Modifier = Modifier,
    viewModel: VisualizerViewModel = hiltViewModel(),
) {
    val enabledInSettings by viewModel.isEnabledInSettings.collectAsState()
    val isCapturing by viewModel.isCapturing.collectAsState()
    if (!enabledInSettings || !isCapturing) return

    // Frames arrive ~30x/s: only the Canvas draw block reads them (invalidating just the draw), not the whole overlay.
    val frameState = viewModel.frame.collectAsState()
    val hasFrame by remember { derivedStateOf { frameState.value != null } }
    val error by viewModel.captureError.collectAsState()

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .blur(28.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.22f))
                .padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = error ?: "Visualizador de audio",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                // Same × as the floating player: closes the panel (the menu switches it back on).
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClick = viewModel::stop),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Cerrar visualizador",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            if (hasFrame) {
                val huePhase = remember { floatArrayOf(0f) }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(128.dp),
                ) {
                    val f = frameState.value ?: return@Canvas
                    drawPartySpectrum(f.bars, f.peaks, huePhase)
                }
            }
        }
    }
}

/**
 * Same visual language as the desktop AudioVisualizerPanel: a hue sweep across the bar row that
 * drifts over time (PartyHue/_colorPhase), a low->mid->high vertical gradient per bar, a bright
 * peak-hold cap, and a fading reflection below the baseline. barFallSpeed already makes bars fall
 * with acceleration (BarShaper) — the peak cap here is what makes that "gravity" visible instead
 * of implicit in the numbers.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPartySpectrum(
    bars: FloatArray,
    peaks: FloatArray,
    huePhase: FloatArray,
) {
    val barCount = bars.size
    if (barCount == 0) return

    val avgEnergy = bars.average().toFloat()
    huePhase[0] = (huePhase[0] + 1.0f + avgEnergy * 4f) % 360f
    val rotation = huePhase[0]

    val gap = 2f
    val slotWidth = (size.width - gap * (barCount + 1)) / barCount
    val barWidth = (slotWidth * 0.72f).coerceAtLeast(1f)
    val baseline = size.height * 0.7f
    val barAreaHeight = (baseline - 4f).coerceAtLeast(1f)
    val reflectionMaxHeight = (size.height - baseline - 2f).coerceAtLeast(0f)

    for (i in 0 until barCount) {
        val xFraction = if (barCount <= 1) 0f else i / (barCount - 1f)
        val hue = (300f + xFraction * 240f + rotation) % 360f
        val colorLow = hsv(hue, 0.65f, 0.35f)
        val colorMid = hsv(hue, 0.85f, 0.65f)
        val colorHigh = hsv(hue, 0.9f, 1.0f)
        val colorPeak = hsv(hue, 0.25f, 1.0f)

        val x = gap + i * (slotWidth + gap) + (slotWidth - barWidth) / 2f
        val barHeight = (bars[i].coerceIn(0f, 1f) * barAreaHeight).coerceAtLeast(2f)
        val y = baseline - barHeight

        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(0f to colorLow, 0.55f to colorMid, 1f to colorHigh),
                startY = baseline,
                endY = y,
            ),
            topLeft = Offset(x, y),
            size = Size(barWidth, barHeight),
        )

        val peakValue = peaks.getOrElse(i) { bars[i] }.coerceIn(0f, 1f)
        val peakY = baseline - peakValue * barAreaHeight
        drawRect(
            color = colorPeak.copy(alpha = 0.92f),
            topLeft = Offset(x, peakY - 1.5f),
            size = Size(barWidth, 2.5f),
        )

        val reflectionHeight = min(reflectionMaxHeight, barHeight * 0.55f)
        if (reflectionHeight > 1f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(colorHigh.copy(alpha = 0.35f), colorHigh.copy(alpha = 0f)),
                    startY = baseline,
                    endY = baseline + reflectionHeight,
                ),
                topLeft = Offset(x, baseline + 1f),
                size = Size(barWidth, reflectionHeight),
            )
        }
    }
}

private fun hsv(hue: Float, saturation: Float, value: Float): Color =
    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))
