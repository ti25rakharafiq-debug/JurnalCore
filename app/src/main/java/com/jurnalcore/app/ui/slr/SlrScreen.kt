@file:OptIn(ExperimentalMaterial3Api::class)

package com.jurnalcore.app.ui.slr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.PaperSummary
import com.jurnalcore.domain.model.ProcessingStatus

@Composable
fun SlrScreen(vm: SlrViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val titles = listOf("PRISMA", "Screening", "Matrix")
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Systematic Review") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                titles.forEachIndexed { index, title ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
                }
            }
            when (tab) {
                0 -> PrismaTab(vm)
                1 -> ScreeningTab(vm, onOpen)
                else -> MatrixTab(vm)
            }
        }
    }
}

@Composable
private fun PrismaTab(vm: SlrViewModel) {
    val state by vm.prismaState.collectAsStateWithLifecycle()
    val issues = vm.issues(state)
    LazyColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Text("PRISMA 2020 flow", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)) }
        items(state.flowRows()) { (label, value) ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(value, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (state.exclusionReasonsMap.isNotEmpty()) {
            item { Text("Reasons for exclusion", style = MaterialTheme.typography.titleSmall) }
            items(state.exclusionReasonsMap.entries.sortedByDescending { it.value }.toList()) {
                Text("${it.key} (n = ${it.value})", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (issues.isNotEmpty()) {
            item { HorizontalDivider() }
            items(issues) { Text("⚠ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ScreeningTab(vm: SlrViewModel, onOpen: (Long) -> Unit) {
    val papers by vm.screening.collectAsStateWithLifecycle()
    val reason by vm.reason.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(top = 12.dp)) {
            Text("Exclusion reason used by the exclude buttons", style = MaterialTheme.typography.labelMedium)
            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(reason) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                EXCLUSION_REASONS.forEach { r ->
                    DropdownMenuItem(text = { Text(r) }, onClick = {
                        vm.setReason(r)
                        menu = false
                    })
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(papers, key = { it.id }) { paper -> ScreeningCard(paper, vm, onOpen) }
        }
    }
}

@Composable
private fun ScreeningCard(paper: PaperSummary, vm: SlrViewModel, onOpen: (Long) -> Unit) {
    val ready = paper.processingStatus == ProcessingStatus.COMPLETED
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(paper.title.ifBlank { "(untitled)" }, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Text(
                "${paper.year ?: "n.d."} · ${paper.inclusionStatus}" +
                    (if (paper.exclusionReason.isNotBlank()) " — ${paper.exclusionReason}" else "") +
                    (if (!ready) " · ${paper.processingStatus}" else ""),
                style = MaterialTheme.typography.labelSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onOpen(paper.id) }) { Text("Open") }
                TextButton(enabled = ready && paper.inclusionStatus != InclusionStatus.INCLUDED, onClick = { vm.include(paper.id) }) { Text("Include") }
                TextButton(enabled = ready, onClick = { vm.excludeScreening(paper.id) }) { Text("Excl. screen") }
                TextButton(enabled = ready, onClick = { vm.excludeFullText(paper.id) }) { Text("Excl. full") }
            }
            if (paper.inclusionStatus != InclusionStatus.PENDING) {
                TextButton(onClick = { vm.reset(paper.id) }) { Text("Reset to pending") }
            }
        }
    }
}

@Composable
private fun MatrixTab(vm: SlrViewModel) {
    val matrix by vm.matrix.collectAsStateWithLifecycle()
    LazyColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = vm::generateMatrix, enabled = !matrix.loading, modifier = Modifier.fillMaxWidth()) {
                    Text("Generate literature matrix")
                }
                if (matrix.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (matrix.sourceCount > 0) {
                    Text("${matrix.sourceCount} papers (included studies, or all processed papers when none are included yet)", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        items(matrix.rows, key = { it.paperId }) { row ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(row.authorYear, style = MaterialTheme.typography.titleSmall)
                    Text(row.title, style = MaterialTheme.typography.bodyMedium)
                    MatrixField("Objective", row.objective)
                    MatrixField("Method & design", row.methodAndDesign)
                    MatrixField("Sample / dataset", row.sampleOrDataset)
                    MatrixField("Key findings", row.keyFindings)
                    MatrixField("Research gap", row.researchGap)
                }
            }
        }
    }
}

@Composable
private fun MatrixField(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}
