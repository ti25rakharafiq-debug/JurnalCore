package com.jurnalcore.ai.gemini

import com.jurnalcore.ai.analysis.ImradJson
import com.jurnalcore.ai.model.AiEngine
import com.jurnalcore.ai.model.ImradAnalysis
import com.jurnalcore.ai.model.ImradSection
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.MatrixColumn
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.model.PrismaCriteria
import com.jurnalcore.ai.model.RetrievedPassage
import com.jurnalcore.ai.model.ScreeningDecision
import com.jurnalcore.ai.model.ScreeningResult
import com.jurnalcore.ai.retrieval.GroundedAnswerFormatter
import com.jurnalcore.ai.util.JsonUtil
import com.jurnalcore.ai.util.Schema
import com.jurnalcore.ai.util.TokenChunker
import org.json.JSONArray
import java.util.Locale

/** Online (Gemini) implementations of every AI-assisted capability. Throws GeminiException on any failure. */
class GeminiFeatureService(private val client: GeminiClient) {

    // ---------- Transcript cleaning & translation ----------

    suspend fun translate(text: String, source: LanguageCode, target: LanguageCode, o: GeminiCallOptions): String =
        mapChunks(text, TEXT_CHUNK_TOKENS) { chunk ->
            val out = client.generateText(chunk, GeminiPrompts.translateSystem(source, target), o.copy(temperature = 0.2))
            guardLength(chunk, out)
            out
        }

    suspend fun polish(text: String, language: LanguageCode, o: GeminiCallOptions): String =
        mapChunks(text, TEXT_CHUNK_TOKENS) { chunk ->
            val out = client.generateText(chunk, GeminiPrompts.polishSystem(language), o.copy(temperature = 0.1))
            guardLength(chunk, out)
            out
        }

    private suspend fun mapChunks(text: String, maxTokens: Int, block: suspend (String) -> String): String {
        val parts = TokenChunker.split(text, maxTokens)
        if (parts.isEmpty()) throw GeminiException.EmptyResponse()
        val out = ArrayList<String>(parts.size)
        for (p in parts) out.add(block(p).trim())
        return out.joinToString("\n\n")
    }

    private fun guardLength(input: String, output: String) {
        if (input.length > 400 && output.length < input.length * 0.3) {
            throw GeminiException.MalformedResponse("output much shorter than input (possible truncation)")
        }
    }

    // ---------- Deep IMRAD analysis ----------

    suspend fun analyzeImrad(
        title: String,
        cleanedText: String,
        language: LanguageCode,
        o: GeminiCallOptions
    ): ImradAnalysis {
        val chunks = TokenChunker.split(cleanedText, o.chunkTokens)
        if (chunks.isEmpty()) throw GeminiException.EmptyResponse()
        val system = GeminiPrompts.imradSystem(language)
        val schema = GeminiPrompts.imradSchema()

        if (chunks.size == 1) {
            val json = client.generateJson(analysisPrompt(title, chunks[0], 1, 1), system, schema, o)
            return ImradJson.parse(json, title)
        }

        val partials = JSONArray()
        for ((i, chunk) in chunks.withIndex()) {
            partials.put(client.generateJson(analysisPrompt(title, chunk, i + 1, chunks.size), system, schema, o))
        }
        val mergePrompt = "PAPER TITLE: " + title + "\n" +
            "The paper was analyzed in " + chunks.size + " consecutive parts. Merge the partial analyses below " +
            "(a JSON array) into ONE final analysis of the whole paper.\n" + partials.toString()
        val merged = client.generateJson(
            mergePrompt,
            system + " When merging, deduplicate items, keep the most precise statistics, and reconcile the " +
                "methodology classification across parts.",
            schema,
            o
        )
        return ImradJson.parse(merged, title)
    }

    private fun analysisPrompt(title: String, text: String, index: Int, total: Int): String = buildString {
        append("PAPER TITLE: ").append(title).append('\n')
        if (total > 1) {
            append("This is part ").append(index).append(" of ").append(total)
                .append(" of the paper. Fill only what this part supports; leave other fields empty.\n")
        }
        append("--- TEXT START ---\n").append(text).append("\n--- TEXT END ---")
    }

    // ---------- Grounded Q&A ----------

    suspend fun answer(question: String, passages: List<RetrievedPassage>, o: GeminiCallOptions): String {
        val prompt = GroundedAnswerFormatter.buildPrompt(question, passages)
        return client.generateText(
            prompt,
            GeminiPrompts.GROUNDED_QA_SYSTEM,
            o.copy(temperature = 0.1, maxOutputTokens = 2048)
        )
    }

    // ---------- Section summary ----------

    suspend fun summarize(text: String, section: ImradSection?, language: LanguageCode, o: GeminiCallOptions): String {
        val label = GeminiPrompts.sectionLabel(section, language)
        val system = GeminiPrompts.summarizeSystem(language, label)
        val opts = o.copy(maxOutputTokens = 2048)
        val chunks = TokenChunker.split(text, o.chunkTokens)
        if (chunks.isEmpty()) throw GeminiException.EmptyResponse()
        if (chunks.size == 1) return client.generateText(chunks[0], system, opts)
        val partial = ArrayList<String>(chunks.size)
        for (c in chunks) partial.add(client.generateText(c, system, opts))
        return client.generateText(
            partial.joinToString("\n\n"),
            system + " The text is a set of partial summaries of consecutive parts; combine them into one coherent summary.",
            opts
        )
    }

    // ---------- Batch matrix ----------

    suspend fun matrixCells(
        paper: PaperDocument,
        columns: List<MatrixColumn>,
        excerpts: String,
        language: LanguageCode,
        o: GeminiCallOptions
    ): Map<String, String> {
        if (columns.isEmpty()) return emptyMap()
        val schema = Schema.obj(columns.associate { it.key to Schema.string(it.hint) }, columns.map { it.key })
        val prompt = buildString {
            append("PAPER METADATA:\nTitle: ").append(paper.title).append('\n')
            paper.year?.let { append("Year: ").append(it).append('\n') }
            if (paper.authors.isNotEmpty()) append("Authors: ").append(paper.authors.joinToString("; ")).append('\n')
            append("\nCOLUMNS TO FILL:\n")
            for (c in columns) {
                append("- ").append(c.key).append(": ").append(c.label).append(" (").append(c.hint).append(")\n")
            }
            append("\nEXCERPTS:\n").append(excerpts)
        }
        val json = client.generateJson(
            prompt,
            GeminiPrompts.matrixSystem(language),
            schema,
            o.copy(maxOutputTokens = 4096)
        )
        val none = GeminiPrompts.notReported(language)
        return columns.associate { it.key to json.optString(it.key).trim().ifEmpty { none } }
    }

    // ---------- PRISMA screening ----------

    suspend fun screenBatch(
        criteria: PrismaCriteria,
        papers: List<PaperDocument>,
        language: LanguageCode,
        o: GeminiCallOptions
    ): List<ScreeningResult> {
        if (papers.isEmpty()) return emptyList()
        val decisionSchema = Schema.obj(
            linkedMapOf(
                "paperId" to Schema.string(),
                "decision" to Schema.string(null, listOf("INCLUDE", "EXCLUDE", "MAYBE")),
                "confidence" to Schema.number("confidence between 0 and 1"),
                "matchedInclusion" to Schema.array(Schema.string()),
                "triggeredExclusion" to Schema.array(Schema.string()),
                "reason" to Schema.string("one or two sentences")
            ),
            listOf("paperId", "decision", "confidence", "reason")
        )
        val schema = Schema.obj(linkedMapOf("decisions" to Schema.array(decisionSchema)), listOf("decisions"))

        val prompt = buildString {
            append("RESEARCH QUESTION: ").append(criteria.researchQuestion.ifBlank { "(not specified)" }).append('\n')
            append("INCLUSION CRITERIA:\n")
            if (criteria.inclusion.isEmpty()) append("- (none)\n")
            else for (c in criteria.inclusion) append("- ").append(c).append('\n')
            append("EXCLUSION CRITERIA:\n")
            if (criteria.exclusion.isEmpty()) append("- (none)\n")
            else for (c in criteria.exclusion) append("- ").append(c).append('\n')
            append("\nPAPERS:\n")
            for (p in papers) {
                append("--- paperId: ").append(p.id).append('\n')
                append("Title: ").append(p.title).append('\n')
                p.year?.let { append("Year: ").append(it).append('\n') }
                val body = (p.abstractText?.takeIf { it.isNotBlank() } ?: p.fullText.take(2500)).take(2000)
                append("Abstract/excerpt: ").append(body.replace(Regex("\\s+"), " ")).append("\n\n")
            }
        }
        val json = client.generateJson(
            prompt,
            GeminiPrompts.prismaSystem(language),
            schema,
            o.copy(maxOutputTokens = 4096)
        )

        val byId = papers.associateBy { it.id }
        val out = ArrayList<ScreeningResult>()
        for (d in JsonUtil.objects(json.optJSONArray("decisions"))) {
            val paper = byId[d.optString("paperId")] ?: continue
            val decision = runCatching {
                ScreeningDecision.valueOf(d.optString("decision").uppercase(Locale.ROOT))
            }.getOrNull() ?: continue
            val reasons = ArrayList<String>()
            d.optString("reason").trim().takeIf { it.isNotEmpty() }?.let { reasons.add(it) }
            JsonUtil.strings(d.optJSONArray("matchedInclusion")).forEach {
                reasons.add(if (language == LanguageCode.INDONESIAN) "Memenuhi inklusi: $it" else "Meets inclusion: $it")
            }
            JsonUtil.strings(d.optJSONArray("triggeredExclusion")).forEach {
                reasons.add(if (language == LanguageCode.INDONESIAN) "Memicu eksklusi: $it" else "Triggers exclusion: $it")
            }
            out.add(
                ScreeningResult(
                    paperId = paper.id,
                    title = paper.title,
                    decision = decision,
                    reasons = reasons,
                    confidence = d.optDouble("confidence", 0.5).coerceIn(0.0, 1.0),
                    engine = AiEngine.GEMINI
                )
            )
        }
        return out
    }

    companion object {
        private const val TEXT_CHUNK_TOKENS = 3000
    }
}
