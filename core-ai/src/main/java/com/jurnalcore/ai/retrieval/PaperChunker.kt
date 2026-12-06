package com.jurnalcore.ai.retrieval

import com.jurnalcore.ai.model.ImradSection
import com.jurnalcore.ai.model.PaperChunk
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.util.HeadingDetector

object PaperChunker {

    private val WS = Regex("\\s+")
    private val HYPHEN_BREAK = Regex("(\\p{L})-\\n\\s*(\\p{Ll})")
    private val NUMBERING = Regex("^(?:\\d+(?:\\.\\d+)*\\.?|[IVX]+\\.)\\s*")
    private val PAGE_ONLY = Regex("^\\d{1,3}$")

    fun chunk(paper: PaperDocument, chunkWords: Int = 300, overlapWords: Int = 60): List<PaperChunk> {
        require(chunkWords > overlapWords) { "chunkWords must exceed overlapWords" }

        val words = ArrayList<String>()
        val pageOf = ArrayList<Int>()
        val sectionOf = ArrayList<String?>()
        var section: String? = null
        var inReferences = false

        for (page in paper.pages) {
            val text = page.text.replace(HYPHEN_BREAK, "$1$2")
            for (raw in text.split('\n')) {
                val line = raw.trim()
                if (line.isEmpty() || PAGE_ONLY.matches(line)) continue
                val known = HeadingDetector.sectionOf(line)
                if (known != null) {
                    inReferences = known == ImradSection.REFERENCES
                    section = line.replace(NUMBERING, "").trim()
                } else if (!inReferences && HeadingDetector.isHeading(line)) {
                    section = line.replace(NUMBERING, "").trim()
                }
                if (inReferences) continue
                for (w in line.split(WS)) {
                    if (w.isNotEmpty()) {
                        words.add(w)
                        pageOf.add(page.number)
                        sectionOf.add(section)
                    }
                }
            }
        }

        val chunks = ArrayList<PaperChunk>()
        val n = words.size
        if (n == 0) return chunks
        val step = chunkWords - overlapWords
        var start = 0
        var index = 0
        while (start < n) {
            val end = minOf(start + chunkWords, n)
            chunks.add(
                PaperChunk(
                    paperId = paper.id,
                    paperTitle = paper.title,
                    index = index++,
                    text = words.subList(start, end).joinToString(" "),
                    section = sectionOf[start],
                    wordPages = ArrayList(pageOf.subList(start, end))
                )
            )
            if (end == n) break
            start += step
        }
        return chunks
    }
}
