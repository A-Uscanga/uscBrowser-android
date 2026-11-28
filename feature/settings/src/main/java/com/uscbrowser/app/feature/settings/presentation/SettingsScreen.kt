@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.uscbrowser.app.feature.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.uscbrowser.app.core.ui.theme.AppThemePreset
import com.uscbrowser.app.core.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Section("Privacidad") {
                SettingRow(
                    title = "AdBlock activado por defecto",
                    subtitle = "Aplica a las pestañas nuevas; cada pestaña y cada sitio pueden anularlo",
                    checked = settings.adBlockEnabledByDefault,
                    onCheckedChange = viewModel::setAdBlockEnabledByDefault,
                )
            }

            Section("Reproducción") {
                SettingRow(
                    title = "Reproductor flotante",
                    subtitle = "Muestra portada, título y controles de lo que suena, estés en la pestaña que estés, " +
                        "y los controles en la notificación y la pantalla de bloqueo",
                    checked = settings.nowPlayingBarEnabled,
                    onCheckedChange = viewModel::setNowPlayingBarEnabled,
                )
                SettingRow(
                    title = "Visualizador de audio",
                    subtitle = "Barras que reaccionan a la música. No funciona en sitios que restringen el análisis de su audio",
                    checked = settings.visualizerEnabled,
                    onCheckedChange = viewModel::setVisualizerEnabled,
                )
            }

            Section("Apariencia") {
                Text("Tema", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppThemePreset.entries.filter { it != AppThemePreset.CLARO && it != AppThemePreset.OSCURO }.forEach { preset ->
                        ThemeSwatch(preset, selected = settings.accent == preset) { viewModel.setAccent(preset) }
                    }
                    ThemeSwatch(AppThemePreset.CLARO, selected = settings.accent == AppThemePreset.CLARO) { viewModel.setAccent(AppThemePreset.CLARO) }
                    ThemeSwatch(AppThemePreset.OSCURO, selected = settings.accent == AppThemePreset.OSCURO) { viewModel.setAccent(AppThemePreset.OSCURO) }
                }
                if (settings.accent == AppThemePreset.SISTEMA) {
                    Text("Modo", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.label()) },
                            )
                        }
                    }
                }
            }

            Section("Acerca de") { About() }
        }
    }
}

@Composable
private fun About() {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("UscBrowser $version", style = MaterialTheme.typography.titleMedium)
        Text("Autor: J.Uscanga", style = MaterialTheme.typography.bodyLarge)
        Text(
            "Navegador con bloqueo de anuncios y rastreadores, reproducción en segundo plano y controles para el auto.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Código abierto bajo licencia MIT · github.com/A-Uscanga/uscBrowser-android",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Listas de filtros: EasyList, EasyPrivacy, uBlock Origin y Brave, de sus respectivos autores.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "Sistema"
    ThemeMode.LIGHT -> "Claro"
    ThemeMode.DARK -> "Oscuro"
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

/** Mini preview of a theme: its surface with the accent dot and the two start-screen bands. */
@Composable
private fun ThemeSwatch(preset: AppThemePreset, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp).clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(preset.surface)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else preset.border,
                    shape = RoundedCornerShape(14.dp),
                ),
        ) {
            Row(Modifier.align(Alignment.TopStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(width = 22.dp, height = 8.dp).clip(RoundedCornerShape(4.dp)).background(preset.tabStrip))
                Box(Modifier.size(width = 22.dp, height = 8.dp).clip(RoundedCornerShape(4.dp)).background(preset.pill))
            }
            Row(Modifier.align(Alignment.BottomStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(preset.accent))
                Box(Modifier.size(14.dp).clip(CircleShape).background(preset.bandA))
                Box(Modifier.size(14.dp).clip(CircleShape).background(preset.bandB))
            }
        }
        Text(preset.label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
