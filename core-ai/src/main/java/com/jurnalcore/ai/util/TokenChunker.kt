package com.jurnalcore.ai.util

object TokenChunker {

    private const val CHARS_PER_TOKEN = 3.6

    fun estimateTokens(text: String): Int = (text.length / CHARS_PER_TOKEN).toInt() + 1

    fun split(text: String, maxTokens: Int): List<String> {
        val maxChars = (maxTokens * CHARS_PER_TOKEN).toInt().coerceAtLeast(500)
        if (text.isBlank()) return emptyList()
        if (text.length <= maxChars) return listOf(text)

        val out = ArrayList<String>()
        val cur = StringBuilder()

        fun flush() {
            if (cur.isNotBlank()) out.add(cur.toString().trim())
            cur.setLength(0)
        }

        for (para in text.split(Regex("\\n{2,}"))) {
            if (para.length > maxChars) {
                flush()
                out.addAll(splitLong(para, maxChars))
                continue
            }
            if (cur.length + para.length + 2 > maxChars) flush()
            if (cur.isNotEmpty()) cur.append("\n\n")
            cur.append(para)
        }
        flush()
        return out
    }

    private fun splitLong(paragraph: String, maxChars: Int): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (sentence in TextTools.splitSentences(paragraph)) {
            if (sentence.length > maxChars) {
                if (cur.isNotEmpty()) {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                var i = 0
                while (i < sentence.length) {
                    out.add(sentence.substring(i, minOf(sentence.length, i + maxChars)))
                    i += maxChars
                }
                continue
            }
            if (cur.length + sentence.length + 1 > maxChars) {
                out.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(sentence)
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}
