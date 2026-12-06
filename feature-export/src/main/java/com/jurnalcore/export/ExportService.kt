package com.jurnalcore.export

import android.content.Context
import android.net.Uri
import com.jurnalcore.domain.model.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

class ExportService(private val context: Context) {

    fun write(doc: ExportDocument, format: ExportFormat, out: OutputStream) {
        when (format) {
            ExportFormat.DOCX -> DocxWriter.write(doc, out)
            ExportFormat.TXT -> TextExporter.write(doc, out)
            ExportFormat.MD -> MarkdownExporter.write(doc, out)
        }
        out.flush()
    }

    suspend fun exportToUri(doc: ExportDocument, format: ExportFormat, uri: Uri) = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open the selected destination")
        stream.use { write(doc, format, it) }
    }

    suspend fun exportToCache(doc: ExportDocument, format: ExportFormat): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, suggestedName(doc, format))
        file.outputStream().use { write(doc, format, it) }
        file
    }

    fun suggestedName(doc: ExportDocument, format: ExportFormat): String {
        val base = doc.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().replace(Regex("\\s+"), "_").ifBlank { "JurnalCore" }
        return "$base.${format.extension}"
    }
}
