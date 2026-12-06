package com.jurnalcore.parser.text

import com.jurnalcore.parser.model.ReadingBlock

data class TranscriptParagraph(
    val text: String,
    val lines: List<String>,
    val page: Int = 1,
    val top: Float = -1f,
    val left: Float = 0f,
    val fontSize: Float = 0f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val pageHeight: Float = 0f
)

data class Transcript(
    val paragraphs: List<TranscriptParagraph>,
    val removedArtifacts: List<String> = emptyList()
) {
    fun toPlainText(): String = paragraphs.joinToString("\n\n") { it.text }
}

object TranscriptBuilder {

    private val PAGE_NUM_RE = Regex(
        """^(?:(?:page|halaman|hal\.?|p\.?)\s*)?-?\s*(?:\d{1,4}|[ivxlcdm]{1,7})\s*-?(?:\s*(?:of|dari|/)\s*\d{1,4})?$""",
        RegexOption.IGNORE_CASE
    )
    private val HYPHEN_TAIL = Regex("""([\p{L}]{2,})[-\u2010\u2011\u00AD]$""")
    private val KEEP_HYPHEN_PREFIX = setOf(
        "self", "well", "cross", "real", "high", "low", "long", "short", "multi", "inter", "intra", "pre", "post", "non", "anti", "co"
    )

    fun joinLines(lines: List<String>): String {
        var out = ""
        for (raw in lines) {
            val line = TextUtils.collapseWhitespace(TextUtils.normalize(raw))
            if (line.isEmpty()) continue
            if (out.isEmpty()) {
                out = line
                continue
            }
            val m = HYPHEN_TAIL.find(out)
            if (m != null) {
                val stem = m.groupValues[1]
                val sp = line.indexOf(' ')
                val nextTok = if (sp < 0) line else line.substring(0, sp)
                val rest = if (sp < 0) "" else line.substring(sp + 1)
                if (nextTok.isNotEmpty() && nextTok[0].isLowerCase()) {
                    val base = out.dropLast(1)
                    out = if (stem.lowercase() in KEEP_HYPHEN_PREFIX) "$base-$nextTok" else "$base$nextTok"
                    if (rest.isNotEmpty()) out += " $rest"
                    continue
                }
            }
            out += " $line"
        }
        return out
    }

    fun build(blocks: List<ReadingBlock>): Transcript {
        if (blocks.isEmpty()) return Transcript(emptyList(), emptyList())

        val cleanedBlocks = blocks.mapNotNull { b ->
            val norm = TextUtils.normalize(b.text)
            val lines = norm.lines()
                .map { TextUtils.collapseWhitespace(it) }
                .filter { it.isNotEmpty() }
            if (lines.isEmpty()) null else b to lines
        }
        if (cleanedBlocks.isEmpty()) return Transcript(emptyList(), emptyList())

        // Detect repeated header/footer artifacts across pages
        val sigCounts = HashMap<String, Int>()
        for ((b, lines) in cleanedBlocks) {
            val joined = lines.joinToString(" ")
            val nearEdge = b.pageHeight > 0f && b.top >= 0f &&
                (b.top < b.pageHeight * 0.08f || b.top > b.pageHeight * 0.91f)
            if (nearEdge || joined.length <= 110) {
                val sig = joined.lowercase().replace(Regex("\\d+"), "#").trim()
                if (sig.length >= 4) sigCounts[sig] = (sigCounts[sig] ?: 0) + 1
            }
        }

        val paragraphs = ArrayList<TranscriptParagraph>()
        val artifacts = ArrayList<String>()

        for ((b, lines) in cleanedBlocks) {
            val joined = joinLines(lines)
            if (joined.isEmpty()) continue
            val sig = joined.lowercase().replace(Regex("\\d+"), "#").trim()
            val nearEdge = b.pageHeight > 0f && b.top >= 0f &&
                (b.top < b.pageHeight * 0.08f || b.top > b.pageHeight * 0.91f)
            val isRepeatedArtifact = (sigCounts[sig] ?: 0) >= 3 && (nearEdge || joined.length <= 95)
            val isPageNumber = PAGE_NUM_RE.matches(joined)

            if (isRepeatedArtifact || isPageNumber) {
                artifacts.add(joined)
                continue
            }

            // Rejoin hyphenated word split across consecutive blocks
            if (paragraphs.isNotEmpty()) {
                val prev = paragraphs.last()
                if (HYPHEN_TAIL.containsMatchIn(prev.text) && joined.firstOrNull()?.isLowerCase() == true) {
                    val mergedLines = prev.lines + lines
                    val mergedText = joinLines(mergedLines)
                    paragraphs[paragraphs.lastIndex] = prev.copy(text = mergedText, lines = mergedLines)
                    continue
                }
            }

            paragraphs.add(
                TranscriptParagraph(
                    text = joined,
                    lines = lines,
                    page = b.page,
                    top = b.top,
                    left = b.left,
                    fontSize = b.fontSize,
                    isBold = b.isBold,
                    isItalic = b.isItalic,
                    pageHeight = b.pageHeight
                )
            )
        }

        return Transcript(paragraphs, artifacts)
    }
}
