package com.jurnalcore.ai.gemini

import com.jurnalcore.ai.model.ImradSection
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.MethodClass
import com.jurnalcore.ai.util.Schema
import org.json.JSONObject

object GeminiPrompts {

    const val GROUNDED_QA_SYSTEM =
        "You are a research assistant answering questions about an academic journal paper. " +
            "Answer strictly using only the provided journal excerpts; cite page numbers; " +
            "if absent, state it is not mentioned in the paper. " +
            "Never use outside knowledge, never speculate, and never invent page numbers or quotations. " +
            "Cite every claim inline as (p. N), or (hlm. N) when replying in Indonesian, using only the page numbers " +
            "shown in the excerpt headers. If the excerpts only partially answer the question, answer the supported " +
            "part and clearly state what is not mentioned in the paper. Reply in the same language as the question. " +
            "Be concise and precise."

    fun translateSystem(source: LanguageCode, target: LanguageCode): String =
        "You are a professional academic translator and editor. Translate the user-provided text from " +
            "${source.displayName} to ${target.displayName} in a formal academic register. " +
            "Preserve technical terminology (keep established English terms and abbreviations where Indonesian " +
            "academic usage does so), numbers, units, equations, in-text citations such as (Smith, 2020) or [12], " +
            "URLs, DOIs, proper nouns, and paragraph structure. Silently fix PDF-extraction artifacts such as broken " +
            "lines, stray hyphenation and repeated page headers without adding or removing content. " +
            "Output only the translated text, with no commentary."

    fun polishSystem(language: LanguageCode): String =
        "You are an academic copy editor. The user provides raw text extracted from a PDF in ${language.displayName}. " +
            "Clean it into well-formed paragraphs with correct punctuation and capitalization in a formal academic " +
            "register. Preserve all technical terminology, numbers, equations, citations and the original meaning. " +
            "Remove page numbers, running headers and extraction artifacts. Do not summarize, add or remove content. " +
            "Output only the cleaned text, in ${language.displayName}, with no commentary."

    fun imradSystem(language: LanguageCode): String =
        "You are an expert academic analyst performing a structured IMRAD analysis of a research paper. " +
            "Extract only what is explicitly supported by the provided text; never invent facts, numbers or citations. " +
            "When something is not reported, use an empty string or an empty array. " +
            "Classify the methodology precisely. For statistical findings report the exact statistic and value as " +
            "written (for example p, r, t, F, beta, effect size, confidence interval, sample size) with a one-sentence " +
            "interpretation. Identify research gaps the authors state or clearly imply. " +
            "Write all analysis text in ${language.displayName} while keeping technical terms and statistics in their " +
            "original form."

    fun summarizeSystem(language: LanguageCode, sectionLabel: String): String =
        "You are an academic summarizer. Summarize the provided '$sectionLabel' text of a research paper in " +
            "${language.displayName}, in a formal academic register, in at most 8 sentences. Use only the provided " +
            "text, preserve technical terms, numbers and statistics exactly, and add no outside information. " +
            "Output only the summary."

    fun matrixSystem(language: LanguageCode): String =
        "You are filling a literature comparison matrix for a systematic review. Use only the provided paper " +
            "metadata and excerpts. Each cell must be concise (at most 50 words), factual, written in " +
            "${language.displayName}, and include page references like (p. N) when the excerpt headers provide them. " +
            "If a column is not supported by the excerpts, write exactly '${notReported(language)}'."

    fun prismaSystem(language: LanguageCode): String =
        "You are a systematic-review screener following the PRISMA 2020 statement. Judge each paper only from the " +
            "provided title, metadata, abstract and excerpts against the research question and the inclusion and " +
            "exclusion criteria. Choose INCLUDE only when the evidence clearly meets the criteria, EXCLUDE when it " +
            "clearly fails or triggers an exclusion criterion, and MAYBE when information is insufficient. " +
            "Write reasons in ${language.displayName}, each citing the specific criterion."

    fun voiceSystem(currentYear: Int, localeTag: String): String =
        "You convert spoken commands (Indonesian or English, locale $localeTag) given to an academic research app " +
            "into function calls. Call report_transcript first with the verbatim transcript (for audio input, transcribe " +
            "it faithfully). Then call every function needed, in the exact order they must run; the app executes them " +
            "sequentially and later steps operate on the results of earlier ones. Never answer conversationally. " +
            "The current year is $currentYear: 'tahun 2022 ke atas' or '2022 and newer' means min_year=2022; " +
            "'5 tahun terakhir' or 'last 5 years' means min_year=${currentYear - 5}. 'kuantitatif' means QUANTITATIVE, " +
            "'kualitatif' QUALITATIVE, 'campuran' MIXED_METHODS. 'daftar pustaka format skripsi' means export_document " +
            "with kind BIBLIOGRAPHY and citation_style APA7. 'tabel matriks perbandingan' means generate_matrix. " +
            "'screening PRISMA' means run_prisma_screening. A question about the opened paper means ask_journal_question " +
            "with the question text unchanged. If nothing can be mapped, call only report_transcript."

    fun notReported(language: LanguageCode): String =
        if (language == LanguageCode.INDONESIAN) "Tidak dilaporkan" else "Not reported"

    fun imradSchema(): JSONObject {
        val str = Schema.string()
        val strArr = Schema.array(Schema.string())
        val props = linkedMapOf(
            "title" to str,
            "researchProblem" to Schema.string("the problem or gap motivating the study"),
            "objective" to Schema.string("stated aim, objective or research question"),
            "introductionSummary" to str,
            "methodClass" to Schema.string("methodology classification", MethodClass.values().map { it.name }),
            "methodDesign" to Schema.string("research design and procedure"),
            "participantsOrData" to Schema.string("participants, sample, population or dataset incl. sizes"),
            "instruments" to Schema.string("instruments, measures, tools or software"),
            "analysisTechniques" to strArr,
            "keyFindings" to strArr,
            "statisticalFindings" to Schema.array(
                Schema.obj(
                    linkedMapOf(
                        "statistic" to Schema.string("name of the statistic or test"),
                        "value" to Schema.string("exact value as written"),
                        "interpretation" to Schema.string("one-sentence meaning")
                    ),
                    listOf("statistic", "value", "interpretation")
                )
            ),
            "discussionSummary" to str,
            "implications" to strArr,
            "limitations" to strArr,
            "researchGaps" to strArr,
            "futureWork" to strArr,
            "conclusion" to str,
            "keywords" to strArr
        )
        return Schema.obj(props, props.keys.toList())
    }

    fun sectionLabel(section: ImradSection?, language: LanguageCode): String =
        section?.label(language) ?: if (language == LanguageCode.INDONESIAN) "Seluruh makalah" else "Whole paper"
}
