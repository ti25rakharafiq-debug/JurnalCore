package com.jurnalcore.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.jurnalcore.di.AppContainer
import com.jurnalcore.domain.AiMode
import com.jurnalcore.domain.ThemeMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(container: AppContainer) {
    val settings by container.settings.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var apiKeyInput by remember { mutableStateOf(container.settings.apiKey()) }
    var showKey by remember { mutableStateOf(false) }
    var modelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    var mlModelReady by remember { mutableStateOf<Boolean?>(null) }
    var downloadingMl by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        mlModelReady = container.ai.translateModelReady()
    }

    val modelPresets = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Pengaturan", fontWeight = FontWeight.Bold) })
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mode Pemrosesan AI", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    AiMode.entries.forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = settings.aiMode == mode,
                                onClick = { container.settings.setMode(mode) }
                            )
                            Column(modifier = Modifier.padding(top = 10.dp)) {
                                Text(mode.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Konfigurasi Gemini API", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (container.ai.onlineReady()) "Status: Siap Online"
                        else if (!settings.hasApiKey) "Status: API Key belum diisi"
                        else if (!container.ai.isNetworkAvailable()) "Status: Offline (tidak ada internet)"
                        else "Status: Mode Offline Only",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("Gemini API Key (AIza...)") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Tampilkan API Key"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            container.settings.setApiKey(apiKeyInput)
                            scope.launch { snackbar.showSnackbar("API Key disimpan terenkripsi") }
                        }) { Text("Simpan Key") }

                        OutlinedButton(
                            enabled = !testing,
                            onClick = {
                                container.settings.setApiKey(apiKeyInput)
                                testing = true
                                testResult = null
                                scope.launch {
                                    testResult = container.ai.testGemini()
                                    testing = false
                                }
                            }
                        ) {
                            if (testing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("Uji Koneksi")
                        }
                    }
                    testResult?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }

                    Text("Model Gemini", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        modelPresets.forEach { preset ->
                            FilterChip(
                                selected = settings.geminiModel == preset,
                                onClick = {
                                    modelInput = preset
                                    container.settings.setGeminiModel(preset)
                                },
                                label = { Text(preset) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = modelInput,
                            onValueChange = { modelInput = it },
                            label = { Text("ID Model") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = {
                            container.settings.setGeminiModel(modelInput)
                            scope.launch { snackbar.showSnackbar("Model disimpan") }
                        }) { Text("Pakai") }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Model Terjemahan Offline (ML Kit EN ↔ ID)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = when (mlModelReady) {
                            true -> "Status: Model bahasa Inggris–Indonesia sudah terunduh dan siap offline."
                            false -> "Status: Belum terunduh (~30 MB). Unduh sekali saat online agar terjemahan berjalan tanpa internet."
                            null -> "Memeriksa status model…"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = !downloadingMl && mlModelReady != true,
                        onClick = {
                            downloadingMl = true
                            scope.launch {
                                try {
                                    container.ai.downloadTranslateModel()
                                    mlModelReady = container.ai.translateModelReady()
                                    snackbar.showSnackbar("Model terjemahan offline siap digunakan")
                                } catch (e: Exception) {
                                    snackbar.showSnackbar("Gagal unduh model: ${e.message}")
                                } finally {
                                    downloadingMl = false
                                }
                            }
                        }
                    ) {
                        if (downloadingMl) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (mlModelReady == true) "Sudah Terpasang" else "Unduh Model Offline")
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tema Tampilan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { tm ->
                            FilterChip(
                                selected = settings.themeMode == tm,
                                onClick = { container.settings.setTheme(tm) },
                                label = { Text(tm.label) }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
