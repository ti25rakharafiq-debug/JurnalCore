package com.jurnalcore.parser.model

import com.jurnalcore.parser.text.TextUtils

enum class SourceType { JOURNAL_ARTICLE, CONFERENCE_PAPER, BOOK, BOOK_CHAPTER, THESIS, WEBSITE }
enum class InitialsStyle { DOTTED_SPACED, DOTTED_COMPACT, PLAIN, PLAIN_SPACED, FULL }
enum class NameOrder { FAMILY_FIRST, GIVEN_FIRST, FIRST_INVERTED }
enum class InTextKind { AUTHOR_YEAR, NUMERIC }
enum class TemplateKind { BIBLIOGRAPHY, SUMMARY }
enum class PresetOrigin { BUILT_IN, TOKENS, SAMPLE }

data class AuthorFormat(
    val order: NameOrder = NameOrder.FAMILY_FIRST,
    val initials: InitialsStyle = InitialsStyle.DOTTED_SPACED,
    val familyGivenSeparator: String = ", ",
    val separator: String = ", ",
    val lastSeparator: String = ", & ",
    val twoAuthorSeparator: String = ", & ",
    val etAlThreshold: Int = 1000,
    val etAlShown: Int = 1,
    val etAlText: String = "et al.",
    val etAlSeparator: String = " ",
    val ellipsisThreshold: Int = 0,
    val familyUpperCase: Boolean = false
)

data class InTextFormat(
    val kind: InTextKind = InTextKind.AUTHOR_YEAR,
    val open: String = "(",
    val close: String = ")",
    val yearSeparator: String = ", ",
    val twoAuthorJoiner: String = " & ",
    val narrativeJoiner: String = " and ",
    val etAlText: String = "et al.",
    val etAlFrom: Int = 3
)

data class CitationData(
    val authors: List<Author> = emptyList(),
    val hasEtAl: Boolean = false,
    val year: String? = null,
    val month: String? = null,
    val title: String = "",
    val venue: String? = null,
    val volume: String? = null,
    val issue: String? = null,
    val pages: String? = null,
    val doi: String? = null,
    val url: String? = null,
    val publisher: String? = null,
    val place: String? = null,
    val edition: String? = null,
    val type: SourceType = SourceType.JOURNAL_ARTICLE,
    val index: Int? = null,
    val language: PaperLanguage = PaperLanguage.UNKNOWN
)

data class TemplatePreset(
    val id: String,
    val name: String,
    val kind: TemplateKind = TemplateKind.BIBLIOGRAPHY,
    val origin: PresetOrigin = PresetOrigin.BUILT_IN,
    val defaultPattern: String,
    val patterns: Map<SourceType, String> = emptyMap(),
    val authorFormat: AuthorFormat = AuthorFormat(),
    val inText: InTextFormat = InTextFormat(),
    val pageDash: String = "\u2013",
    val sample: String? = null,
    val createdAt: Long = 0L
) {
    val builtIn: Boolean get() = origin == PresetOrigin.BUILT_IN
    fun patternFor(type: SourceType): String = patterns[type] ?: defaultPattern
}

/** Private-use sentinels carrying italic / bold intent through the text pipeline. */
object Markup {
    const val ITALIC_ON: Char = '\uE001'
    const val ITALIC_OFF: Char = '\uE002'
    const val BOLD_ON: Char = '\uE003'
    const val BOLD_OFF: Char = '\uE004'

    fun strip(s: String): String = s.filter { it < ITALIC_ON || it > BOLD_OFF }
    fun sanitize(s: String): String = strip(s)
}

/** Clipboard-ready output: plain text, Markdown and HTML renditions of the same string. */
data class FormattedText(val plain: String, val markdown: String, val html: String) {
    override fun toString(): String = plain

    companion object {
        val EMPTY = FormattedText("", "", "")

        fun fromMarked(markedInput: String): FormattedText {
            val marked = markedInput.replace('\u2024', '.')
            val plain = Markup.strip(marked)
            val md = StringBuilder()
            val html = StringBuilder()
            for (c in marked) {
                when (c) {
                    Markup.ITALIC_ON, Markup.ITALIC_OFF -> md.append('*')
                    Markup.BOLD_ON, Markup.BOLD_OFF -> md.append("**")
                    else -> md.append(c)
                }
                when (c) {
                    Markup.ITALIC_ON -> html.append("<i>")
                    Markup.ITALIC_OFF -> html.append("</i>")
                    Markup.BOLD_ON -> html.append("<b>")
                    Markup.BOLD_OFF -> html.append("</b>")
                    '&' -> html.append("&amp;")
                    '<' -> html.append("&lt;")
                    '>' -> html.append("&gt;")
                    '\n' -> html.append("<br>")
                    else -> html.append(c)
                }
            }
            return FormattedText(plain, md.toString(), html.toString())
        }
    }
}

fun PaperMetadata.toCitationData(index: Int? = null): CitationData {
    val cleanTitle = if (TextUtils.isAllUpper(title)) TextUtils.toTitleCase(title) else title
    return CitationData(
        authors = authors,
        hasEtAl = false,
        year = year?.toString(),
        title = cleanTitle,
        venue = venue,
        volume = volume,
        issue = issue,
        pages = pages,
        doi = doi,
        publisher = publisher,
        type = sourceType,
        index = index,
        language = language
    )
}
