package com.jurnalcore.slr

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jurnalcore.domain.ai.AiOrchestrator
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
import kotlinx.coroutines.flow.Flow
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import java.io.File
import java.security.MessageDigest

class PrismaEngine(
    private val papers: PaperRepository,
    private val prismaRepository: PrismaRepository
) {
    fun observeState(): Flow<PrismaState> = prismaRepository.observeState()

    fun validate(state: PrismaState): List<String> {
        val issues = mutableListOf<String>()
        if (state.duplicatesRemoved > state.identifiedCount) {
            issues += "Duplicates removed (${state.duplicatesRemoved}) exceeds identified records (${state.identifiedCount})."
        }
        val expectedScreened = state.identifiedCount - state.duplicatesRemoved
        if (state.screenedTitleAbstract != expectedScreened) {
            issues += "Screened count (${state.screenedTitleAbstract}) does not equal identified minus duplicates ($expectedScreened)."
        }
        val expectedFullText = state.screenedTitleAbstract - state.excludedScreeningCount
        if (state.fullTextAssessed != expectedFullText) {
            issues += "Full-text assessed (${state.fullTextAssessed}) does not equal screened minus screening exclusions ($expectedFullText)."
        }
        val maxIncluded = state.fullTextAssessed - state.excludedFullTextCount
        if (state.includedCount > maxIncluded) {
            issues += "Included studies (${state.includedCount}) exceeds eligible full-text records ($maxIncluded)."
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
                .filter { it.isNotBlank() && it != "Not specified" }
                .joinToString(" — ")
                .ifBlank { "Not stated" }
            val sample = extractSampleSentence(sec.methodology.ifBlank { p.rawCleanTranscript })
            val findings = sec.results.ifBlank {
                if (p.rawCleanTranscript.isNotBlank()) ai.summarize(p.rawCleanTranscript, 2).text else "Not stated"
            }
            val gap = sec.limitations.ifBlank {
                runCatching { ai.extractResearchGap(p).text }.getOrDefault("").ifBlank { "Not stated" }
            }
            LiteratureMatrixRow(
                paperId = p.id,
                authorYear = CitationFormatter.authorYearLabel(p),
                title = p.title.ifBlank { "(untitled)" },
                objective = sec.objectives.ifBlank { sec.background.take(280) }.ifBlank { "Not stated" },
                methodAndDesign = method,
                sampleOrDataset = sample,
                keyFindings = findings,
                researchGap = gap
            )
        }

    private fun extractSampleSentence(text: String): String {
        if (text.isBlank()) return "Not stated"
        val cue = Regex("\\b(sample|dataset|participants?|respondents?|subjects?|n\\s*=|sampel|responden|partisipan)\\b", RegexOption.IGNORE_CASE)
        return text.split(Regex("(?<=[.!?])\\s+"))
            .firstOrNull { cue.containsMatchIn(it) && it.length in 15..350 }
            ?.trim()
            ?: "Not stated"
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

        val inbox = inboxDir(applicationContext)
        val storageDir = File(applicationContext.filesDir, "papers").apply { mkdirs() }
        val files = inbox.listFiles { f -> f.isFile && f.extension.equals("pdf", ignoreCase = true) }
            ?.sortedBy { it.lastModified() }
            ?: return Result.success()

        for (file in files) {
            try {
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

                val blocks = extractPdfBlocks(applicationContext, storedFile)
                val parsed = engine.parse(blocks)
                val meta = parsed.metadata

                val doi = meta.doi?.trim().orEmpty()
                if (doi.isNotEmpty()) {
                    val existingDoi = repository.findByDoi(doi)
                    if (existingDoi != null) {
                        repository.logDuplicate(existingDoi.id, DuplicateReason.SAME_DOI, doi, storedFile.name)
                        storedFile.delete()
                        continue
                    }
                }

                val imrad = ImradSections(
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

                repository.insert(
                    PaperDocument(
                        sha256Hash = hash,
                        filePath = storedFile.absolutePath,
                        title = meta.title.ifBlank { storedFile.nameWithoutExtension },
                        authors = meta.authors.map { it.fullName },
                        year = meta.year,
                        journalOrBook = meta.journal.orEmpty(),
                        volume = meta.volume.orEmpty(),
                        issue = meta.issue.orEmpty(),
                        pages = meta.pages.orEmpty(),
                        doi = doi,
                        rawCleanTranscript = parsed.transcript,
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

    private fun extractPdfBlocks(context: Context, pdfFile: File): List<ReadingBlock> {
        runCatching {
            val loaderCls = Class.forName("com.tom_roush.pdfbox.android.PDFBoxResourceLoader")
            loaderCls.getMethod("init", Context::class.java).invoke(null, context.applicationContext)
            val pdDocCls = Class.forName("com.tom_roush.pdfbox.pdmodel.PDDocument")
            val stripperCls = Class.forName("com.tom_roush.pdfbox.text.PDFTextStripper")
            val doc = pdDocCls.getMethod("load", File::class.java).invoke(null, pdfFile)
            try {
                val pagesCount = pdDocCls.getMethod("getNumberOfPages").invoke(doc) as Int
                val stripper = stripperCls.getDeclaredConstructor().newInstance()
                val setStart = stripperCls.getMethod("setStartPage", Int::class.javaPrimitiveType)
                val setEnd = stripperCls.getMethod("setEndPage", Int::class.javaPrimitiveType)
                val getText = stripperCls.getMethod("getText", pdDocCls)
                val blocks = mutableListOf<ReadingBlock>()
                for (page in 1..pagesCount) {
                    setStart.invoke(stripper, page)
                    setEnd.invoke(stripper, page)
                    val pageText = (getText.invoke(stripper, doc) as? String).orEmpty()
                    pageText.split(Regex("\\n\\s*\\n"))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { blocks += ReadingBlock(text = it, page = page) }
                }
                if (blocks.isNotEmpty()) return blocks
            } finally {
                pdDocCls.getMethod("close").invoke(doc)
            }
        }
        val raw = pdfFile.readBytes().toString(Charsets.ISO_8859_1)
        val literals = Regex("\\(([^()\\\\]{3,})\\)")
            .findAll(raw)
            .map { it.groupValues[1].trim() }
            .filter { it.any { c -> c.isLetter() } }
            .joinToString(" ")
        return if (literals.isBlank()) emptyList() else listOf(ReadingBlock(text = literals, page = 1))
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
