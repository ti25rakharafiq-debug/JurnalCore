package com.jurnalcore.parser.academic

import com.jurnalcore.parser.model.SectionType
import com.jurnalcore.parser.text.TextUtils

object SectionPatterns {

    private val PREFIX_NUM_RE = Regex(
        """^(?:(?:bab|chapter|section|bagian)\s+(?:[ivx]+|\d+)\s*[.:\-]?\s*|(?:\d{1,2}(?:\.\d{1,2}){0,3}\.?|[ivx]{1,6}\.)\s+)""",
        RegexOption.IGNORE_CASE
    )

    private val SECTION_MAP: Map<String, SectionType> = mapOf(
        "abstract" to SectionType.ABSTRACT,
        "abstrak" to SectionType.ABSTRACT,
        "intisar" to SectionType.ABSTRACT,
        "intisari" to SectionType.ABSTRACT,
        "summary" to SectionType.ABSTRACT,
        "ringkasan" to SectionType.ABSTRACT,

        "introduction" to SectionType.BACKGROUND,
        "pendahuluan" to SectionType.BACKGROUND,
        "background" to SectionType.BACKGROUND,
        "background of the study" to SectionType.BACKGROUND,
        "latar belakang" to SectionType.BACKGROUND,
        "latar belakang masalah" to SectionType.BACKGROUND,
        "related work" to SectionType.BACKGROUND,
        "literature review" to SectionType.BACKGROUND,
        "theoretical background" to SectionType.BACKGROUND,
        "tinjauan pustaka" to SectionType.BACKGROUND,
        "kajian pustaka" to SectionType.BACKGROUND,
        "landasan teori" to SectionType.BACKGROUND,

        "objectives" to SectionType.OBJECTIVES,
        "research objectives" to SectionType.OBJECTIVES,
        "research questions" to SectionType.OBJECTIVES,
        "purpose of the study" to SectionType.OBJECTIVES,
        "aims and objectives" to SectionType.OBJECTIVES,
        "tujuan" to SectionType.OBJECTIVES,
        "tujuan penelitian" to SectionType.OBJECTIVES,
        "rumusan masalah" to SectionType.OBJECTIVES,

        "method" to SectionType.METHODOLOGY,
        "methods" to SectionType.METHODOLOGY,
        "methodology" to SectionType.METHODOLOGY,
        "research method" to SectionType.METHODOLOGY,
        "research methods" to SectionType.METHODOLOGY,
        "research methodology" to SectionType.METHODOLOGY,
        "materials and methods" to SectionType.METHODOLOGY,
        "experimental setup" to SectionType.METHODOLOGY,
        "proposed method" to SectionType.METHODOLOGY,
        "metode" to SectionType.METHODOLOGY,
        "metodologi" to SectionType.METHODOLOGY,
        "metode penelitian" to SectionType.METHODOLOGY,
        "metodologi penelitian" to SectionType.METHODOLOGY,
        "bahan dan metode" to SectionType.METHODOLOGY,
        "rancangan penelitian" to SectionType.METHODOLOGY,

        "result" to SectionType.RESULTS,
        "results" to SectionType.RESULTS,
        "findings" to SectionType.RESULTS,
        "experimental results" to SectionType.RESULTS,
        "results and discussion" to SectionType.RESULTS,
        "findings and discussion" to SectionType.RESULTS,
        "hasil" to SectionType.RESULTS,
        "temuan" to SectionType.RESULTS,
        "hasil penelitian" to SectionType.RESULTS,
        "hasil dan pembahasan" to SectionType.RESULTS,

        "discussion" to SectionType.DISCUSSION,
        "discussions" to SectionType.DISCUSSION,
        "pembahasan" to SectionType.DISCUSSION,
        "analisis dan pembahasan" to SectionType.DISCUSSION,

        "conclusion" to SectionType.CONCLUSION,
        "conclusions" to SectionType.CONCLUSION,
        "concluding remarks" to SectionType.CONCLUSION,
        "conclusion and future work" to SectionType.CONCLUSION,
        "kesimpulan" to SectionType.CONCLUSION,
        "simpulan" to SectionType.CONCLUSION,
        "kesimpulan dan saran" to SectionType.CONCLUSION,
        "simpulan dan saran" to SectionType.CONCLUSION,
        "penutup" to SectionType.CONCLUSION,

        "limitation" to SectionType.LIMITATIONS,
        "limitations" to SectionType.LIMITATIONS,
        "future work" to SectionType.LIMITATIONS,
        "limitations and future work" to SectionType.LIMITATIONS,
        "recommendations" to SectionType.LIMITATIONS,
        "keterbatasan" to SectionType.LIMITATIONS,
        "keterbatasan penelitian" to SectionType.LIMITATIONS,
        "saran" to SectionType.LIMITATIONS,

        "reference" to SectionType.REFERENCES,
        "references" to SectionType.REFERENCES,
        "bibliography" to SectionType.REFERENCES,
        "literature cited" to SectionType.REFERENCES,
        "works cited" to SectionType.REFERENCES,
        "daftar pustaka" to SectionType.REFERENCES,
        "referensi" to SectionType.REFERENCES,
        "rujukan" to SectionType.REFERENCES,
        "daftar referensi" to SectionType.REFERENCES
    )

    private val EXTRA_HEADINGS = setOf(
        "acknowledgments", "acknowledgements", "acknowledgment", "ucapan terima kasih",
        "appendix", "appendices", "lampiran", "author contributions", "conflict of interest",
        "conflicts of interest", "funding", "data availability", "ethics statement"
    )

    fun normalizeKey(raw: String): String {
        var s = TextUtils.collapseWhitespace(TextUtils.normalize(raw)).lowercase()
        s = PREFIX_NUM_RE.replace(s, "")
        return s.trim(' ', '.', ':', '-', '\u2013', '\u2014')
    }

    fun matchHeading(line: String): SectionType? {
        val t = line.trim()
        if (t.isEmpty() || t.length > 90 || t.split(' ').size > 8) return null
        if (t.endsWith(".") && !PREFIX_NUM_RE.containsMatchIn(t)) return null
        val key = normalizeKey(t)
        return SECTION_MAP[key]
    }

    fun matchExtraHeading(line: String): String? {
        val t = line.trim()
        if (t.isEmpty() || t.length > 80 || t.split(' ').size > 7) return null
        val key = normalizeKey(t)
        return if (key in EXTRA_HEADINGS) t.trimEnd(':', '.') else null
    }
}
