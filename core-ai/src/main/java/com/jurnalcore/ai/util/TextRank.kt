package com.jurnalcore.ai.util

import kotlin.math.ln

object TextRank {

    fun candidates(sentences: List<String>, maxCount: Int = 300): List<String> {
        val filtered = sentences.filter {
            val words = TextTools.wordCount(it)
            words in 6..70 && it.count { c -> c.isLetter() } >= it.length * 0.5
        }
        if (filtered.size <= maxCount) return filtered
        val step = Math.ceil(filtered.size / maxCount.toDouble()).toInt()
        return filtered.filterIndexed { i, _ -> i % step == 0 }
    }

    fun rank(sentences: List<String>, iterations: Int = 30, damping: Double = 0.85): DoubleArray {
        val n = sentences.size
        if (n == 0) return DoubleArray(0)
        if (n == 1) return doubleArrayOf(1.0)
        val sets = sentences.map { TextTools.tokenize(it).toHashSet() }
        val w = Array(n) { DoubleArray(n) }
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val a = sets[i]
                val b = sets[j]
                if (a.size < 2 || b.size < 2) continue
                val small = if (a.size <= b.size) a else b
                val large = if (a.size <= b.size) b else a
                var common = 0
                for (t in small) if (t in large) common++
                if (common == 0) continue
                val s = common / (ln(a.size.toDouble()) + ln(b.size.toDouble()))
                w[i][j] = s
                w[j][i] = s
            }
        }
        val out = DoubleArray(n) { w[it].sum() }
        var score = DoubleArray(n) { 1.0 / n }
        repeat(iterations) {
            val next = DoubleArray(n) { (1 - damping) / n }
            for (j in 0 until n) {
                if (out[j] == 0.0) continue
                val share = damping * score[j] / out[j]
                for (i in 0 until n) {
                    if (w[j][i] > 0) next[i] += share * w[j][i]
                }
            }
            score = next
        }
        return score
    }

    fun topSentences(sentences: List<String>, k: Int): List<String> {
        if (sentences.isEmpty() || k <= 0) return emptyList()
        if (sentences.size <= k) return sentences
        val scores = rank(sentences)
        return scores.indices
            .sortedByDescending { scores[it] }
            .take(k)
            .sorted()
            .map { sentences[it] }
    }

    fun summarize(text: String, k: Int): List<String> {
        val cands = candidates(TextTools.splitSentences(text))
        return topSentences(cands, k)
    }
}
