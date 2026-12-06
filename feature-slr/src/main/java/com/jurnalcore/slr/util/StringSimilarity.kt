package com.jurnalcore.slr.util

import kotlin.math.max
import kotlin.math.min

object StringSimilarity {

    fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(
                    current[j - 1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + cost
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    fun levenshteinRatio(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val longest = max(a.length, b.length)
        if (longest == 0) return 1.0
        return 1.0 - levenshteinDistance(a, b).toDouble() / longest.toDouble()
    }

    fun jaroWinkler(a: String, b: String, prefixScale: Double = 0.1): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0

        val matchDistance = (max(a.length, b.length) / 2 - 1).coerceAtLeast(0)
        val aMatched = BooleanArray(a.length)
        val bMatched = BooleanArray(b.length)
        var matches = 0

        for (i in a.indices) {
            val start = max(0, i - matchDistance)
            val end = min(i + matchDistance + 1, b.length)
            for (j in start until end) {
                if (bMatched[j]) continue
                if (a[i] != b[j]) continue
                aMatched[i] = true
                bMatched[j] = true
                matches++
                break
            }
        }
        if (matches == 0) return 0.0

        var k = 0
        var halfTranspositions = 0
        for (i in a.indices) {
            if (!aMatched[i]) continue
            while (!bMatched[k]) k++
            if (a[i] != b[k]) halfTranspositions++
            k++
        }

        val m = matches.toDouble()
        val jaro = (m / a.length + m / b.length + (m - halfTranspositions / 2.0) / m) / 3.0

        var prefix = 0
        val maxPrefix = min(4, min(a.length, b.length))
        while (prefix < maxPrefix && a[prefix] == b[prefix]) prefix++

        return jaro + prefix * prefixScale * (1.0 - jaro)
    }

    /** Hybrid score: mean of Jaro-Winkler and normalized Levenshtein ratio. */
    fun hybrid(a: String, b: String): Double =
        0.5 * jaroWinkler(a, b) + 0.5 * levenshteinRatio(a, b)
}
