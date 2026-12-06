@file:OptIn(ExperimentalMaterial3Api::class)

package com.jurnalcore.app.ui.export

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.ExportFormat
import com.jurnalcore.parser.ThesisTemplateEngine

private fun styleLabel(style: CitationStyle): String = when (style) {
    CitationStyle.APA_7 -> "APA 7"
    CitationStyle.IEEE -> "IEEE"
    CitationStyle.HARVARD -> "Harvard"
    CitationStyle.CHICAGO -> "Chicago"
    CitationStyle.CUSTOM_THESIS_PRESET -> "Skripsi"
}

@Composable
fun ExportScreen(vm: ExportViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val contract = remember(state.format) { ActivityResultContracts.CreateDocument(state.format.mimeType) }
    val launcher = rememberLauncherForActivityResult(contract) { uri -> if (uri != null) vm.export(uri) }
    val clipboard = LocalClipboardManager.current
    var copiedMsg by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        vm.refreshBibliography()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Daftar Pustaka & Ekspor") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Kembali") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Gaya Sitasi / Daftar Pustaka", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = state.citationOverride == null, onClick = { vm.setCitation(null) }, label = { Text("Sesuai Template") })
                listOf(
                    CitationStyle.APA_7,
                    CitationStyle.IEEE,
                    CitationStyle.HARVARD,
                    CitationStyle.CHICAGO,
                    CitationStyle.CUSTOM_THESIS_PRESET
                ).forEach { style ->
                    FilterChip(
                        selected = state.citationOverride == style,
                        onClick = { vm.setCitation(style) },
                        label = { Text(styleLabel(style)) }
                    )
                }
            }

            // Pratinjau Daftar Pustaka Otomatis langsung di layar
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Daftar Pustaka Otomatis (${state.bibliographyEntries.size} sumber)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (state.bibliographyEntries.isEmpty()) {
                        Text("Belum ada jurnal yang diimpor. Impor PDF terlebih dahulu di halaman utama.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.bibliographyEntries.forEach { entry ->
                                    Text(entry, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(state.bibliographyEntries.joinToString("\n\n")))
                                copiedMsg = "Seluruh daftar pustaka berhasil disalin!"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Salin Semua Daftar Pustaka")
                        }
                        if (copiedMsg.isNotBlank()) {
                            Text(copiedMsg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = state.title,
                onValueChange = vm::setTitle,
                label = { Text("Judul dokumen ekspor") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Format File Ekspor", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { format ->
                    FilterChip(
                        selected = state.format == format,
                        onClick = { vm.setFormat(format) },
                        label = { Text(".${format.extension.uppercase()}") }
                    )
                }
            }

            Text("Template Dokumen", style = MaterialTheme.typography.titleSmall)
            ThesisTemplateEngine.builtInPresets.forEach { preset ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = state.presetId == preset.id, onClick = { vm.setPreset(preset.id) })
                    Text(preset.name, style = MaterialTheme.typography.bodyMedium)
                }
            }

            Button(
                onClick = { launcher.launch(vm.suggestedFileName()) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Simpan & Ekspor Dokumen") }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.message.isNotBlank()) Text(state.message, style = MaterialTheme.typography.bodyMedium)
            Text(
                "Catatan: Jurnal berstatus Inklusi akan diekspor; jika belum ada yang dipilih, seluruh jurnal yang sudah diproses akan disertakan.",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(bottom = 24.dp)
            )
        }
    }
}
