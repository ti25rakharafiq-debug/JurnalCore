@file:OptIn(ExperimentalMaterial3Api::class)

package com.jurnalcore.app.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun PaperDetailScreen(vm: PaperDetailViewModel, onBack: () -> Unit) {
    val paper by vm.paper.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Paper") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = { TextButton(onClick = { vm.delete(onBack) }) { Text("Delete") } }
            )
        }
    ) { padding ->
        val doc = paper
        if (doc == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val i = doc.imradSections
        val sections = listOf(
            "Abstract" to i.abstractText,
            "Translated abstract" to doc.translatedTranscript,
            "Background" to i.background,
            "Objectives" to i.objectives,
            "Research type" to i.researchType,
            "Methodology" to i.methodology,
            "Results" to i.results,
            "Discussion" to i.discussion,
            "Conclusion" to i.conclusion,
            "Limitations" to i.limitations
        ).filter { it.second.isNotBlank() }

        SelectionContainer {
            LazyColumn(
                modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { Text(doc.title.ifBlank { "(untitled)" }, style = MaterialTheme.typography.headlineSmall) }
                item {
                    Text(
                        listOf(
                            doc.authors.joinToString(", ").ifBlank { "Unknown author" },
                            doc.year?.toString().orEmpty(),
                            doc.journalOrBook,
                            listOf(
                                doc.volume.takeIf { it.isNotBlank() }?.let { "Vol. $it" },
                                doc.issue.takeIf { it.isNotBlank() }?.let { "No. $it" },
                                doc.pages.takeIf { it.isNotBlank() }?.let { "pp. $it" }
                            ).filterNotNull().joinToString(", "),
                            doc.doi.takeIf { it.isNotBlank() }?.let { "doi:$it" }.orEmpty()
                        ).filter { it.isNotBlank() }.joinToString("\n"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                item {
                    Text(
                        "Status: ${doc.processingStatus} · ${doc.inclusionStatus}" +
                            (if (doc.exclusionReason.isNotBlank()) " (${doc.exclusionReason})" else ""),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                sections.forEach { (label, text) ->
                    item {
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (text.length > 6000) text.take(6000) + "…" else text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                item { Box(Modifier.padding(bottom = 24.dp)) }
            }
        }
    }
}
