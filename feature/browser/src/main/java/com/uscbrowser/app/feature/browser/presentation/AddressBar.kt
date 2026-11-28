package com.uscbrowser.app.feature.browser.presentation

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uscbrowser.app.core.ui.theme.LocalUscBrowserExtraColors
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository
import com.uscbrowser.app.feature.browser.domain.SuggestionItem
import com.uscbrowser.app.feature.browser.domain.Tab
import com.uscbrowser.app.feature.browser.domain.UserAgentPreset

/** Full text continuing [typed] from [url] (domain first, then with path), or null if the URL doesn't start with it. */
internal fun inlineCompletion(url: String, typed: String): String? {
    val noScheme = if ("://" in typed) url else url.substringAfter("://", url)
    val noWww = if (noScheme.startsWith("www.", ignoreCase = true)) noScheme.drop(4) else noScheme
    val host = noWww.substringBefore('/')
    for (c in listOf(host, noWww.trimEnd('/'), noScheme.trimEnd('/'))) {
        if (c.length > typed.length && c.startsWith(typed, ignoreCase = true)) return typed + c.substring(typed.length)
    }
    return null
}

/** System speech recognizer → text (desktop ShortcutsForm.Voice used Whisper; Android has this built in). */
@Composable
internal fun rememberVoiceSearch(onResult: (String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onResult)
        }
    }
    return {
        runCatching {
            launcher.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
            )
        }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, description: String, enabled: Boolean = true, tint: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    val colors = LocalUscBrowserExtraColors.current
    Box(
        modifier = Modifier.size(38.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = description,
            tint = (tint ?: MaterialTheme.colorScheme.onSurface).let { if (enabled) it else colors.textIdle.copy(alpha = 0.4f) },
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * The desktop panelTop: back / forward / reload, the "pill" omnibox (lock, bookmark star, mic), the Shields button,
 * the visualizer toggle and the ☰ menu with everything secondary. A thin accent line shows load progress.
 */
@Composable
fun BrowserToolbar(
    tab: Tab,
    isBookmarked: Boolean,
    siteShieldsEnabled: Boolean,
    suggestions: List<SuggestionItem>,
    visualizerAvailable: Boolean,
    visualizerVisible: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onTextChanged: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onToggleAdBlock: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleSiteShields: () -> Unit,
    onToggleVisualizer: () -> Unit,
    onOpenSecurity: () -> Unit,
    onSelectUserAgent: (String?) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSidebar: () -> Unit,
    onNewIncognitoTab: () -> Unit,
    onDuplicateTab: () -> Unit,
    onPinToSidebar: () -> Unit,
    onOpenSettings: () -> Unit,
    onHideChrome: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalUscBrowserExtraColors.current
    var field by remember(tab.id) { mutableStateOf(TextFieldValue(if (tab.isStartPage) "" else prettyUrl(tab.url))) }
    val text = field.text
    // True only right after the user APPENDED text: inline completion must never re-appear after a delete or on focus.
    var userTyped by remember(tab.id) { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var uaMenu by remember { mutableStateOf(false) }
    LaunchedEffect(tab.url) {
        if (!focused) field = TextFieldValue(if (tab.isStartPage) "" else prettyUrl(tab.url))
    }
    val startVoice = rememberVoiceSearch { onSubmit(it) }

    // Inline autocomplete (like Chrome / the desktop bar): once the local suggestions for what was just typed are in,
    // fill in the rest of the first bookmark/history match and leave that remainder selected (Backspace drops it).
    LaunchedEffect(suggestions) {
        val v = field
        if (!focused || !userTyped || !v.selection.collapsed || v.selection.end != v.text.length) return@LaunchedEffect
        val typed = v.text
        if (typed.length < 2 || typed.contains(' ')) return@LaunchedEffect
        val completed = suggestions.asSequence().filter { it.isLocal }
            .mapNotNull { inlineCompletion(it.value, typed) }.firstOrNull() ?: return@LaunchedEffect
        field = TextFieldValue(completed, TextRange(typed.length, completed.length))
    }

    Column(modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolButton(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", enabled = tab.canGoBack, onClick = onBack)
            if (tab.canGoForward) ToolButton(Icons.AutoMirrored.Filled.ArrowForward, "Adelante", onClick = onForward)
            ToolButton(if (tab.isLoading) Icons.Default.Close else Icons.Default.Refresh, if (tab.isLoading) "Detener" else "Recargar", onClick = onReload)

            // The pill.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.pill),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.padding(start = 6.dp).size(30.dp).clip(CircleShape).clickable(onClick = onOpenSecurity),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (tab.isSecure || tab.isStartPage) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Seguridad del sitio",
                        tint = if (tab.sslError) MaterialTheme.colorScheme.error else colors.textIdle,
                        modifier = Modifier.size(17.dp),
                    )
                }
                BasicTextField(
                    value = field,
                    onValueChange = { nv ->
                        val prevTyped = if (!field.selection.collapsed && field.selection.end == field.text.length) field.selection.min else field.text.length
                        userTyped = nv.text.length > prevTyped && nv.selection.collapsed && nv.selection.end == nv.text.length
                        field = nv
                        onTextChanged(nv.text)
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onSubmit(text) }),
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp).onFocusChanged {
                        focused = it.isFocused
                        // Editing starts from the full address; the short form is only for reading.
                        userTyped = false
                        if (it.isFocused && !tab.isStartPage) field = TextFieldValue(tab.url) else if (!it.isFocused) field = TextFieldValue(if (tab.isStartPage) "" else prettyUrl(tab.url))
                    },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (text.isEmpty()) Text("Buscar", style = MaterialTheme.typography.bodyMedium, color = colors.textIdle, maxLines = 1)
                            inner()
                        }
                    },
                )
                if (text.isEmpty()) {
                    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = startVoice), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Mic, "Búsqueda por voz", tint = colors.textIdle, modifier = Modifier.size(19.dp))
                    }
                } else if (focused) {
                    Box(Modifier.size(34.dp).clip(CircleShape).clickable { userTyped = false; field = TextFieldValue(""); onTextChanged("") }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, "Borrar", tint = colors.textIdle, modifier = Modifier.size(18.dp))
                    }
                }
                if (!tab.isStartPage) {
                    Box(Modifier.padding(end = 4.dp).size(34.dp).clip(CircleShape).clickable(onClick = onToggleBookmark), contentAlignment = Alignment.Center) {
                        Icon(
                            if (isBookmarked) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Marcador",
                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else colors.textIdle,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            ToolButton(
                Icons.Default.Shield, "AdBlock",
                tint = if (tab.adBlockEnabled && siteShieldsEnabled) colors.adBlockOn else colors.adBlockOff,
                onClick = onToggleAdBlock,
            )
            Box {
                ToolButton(Icons.Default.MoreVert, "Menú") { menu = true }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    val host = BrowsingDataRepository.hostOf(tab.url)
                    if (host.isNotEmpty()) MenuItem(Icons.Default.Shield, if (siteShieldsEnabled) "Desactivar escudos en $host" else "Activar escudos en $host") { menu = false; onToggleSiteShields() }
                    if (visualizerAvailable) MenuItem(Icons.Default.GraphicEq, if (visualizerVisible) "Ocultar visualizador de audio" else "Mostrar visualizador de audio") { menu = false; onToggleVisualizer() }
                    MenuItem(Icons.Default.ViewSidebar, "Barra lateral") { menu = false; onOpenSidebar() }
                    if (!tab.isStartPage) MenuItem(Icons.Default.PushPin, "Fijar en la barra lateral") { menu = false; onPinToSidebar() }
                    MenuItem(Icons.Default.Bookmarks, "Historial y marcadores") { menu = false; onOpenLibrary() }
                    MenuItem(Icons.Default.VisibilityOff, "Nueva pestaña privada") { menu = false; onNewIncognitoTab() }
                    MenuItem(Icons.Default.ContentCopy, "Duplicar pestaña") { menu = false; onDuplicateTab() }
                    MenuItem(Icons.Default.Language, "User-Agent…") { menu = false; uaMenu = true }
                    MenuItem(Icons.Default.KeyboardArrowUp, "Ocultar barra superior") { menu = false; onHideChrome() }
                    MenuItem(Icons.Default.Settings, "Ajustes") { menu = false; onOpenSettings() }
                }
                DropdownMenu(
                    expanded = uaMenu,
                    onDismissRequest = { uaMenu = false },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    UserAgentPreset.entries.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(preset.label, color = if (tab.userAgentOverride == preset.value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                            onClick = { uaMenu = false; onSelectUserAgent(preset.value) },
                        )
                    }
                }
            }
        }

        // Load progress / bottom border line of the toolbar.
        if (tab.isLoading) {
            LinearProgressIndicator(
                progress = { tab.loadProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = colors.border,
            )
        } else {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
        }

        if (focused && suggestions.isNotEmpty()) {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    suggestions.forEach { s ->
                        Text(
                            s.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { field = TextFieldValue(s.value); onSubmit(s.value) }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

/** "https://www.example.com/path?x" → "example.com/path?x" — what the pill shows while it isn't being edited. */
internal fun prettyUrl(url: String): String = url.removePrefix("https://").removePrefix("http://").removePrefix("www.").removeSuffix("/")
