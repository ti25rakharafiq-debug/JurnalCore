package com.jurnalcore.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.repository.PaperRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class PaperDetailViewModel(
    private val id: Long,
    private val repository: PaperRepository
) : ViewModel() {

    val paper: StateFlow<PaperDocument?> = repository.observe(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            val doc = repository.get(id)
            repository.delete(id)
            doc?.let { kotlinx.coroutines.withContext(Dispatchers.IO) { File(it.filePath).delete() } }
            onDone()
        }
    }
}
