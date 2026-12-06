package com.jurnalcore.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jurnalcore.citation.AuthorUtil
import com.jurnalcore.di.AppContainer
import com.jurnalcore.domain.Paper
import com.jurnalcore.domain.ScreeningStage
import com.jurnalcore.export.prisma.PrismaFlowchartRenderer
import com.jurnalcore.exporter.ExportBuilders
import com.jurnalcore.prisma.PrismaCalculator

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrismaScreen(container: AppContainer) {
    val papers by container.papers.papers.collectAsState()
    val meta by container.papers.meta.collectAsState()
    val settings by container.settings.state.collectAsState()

    var excludeDialogPaper by remember { mutableStateOf<Paper?>(null) }
    var excludeTargetStage by remember { mutableStateOf(ScreeningStage.EXCLUDED_FULLTEXT) }
    var excludeReasonText by remember { mutableStateOf("") }

    val counts = remember(papers, meta) { PrismaCalculator.compute(papers, meta) }
    val previewBitmap = remember(counts) { PrismaFlowchartRenderer.render(counts, scale = 1.5f) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PRISMA 2020 Flow", fontWeight = FontWeight.Bold) }
            )
        }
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
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Diagram PRISMA 2020",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(previewBitmap.width.toFloat() / previewBitmap.height.toFloat())
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val img = PrismaFlowchartRenderer.renderPng(counts, scale = 2.5f)
                                container.exporter.savePng(img.bytes, "PRISMA_2020_Diagram")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Simpan PNG")
                        }
                        Button(
                            onClick = {
                                val img = PrismaFlowchartRenderer.renderPng(counts, scale = 2.5f)
                                val doc = ExportBuilders.prisma(counts, img, papers, settings.citationStyleId, settings.templates)
                                container.exporter.exportPrisma(doc, img.bytes, "Laporan_PRISMA_2020")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("DOCX + PNG")
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Parameter Eksternal Identifikasi & Retrieval", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    CounterRow("Rekord database tambahan (di luar PDF)", meta.databaseExtra) { v ->
                        container.papers.updateMeta { it.copy(databaseExtra = v) }
                    }
                    CounterRow("Rekord dari register", meta.registerRecords) { v ->
                        container.papers.updateMeta { it.copy(registerRecords = v) }
                    }
                    CounterRow("Duplikat dihapus sebelum screening", meta.duplicatesRemoved) { v ->
                        container.papers.updateMeta { it.copy(duplicatesRemoved = v) }
                    }
                    CounterRow("Tidak layak oleh otomasi", meta.automationIneligible) { v ->
                        container.papers.updateMeta { it.copy(automationIneligible = v) }
                    }
                    CounterRow("Dihapus karena alasan lain", meta.otherRemoved) { v ->
                        container.papers.updateMeta { it.copy(otherRemoved = v) }
                    }
                    CounterRow("Laporan tidak berhasil diunduh", meta.reportsNotRetrieved) { v ->
                        container.papers.updateMeta { it.copy(reportsNotRetrieved = v) }
                    }
                }
            }

            Text("Pipeline Screening Jurnal (${papers.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            papers.forEach { paper ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${AuthorUtil.short(paper)} (${paper.year ?: "n.d."}) — ${paper.title}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ScreeningStage.entries.forEach { st ->
                                FilterChip(
                                    selected = paper.stage == st,
                                    onClick = {
                                        if (st == ScreeningStage.EXCLUDED_SCREENING || st == ScreeningStage.EXCLUDED_FULLTEXT) {
                                            excludeDialogPaper = paper
                                            excludeTargetStage = st
                                            excludeReasonText = paper.excludeReason
                                        } else {
                                            container.papers.update(paper.id) { it.copy(stage = st, excludeReason = "") }
                                        }
                                    },
                                    label = { Text(st.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        if (paper.excludeReason.isNotBlank()) {
                            Text(
                                text = "Alasan: ${paper.excludeReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    excludeDialogPaper?.let { target ->
        AlertDialog(
            onDismissRequest = { excludeDialogPaper = null },
            title = { Text("Alasan Eksklusi (${excludeTargetStage.label})") },
            text = {
                OutlinedTextField(
                    value = excludeReasonText,
                    onValueChange = { excludeReasonText = it },
                    label = { Text("Misal: Populasi tidak relevan / Tidak full-text") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    container.papers.update(target.id) {
                        it.copy(stage = excludeTargetStage, excludeReason = excludeReasonText.trim())
                    }
                    excludeDialogPaper = null
                }) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { excludeDialogPaper = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun CounterRow(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange((value - 1).coerceAtLeast(0)) }, modifier = Modifier.size(32.dp)) {
            Text("−", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        IconButton(onClick = { onChange(value + 1) }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Add, contentDescription = "Tambah", modifier = Modifier.size(16.dp))
        }
    }
}
