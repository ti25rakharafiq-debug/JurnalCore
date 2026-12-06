package com.jurnalcore.slr

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jurnalcore.domain.ai.AiOrchestrator
import com.jurnalcore.domain.model.AiMode
import com.jurnalcore.domain.model.DuplicateReason
import com.jurnalcore.domain.model.ImradSections
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.LiteratureMatrixRow
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.model.PrismaState
import com.jurnalcore.domain.model.ProcessingStatus
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.domain.repository.PrismaRepository
import com.jurnalcore.parser.AcademicEngine
import com.jurnalcore.parser.CitationFormatter
import com.jurnalcore.parser.model.ReadingBlock
import com.jurnalcore.parser.model.SectionType
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.flow.Flow
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.InflaterInputStream

class PrismaEngine(
    private val papers: PaperRepository,
    private val prismaRepository: PrismaRepository
) {
    fun observeState(): Flow<PrismaState> = prismaRepository.observeState()

    fun validate(state: PrismaState): List<String> {
        val issues = mutableListOf<String>()
        if (state.duplicatesRemoved > state.identifiedCount) {
            issues += "Duplikat dihapus (${state.duplicatesRemoved}) melebihi data teridentifikasi (${state.identifiedCount})."
        }
        val expectedScreened = state.identifiedCount - state.duplicatesRemoved
        if (state.screenedTitleAbstract != expectedScreened) {
            issues += "Jumlah screening (${state.screenedTitleAbstract}) tidak sesuai dengan teridentifikasi dikurangi duplikat ($expectedScreened)."
        }
        val expectedFullText = state.screenedTitleAbstract - state.excludedScreeningCount
        if (state.fullTextAssessed != expectedFullText) {
            issues += "Penilaian teks lengkap (${state.fullTextAssessed}) tidak sesuai dengan hasil screening ($expectedFullText)."
        }
        val maxIncluded = state.fullTextAssessed - state.excludedFullTextCount
        if (state.includedCount > maxIncluded) {
            issues += "Studi inklusi (${state.includedCount}) melebihi kandidat teks lengkap ($maxIncluded)."
        }
        return issues
    }

    suspend fun include(id: Long) =
        papers.setInclusion(id, InclusionStatus.INCLUDED, "")

    suspend fun excludeAtScreening(id: Long, reason: String) =
        papers.setInclusion(id, InclusionStatus.EXCLUDED_SCREENING, reason)

    suspend fun excludeAtFullText(id: Long, reason: String) =
        papers.setInclusion(id, InclusionStatus.EXCLUDED_FULL_TEXT, reason)

    suspend fun reset(id: Long) =
        papers.setInclusion(id, InclusionStatus.PENDING, "")
}

class LiteratureMatrixGenerator(
    private val ai: AiOrchestrator
) {
    suspend fun generate(papers: List<PaperDocument>): List<LiteratureMatrixRow> =
        papers.map { p ->
            val sec = p.imradSections
            val method = listOf(sec.researchType, sec.methodology)
                .filter { it.isNotBlank() && it != "Not specified" && it != "Tidak disebutkan" }
                .joinToString(" — ")
                .ifBlank { "Belum teridentifikasi" }
            val sample = extractSampleSentence(sec.methodology.ifBlank { p.rawCleanTranscript })
            val findings = sec.results.ifBlank {
                if (p.rawCleanTranscript.isNotBlank()) {
                    runCatching { ai.summarize(p.rawCleanTranscript, 3).text }.getOrDefault("")
                        .ifBlank { p.rawCleanTranscript.take(350) }
                } else "Belum ada teks"
            }
            val gap = sec.limitations.ifBlank {
                runCatching { ai.extractResearchGap(p).text }.getOrDefault("").ifBlank { "Belum teridentifikasi" }
            }
            LiteratureMatrixRow(
                paperId = p.id,
                authorYear = CitationFormatter.authorYearLabel(p),
                title = p.title.ifBlank { "(Tanpa judul)" },
                objective = sec.objectives.ifBlank { sec.background.take(280) }.ifBlank { "Belum teridentifikasi" },
                methodAndDesign = method,
                sampleOrDataset = sample,
                keyFindings = findings,
                researchGap = gap
            )
        }

    private fun extractSampleSentence(text: String): String {
        if (text.isBlank()) return "Belum teridentifikasi"
        val cue = Regex("\\b(sample|dataset|participants?|respondents?|subjects?|n\\s*=|sampel|responden|partisipan|populasi)\\b", RegexOption.IGNORE_CASE)
        return text.split(Regex("(?<=[.!?])\\s+"))
            .firstOrNull { cue.containsMatchIn(it) && it.length in 15..350 }
            ?.trim()
            ?: "Belum teridentifikasi"
    }
}

class BatchImportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val koin = GlobalContext.getOrNull() ?: return Result.retry()
        val repository: PaperRepository = koin.get()
        val engine: AcademicEngine = koin.get()
        val ai: AiOrchestrator = koin.get()

        runCatching { PDFBoxResourceLoader.init(applicationContext) }

        val inbox = inboxDir(applicationContext)
        val storageDir = File(applicationContext.filesDir, "papers").apply { mkdirs() }
        val files = inbox.listFiles { f -> f.isFile && f.extension.equals("pdf", ignoreCase = true) }
            ?.sortedBy { it.lastModified() }
            ?: return Result.success()

        for (file in files) {
            try {
                val originalTitle = file.nameWithoutExtension
                    .replace(Regex("^\\d+_\\d+_"), "")
                    .replace('_', ' ')
                    .trim()
                    .ifBlank { "Dokumen Jurnal" }

                val hash = sha256(file)
                val existingHash = repository.findByHash(hash)
                if (existingHash != null) {
                    repository.logDuplicate(existingHash.id, DuplicateReason.SAME_FILE_HASH, hash, file.name)
                    file.delete()
                    continue
                }

                val storedFile = File(storageDir, "$hash.pdf")
                file.copyTo(storedFile, overwrite = true)
                file.delete()

                val blocks = extractPdfBlocks(storedFile)
                val parsed = engine.parse(blocks)
                val meta = parsed.metadata

                val doi = "".trim()
                if (doi.isNotEmpty()) {
                    val existingDoi = repository.findByDoi(doi)
                    if (existingDoi != null) {
                        repository.logDuplicate(existingDoi.id, DuplicateReason.SAME_DOI, doi, storedFile.name)
                        storedFile.delete()
                        continue
                    }
                }

                val rawTranscript = parsed.transcript
                    .ifBlank { blocks.joinToString("\n\n") { it.text } }
                    .trim()

                var imrad = ImradSections(
                    abstractText = parsed.sectionText(SectionType.ABSTRACT),
                    background = parsed.sectionText(SectionType.BACKGROUND),
                    objectives = parsed.sectionText(SectionType.OBJECTIVES),
                    methodology = parsed.sectionText(SectionType.METHODOLOGY),
                    researchType = parsed.researchType.type.labelEn,
                    results = parsed.sectionText(SectionType.RESULTS),
                    discussion = parsed.sectionText(SectionType.DISCUSSION),
                    conclusion = parsed.sectionText(SectionType.CONCLUSION),
                    limitations = parsed.sectionText(SectionType.LIMITATIONS)
                )
                imrad = ai.refineImrad(imrad)

                val candidateTitle = meta.title.trim()
                val resolvedTitle = if (
                    candidateTitle.length >= 6 &&
                    !candidateTitle.matches(Regex("^[0-9a-fA-F]{16,}$")) &&
                    candidateTitle.count { it.isLetter() } >= 4
                ) candidateTitle else originalTitle

                var translated = ""
                if (rawTranscript.isNotBlank() && ai.mode.value != AiMode.OFFLINE_ONLY) {
                    val sourceSnippet = imrad.abstractText.ifBlank { rawTranscript.take(2500) }
                    translated = runCatching { ai.translate(sourceSnippet, "en", "id").text }.getOrDefault("")
                    if (imrad.results.isBlank()) {
                        val sum = runCatching { ai.summarize(rawTranscript.take(8000), 4).text }.getOrDefault("")
                        if (sum.isNotBlank()) imrad = imrad.copy(results = sum)
                    }
                }

                repository.insert(
                    PaperDocument(
                        sha256Hash = hash,
                        filePath = storedFile.absolutePath,
                        title = resolvedTitle,
                        authors = meta.authors.map { it.fullName }.filter { it.isNotBlank() },
                        year = meta.year,
                        journalOrBook = "",
                        volume = "",
                        issue = "",
                        pages = "",
                        doi = doi,
                        rawCleanTranscript = rawTranscript,
                        translatedTranscript = translated,
                        imradSections = imrad,
                        processingStatus = ProcessingStatus.COMPLETED
                    )
                )
            } catch (_: Exception) {
                file.delete()
            }
        }
        return Result.success()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extractPdfBlocks(pdfFile: File): List<ReadingBlock> {
        val pdfBoxResult = runCatching {
            PDDocument.load(pdfFile).use { doc ->
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val blocks = mutableListOf<ReadingBlock>()
                for (page in 1..doc.numberOfPages) {
                    stripper.startPage = page
                    stripper.endPage = page
                    val text = stripper.getText(doc).orEmpty()
                    text.split(Regex("\\n\\s*\\n"))
                        .map { it.replace(Regex("\\s+"), " ").trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { blocks += ReadingBlock(text = it, page = page) }
                }
                blocks
            }
        }.getOrNull()

        if (!pdfBoxResult.isNullOrEmpty()) return pdfBoxResult

        // Fallback dekoder FlateDecode murni (hanya ekstrak teks terbaca, bukan biner terkompresi)
        val bytes = pdfFile.readBytes()
        val latin = bytes.toString(Charsets.ISO_8859_1)
        val collected = StringBuilder()
        var cursor = 0
        while (true) {
            val sIdx = latin.indexOf("stream", cursor)
            if (sIdx == -1) break
            var dataStart = sIdx + 6
            if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++
            val eIdx = latin.indexOf("endstream", dataStart)
            if (eIdx == -1) break
            if (eIdx > dataStart) {
                val slice = bytes.copyOfRange(dataStart, eIdx)
                val inflated = runCatching {
                    InflaterInputStream(ByteArrayInputStream(slice)).use { it.readBytes().toString(Charsets.ISO_8859_1) }
                }.getOrNull()
                if (inflated != null) {
                    Regex("\\(([^()\\\\]{2,})\\)").findAll(inflated).forEach { m ->
                        val clean = m.groupValues[1].filter { ch -> ch in ' '..'~' }
                        if (clean.any { it.isLetter() }) collected.append(clean).append(' ')
                    }
                }
            }
            cursor = eIdx + 9
        }
        val fallbackText = collected.toString().replace(Regex("\\s+"), " ").trim()
        return if (fallbackText.isBlank()) emptyList() else listOf(ReadingBlock(text = fallbackText, page = 1))
    }

    companion object {
        private const val WORK_NAME = "jurnalcore_batch_import"

        fun inboxDir(context: Context): File =
            File(context.filesDir, "pdf_inbox").apply { mkdirs() }

        fun enqueue(context: Context) {
            val req = OneTimeWorkRequestBuilder<BatchImportWorker>().build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }
}

val slrModule = module {
    single { AcademicEngine() }
    single { PrismaEngine(get(), get()) }
    single { LiteratureMatrixGenerator(get()) }
}
