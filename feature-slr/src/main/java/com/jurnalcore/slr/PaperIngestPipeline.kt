package com.jurnalcore.slr

import com.jurnalcore.domain.ai.AiOrchestrator
import com.jurnalcore.domain.model.DuplicateReason
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.model.ProcessingStatus
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.nativebridge.NativeBridge
import com.jurnalcore.parser.AcademicTextParser
import com.jurnalcore.parser.DoiNormalizer
import com.jurnalcore.parser.TextUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed interface IngestResult {
    data class Added(val id: Long) : IngestResult
    data class Duplicate(val reason: DuplicateReason, val matchedId: Long?) : IngestResult
    data class Failed(val message: String) : IngestResult
}

class PaperIngestPipeline(
    private val repository: PaperRepository,
    private val extractor: PdfTextExtractor,
    private val dedup: DeduplicationEngine,
    private val ai: AiOrchestrator,
    private val papersDir: File
) {

    suspend fun ingest(source: File, translate: Boolean = true): IngestResult {
        val hash = withContext(Dispatchers.IO) { Sha256.of(source) }
        val existing = repository.findByHash(hash)
        if (existing != null && existing.processingStatus == ProcessingStatus.COMPLETED) {
            repository.logDuplicate(existing.id, DuplicateReason.SAME_FILE_HASH, hash, source.name)
            withContext(Dispatchers.IO) { source.delete() }
            return IngestResult.Duplicate(DuplicateReason.SAME_FILE_HASH, existing.id)
        }

        val stored = withContext(Dispatchers.IO) {
            papersDir.mkdirs()
            val dest = File(papersDir, "$hash.pdf")
            if (!dest.exists()) source.copyTo(dest, overwrite = true)
            dest
        }

        val fallbackTitle = source.nameWithoutExtension.replace(Regex("^\\d{10,}_\\d+_"), "")
        val id = existing?.id ?: repository.insert(
            PaperDocument(
                sha256Hash = hash,
                filePath = stored.absolutePath,
                title = fallbackTitle,
                processingStatus = ProcessingStatus.EXTRACTING
            )
        )
        val createdAt = existing?.createdAt ?: System.currentTimeMillis()

        try {
            repository.setProcessingStatus(id, ProcessingStatus.EXTRACTING)
            val extracted = extractor.extract(stored) { repository.setProcessingStatus(id, it) }

            repository.setProcessingStatus(id, ProcessingStatus.PARSING)
            val parsed = AcademicTextParser.parse(extracted.text)
            val cleaned = NativeBridge.cleanTranscript(extracted.text)
            val doi = DoiNormalizer.normalize(parsed.metadata.doi)
            val title = parsed.metadata.title.ifBlank { fallbackTitle }

            val verdict = dedup.checkDoi(doi, id) ?: dedup.checkTitle(title, id)
            if (verdict != null) {
                repository.logDuplicate(verdict.matchedId, verdict.reason, doi.ifBlank { hash }, source.name)
                repository.delete(id)
                withContext(Dispatchers.IO) { stored.delete() }
                return IngestResult.Duplicate(verdict.reason, verdict.matchedId)
            }

            repository.setProcessingStatus(id, ProcessingStatus.ENRICHING)
            val imrad = ai.refineImrad(parsed.imrad)
            val translated = if (translate && imrad.abstractText.isNotBlank()) {
                val indonesian = TextUtils.looksIndonesian(imrad.abstractText)
                ai.translate(imrad.abstractText, if (indonesian) "id" else "en", if (indonesian) "en" else "id").text
            } else {
                ""
            }

            repository.update(
                PaperDocument(
                    id = id,
                    sha256Hash = hash,
                    filePath = stored.absolutePath,
                    title = title,
                    authors = parsed.metadata.authors,
                    year = parsed.metadata.year,
                    journalOrBook = parsed.metadata.journalOrBook,
                    volume = parsed.metadata.volume,
                    issue = parsed.metadata.issue,
                    pages = parsed.metadata.pages,
                    doi = doi,
                    rawCleanTranscript = cleaned,
                    translatedTranscript = translated,
                    imradSections = imrad,
                    processingStatus = ProcessingStatus.COMPLETED,
                    createdAt = createdAt
                )
            )
            return IngestResult.Added(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            repository.setProcessingStatus(id, ProcessingStatus.FAILED)
            return IngestResult.Failed(e.message ?: e::class.java.simpleName)
        } finally {
            if (source.absolutePath != stored.absolutePath) withContext(Dispatchers.IO) { source.delete() }
        }
    }
}
