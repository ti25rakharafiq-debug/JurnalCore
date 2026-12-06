package com.jurnalcore.ai.retrieval

import com.jurnalcore.ai.model.PaperChunk
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.model.RetrievedPassage
import com.jurnalcore.ai.util.TextTools
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Hybrid BM25 + TF-IDF cosine retriever over overlapping paper chunks. */
class RetrievalIndex(
    val chunks: List<PaperChunk>,
    private val k1: Double = 1.5,
    private val b: Double = 0.75
) {
    private val df = HashMap<String, Int>()
    private val tf: List<Map<String, Int>>
    private val len: IntArray
    private val avgLen: Double
    private val tfidfNorm: DoubleArray

    init {
        tf = chunks.map { c ->
            val m = HashMap<String, Int>()
            for (t in TextTools.tokenize(c.text)) m.merge(t, 1) { x, y -> x + y }
            m
        }
        len = IntArray(chunks.size) { tf[it].values.sum() }
        for (m in tf) for (t in m.keys) df.merge(t, 1) { x, y -> x + y }
        avgLen = if (chunks.isEmpty()) 1.0 else max(1.0, len.average())
        val n = chunks.size
        tfidfNorm = DoubleArray(n) { i ->
            var sum = 0.0
            for ((t, f) in tf[i]) {
                val w = (1 + ln(f.toDouble())) * idfTf(t, n)
                sum += w * w
            }
            sqrt(sum)
        }
    }

    private fun idfTf(term: String, n: Int): Double = ln((n + 1.0) / ((df[term] ?: 0) + 1.0)) + 1.0

    fun search(query: String, topK: Int = 3): List<RetrievedPassage> {
        if (chunks.isEmpty() || topK <= 0) return emptyList()
        val qTokens = TextTools.tokenize(query)
        if (qTokens.isEmpty()) return emptyList()
        val qtf = HashMap<String, Int>()
        for (t in qTokens) qtf.merge(t, 1) { x, y -> x + y }
        val qTerms = qtf.keys.filter { df.containsKey(it) }
        if (qTerms.isEmpty()) return emptyList()

        val n = chunks.size
        val idfBm = qTerms.associateWith { ln(1 + (n - df.getValue(it) + 0.5) / (df.getValue(it) + 0.5)) }
        val qW = qTerms.associateWith { (1 + ln(qtf.getValue(it).toDouble())) * idfTf(it, n) }
        val qNorm = sqrt(qW.values.sumOf { it * it })

        val bm = DoubleArray(n)
        val cos = DoubleArray(n)
        val matched = IntArray(n)
        for (i in 0 until n) {
            var score = 0.0
            var dot = 0.0
            for (t in qTerms) {
                val f = tf[i][t] ?: continue
                matched[i]++
                score += idfBm.getValue(t) * (f * (k1 + 1)) / (f + k1 * (1 - b + b * len[i] / avgLen))
                dot += qW.getValue(t) * (1 + ln(f.toDouble())) * idfTf(t, n)
            }
            bm[i] = score
            cos[i] = if (tfidfNorm[i] > 0 && qNorm > 0) dot / (tfidfNorm[i] * qNorm) else 0.0
        }
        val maxBm = bm.maxOrNull() ?: 0.0
        if (maxBm <= 0.0) return emptyList()

        val distinctQuery = qtf.size.toDouble()
        return (0 until n)
            .filter { matched[it] > 0 }
            .map { i ->
                RetrievedPassage(
                    chunk = chunks[i],
                    score = 0.65 * (bm[i] / maxBm) + 0.35 * cos[i],
                    bm25 = bm[i],
                    cosine = cos[i],
                    coverage = matched[i] / distinctQuery
                )
            }
            .sortedByDescending { it.score }
            .take(topK)
    }

    companion object {
        fun forPapers(papers: List<PaperDocument>): RetrievalIndex =
            RetrievalIndex(papers.flatMap { PaperChunker.chunk(it) })
    }
}

class RetrievalIndexCache(private val maxEntries: Int = 6) {

    private val cache = object : LinkedHashMap<String, RetrievalIndex>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RetrievalIndex>?): Boolean =
            size > maxEntries
    }

    fun get(papers: List<PaperDocument>): RetrievalIndex {
        val key = papers.joinToString("|") { it.id + ":" + it.pages.size + ":" + it.fullText.hashCode() }
        synchronized(cache) {
            cache[key]?.let { return it }
        }
        val built = RetrievalIndex.forPapers(papers)
        synchronized(cache) { cache[key] = built }
        return built
    }

    fun clear() = synchronized(cache) { cache.clear() }
}
