package com.uscbrowser.app.feature.browser.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uscbrowser.app.core.ui.theme.LocalUscBrowserExtraColors
import com.uscbrowser.app.feature.browser.domain.Tab

/**
 * Port of the desktop FlatTabControl look: a darker strip behind the tabs, the active tab merges with the toolbar
 * below it (same surface color, rounded top corners), idle tabs sit flat on the strip with dimmer text, each tab has
 * the site's favicon, and a "+" at the end.
 */
@Composable
fun TabStrip(
    tabs: List<Tab>,
    activeTabId: String?,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalUscBrowserExtraColors.current
    val listState = rememberLazyListState()
    LaunchedEffect(activeTabId, tabs.size) {
        val i = tabs.indexOfFirst { it.id == activeTabId }
        if (i >= 0) listState.animateScrollToItem(i)
    }

    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth().background(colors.tabStrip).padding(top = 6.dp, start = 6.dp, end = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        items(tabs, key = { it.id }) { tab ->
            TabChip(
                tab = tab,
                isActive = tab.id == activeTabId,
                canClose = true,
                onSelect = { onSelectTab(tab.id) },
                onClose = { onCloseTab(tab.id) },
            )
        }
        item {
            Box(
                modifier = Modifier
                    .padding(start = 4.dp, bottom = 4.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onNewTab),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Nueva pestaña", tint = colors.textIdle, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun TabChip(
    tab: Tab,
    isActive: Boolean,
    canClose: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalUscBrowserExtraColors.current
    val shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
    Row(
        modifier = Modifier
            .padding(end = 2.dp)
            .height(36.dp)
            .widthIn(min = 96.dp, max = 190.dp)
            .clip(shape)
            .background(if (isActive) MaterialTheme.colorScheme.surfaceVariant else colors.tabStrip)
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tab.isIncognito) {
            Icon(Icons.Default.VisibilityOff, null, tint = colors.textIdle, modifier = Modifier.size(16.dp))
        } else if (tab.isStartPage) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        } else {
            SiteIcon(url = tab.url, name = tab.title.ifBlank { tab.url }, size = 16)
        }
        Text(
            text = if (tab.isStartPage) "Nueva pestaña" else tab.title.ifBlank { tab.url },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isActive) MaterialTheme.colorScheme.onSurface else colors.textIdle,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        if (canClose) {
            Box(
                modifier = Modifier.size(24.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Close, contentDescription = "Cerrar pestaña", tint = colors.textIdle, modifier = Modifier.size(14.dp))
            }
        }
    }
}
