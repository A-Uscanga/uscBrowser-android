@file:OptIn(ExperimentalMaterial3Api::class)

package com.uscbrowser.app.feature.browser.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository
import com.uscbrowser.app.feature.browser.data.BrowsingDataRepository.ClearKind
import com.uscbrowser.app.feature.browser.domain.BrowsingEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val data: BrowsingDataRepository,
    private val pool: WebViewPool,
) : ViewModel() {
    val bookmarks: StateFlow<List<BrowsingEntry>> = data.bookmarks
    private val _history = MutableStateFlow<List<BrowsingEntry>>(emptyList())
    val history: StateFlow<List<BrowsingEntry>> = _history

    fun search(filter: String) {
        viewModelScope.launch { _history.value = data.searchHistory(filter) }
    }

    fun deleteHistory(id: Long, filter: String) {
        viewModelScope.launch { data.deleteHistory(id); search(filter) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { data.deleteBookmark(id) }
    }

    fun clear(kinds: Set<ClearKind>, filter: String) {
        viewModelScope.launch { data.clear(kinds) { pool.clearCaches() }; search(filter) }
    }
}

/** Historial + marcadores + borrar datos de navegación (desktop BrowsingDataForm). */
@Composable
fun LibraryScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val history by viewModel.history.collectAsState()
    val bookmarks by viewModel.bookmarks.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var filter by remember { mutableStateOf("") }
    var showClear by remember { mutableStateOf(false) }

    LaunchedEffect(filter) { viewModel.search(filter) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Historial y marcadores") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = { IconButton(onClick = { showClear = true }) { Icon(Icons.Default.Delete, "Borrar datos de navegación") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Historial") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Marcadores") })
            }
            if (tab == 0) {
                OutlinedTextField(
                    value = filter, onValueChange = { filter = it }, singleLine = true,
                    placeholder = { Text("Buscar en el historial") },
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                )
            }
            val rows = if (tab == 0) history else bookmarks
            if (rows.isEmpty()) {
                Text(
                    if (tab == 0) "Sin historial" else "Aún no hay marcadores. Usa la ★ de la barra de direcciones.",
                    modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.id }) { e ->
                    EntryRow(
                        entry = e, showTime = tab == 0,
                        onClick = { onOpenUrl(e.url) },
                        onDelete = { if (tab == 0) viewModel.deleteHistory(e.id, filter) else viewModel.deleteBookmark(e.id) },
                    )
                }
            }
        }
    }

    if (showClear) ClearDataDialog(
        onDismiss = { showClear = false },
        onConfirm = { kinds -> showClear = false; viewModel.clear(kinds, filter) },
    )
}

@Composable
private fun EntryRow(entry: BrowsingEntry, showTime: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            val sub = if (showTime) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.whenMillis)) + " · " + entry.url else entry.url
            Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Close, "Eliminar") }
    }
}

@Composable
private fun ClearDataDialog(onDismiss: () -> Unit, onConfirm: (Set<ClearKind>) -> Unit) {
    var selected by remember { mutableStateOf(setOf(ClearKind.HISTORY, ClearKind.CACHE)) }
    val labels = listOf(
        ClearKind.HISTORY to "Historial de navegación",
        ClearKind.COOKIES to "Cookies (cierra sesiones)",
        ClearKind.CACHE to "Caché de imágenes y archivos",
        ClearKind.SITE_DATA to "Datos de sitios (almacenamiento local)",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Borrar datos de navegación") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                labels.forEach { (kind, label) ->
                    Row(Modifier.fillMaxWidth().clickable {
                        selected = if (kind in selected) selected - kind else selected + kind
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = kind in selected, onCheckedChange = null)
                        Text(label, Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }, enabled = selected.isNotEmpty()) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
