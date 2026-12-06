package com.jurnalcore.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jurnalcore.citation.AuthorUtil
import com.jurnalcore.di.AppContainer
import com.jurnalcore.domain.Paper
import com.jurnalcore.domain.ScreeningStage
import com.jurnalcore.domain.numbered
import com.jurnalcore.ui.components.EmptyStateCard
import com.jurnalcore.ui.components.ImportProgressCard
import com.jurnalcore.ui.components.StageChip

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(container: AppContainer) {
    val papers by container.papers.papers.collectAsState()
    val progress by container.importManager.progress.collectAsState()

    var query by remember { mutableStateOf("") }
    var stageFilter by remember { mutableStateOf<ScreeningStage?>(null) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var batchStageDialog by remember { mutableStateOf(false) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) container.importManager.import(uris)
    }

    val numbered = remember(papers) { papers.numbered() }
    val filtered = remember(numbered, query, stageFilter) {
        val q = query.trim().lowercase()
        numbered.filter { (_, p) ->
            val matchStage = stageFilter == null || p.stage == stageFilter
            val matchQuery = q.isEmpty() ||
                p.title.lowercase().contains(q) ||
                p.authors.any { it.lowercase().contains(q) } ||
                p.journal.lowercase().contains(q) ||
                p.keywords.any { it.lowercase().contains(q) } ||
                p.methodType.lowercase().contains(q)
            matchStage && matchQuery
        }
    }

    Scaffold(
        topBar = {
            if (selectedIds.isNotEmpty()) {
                TopAppBar(
                    title = { Text("${selectedIds.size} dipilih") },
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Default.Close, contentDescription = "Batal pilih")
                        }
                    },
                    actions = {
                        TextButton(onClick = { batchStageDialog = true }) { Text("Tahap") }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Hapus")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text("JurnalCore", fontWeight = FontWeight.Bold)
                            Text(
                                "${papers.size} jurnal • ${papers.count { it.stage == ScreeningStage.INCLUDED }} dimasukkan",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { pdfLauncher.launch(arrayOf("application/pdf")) },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Impor PDF") }
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ImportProgressCard(
                progress = progress,
                onCancel = { container.importManager.cancel() },
                onDismiss = { container.importManager.clearNotices() }
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Cari judul, penulis, jurnal, kata kunci…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Hapus pencarian")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = stageFilter == null,
                        onClick = { stageFilter = null },
                        label = { Text("Semua (${papers.size})") }
                    )
                }
                items(ScreeningStage.entries) { st ->
                    val count = papers.count { it.stage == st }
                    FilterChip(
                        selected = stageFilter == st,
                        onClick = { stageFilter = if (stageFilter == st) null else st },
                        label = { Text("${st.label} ($count)") }
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = if (papers.isEmpty()) "Pustaka masih kosong" else "Tidak ada jurnal yang cocok",
                    subtitle = if (papers.isEmpty()) "Impor satu atau banyak file PDF jurnal sekaligus untuk ekstraksi OCR, metadata, ringkasan, dan sitasi otomatis."
                    else "Ubah kata kunci pencarian atau filter tahap screening.",
                    actionLabel = if (papers.isEmpty()) "Pilih File PDF" else null,
                    onAction = if (papers.isEmpty()) ({ pdfLauncher.launch(arrayOf("application/pdf")) }) else null
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.second.id }) { (no, paper) ->
                        val isSelected = paper.id in selectedIds
                        PaperListCard(
                            no = no,
                            paper = paper,
                            selectionMode = selectedIds.isNotEmpty(),
                            selected = isSelected,
                            onClick = {
                                if (selectedIds.isNotEmpty()) {
                                    selectedIds = if (isSelected) selectedIds - paper.id else selectedIds + paper.id
                                } else {
                                    container.activePaperId.value = paper.id
                                }
                            },
                            onLongClick = {
                                selectedIds = if (isSelected) selectedIds - paper.id else selectedIds + paper.id
                            }
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus ${selectedIds.size} jurnal?") },
            text = { Text("Data ringkasan, terjemahan, dan metadata jurnal terpilih akan dihapus dari pustaka lokal.") },
            confirmButton = {
                Button(onClick = {
                    container.papers.remove(selectedIds)
                    selectedIds = emptySet()
                    confirmDelete = false
                }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Batal") }
            }
        )
    }

    if (batchStageDialog) {
        AlertDialog(
            onDismissRequest = { batchStageDialog = false },
            title = { Text("Ubah Tahap Screening (${selectedIds.size} jurnal)") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScreeningStage.entries.forEach { st ->
                        AssistChip(
                            onClick = {
                                container.papers.updateMany(selectedIds) { it.copy(stage = st) }
                                selectedIds = emptySet()
                                batchStageDialog = false
                            },
                            label = { Text(st.label) }
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { batchStageDialog = false }) { Text("Tutup") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PaperListCard(
    no: Int,
    paper: Paper,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
                Spacer(Modifier.width(4.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "[$no] ${paper.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${AuthorUtil.short(paper)} (${paper.year ?: "n.d."})" +
                        if (paper.journal.isNotBlank()) " • ${paper.journal}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StageChip(paper.stage)
                    AssistChip(
                        onClick = {},
                        enabled = false,
                        label = { Text(paper.methodType, style = MaterialTheme.typography.labelSmall) }
                    )
                    if (paper.summary != null) {
                        AssistChip(
                            onClick = {},
                            enabled = false,
                            leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Ringkas", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    if (paper.duplicateOf != null) {
                        AssistChip(
                            onClick = {},
                            enabled = false,
                            leadingIcon = { Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Mirip duplikat", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }
    }
}
