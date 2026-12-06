@file:OptIn(ExperimentalMaterial3Api::class)

package com.jurnalcore.app.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jurnalcore.app.ui.Routes
import com.jurnalcore.app.ui.settings.VoiceUiState
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.PaperSort
import com.jurnalcore.domain.model.PaperSummary
import com.jurnalcore.domain.model.ProcessingStatus

private fun sortLabel(sort: PaperSort): String = when (sort) {
    PaperSort.RECENT -> "Recently added"
    PaperSort.YEAR_DESC -> "Year (newest)"
    PaperSort.YEAR_ASC -> "Year (oldest)"
    PaperSort.AUTHOR_ASC -> "Author A-Z"
    PaperSort.TITLE_ASC -> "Title A-Z"
}

private fun inclusionLabel(status: InclusionStatus?): String = when (status) {
    null -> "All"
    InclusionStatus.PENDING -> "Pending"
    InclusionStatus.INCLUDED -> "Included"
    InclusionStatus.EXCLUDED_SCREENING -> "Excluded (screening)"
    InclusionStatus.EXCLUDED_FULL_TEXT -> "Excluded (full text)"
}

@Composable
fun LibraryScreen(
    vm: LibraryViewModel,
    voice: VoiceUiState,
    importTrigger: Int,
    onVoice: () -> Unit,
    onOpen: (Long) -> Unit,
    onNavigate: (String) -> Unit
) {
    val papers by vm.papers.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var sortMenu by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importUris(uris)
    }
    LaunchedEffect(importTrigger) {
        if (importTrigger > 0) picker.launch(arrayOf("application/pdf"))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("JurnalCore") },
                actions = {
                    TextButton(onClick = onVoice) { Text("Voice") }
                    TextButton(onClick = { onNavigate(Routes.SETTINGS) }) { Text("Settings") }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text("Import PDFs") }
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (voice.listening || voice.text.isNotBlank()) {
                if (voice.listening) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    if (voice.listening) "Listening… ${voice.text}" else voice.text,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedTextField(
                value = query.text,
                onValueChange = vm::setText,
                label = { Text("Search title, author, abstract, full text") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                AssistChip(onClick = { onNavigate(Routes.SLR) }, label = { Text("SLR / PRISMA") })
                AssistChip(onClick = { onNavigate(Routes.EXPORT) }, label = { Text("Export") })
                Column {
                    AssistChip(onClick = { sortMenu = true }, label = { Text("Sort: ${sortLabel(query.sort)}") })
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        PaperSort.entries.forEach { sort ->
                            DropdownMenuItem(text = { Text(sortLabel(sort)) }, onClick = {
                                vm.setSort(sort)
                                sortMenu = false
                            })
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf<InclusionStatus?>(null).plus(InclusionStatus.entries).forEach { status ->
                    FilterChip(
                        selected = query.inclusionStatus == status,
                        onClick = { vm.setInclusion(status) },
                        label = { Text(inclusionLabel(status)) }
                    )
                }
            }
            OutlinedTextField(
                value = query.methodologyType.orEmpty(),
                onValueChange = vm::setMethodology,
                label = { Text("Filter by methodology (e.g. Survey, Case Study)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text("${papers.size} papers", style = MaterialTheme.typography.labelMedium)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                items(papers, key = { it.id }) { paper -> PaperRow(paper, onOpen) }
            }
        }
    }
}

@Composable
private fun PaperRow(paper: PaperSummary, onOpen: (Long) -> Unit) {
    Card(onClick = { onOpen(paper.id) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                paper.title.ifBlank { "(untitled)" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val authors = when {
                paper.authors.isEmpty() -> "Unknown author"
                paper.authors.size > 2 -> "${paper.authors.first()} et al."
                else -> paper.authors.joinToString(" & ")
            }
            Text("$authors · ${paper.year ?: "n.d."}", style = MaterialTheme.typography.bodyMedium)
            if (paper.journalOrBook.isNotBlank()) {
                Text(paper.journalOrBook, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val processing = if (paper.processingStatus == ProcessingStatus.COMPLETED) null else paper.processingStatus.name
            Text(
                listOfNotNull(
                    paper.researchType.takeIf { it.isNotBlank() },
                    processing,
                    inclusionLabel(paper.inclusionStatus)
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
