@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.uscbrowser.app.feature.browser.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import com.uscbrowser.app.core.ui.theme.LocalUscBrowserExtraColors
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository
import com.uscbrowser.app.feature.browser.domain.ShortcutEntry
import com.uscbrowser.app.feature.browser.domain.SidebarApp
import com.uscbrowser.app.feature.browser.domain.Tab

/** Favicon from the site's own host (desktop Form1.Favicons fetches the same icon per shortcut). */
@Composable
fun SiteIcon(url: String, name: String, size: Int = 48, modifier: Modifier = Modifier, plain: Boolean = false) {
    val host = BrowsingDataRepository.hostOf(url).removePrefix("web.").removePrefix("m.").removePrefix("music.").let { if (url.contains("music.youtube")) "music.youtube.com" else it }
    Box(
        modifier = modifier.size(size.dp).clip(if (plain) RoundedCornerShape(10.dp) else CircleShape)
            .background(if (plain) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
        if (host.isNotEmpty()) AsyncImage(
            model = "https://www.google.com/s2/favicons?domain=$host&sz=128",
            contentDescription = name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size((if (plain) size else (size * 0.62f).toInt()).dp),
        )
    }
}

/**
 * Port of the desktop ShortcutsForm "speed dial": a soft diagonal gradient built from the theme's two pastel bands,
 * greeting + big clock + date, the pill search box (mic included) and a grid of rounded, shadowed tiles with the
 * site's icon, plus "Añadir sitio". Tiles can be removed with a long press.
 */
@Composable
fun StartPage(
    shortcuts: List<ShortcutEntry>,
    onOpen: (String) -> Unit,
    onSearch: (String) -> Unit,
    onAdd: (name: String, url: String) -> Unit,
    onRemove: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalUscBrowserExtraColors.current
    val surface = MaterialTheme.colorScheme.surface
    var showAdd by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val startVoice = rememberVoiceSearch { onSearch(it) }

    val bg = Brush.linearGradient(
        colors = listOf(
            colors.bandB.copy(alpha = if (colors.dark) 0.22f else 0.34f).compositeOver(surface),
            surface,
            colors.bandA.copy(alpha = if (colors.dark) 0.26f else 0.36f).compositeOver(surface),
        ),
    )

    Column(
        modifier = modifier.fillMaxSize().background(bg).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(56.dp))
        StartClock()
        Spacer(Modifier.height(24.dp))

        // Pill search.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .height(54.dp)
                .shadow(8.dp, RoundedCornerShape(27.dp), ambientColor = colors.border, spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                .clip(RoundedCornerShape(27.dp))
                .background(surface)
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(27.dp))
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Search, null, tint = colors.textIdle, modifier = Modifier.size(22.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) onSearch(query) }),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Buscar o escribir dirección", style = MaterialTheme.typography.bodyLarge, color = colors.textIdle, maxLines = 1)
                        inner()
                    }
                },
            )
            Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = startVoice), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Mic, "Búsqueda por voz", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        }

        Spacer(Modifier.height(32.dp))

        // Tiles.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
        ) {
            shortcuts.forEach { s ->
                var menu by remember { mutableStateOf(false) }
                Box {
                    Tile(label = s.name, onClick = { onOpen(s.url) }, onLongClick = { menu = true }) {
                        SiteIcon(s.url, s.name, 46, plain = true)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(14.dp)) {
                        DropdownMenuItem(
                            text = { Text("Quitar acceso") },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menu = false; onRemove(s.id) },
                        )
                    }
                }
            }
            Tile(label = "Añadir sitio", onClick = { showAdd = true }, onLongClick = {}) {
                Icon(Icons.Default.Add, "Añadir sitio", tint = colors.textIdle, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(48.dp))
    }

    if (showAdd) AddShortcutDialog(onDismiss = { showAdd = false }, onAdd = { n, u -> showAdd = false; onAdd(n, u) })
}

/**
 * Greeting, big clock and date, ticking once a second like the desktop screen. Its own composable so a tick only
 * recomposes the clock, and it stops ticking while the screen is not visible (battery).
 */
@Composable
private fun StartClock() {
    val colors = LocalUscBrowserExtraColors.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = LocalDateTime.now()
                delay(1000 - System.currentTimeMillis() % 1000) // wake once, right when the second changes
            }
        }
    }
    val greeting = when (now.hour) { in 6..11 -> "Buenos días"; in 12..19 -> "Buenas tardes"; else -> "Buenas noches" }
    val date = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", Locale("es", "MX"))).replaceFirstChar { it.uppercase() }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(greeting, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Light)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "%02d:%02d".format(now.hour, now.minute),
                fontSize = 64.sp, fontWeight = FontWeight.Light, color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                ":%02d".format(now.second),
                fontSize = 22.sp, fontWeight = FontWeight.Light, color = colors.textIdle,
                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
            )
        }
        Text(date, style = MaterialTheme.typography.bodyMedium, color = colors.textIdle)
    }
}

/** One rounded, shadowed speed-dial card (desktop SdTile) with its label underneath. */
@Composable
private fun Tile(label: String, onClick: () -> Unit, onLongClick: () -> Unit, icon: @Composable () -> Unit) {
    val colors = LocalUscBrowserExtraColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(92.dp)) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .shadow(6.dp, RoundedCornerShape(22.dp), ambientColor = colors.border, spotColor = colors.border)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Text(
            label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun AddShortcutDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nuevo acceso directo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true)
                OutlinedTextField(url, { url = it }, label = { Text("Dirección") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(name, url) }, enabled = url.isNotBlank()) { Text("Añadir") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Pinned sites (desktop Form1.Sidebar: WhatsApp, Telegram, Messenger…) as a bottom sheet. */
@Composable
fun SidebarSheet(
    apps: List<SidebarApp>,
    onOpen: (String) -> Unit,
    onRemove: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Barra lateral", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (apps.isEmpty()) Text("Nada fijado. Usa «Fijar en barra lateral» en el menú.", modifier = Modifier.padding(16.dp))
        apps.forEach { app ->
            ListItem(
                headlineContent = { Text(app.name) },
                supportingContent = { Text(app.url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { SiteIcon(app.url, app.name, 40) },
                trailingContent = { TextButton(onClick = { onRemove(app.id) }) { Text("Quitar") } },
                modifier = Modifier.combinedClickable(onClick = { onOpen(app.url); onDismiss() }),
            )
        }
        Box(Modifier.padding(bottom = 24.dp))
    }
}

/** Connection/shields summary (desktop SecurityPopup). */
@Composable
fun SecurityDialog(tab: Tab, siteShieldsEnabled: Boolean, onDismiss: () -> Unit) {
    val host = BrowsingDataRepository.hostOf(tab.url)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(host.ifEmpty { "usc browser" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when {
                        tab.isStartPage -> "Página de inicio de usc browser."
                        tab.sslError -> "Conexión no segura: el certificado del sitio no es válido y se bloqueó la carga."
                        tab.isSecure -> "Conexión segura (HTTPS)."
                        else -> "Conexión no segura (HTTP): los datos pueden verse en tránsito."
                    },
                )
                if (!tab.isStartPage) {
                    Text(
                        "Escudos: " + when {
                            !siteShieldsEnabled -> "desactivados para este sitio"
                            !tab.adBlockEnabled -> "desactivados en esta pestaña"
                            else -> "activos · ${tab.blockedCount} bloqueados en esta página"
                        },
                    )
                    if (tab.isIncognito) Text("Pestaña privada: no se guarda historial.")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
