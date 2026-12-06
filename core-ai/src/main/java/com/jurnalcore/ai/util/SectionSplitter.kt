package com.jurnalcore.ai.util

import com.jurnalcore.ai.model.ImradSection

data class SplitSections(
    val sections: Map<ImradSection, String>,
    val headingsDetected: Boolean
)

object SectionSplitter {

    private val COMBINED = Regex("discussion|pembahasan", RegexOption.IGNORE_CASE)

    fun split(text: String): SplitSections {
        val buffers = LinkedHashMap<ImradSection, StringBuilder>()
        var current = ImradSection.OTHER
        var found = false
        var combined = false

        for (line in text.split('\n')) {
            val trimmed = line.trim()
            val sec = if (trimmed.isNotEmpty()) HeadingDetector.sectionOf(trimmed) else null
            if (sec != null) {
                current = sec
                found = true
                if (sec == ImradSection.RESULTS && COMBINED.containsMatchIn(trimmed)) combined = true
                continue
            }
            buffers.getOrPut(current) { StringBuilder() }.append(line).append('\n')
        }

        if (!found) return proportional(text)

        val map = buffers.mapValues { it.value.toString().trim() }
            .filterValues { it.isNotEmpty() }
            .toMutableMap()
        if (combined && ImradSection.DISCUSSION !in map) {
            map[ImradSection.DISCUSSION] = map[ImradSection.RESULTS].orEmpty()
        }
        return SplitSections(map, true)
    }

    private fun proportional(text: String): SplitSections {
        val sentences = TextTools.splitSentences(text)
        if (sentences.isEmpty()) return SplitSections(emptyMap(), false)
        val n = sentences.size
        fun slice(from: Double, to: Double): String =
            sentences.subList((n * from).toInt(), (n * to).toInt().coerceAtLeast((n * from).toInt())).joinToString(" ")
        val map = linkedMapOf(
            ImradSection.INTRODUCTION to slice(0.0, 0.2),
            ImradSection.METHODS to slice(0.2, 0.4),
            ImradSection.RESULTS to slice(0.4, 0.7),
            ImradSection.DISCUSSION to slice(0.7, 0.9),
            ImradSection.CONCLUSION to slice(0.9, 1.0)
        ).filterValues { it.isNotBlank() }
        return SplitSections(map, false)
    }
}
