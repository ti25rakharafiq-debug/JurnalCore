package com.jurnalcore.parser

import com.jurnalcore.domain.model.ImradSections

enum class SectionKey {
    ABSTRACT, INTRODUCTION, LITERATURE, METHODS, RESULTS, DISCUSSION, RESULTS_DISCUSSION, CONCLUSION, LIMITATIONS, SINK, REFERENCES
}

object ImradExtractor {
    private val NUMBERING = Regex("^(\\d+(\\.\\d+)*\\.?|[IVX]+\\.|[A-Z]\\.)\\s+")
    private val INLINE_ABSTRACT = Regex("(?i)^(abstract|abstrak)\\s*[:.\\-—–]\\s*(.+)$")

    private val HEADINGS: List<Pair<SectionKey, Regex>> = listOf(
        SectionKey.ABSTRACT to Regex("(?i)^(abstract|abstrak|summary)$"),
        SectionKey.INTRODUCTION to Regex("(?i)^(introduction|pendahuluan|latar belakang|background|introduction and background)$"),
        SectionKey.LITERATURE to Regex("(?i)^(literature review|related work|related works|tinjauan pustaka|kajian pustaka|landasan teori|theoretical framework|theoretical background)$"),
        SectionKey.METHODS to Regex("(?i)^(methods?|methodology|materials? and methods?|research methods?|research design|method and materials|metode( penelitian)?|metodologi( penelitian)?|bahan dan metode)$"),
        SectionKey.RESULTS_DISCUSSION to Regex("(?i)^(results? (and|&) discussions?|findings (and|&) discussions?|hasil (dan|&) pembahasan)$"),
        SectionKey.RESULTS to Regex("(?i)^(results?|findings|hasil( penelitian)?|temuan)$"),
        SectionKey.DISCUSSION to Regex("(?i)^(discussions?|pembahasan)$"),
        SectionKey.CONCLUSION to Regex("(?i)^(conclusions?|conclusions? and (future work|recommendations?)|concluding remarks|kesimpulan( dan saran)?|simpulan|penutup)$"),
        SectionKey.LIMITATIONS to Regex("(?i)^(limitations?( of the study)?|keterbatasan( penelitian)?)$"),
        SectionKey.SINK to Regex("(?i)^(keywords?|kata kunci|index terms|acknowledg(e)?ments?|ucapan terima kasih|funding|conflicts? of interest|author contributions?)\\b.*$"),
        SectionKey.REFERENCES to Regex("(?i)^(references?|bibliography|daftar pustaka|referensi|daftar referensi)$")
    )

    private val OBJECTIVE_CUES = Regex(
        "(?i)(this (study|paper|research|article|work) (aims?|seeks?|intends?|investigates?|examines?|explores?|proposes?|presents?)|" +
            "the (aim|objective|purpose|goal) of (this|the)|we (aim|investigate|examine|propose|present)|" +
            "penelitian ini (bertujuan|menganalisis|mengkaji|meneliti)|tujuan (dari )?penelitian|bertujuan untuk)"
    )
    private val LIMIT_CUES = Regex(
        "(?i)(limitation|limited to|keterbatasan|future (work|research|studies)|penelitian (selanjutnya|lanjutan)|" +
            "further (research|studies|investigation)|should be (addressed|explored))"
    )

    private val DESIGN_TYPES: List<Pair<String, Regex>> = listOf(
        "Systematic Literature Review" to Regex("(?i)systematic (literature )?review|\\bprisma\\b|tinjauan (literatur|pustaka) sistematis|\\bslr\\b"),
        "Meta-Analysis" to Regex("(?i)meta-?analy|meta analisis"),
        "Randomized Controlled Trial" to Regex("(?i)randomi[sz]ed controlled|\\brct\\b"),
        "Experimental" to Regex("(?i)experiment|eksperimen"),
        "Case Study" to Regex("(?i)case stud|studi kasus"),
        "Survey" to Regex("(?i)\\bsurvey|survei|questionnaire|kuesioner|cross-sectional"),
        "Simulation" to Regex("(?i)simulation|simulasi|monte carlo|agent-based"),
        "Action Research" to Regex("(?i)action research|penelitian tindakan")
    )
    private val QUALITATIVE = Regex("(?i)qualitative|kualitatif|interview|wawancara|thematic analysis|focus group")
    private val QUANTITATIVE = Regex("(?i)quantitative|kuantitatif|regression|regresi|anova|structural equation|pls-sem|sem-pls|statistical")
    private val MIXED = Regex("(?i)mixed[- ]methods?|metode campuran")

    private fun normalizeHeading(line: String): String =
        NUMBERING.replace(line.trim().trimEnd(':', '.'), "").trim()

    private fun detectHeading(line: String): Pair<SectionKey, String?>? {
        val t = line.trim()
        if (t.isEmpty() || t.length > 80) return null
        INLINE_ABSTRACT.find(t)?.let { return SectionKey.ABSTRACT to it.groupValues[2] }
        val normalized = normalizeHeading(t)
        if (normalized.length > 60) return null
        for ((key, regex) in HEADINGS) {
            if (regex.matches(normalized)) return key to null
        }
        return null
    }

    fun splitSections(raw: String): Map<SectionKey, String> {
        val buffers = LinkedHashMap<SectionKey, StringBuilder>()
        var current: SectionKey? = null
        var skipping = false
        for (line in raw.lines()) {
            val heading = detectHeading(line)
            if (heading != null) {
                val (key, inline) = heading
                if (key == SectionKey.REFERENCES) break
                if (key == SectionKey.ABSTRACT && buffers[SectionKey.ABSTRACT]?.isNotBlank() == true) {
                    skipping = true
                    current = null
                    continue
                }
                skipping = false
                current = key
                if (key != SectionKey.SINK) {
                    val buffer = buffers.getOrPut(key) { StringBuilder() }
                    if (!inline.isNullOrBlank()) buffer.append(inline).append('\n')
                }
                continue
            }
            if (skipping || current == null || current == SectionKey.SINK) continue
            buffers.getValue(current).append(line.trim()).append('\n')
        }
        return buffers.mapValues { it.value.toString() }
    }

    fun extract(raw: String): ImradSections {
        val s = splitSections(raw)
        fun section(key: SectionKey): String = TextUtils.flatten(s[key].orEmpty())
        val abstractText = section(SectionKey.ABSTRACT).ifBlank { fallbackAbstract(raw) }
        val background = listOf(section(SectionKey.INTRODUCTION), section(SectionKey.LITERATURE))
            .filter { it.isNotBlank() }.joinToString("\n\n")
        val methodology = section(SectionKey.METHODS)
        val combined = section(SectionKey.RESULTS_DISCUSSION)
        val results = section(SectionKey.RESULTS).ifBlank { combined }
        val discussion = section(SectionKey.DISCUSSION).ifBlank { combined }
        val conclusion = section(SectionKey.CONCLUSION)
        val limitations = section(SectionKey.LIMITATIONS).ifBlank { findLimitations("$discussion $conclusion") }
        return ImradSections(
            abstractText = abstractText,
            background = background,
            objectives = findObjectives("$abstractText $background"),
            methodology = methodology,
            researchType = detectResearchType("${methodology.ifBlank { abstractText }} $abstractText"),
            results = results,
            discussion = discussion,
            conclusion = conclusion,
            limitations = limitations
        )
    }

    private fun fallbackAbstract(raw: String): String {
        val paragraphs = raw.split(Regex("\\n\\s*\\n")).map { TextUtils.flatten(it) }
        return paragraphs.firstOrNull { it.length in 400..2500 }.orEmpty()
    }

    fun findObjectives(text: String, max: Int = 3): String =
        TextUtils.sentences(text).filter { OBJECTIVE_CUES.containsMatchIn(it) }.take(max).joinToString(" ")

    fun findLimitations(text: String, max: Int = 3): String =
        TextUtils.sentences(text).filter { LIMIT_CUES.containsMatchIn(it) }.take(max).joinToString(" ")

    fun detectResearchType(text: String): String {
        if (text.isBlank()) return "Not specified"
        val design = DESIGN_TYPES.firstOrNull { it.second.containsMatchIn(text) }?.first
        val approach = when {
            MIXED.containsMatchIn(text) || (QUALITATIVE.containsMatchIn(text) && QUANTITATIVE.containsMatchIn(text)) -> "Mixed Methods"
            QUALITATIVE.containsMatchIn(text) -> "Qualitative"
            QUANTITATIVE.containsMatchIn(text) -> "Quantitative"
            else -> null
        }
        return listOfNotNull(design, approach).joinToString("; ").ifBlank { "Not specified" }
    }
}

object ResearchGapHeuristics {
    private val GAP_CUES = Regex(
        "(?i)(research gap|gap in|few studies|limited (research|studies|evidence)|lack of|not (yet )?(been )?(explored|addressed|investigated)|" +
            "remains? (unclear|unexplored)|belum (banyak|ada|diteliti|dikaji)|masih (terbatas|kurang)|future (work|research)|" +
            "further (research|studies)|penelitian (selanjutnya|lanjutan)|keterbatasan|limitation)"
    )

    fun find(imrad: ImradSections, maxSentences: Int = 2): String {
        val pools = listOf(imrad.limitations, imrad.conclusion, imrad.discussion, imrad.background)
        for (pool in pools) {
            val hits = TextUtils.sentences(pool).filter { GAP_CUES.containsMatchIn(it) }
            if (hits.isNotEmpty()) return hits.take(maxSentences).joinToString(" ")
        }
        return ""
    }
}
