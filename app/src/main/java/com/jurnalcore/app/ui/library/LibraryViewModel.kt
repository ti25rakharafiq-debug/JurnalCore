package com.jurnalcore.app.ui.library

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.PaperQuery
import com.jurnalcore.domain.model.PaperSort
import com.jurnalcore.domain.model.PaperSummary
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.slr.BatchImportWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val app: Application,
    private val repository: PaperRepository
) : ViewModel() {

    private val _query = MutableStateFlow(PaperQuery())
    val query: StateFlow<PaperQuery> = _query.asStateFlow()

    val papers: StateFlow<List<PaperSummary>> = _query
        .debounce(250)
        .flatMapLatest { repository.observeSummaries(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setText(text: String) = _query.update { it.copy(text = text) }
    fun setSort(sort: PaperSort) = _query.update { it.copy(sort = sort) }
    fun setInclusion(status: InclusionStatus?) = _query.update { it.copy(inclusionStatus = status) }
    fun setMethodology(type: String) = _query.update { it.copy(methodologyType = type.ifBlank { null }) }
    fun setAuthor(author: String) = _query.update { it.copy(author = author.ifBlank { null }) }

    fun importUris(uris: List<Uri>) {
        viewModelScope.launch(Dispatchers.IO) {
            val inbox = BatchImportWorker.inboxDir(app)
            uris.forEachIndexed { index, uri ->
                val safe = (displayName(uri) ?: "paper_$index")
                    .replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
                val name = if (safe.endsWith(".pdf", ignoreCase = true)) safe else "$safe.pdf"
                val target = File(inbox, "${System.currentTimeMillis()}_${index}_$name")
                runCatching {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            BatchImportWorker.enqueue(app)
        }
    }

    private fun displayName(uri: Uri): String? =
        runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
}
