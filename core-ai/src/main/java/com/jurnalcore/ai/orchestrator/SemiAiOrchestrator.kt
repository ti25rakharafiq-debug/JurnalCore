package com.jurnalcore.ai.orchestrator

import android.content.Context
import android.util.Log
import com.jurnalcore.ai.analysis.BuiltInLocalAnalysisEngine
import com.jurnalcore.ai.analysis.ImradRenderer
import com.jurnalcore.ai.analysis.LocalAnalysisEngine
import com.jurnalcore.ai.citation.BibliographyFormatter
import com.jurnalcore.ai.gemini.GeminiClient
import com.jurnalcore.ai.gemini.GeminiException
import com.jurnalcore.ai.gemini.GeminiFeatureService
import com.jurnalcore.ai.gemini.GeminiHealth
import com.jurnalcore.ai.gemini.GeminiKeyStore
import com.jurnalcore.ai.matrix.LocalMatrixEngine
import com.jurnalcore.ai.model.AiEngine
import com.jurnalcore.ai.model.AiMode
import com.jurnalcore.ai.model.AiResult
import com.jurnalcore.ai.model.CitationStyle
import com.jurnalcore.ai.model.ComparisonMatrix
import com.jurnalcore.ai.model.DefaultMatrixColumns
import com.jurnalcore.ai.model.FallbackReason
import com.jurnalcore.ai.model.GroundedAnswer
import com.jurnalcore.ai.model.ImradReport
import com.jurnalcore.ai.model.ImradSection
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.MatrixColumn
import com.jurnalcore.ai.model.MatrixRow
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.model.PrismaCriteria
import com.jurnalcore.ai.model.PrismaReport
import com.jurnalcore.ai.model.ScreeningResult
import com.jurnalcore.ai.model.TranscriptRequest
import com.jurnalcore.ai.model.TranscriptResult
import com.jurnalcore.ai.retrieval.GroundedAnswerFormatter
import com.jurnalcore.ai.retrieval.RetrievalIndex
import com.jurnalcore.ai.retrieval.RetrievalIndexCache
import com.jurnalcore.ai.screening.LocalPrismaScreener
import com.jurnalcore.ai.translate.OfflineModelUnavailableException
import com.jurnalcore.ai.translate.OfflineTranslator
import com.jurnalcore.ai.util.AcademicTextCleaner
import com.jurnalcore.ai.util.NetworkMonitor
import com.jurnalcore.ai.util.SectionSplitter
import com.jurnalcore.ai.util.TextTools
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Unified dual-mode orchestrator: every capability has a local implementation (always available offline)
 * and a Gemini implementation. Gemini failures (429, safety blocks, timeouts, network drops, bad output)
 * silently fall back to the local engine; the returned AiResult tells the UI which engine produced the value.
 */
class SemiAiOrchestrator(
    context: Context,
    val keyStore: GeminiKeyStore = GeminiKeyStore(context),
    val network: NetworkMonitor = NetworkMonitor(context),
    val gemini: GeminiClient = GeminiClient(keyStore),
    private val localAnalysis: LocalAnalysisEngine = BuiltInLocalAnalysisEngine(),
    val offlineTranslator: OfflineTranslator = OfflineTranslator(),
    val health: GeminiHealth = GeminiHealth()
) {

    val gate = OnlineGate(keyStore, network, health)

    private val geminiFeatures = GeminiFeatureService(gemini)
    private val localMatrix = LocalMatrixEngine(localAnalysis)
    private val localPrisma = LocalPrismaScreener()
    private val indexCache = RetrievalIndexCache()

    // ---------- Settings ----------

    val mode: StateFlow<AiMode> get() = keyStore.modeFlow

    fun setMode(mode: AiMode) = keyStore.setMode(mode)

    fun saveApiKey(key: String) {
        keyStore.setApiKey(key)
        health.reset()
    }

    fun clearApiKey() {
        keyStore.clearApiKey()
        health.reset()
    }

    fun setModel(modelId: String) {
        keyStore.setModelId(modelId)
        health.reset()
    }

    suspend fun validateApiKey(): Result<Unit> = gemini.validateApiKey()

    suspend fun prepareOfflineModels(requireWifi: Boolean = true) = offlineTranslator.prepareModels(requireWifi)

    // ---------- Generic dual-mode runner ----------

    private suspend fun <T> dual(
        local: suspend () -> T,
        online: suspend (com.jurnalcore.ai.gemini.GeminiCallOptions) -> T
    ): AiResult<T> {
        val decision = gate.decide()
        if (!decision.allowed) return AiResult(local(), AiEngine.LOCAL, decision.reason)
        return try {
            val value = online(decision.options)
            health.onSuccess()
            AiResult(value, AiEngine.GEMINI)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiException) {
            health.onFailure(e)
            AiResult(local(), AiEngine.LOCAL, e.fallbackReason)
        } catch (e: Exception) {
            Log.w(TAG, "Online pipeline failed, using local engine", e)
            AiResult(local(), AiEngine.LOCAL, FallbackReason.BAD_RESPONSE)
        }
    }

    // ---------- 1. Transcript cleaning & bilingual translation ----------

    suspend fun processTranscript(
        raw: String,
        request: TranscriptRequest = TranscriptRequest()
    ): AiResult<TranscriptResult> {
        val cleaned = withContext(Dispatchers.Default) { AcademicTextCleaner.clean(raw) }
        val source = request.sourceLanguage ?: TextTools.detectLanguage(cleaned)
        val target = request.targetLanguage?.takeIf { it != source }
        return dual(
            local = { localTranscript(cleaned, source, target) },
            online = { opts ->
                if (target == null) {
                    val polished = geminiFeatures.polish(cleaned, source, opts)
                    TranscriptResult(polished, null, source, null, emptyList())
                } else {
                    val translated = geminiFeatures.translate(cleaned, source, target, opts)
                    TranscriptResult(cleaned, translated, source, target, emptyList())
                }
            }
        )
    }

    private suspend fun localTranscript(
        cleaned: String,
        source: LanguageCode,
        target: LanguageCode?
    ): TranscriptResult {
        if (target == null) return TranscriptResult(cleaned, null, source, null, emptyList())
        return try {
            val translated = offlineTranslator.translate(cleaned, source, target)
            TranscriptResult(cleaned, translated, source, target, emptyList())
        } catch (e: OfflineModelUnavailableException) {
            TranscriptResult(
                cleaned, null, source, target,
                listOf("OFFLINE_TRANSLATION_MODEL_MISSING:" + source.tag + "->" + target.tag)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Offline translation failed", e)
            TranscriptResult(
                cleaned, null, source, target,
                listOf("OFFLINE_TRANSLATION_FAILED:" + e.javaClass.simpleName)
            )
        }
    }

    // ---------- 2. Deep IMRAD & structured analysis ----------

    suspend fun analyzeImrad(
        paper: PaperDocument,
        language: LanguageCode = LanguageCode.INDONESIAN
    ): AiResult<ImradReport> = dual(
        local = {
            val analysis = localAnalysis.analyze(paper, language)
            ImradReport(analysis, ImradRenderer.render(analysis, language))
        },
        online = { opts ->
            val cleaned = withContext(Dispatchers.Default) { AcademicTextCleaner.clean(paper.fullText) }
            val analysis = geminiFeatures.analyzeImrad(paper.title, cleaned, language, opts)
            ImradReport(analysis, ImradRenderer.render(analysis, language))
        }
    )

    suspend fun summarizeSection(
        paper: PaperDocument,
        section: ImradSection?,
        language: LanguageCode = LanguageCode.INDONESIAN
    ): AiResult<String> = dual(
        local = { localAnalysis.summarizeSection(paper, section, language) },
        online = { opts ->
            val text = withContext(Dispatchers.Default) { sectionText(paper, section) }
            if (text.isBlank()) error("Section text not found")
            geminiFeatures.summarize(text, section, language, opts)
        }
    )

    private fun sectionText(paper: PaperDocument, section: ImradSection?): String {
        val split = SectionSplitter.split(AcademicTextCleaner.clean(paper.fullText))
        return if (section == null) {
            split.sections.filterKeys { it != ImradSection.REFERENCES }.values.joinToString("\n\n")
        } else {
            split.sections[section].orEmpty()
        }
    }

    // ---------- 3. Chat with Journal (grounded Q&A) ----------

    fun detectQuestionLanguage(question: String): LanguageCode {
        val idHits = ID_HINTS.findAll(question).count()
        val enHits = EN_HINTS.findAll(question).count()
        return when {
            idHits > enHits -> LanguageCode.INDONESIAN
            enHits > idHits -> LanguageCode.ENGLISH
            else -> TextTools.detectLanguage(question)
        }
    }

    suspend fun askJournal(question: String, papers: List<PaperDocument>): AiResult<GroundedAnswer> {
        val language = detectQuestionLanguage(question)
        val index = withContext(Dispatchers.Default) { indexCache.get(papers) }
        val passages = withContext(Dispatchers.Default) { index.search(question, ONLINE_TOP_K) }
        if (passages.isEmpty()) {
            return AiResult(GroundedAnswerFormatter.notFound(question, language), AiEngine.LOCAL)
        }
        return dual(
            local = { GroundedAnswerFormatter.localAnswer(question, passages.take(LOCAL_TOP_K), language) },
            online = { opts ->
                val text = geminiFeatures.answer(question, passages, opts).trim()
                val sources = GroundedAnswerFormatter.sourcesBlock(passages, language)
                GroundedAnswer(
                    question = question,
                    answer = if (sources.isEmpty()) text else text + "\n\n" + sources,
                    citations = GroundedAnswerFormatter.citationsOf(passages),
                    passages = passages,
                    foundInPaper = true
                )
            }
        )
    }

    // ---------- 4a. Batch comparison matrix ----------

    suspend fun buildMatrix(
        papers: List<PaperDocument>,
        columns: List<MatrixColumn> = emptyList(),
        language: LanguageCode = LanguageCode.INDONESIAN
    ): AiResult<ComparisonMatrix> {
        val cols = columns.ifEmpty { DefaultMatrixColumns.forLanguage(language) }
        val decision = gate.decide()
        var tripped = !decision.allowed
        var reason: FallbackReason? = decision.reason
        var onlineRows = 0
        val rows = ArrayList<MatrixRow>()

        for (paper in papers) {
            if (!tripped) {
                try {
                    rows.add(onlineMatrixRow(paper, cols, language, decision.options))
                    health.onSuccess()
                    onlineRows++
                    continue
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GeminiException) {
                    health.onFailure(e)
                    reason = e.fallbackReason
                    if (e.systemic) tripped = true
                } catch (e: Exception) {
                    Log.w(TAG, "Online matrix row failed for ${paper.id}", e)
                    reason = FallbackReason.BAD_RESPONSE
                }
            }
            rows.add(localMatrix.buildRow(paper, cols, language))
        }

        val engine = if (onlineRows > 0) AiEngine.GEMINI else AiEngine.LOCAL
        val fallback = if (onlineRows == papers.size) null else reason
        return AiResult(ComparisonMatrix(cols, rows), engine, fallback)
    }

    private suspend fun onlineMatrixRow(
        paper: PaperDocument,
        columns: List<MatrixColumn>,
        language: LanguageCode,
        options: com.jurnalcore.ai.gemini.GeminiCallOptions
    ): MatrixRow {
        val index = withContext(Dispatchers.Default) { indexCache.get(listOf(paper)) }
        val askColumns = columns.filter { it.key != "author_year" }
        val excerpts = withContext(Dispatchers.Default) { buildExcerpts(index, askColumns) }
        val fromModel = if (askColumns.isEmpty()) emptyMap()
        else geminiFeatures.matrixCells(paper, askColumns, excerpts, language, options)
        val cells = LinkedHashMap<String, String>()
        for (c in columns) {
            cells[c.key] = if (c.key == "author_year") LocalMatrixEngine.authorYear(paper)
            else fromModel[c.key].orEmpty()
        }
        return MatrixRow(paper.id, paper.title, cells, AiEngine.GEMINI)
    }

    private fun buildExcerpts(index: RetrievalIndex, columns: List<MatrixColumn>): String {
        val chosen = LinkedHashMap<Int, com.jurnalcore.ai.model.PaperChunk>()
        for (c in columns) {
            for (p in index.search(c.label + " " + c.hint, 2)) chosen.putIfAbsent(p.chunk.index, p.chunk)
        }
        val chunks = chosen.values.sortedBy { it.index }.ifEmpty { index.chunks.take(3) }
        val sb = StringBuilder()
        for (chunk in chunks) {
            val block = StringBuilder()
            block.append("[Pages ").append(chunk.pageStart).append('-').append(chunk.pageEnd)
            if (!chunk.section.isNullOrBlank()) block.append(" | ").append(chunk.section)
            block.append("]\n")
            var lastPage = -1
            for ((sentence, page) in GroundedAnswerFormatter.sentencesWithPages(chunk)) {
                if (page != lastPage) {
                    block.append("(p. ").append(page).append(") ")
                    lastPage = page
                }
                block.append(sentence).append(' ')
            }
            block.append("\n\n")
            if (sb.length + block.length > MAX_EXCERPT_CHARS) break
            sb.append(block)
        }
        return sb.toString()
    }

    // ---------- 4b. PRISMA screening assistant ----------

    suspend fun screenPrisma(
        papers: List<PaperDocument>,
        criteria: PrismaCriteria,
        language: LanguageCode = LanguageCode.INDONESIAN
    ): AiResult<PrismaReport> {
        val decision = gate.decide()
        val duplicates = localPrisma.markDuplicates(papers)
        val results = LinkedHashMap<String, ScreeningResult>()
        val pending = ArrayList<PaperDocument>()

        withContext(Dispatchers.Default) {
            for (p in papers) {
                if (p.id in duplicates) {
                    results[p.id] = localPrisma.duplicateResult(p, language)
                    continue
                }
                val hard = localPrisma.hardCheck(p, criteria, language)
                if (hard != null) results[p.id] = hard else pending.add(p)
            }
        }

        var onlineBatches = 0
        var reason: FallbackReason? = decision.reason
        if (decision.allowed) {
            for (batch in pending.chunked(PRISMA_BATCH)) {
                try {
                    val out = geminiFeatures.screenBatch(criteria, batch, language, decision.options)
                    health.onSuccess()
                    onlineBatches++
                    for (r in out) results[r.paperId] = r
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GeminiException) {
                    health.onFailure(e)
                    reason = e.fallbackReason
                    if (e.systemic) break
                } catch (e: Exception) {
                    Log.w(TAG, "Online PRISMA batch failed", e)
                    reason = FallbackReason.BAD_RESPONSE
                }
            }
        }

        val remaining = pending.filter { it.id !in results }
        if (remaining.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                for (p in remaining) results[p.id] = localPrisma.softScreen(p, criteria, language)
            }
        }

        val ordered = papers.mapNotNull { results[it.id] }
        val report = localPrisma.buildReport(criteria, ordered)
        val engine = if (onlineBatches > 0) AiEngine.GEMINI else AiEngine.LOCAL
        val fallback = if (remaining.isNotEmpty() || !decision.allowed) reason else null
        return AiResult(report, engine, fallback)
    }

    // ---------- Deterministic helpers ----------

    fun formatBibliography(
        papers: List<PaperDocument>,
        style: CitationStyle = CitationStyle.APA7,
        language: LanguageCode = LanguageCode.INDONESIAN
    ): String = BibliographyFormatter.render(papers, style, language)

    companion object {
        private const val TAG = "SemiAiOrchestrator"
        private const val LOCAL_TOP_K = 3
        private const val ONLINE_TOP_K = 4
        private const val MAX_EXCERPT_CHARS = 14_000
        private const val PRISMA_BATCH = 5

        private val ID_HINTS = Regex(
            "\\b(apa|apakah|bagaimana|mengapa|kenapa|siapa|berapa|kapan|dimana|jelaskan|sebutkan|metode|hasil|" +
                "penelitian|jurnal|sampel|yang|dengan|untuk|dalam|pada|adalah|dari)\\b",
            RegexOption.IGNORE_CASE
        )
        private val EN_HINTS = Regex(
            "\\b(what|how|why|who|which|when|where|does|did|is|are|the|of|in|method|methods|results|sample|study|paper)\\b",
            RegexOption.IGNORE_CASE
        )
    }
}
