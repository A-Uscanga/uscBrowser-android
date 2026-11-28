package com.uscbrowser.app.feature.browser.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.uscbrowser.app.core.ui.theme.LocalUscBrowserExtraColors

/**
 * Floating player (desktop MediaFloatForm) sized for a phone and for use at a glance: cover, title and artist on top,
 * a seek bar with times, and a row of BIG controls — previous, a large filled play/pause, next. Tapping the cover or
 * title jumps to the tab that is playing; the × hides it until something plays again.
 */
@Composable
fun NowPlayingBar(
    modifier: Modifier = Modifier,
    onJumpToSource: (tabId: String) -> Unit = {},
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val enabledInSettings by viewModel.isEnabledInSettings.collectAsState()
    if (!enabledInSettings) return

    val info by viewModel.current.collectAsState()
    val current = info ?: return
    val colors = LocalUscBrowserExtraColors.current

    var dragging by remember { mutableStateOf<Float?>(null) }
    val hasProgress = current.durationMs > 0
    val fraction = if (hasProgress) (current.positionMs.toFloat() / current.durationMs).coerceIn(0f, 1f) else 0f
    val shownMs = ((dragging ?: fraction) * current.durationMs).toLong()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
    ) {
        // Cover + title/artist (+ close).
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onJumpToSource(current.tabId) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = current.artworkUrl,
                    contentDescription = null,
                    modifier = Modifier.size(60.dp).clip(RoundedCornerShape(12.dp)).background(colors.pill),
                )
                Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(
                        current.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(current.artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.textIdle)
                }
            }
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = viewModel::dismiss), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, contentDescription = "Cerrar reproductor", tint = colors.textIdle, modifier = Modifier.size(22.dp))
            }
        }

        // Seek bar with times.
        if (hasProgress) {
            var widthPx by remember { mutableStateOf(1f) }
            val shown = dragging ?: fraction
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, end = 8.dp)
                    .fillMaxWidth()
                    .height(28.dp)
                    .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(Unit) { detectTapGestures { o -> viewModel.seek((o.x / widthPx).toDouble().coerceIn(0.0, 1.0)) } }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { o -> dragging = (o.x / widthPx).coerceIn(0f, 1f) },
                            onDragEnd = { dragging?.let { viewModel.seek(it.toDouble()) }; dragging = null },
                            onDragCancel = { dragging = null },
                        ) { change, _ -> dragging = (change.position.x / widthPx).coerceIn(0f, 1f) }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)))
                Box(Modifier.fillMaxWidth(shown).height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
            }
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(shownMs), style = MaterialTheme.typography.labelSmall, color = colors.textIdle)
                Text(formatTime(current.durationMs), style = MaterialTheme.typography.labelSmall, color = colors.textIdle)
            }
        }

        // Big controls.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BigButton(Icons.Default.SkipPrevious, "Anterior", size = 64.dp, iconSize = 40.dp, enabled = current.canSkipPrevious, onClick = viewModel::previous)
            BigButton(
                if (current.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (current.isPlaying) "Pausar" else "Reproducir",
                size = 76.dp, iconSize = 46.dp, filled = true, onClick = viewModel::togglePlayPause,
            )
            BigButton(Icons.Default.SkipNext, "Siguiente", size = 64.dp, iconSize = 40.dp, enabled = current.canSkipNext, onClick = viewModel::next)
        }
    }
}

@Composable
private fun BigButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    iconSize: Dp,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalUscBrowserExtraColors.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (filled) MaterialTheme.colorScheme.primary else colors.pill)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = description, modifier = Modifier.size(iconSize),
            tint = when {
                filled -> MaterialTheme.colorScheme.onPrimary
                enabled -> MaterialTheme.colorScheme.onSurface
                else -> colors.textIdle.copy(alpha = 0.4f)
            },
        )
    }
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
