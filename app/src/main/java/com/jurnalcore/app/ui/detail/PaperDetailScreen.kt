@file:OptIn(ExperimentalMaterial3Api::class)

package com.jurnalcore.app.ui.detail

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import com.jurnalcore.domain.model.InclusionStatus

private fun inclusionText(status: InclusionStatus): String = when (status) {
    InclusionStatus.PENDING -> "Menunggu Screening"
    InclusionStatus.INCLUDED -> "Inklusi (Dipilih)"
    InclusionStatus.EXCLUDED_SCREENING -> "Eksklusi (Screening)"
    InclusionStatus.EXCLUDED_FULL_TEXT -> "Eksklusi (Teks Lengkap)"
}

private fun styleName(style: CitationStyle): String = when (style) {
    CitationStyle.APA_7 -> "APA 7"
    CitationStyle.IEEE -> "IEEE"
    CitationStyle.HARVARD -> "Harvard"
    CitationStyle.CHICAGO -> "Chicago"
    CitationStyle.CUSTOM_THESIS_PRESET -> "Skripsi"
}

@Composable
fun PaperDetailScreen(vm: PaperDetailViewModel, onBack: () -> Unit) {
    val paper by vm.paper.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var copiedBanner by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Detail Jurnal") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Kembali") } },
                actions = { TextButton(onClick = { vm.delete(onBack) }) { Text("Hapus") } }
            )
        }
    ) { padding ->
        val doc = paper
        if (doc == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val i = doc.imradSections
        val sections = listOf(
            "Rangkuman & Terjemahan AI" to doc.translatedTranscript,
            "Abstrak" to i.abstractText,
            "Latar Belakang" to i.background,
            "Tujuan Penelitian" to i.objectives,
            "Jenis Penelitian" to i.researchType,
            "Metodologi" to i.methodology,
            "Temuan Utama / Hasil" to i.results,
            "Pembahasan" to i.discussion,
            "Kesimpulan" to i.conclusion,
            "Keterbatasan & Research Gap" to i.limitations
        ).filter { it.second.isNotBlank() }

        val citationText = remember(doc, uiState.selectedStyle) {
            vm.formatCitation(doc, uiState.selectedStyle)
        }

        SelectionContainer {
            LazyColumn(
                modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(doc.title.ifBlank { "(Tanpa judul)" }, style = MaterialTheme.typography.headlineSmall)
                }
                item {
                    Text(
                        listOf(
                            doc.authors.joinToString(", ").ifBlank { "Penulis belum terdeteksi" },
                            doc.year?.toString().orEmpty(),
                            doc.journalOrBook,
                            listOf(
                                doc.volume.takeIf { it.isNotBlank() }?.let { "Vol. $it" },
                                doc.issue.takeIf { it.isNotBlank() }?.let { "No. $it" },
                                doc.pages.takeIf { it.isNotBlank() }?.let { "hal. $it" }
                            ).filterNotNull().joinToString(", "),
                            doc.doi.takeIf { it.isNotBlank() }?.let { "DOI: $it" }.orEmpty()
                        ).filter { it.isNotBlank() }.joinToString("\n"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                item {
                    Text(
                        "Status: ${inclusionText(doc.inclusionStatus)}" +
                            (if (doc.exclusionReason.isNotBlank()) " (${doc.exclusionReason})" else ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Tombol Rangkum & Analisis AI
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Analisis & Rangkuman AI", style = MaterialTheme.typography.titleSmall)
                            Button(
                                onClick = vm::analyzeWithAi,
                                enabled = !uiState.busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (uiState.busy) "Sedang Memproses..." else "Ringkas & Analisis Isi PDF")
                            }
                            if (uiState.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (uiState.statusMessage.isNotBlank()) {
                                Text(uiState.statusMessage, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                // Auto Daftar Pustaka
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Daftar Pustaka Otomatis", style = MaterialTheme.typography.titleSmall)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                listOf(
                                    CitationStyle.APA_7,
                                    CitationStyle.IEEE,
                                    CitationStyle.HARVARD,
                                    CitationStyle.CHICAGO,
                                    CitationStyle.CUSTOM_THESIS_PRESET
                                ).forEach { style ->
                                    FilterChip(
                                        selected = uiState.selectedStyle == style,
                                        onClick = { vm.setCitationStyle(style) },
                                        label = { Text(styleName(style)) }
                                    )
                                }
                            }
                            Text(
                                citationText.ifBlank { "Data sitasi belum lengkap." },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(citationText))
                                    copiedBanner = "Daftar pustaka disalin ke clipboard!"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Salin Daftar Pustaka")
                            }
                            if (copiedBanner.isNotBlank()) {
                                Text(copiedBanner, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

                // Bagian IMRAD & Rangkuman
                sections.forEach { (label, text) ->
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    if (text.length > 6000) text.take(6000) + "…" else text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                // Transkrip Lengkap Isi PDF
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Transkrip Lengkap PDF", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                if (doc.rawCleanTranscript.isNotBlank()) {
                                    TextButton(onClick = {
                                        clipboard.setText(AnnotatedString(doc.rawCleanTranscript))
                                        copiedBanner = "Transkrip PDF disalin ke clipboard!"
                                    }) {
                                        Text("Salin Teks")
                                    }
                                }
                            }
                            Text(
                                if (doc.rawCleanTranscript.isBlank()) {
                                    "Teks PDF tidak dapat diekstrak (kemungkinan PDF hasil scan gambar tanpa lapisan teks)."
                                } else if (doc.rawCleanTranscript.length > 15000) {
                                    doc.rawCleanTranscript.take(15000) + "\n\n[…terpotong, total ${doc.rawCleanTranscript.length} karakter]"
                                } else {
                                    doc.rawCleanTranscript
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                item { Box(Modifier.padding(bottom = 24.dp)) }
            }
        }
    }
}
