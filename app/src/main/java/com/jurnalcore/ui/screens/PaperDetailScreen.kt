package com.jurnalcore.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jurnalcore.citation.CitationFormatter
import com.jurnalcore.di.AppContainer
import com.jurnalcore.domain.ChatMessage
import com.jurnalcore.domain.Paper
import com.jurnalcore.domain.ScreeningStage
import com.jurnalcore.exporter.ExportBuilders
import com.jurnalcore.ui.components.ExportDialog
import com.jurnalcore.ui.components.ExportResultBanner
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperDetailScreen(
    paper: Paper,
    container: AppContainer,
    onBack: () -> Unit
) {
    val settings by container.settings.state.collectAsState()
    val exportState by container.exporter.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var tabIndex by remember { mutableIntStateOf(0) }
    var showExportDialog by remember { mutableStateOf(false) }
    val chatMessages = remember(paper.id) { mutableStateListOf<ChatMessage>() }

    val tabTitles = listOf("Ringkasan", "Terjemahan", "Tanya AI", "Metadata")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = paper.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { showExportDialog = true }) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Ekspor")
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
        ) {
            ExportResultBanner(
                state = exportState,
                controller = container.exporter,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
            PrimaryTabRow(selectedTabIndex = tabIndex) {
                tabTitles.forEachIndexed { idx, label ->
                    Tab(
                        selected = tabIndex == idx,
                        onClick = { tabIndex = idx },
                        text = { Text(label, maxLines = 1) }
                    )
                }
            }
            when (tabIndex) {
                0 -> SummaryTab(
                    paper = paper,
                    container = container,
                    onCopy = { txt ->
                        clipboard.setText(AnnotatedString(txt))
                        scope.launch { snackbar.showSnackbar("Disalin ke clipboard") }
                    },
                    onNotify = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                )
                1 -> TranslationTab(
                    paper = paper,
                    container = container,
                    onCopy = { txt ->
                        clipboard.setText(AnnotatedString(txt))
                        scope.launch { snackbar.showSnackbar("Terjemahan disalin") }
                    },
                    onNotify = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                )
                2 -> ChatTab(
                    paper = paper,
                    container = container,
                    messages = chatMessages,
                    onExportChat = {
                        val doc = ExportBuilders.chat(paper, chatMessages.toList())
                        container.exporter.export(doc, com.jurnalcore.export.model.ExportFormat.DOCX, "Chat_${paper.title.take(25)}")
                    }
                )
                3 -> MetadataTab(
                    paper = paper,
                    onSave = { updated ->
                        container.papers.update(paper.id) { updated }
                        scope.launch { snackbar.showSnackbar("Metadata disimpan") }
                    }
                )
            }
        }
    }

    if (showExportDialog) {
        ExportDialog(
            title = "Ekspor Jurnal & Ringkasan",
            defaultFileName = paper.title.take(40),
            onDismiss = { showExportDialog = false },
            onConfirm = { format, name ->
                val doc = ExportBuilders.paperSummary(
                    paper = paper,
                    styleId = settings.citationStyleId,
                    templates = settings.templates,
                    includeTranslation = paper.translationPages.any { it.isNotBlank() }
                )
                container.exporter.export(doc, format, name)
            }
        )
    }
}

@Composable
private fun SummaryTab(
    paper: Paper,
    container: AppContainer,
    onCopy: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val settings by container.settings.state.collectAsState()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val cite = remember(paper, settings.citationStyleId, settings.templates) {
        CitationFormatter.format(paper, settings.citationStyleId, settings.templates)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sitasi (${cite.inText})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(cite.bibliography.replace("*", ""), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { onCopy(cite.bibliography.replace("*", "")) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Salin Sitasi")
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = !loading,
                onClick = {
                    loading = true
                    note = null
                    scope.launch {
                        val res = container.ai.summarize(paper)
                        container.papers.update(paper.id) { it.copy(summary = res.value) }
                        note = res.note ?: if (res.online) "Ringkasan dibuat dengan Gemini AI." else "Ringkasan ekstraktif offline."
                        loading = false
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (paper.summary == null) "Ringkas 7 Bagian" else "Ringkas Ulang")
            }

            if (paper.summary != null) {
                OutlinedButton(onClick = { onCopy(paper.summary.fullText()) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Salin")
                }
            }
        }

        note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        val sum = paper.summary
        if (sum == null) {
            Text(
                "Belum ada ringkasan. Tekan tombol di atas untuk menghasilkan ringkasan 7 bagian (Latar Belakang, Tujuan, Metodologi, Hasil, Pembahasan, Kesimpulan, Keterbatasan).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            sum.sections().forEach { (title, content) ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(content.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslationTab(
    paper: Paper,
    container: AppContainer,
    onCopy: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var translating by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(0) }
    var showOriginal by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = !translating && paper.pageTexts.isNotEmpty(),
                onClick = {
                    translating = true
                    statusMsg = null
                    val buffer = MutableList(paper.pageTexts.size) { paper.translationPages.getOrElse(it) { "" } }
                    scope.launch {
                        try {
                            val note = container.ai.translatePages(paper) { idx, translated ->
                                currentPage = idx + 1
                                buffer[idx] = translated
                                container.papers.update(paper.id) { it.copy(translationPages = buffer.toList()) }
                            }
                            statusMsg = note
                        } catch (e: Exception) {
                            onNotify(e.message ?: "Gagal menerjemahkan")
                        } finally {
                            translating = false
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (translating) "Halaman $currentPage/${paper.pageTexts.size}…" else "Terjemahkan (ID)")
            }

            FilterChip(
                selected = showOriginal,
                onClick = { showOriginal = !showOriginal },
                label = { Text(if (showOriginal) "Teks Asli" else "Terjemahan") }
            )

            if (paper.translation.isNotBlank()) {
                IconButton(onClick = { onCopy(paper.translation) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Salin terjemahan")
                }
            }
        }

        if (translating && paper.pageTexts.isNotEmpty()) {
            LinearProgressIndicator(
                progress = { currentPage.toFloat() / paper.pageTexts.size },
                modifier = Modifier.fillMaxWidth()
            )
        }
        statusMsg?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        val pagesToShow = if (showOriginal) paper.pageTexts else paper.translationPages.ifEmpty { paper.pageTexts }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(pagesToShow.size) { idx ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Halaman ${idx + 1}" + if (!showOriginal && paper.translationPages.isEmpty()) " (Teks Asli OCR)" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(pagesToShow[idx].ifBlank { "(Halaman kosong)" }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatTab(
    paper: Paper,
    container: AppContainer,
    messages: MutableList<ChatMessage>,
    onExportChat: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) input = spoken
        }
    }

    fun sendQuestion(q: String) {
        val clean = q.trim()
        if (clean.isEmpty() || asking) return
        input = ""
        messages += ChatMessage(UUID.randomUUID().toString(), fromUser = true, text = clean)
        asking = true
        scope.launch {
            val ans = container.ai.answer(paper, clean, messages.takeLast(8))
            messages += ChatMessage(
                id = UUID.randomUUID().toString(),
                fromUser = false,
                text = ans.text,
                pages = ans.pages,
                online = ans.online
            )
            asking = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        if (messages.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = onExportChat) {
                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ekspor Chat")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Text(
                        "Tanyakan apa saja mengenai isi jurnal ini (metode, sampel, hasil statistik, variabel, atau keterbatasan). Jawaban akan menyertakan rujukan halaman.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(messages, key = { it.id }) { msg ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (msg.fromUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (msg.fromUser) "Anda" else if (msg.online) "Gemini AI" else "Pencarian Lokal (Offline)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                        if (msg.pages.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                msg.pages.forEach { p ->
                                    AssistChip(
                                        onClick = {},
                                        enabled = false,
                                        label = { Text("Hal. $p", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (asking) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Tulis pertanyaan tentang jurnal…") },
                modifier = Modifier.weight(1f),
                maxLines = 3
            )
            IconButton(onClick = {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Sebutkan pertanyaan tentang jurnal")
                }
                runCatching { voiceLauncher.launch(intent) }
            }) {
                Icon(Icons.Default.Mic, contentDescription = "Input suara")
            }
            IconButton(onClick = { sendQuestion(input) }, enabled = input.isNotBlank() && !asking) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataTab(paper: Paper, onSave: (Paper) -> Unit) {
    var title by remember(paper.id) { mutableStateOf(paper.title) }
    var authors by remember(paper.id) { mutableStateOf(paper.authors.joinToString("; ")) }
    var year by remember(paper.id) { mutableStateOf(paper.year?.toString().orEmpty()) }
    var journal by remember(paper.id) { mutableStateOf(paper.journal) }
    var volume by remember(paper.id) { mutableStateOf(paper.volume) }
    var issue by remember(paper.id) { mutableStateOf(paper.issue) }
    var pages by remember(paper.id) { mutableStateOf(paper.pages) }
    var doi by remember(paper.id) { mutableStateOf(paper.doi) }
    var publisher by remember(paper.id) { mutableStateOf(paper.publisher) }
    var methodType by remember(paper.id) { mutableStateOf(paper.methodType) }
    var keywords by remember(paper.id) { mutableStateOf(paper.keywords.joinToString(", ")) }
    var stage by remember(paper.id) { mutableStateOf(paper.stage) }
    var excludeReason by remember(paper.id) { mutableStateOf(paper.excludeReason) }

    val methods = listOf("Quantitative", "Qualitative", "Mixed Methods", "Review", "Experimental", "Unspecified")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Judul") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = authors,
            onValueChange = { authors = it },
            label = { Text("Penulis (pisahkan dengan titik koma ;)") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Tahun") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = volume, onValueChange = { volume = it }, label = { Text("Volume") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = issue, onValueChange = { issue = it }, label = { Text("Nomor") }, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(value = journal, onValueChange = { journal = it }, label = { Text("Nama Jurnal") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = pages, onValueChange = { pages = it }, label = { Text("Halaman") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = doi, onValueChange = { doi = it }, label = { Text("DOI") }, modifier = Modifier.weight(1.5f))
        }
        OutlinedTextField(value = publisher, onValueChange = { publisher = it }, label = { Text("Penerbit") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = keywords,
            onValueChange = { keywords = it },
            label = { Text("Kata Kunci (pisahkan koma)") },
            modifier = Modifier.fillMaxWidth()
        )

        Text("Tipe Metodologi", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            methods.forEach { m ->
                FilterChip(selected = methodType == m, onClick = { methodType = m }, label = { Text(m) })
            }
        }

        Text("Tahap Screening PRISMA", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ScreeningStage.entries.forEach { st ->
                FilterChip(selected = stage == st, onClick = { stage = st }, label = { Text(st.label) })
            }
        }

        if (stage == ScreeningStage.EXCLUDED_SCREENING || stage == ScreeningStage.EXCLUDED_FULLTEXT) {
            OutlinedTextField(
                value = excludeReason,
                onValueChange = { excludeReason = it },
                label = { Text("Alasan Eksklusi") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Button(
            onClick = {
                onSave(
                    paper.copy(
                        title = title.trim().ifBlank { paper.title },
                        authors = authors.split(';').map { it.trim() }.filter { it.isNotEmpty() },
                        year = year.filter { it.isDigit() }.take(4).toIntOrNull(),
                        journal = journal.trim(),
                        volume = volume.trim(),
                        issue = issue.trim(),
                        pages = pages.trim(),
                        doi = doi.trim(),
                        publisher = publisher.trim(),
                        methodType = methodType,
                        keywords = keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() },
                        stage = stage,
                        excludeReason = excludeReason.trim()
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Simpan Perubahan Metadata")
        }
        Spacer(Modifier.height(24.dp))
    }
}
