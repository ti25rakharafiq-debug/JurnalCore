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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.ExportFormat
import com.jurnalcore.parser.ThesisTemplateEngine

@Composable
fun ExportScreen(vm: ExportViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val contract = remember(state.format) { ActivityResultContracts.CreateDocument(state.format.mimeType) }
    val launcher = rememberLauncherForActivityResult(contract) { uri -> if (uri != null) vm.export(uri) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Export") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = state.title,
                onValueChange = vm::setTitle,
                label = { Text("Document title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )

            Text("Format", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { format ->
                    FilterChip(
                        selected = state.format == format,
                        onClick = { vm.setFormat(format) },
                        label = { Text(".${format.extension}") }
                    )
                }
            }

            Text("Template preset", style = MaterialTheme.typography.titleSmall)
            ThesisTemplateEngine.builtInPresets.forEach { preset ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = state.presetId == preset.id, onClick = { vm.setPreset(preset.id) })
                    Text(preset.name, style = MaterialTheme.typography.bodyMedium)
                }
            }

            Text("Citation style", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = state.citationOverride == null, onClick = { vm.setCitation(null) }, label = { Text("From preset") })
                listOf(CitationStyle.APA_7, CitationStyle.IEEE, CitationStyle.HARVARD, CitationStyle.CHICAGO).forEach { style ->
                    FilterChip(
                        selected = state.citationOverride == style,
                        onClick = { vm.setCitation(style) },
                        label = { Text(style.name.replace('_', ' ')) }
                    )
                }
            }

            Button(
                onClick = { launcher.launch(vm.suggestedFileName()) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Export document") }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.message.isNotBlank()) Text(state.message, style = MaterialTheme.typography.bodyMedium)
            Text(
                "Included studies are exported; when none are marked as included yet, all processed papers are used.",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
