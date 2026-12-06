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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jurnalcore.citation.CitationFormatter
import com.jurnalcore.citation.SAMPLE_PAPER
import com.jurnalcore.di.AppContainer
import com.jurnalcore.domain.CustomTemplate
import com.jurnalcore.domain.ScreeningStage
import com.jurnalcore.domain.numbered
import com.jurnalcore.exporter.ExportBuilders
import com.jurnalcore.ui.components.EmptyStateCard
import com.jurnalcore.ui.components.ExportDialog
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CitationScreen(container: AppContainer) {
    val papers by container.papers.papers.collectAsState()
    val settings by container.settings.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var onlyIncluded by remember { mutableStateOf(false) }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }

    val items = remember(papers, onlyIncluded) {
        val src = if (onlyIncluded) papers.filter { it.stage == ScreeningStage.INCLUDED } else papers
        src.numbered()
    }

    val formattedList = remember(items, settings.citationStyleId, settings.templates) {
        items.map { (no, paper) ->
            Triple(no, paper, CitationFormatter.format(paper, settings.citationStyleId, settings.templates, no))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sitasi & Daftar Pustaka", fontWeight = FontWeight.Bold) },
                actions = {
                    if (formattedList.isNotEmpty()) {
                        IconButton(onClick = {
                            val allText = formattedList.joinToString("\n\n") { it.third.bibliography.replace("*", "") }
                            clipboard.setText(AnnotatedString(allText))
                            scope.launch { snackbar.showSnackbar("Semua daftar pustaka disalin") }
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Salin semua")
                        }
                        IconButton(onClick = { showExportDialog = true }) {
                            Icon(Icons.Default.FileDownload, contentDescription = "Ekspor")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Pilih Gaya Sitasi", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CitationFormatter.BUILTIN.forEach { (id, label) ->
                    FilterChip(
                        selected = settings.citationStyleId == id,
                        onClick = { container.settings.setCitationStyle(id) },
                        label = { Text(label) }
                    )
                }
                settings.templates.forEach { tpl ->
                    val cid = "custom:${tpl.id}"
                    FilterChip(
                        selected = settings.citationStyleId == cid,
                        onClick = { container.settings.setCitationStyle(cid) },
                        label = { Text(tpl.name) },
                        trailingIcon = {
                            IconButton(
                                onClick = { container.settings.deleteTemplate(tpl.id) },
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Hapus template", modifier = Modifier.size(14.dp))
                            }
                        }
                    )
                }
                AssistChip(
                    onClick = { showTemplateDialog = true },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Template Kampus") }
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !onlyIncluded,
                    onClick = { onlyIncluded = false },
                    label = { Text("Semua (${papers.size})") }
                )
                FilterChip(
                    selected = onlyIncluded,
                    onClick = { onlyIncluded = true },
                    label = { Text("Hanya Included (${papers.count { it.stage == ScreeningStage.INCLUDED }})") }
                )
            }

            if (formattedList.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Default.FormatQuote,
                    title = "Belum ada referensi",
                    subtitle = "Impor PDF jurnal terlebih dahulu untuk memformat sitasi dalam teks dan daftar pustaka secara otomatis."
                )
            } else {
                formattedList.forEach { (_, _, cite) ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "In-text: ${cite.inText}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(cite.inText))
                                    scope.launch { snackbar.showSnackbar("In-text disalin") }
                                }) { Text("Salin In-Text") }
                            }
                            Text(cite.bibliography.replace("*", ""), style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(cite.bibliography.replace("*", "")))
                                scope.launch { snackbar.showSnackbar("Daftar pustaka disalin") }
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Salin Referensi")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showTemplateDialog) {
        CustomTemplateDialog(
            onDismiss = { showTemplateDialog = false },
            onSave = { tpl ->
                container.settings.saveTemplate(tpl)
                container.settings.setCitationStyle("custom:${tpl.id}")
                showTemplateDialog = false
            }
        )
    }

    if (showExportDialog) {
        ExportDialog(
            title = "Ekspor Daftar Pustaka",
            defaultFileName = "Daftar_Pustaka",
            onDismiss = { showExportDialog = false },
            onConfirm = { fmt, name ->
                val doc = ExportBuilders.bibliography(items, settings.citationStyleId, settings.templates)
                container.exporter.export(doc, fmt, name)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomTemplateDialog(
    onDismiss: () -> Unit,
    onSave: (CustomTemplate) -> Unit
) {
    var name by remember { mutableStateOf("Gaya Skripsi Kampus") }
    var example by remember { mutableStateOf("") }
    var bibPattern by remember { mutableStateOf("{authors} ({year}). {title}. *{journal}*, {volume}({issue}), {pages}.") }
    var inTextPattern by remember { mutableStateOf("({authorsLast}, {year})") }

    val preview = remember(bibPattern, inTextPattern) {
        val bib = CitationFormatter.applyTemplate(bibPattern, SAMPLE_PAPER, 1).replace("*", "")
        val inTxt = CitationFormatter.applyTemplate(inTextPattern, SAMPLE_PAPER, 1)
        "$inTxt — $bib"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Template Sitasi Kustom") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Gaya") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = example,
                    onValueChange = { example = it },
                    label = { Text("Tempel contoh daftar pustaka kampus (opsional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    enabled = example.isNotBlank(),
                    onClick = { bibPattern = CitationFormatter.inferPattern(example) }
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Deteksi Pola Otomatis")
                }
                OutlinedTextField(
                    value = bibPattern,
                    onValueChange = { bibPattern = it },
                    label = { Text("Pola Daftar Pustaka") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = inTextPattern,
                    onValueChange = { inTextPattern = it },
                    label = { Text("Pola Sitasi Dalam Teks") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Token tersedia (ketuk untuk menyisipkan):", style = MaterialTheme.typography.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CitationFormatter.TOKENS.forEach { tok ->
                        AssistChip(
                            onClick = { bibPattern += " $tok" },
                            label = { Text(tok, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text("Pratinjau:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text(preview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    CustomTemplate(
                        id = UUID.randomUUID().toString(),
                        name = name.trim().ifBlank { "Kustom" },
                        bibPattern = bibPattern.trim(),
                        inTextPattern = inTextPattern.trim(),
                        example = example.trim()
                    )
                )
            }) { Text("Simpan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
