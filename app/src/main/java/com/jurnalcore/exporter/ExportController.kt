package com.jurnalcore.exporter

import android.content.Intent
import com.jurnalcore.export.DocumentExportManager
import com.jurnalcore.export.model.ExportDocument
import com.jurnalcore.export.model.ExportFormat
import com.jurnalcore.export.model.ExportResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ExportState(
    val busy: Boolean = false,
    val lastResults: List<ExportResult> = emptyList(),
    val message: String? = null,
    val error: String? = null
)

class ExportController(
    private val manager: DocumentExportManager,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(ExportState())
    val state: StateFlow<ExportState> = _state.asStateFlow()

    fun export(doc: ExportDocument, format: ExportFormat, baseName: String) {
        if (_state.value.busy) return
        _state.value = ExportState(busy = true, message = "Menyiapkan ekspor ${format.extension.uppercase()}…")
        scope.launch {
            try {
                val results = manager.export(doc, format, baseName)
                val first = results.firstOrNull()
                _state.value = ExportState(
                    busy = false,
                    lastResults = results,
                    message = first?.let { "Tersimpan di ${it.location}" } ?: "Ekspor selesai"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = ExportState(busy = false, error = "Gagal ekspor: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun exportPrisma(doc: ExportDocument, pngBytes: ByteArray, baseName: String) {
        if (_state.value.busy) return
        _state.value = ExportState(busy = true, message = "Menyimpan laporan PRISMA (DOCX + PNG)…")
        scope.launch {
            try {
                val results = manager.exportPrismaReport(doc, pngBytes, baseName)
                _state.value = ExportState(
                    busy = false,
                    lastResults = results,
                    message = "Laporan PRISMA tersimpan (${results.size} berkas)"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = ExportState(busy = false, error = "Gagal ekspor PRISMA: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun savePng(pngBytes: ByteArray, baseName: String) {
        if (_state.value.busy) return
        _state.value = ExportState(busy = true, message = "Menyimpan diagram PNG…")
        scope.launch {
            try {
                val clean = baseName.replace(Regex("[^\\p{L}\\p{N}._-]+"), "_").ifBlank { "PRISMA_2020" }
                val res = manager.saveBytes(pngBytes, "${clean}_${System.currentTimeMillis() / 1000}.png", "image/png")
                _state.value = ExportState(
                    busy = false,
                    lastResults = listOf(res),
                    message = "Gambar tersimpan di ${res.location}"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = ExportState(busy = false, error = "Gagal menyimpan PNG: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun shareIntent(results: List<ExportResult>): Intent = manager.shareIntent(results)

    fun openIntent(result: ExportResult): Intent = manager.openIntent(result)

    fun clearStatus() {
        _state.value = ExportState()
    }
}
