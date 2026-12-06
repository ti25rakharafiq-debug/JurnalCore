package com.jurnalcore.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.jurnalcore.di.AppContainer
import com.jurnalcore.domain.MATRIX_COLUMNS
import com.jurnalcore.domain.ScreeningStage
import com.jurnalcore.domain.numbered
import com.jurnalcore.exporter.ExportBuilders
import com.jurnalcore.ui.components.EmptyStateCard
import com.jurnalcore.ui.components.ExportDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MatrixSynthesisScreen(container: AppContainer) {
    val papers by container.papers.papers.collectAsState()
    val settings by container.settings.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var subTab by remember { mutableIntStateOf(0) }
    var onlyIncluded by remember { mutableStateOf(false) }
    var synthesisText by remember { mutableStateOf("") }
    var synthesisNote by remember { mutableStateOf<String?>(null) }
    var loadingSynthesis by remember { mutableStateOf(false) }
    var exportMode by remember { mutableStateOf<String?>(null) }

    val items = remember(papers, onlyIncluded) {
        val src = if (onlyIncluded) papers.filter { it.stage == ScreeningStage.INCLUDED } else papers
        src.numbered()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Matriks & Sintesis", fontWeight = FontWeight.Bold) },
                actions = {
                    if (items.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { exportMode = if (subTab == 0) "matrix" else "synthesis" },
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ekspor")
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
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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

            PrimaryTabRow(selectedTabIndex = subTab) {
                Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Tabel Matriks") })
                Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Sintesis Lintas-Paper") })
            }

            if (items.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Default.TableChart,
                    title = "Belum ada data matriks",
                    subtitle = "Impor jurnal PDF atau ubah filter agar jurnal muncul di matriks dan sintesis."
                )
            } else if (subTab == 0) {
                val hScroll = rememberScrollState()
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    stickyHeader {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(hScroll)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            MATRIX_COLUMNS.forEach { col ->
                                Box(
                                    modifier = Modifier
                                        .width(col.widthDp.dp)
                                        .border(0.5.dp, MaterialTheme.colorScheme.outline)
                                        .padding(8.dp)
                                ) {
                                    Text(
                                        text = col.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    items(items, key = { it.second.id }) { (no, paper) ->
                        Row(modifier = Modifier.horizontalScroll(hScroll)) {
                            MATRIX_COLUMNS.forEach { col ->
                                Box(
                                    modifier = Modifier
                                        .width(col.widthDp.dp)
                                        .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                        .padding(8.dp)
                                ) {
                                    Text(
                                        text = col.value(no, paper),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !loadingSynthesis,
                            onClick = {
                                loadingSynthesis = true
                                synthesisNote = null
                                scope.launch {
                                    val res = container.ai.synthesize(items)
                                    synthesisText = res.value
                                    synthesisNote = res.note ?: if (res.online) "Sintesis naratif oleh Gemini AI." else "Sintesis statistik offline."
                                    loadingSynthesis = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            if (loadingSynthesis) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("Buat Sintesis (${items.size} Paper)")
                        }
                        if (synthesisText.isNotBlank()) {
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(synthesisText))
                                scope.launch { snackbar.showSnackbar("Sintesis disalin") }
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Salin")
                            }
                        }
                    }
                    synthesisNote?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (synthesisText.isNotBlank()) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = synthesisText,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    exportMode?.let { mode ->
        ExportDialog(
            title = if (mode == "matrix") "Ekspor Matriks Literature Review" else "Ekspor Sintesis Lintas-Paper",
            defaultFileName = if (mode == "matrix") "Matriks_Literature_Review" else "Sintesis_Lintas_Paper",
            onDismiss = { exportMode = null },
            onConfirm = { fmt, name ->
                val doc = if (mode == "matrix") {
                    ExportBuilders.matrix(items)
                } else {
                    val body = synthesisText.ifBlank {
                        com.jurnalcore.ai.SynthesisBuilder.build(items)
                    }
                    ExportBuilders.synthesis(body, items, settings.citationStyleId, settings.templates)
                }
                container.exporter.export(doc, fmt, name)
            }
        )
    }
}
