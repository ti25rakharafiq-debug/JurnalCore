package com.jurnalcore.exporter

import com.jurnalcore.citation.AuthorUtil
import com.jurnalcore.citation.CitationFormatter
import com.jurnalcore.domain.ChatMessage
import com.jurnalcore.domain.CustomTemplate
import com.jurnalcore.domain.MATRIX_COLUMNS
import com.jurnalcore.domain.Paper
import com.jurnalcore.domain.ScreeningStage
import com.jurnalcore.domain.numbered
import com.jurnalcore.export.model.Align
import com.jurnalcore.export.model.DocxOptions
import com.jurnalcore.export.model.ExportDocument
import com.jurnalcore.export.model.PageMargins
import com.jurnalcore.export.model.exportDocument
import com.jurnalcore.export.prisma.PrismaCounts
import com.jurnalcore.export.prisma.RenderedImage
import com.jurnalcore.export.util.InlineMarkup

object ExportBuilders {

    private fun e(s: String): String = InlineMarkup.escape(s)

    fun paperSummary(
        paper: Paper,
        styleId: String,
        templates: List<CustomTemplate>,
        includeTranslation: Boolean = false
    ): ExportDocument = exportDocument(paper.title.ifBlank { paper.fileName }) {
        subtitle = listOfNotNull(
            paper.journal.takeIf { it.isNotBlank() },
            paper.year?.toString()
        ).joinToString(" • ").ifBlank { null }
        author = paper.authors.joinToString(", ").ifBlank { null }
        options = DocxOptions(margins = PageMargins.STANDARD)

        heading(1, "Informasi Bibliografi")
        val cite = CitationFormatter.format(paper, styleId, templates)
        paragraph("**Sitasi Dalam Teks:** ${e(cite.inText)}", Align.LEFT)
        bibliography(listOf(cite.bibliography))

        val metaRows = listOf(
            listOf("Penulis", paper.authors.joinToString("; ").ifBlank { "—" }),
            listOf("Tahun", paper.year?.toString() ?: "—"),
            listOf("Jurnal / Sumber", paper.journal.ifBlank { "—" }),
            listOf("Volume / Nomor / Hal.", listOf(paper.volume, paper.issue, paper.pages).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "—" }),
            listOf("DOI", paper.doi.ifBlank { "—" }),
            listOf("Tipe Metodologi", paper.methodType),
            listOf("Status Screening", paper.stage.label)
        )
        table(listOf("Atribut", "Keterangan"), metaRows, "Metadata Jurnal", listOf(0.32f, 0.68f))

        heading(1, "Ringkasan Terstruktur")
        val sum = paper.summary
        if (sum == null) {
            paragraph("Ringkasan belum dibuat untuk jurnal ini.", Align.LEFT)
        } else {
            sum.sections().forEach { (secTitle, body) ->
                heading(2, secTitle)
                paragraph(e(body.ifBlank { "Tidak tersedia." }))
            }
        }

        if (includeTranslation && paper.translationPages.any { it.isNotBlank() }) {
            pageBreak()
            heading(1, "Terjemahan Bahasa Indonesia")
            paper.translationPages.forEachIndexed { idx, pageText ->
                if (pageText.isNotBlank()) {
                    heading(2, "Halaman ${idx + 1}")
                    paragraph(e(pageText))
                }
            }
        }
    }

    fun matrix(items: List<Pair<Int, Paper>>): ExportDocument =
        exportDocument("Matriks Literature Review") {
            subtitle = "Total ${items.size} jurnal dianalisis"
            landscape = true
            options = DocxOptions(fontSizePt = 10, lineSpacing = 1.15, margins = PageMargins.NARROW)

            val headers = MATRIX_COLUMNS.map { it.label }
            val weights = MATRIX_COLUMNS.map { it.widthDp.toFloat() }
            val rows = items.map { (no, paper) ->
                MATRIX_COLUMNS.map { col -> e(col.value(no, paper)) }
            }
            table(headers, rows, "Tabel Matriks Sintesis Literatur", weights)
        }

    fun synthesis(
        narrative: String,
        items: List<Pair<Int, Paper>>,
        styleId: String,
        templates: List<CustomTemplate>
    ): ExportDocument = exportDocument("Sintesis Lintas-Paper") {
        subtitle = "Analisis ${items.size} jurnal terpilih"
        options = DocxOptions(margins = PageMargins.STANDARD)

        heading(1, "Narasi Sintesis")
        narrative.split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { block ->
            if (block == block.uppercase() && block.length in 4..60 && !block.contains('.')) {
                heading(2, block)
            } else {
                paragraph(e(block))
            }
        }

        if (items.isNotEmpty()) {
            pageBreak()
            heading(1, "Daftar Pustaka")
            val bibs = items.map { (no, p) -> CitationFormatter.format(p, styleId, templates, no).bibliography }
            bibliography(bibs)
        }
    }

    fun bibliography(
        items: List<Pair<Int, Paper>>,
        styleId: String,
        templates: List<CustomTemplate>
    ): ExportDocument = exportDocument("Daftar Pustaka") {
        val styleLabel = CitationFormatter.BUILTIN.firstOrNull { it.first == styleId }?.second
            ?: templates.firstOrNull { "custom:${it.id}" == styleId }?.name
            ?: styleId
        subtitle = "Gaya Sitasi: $styleLabel (${items.size} referensi)"
        options = DocxOptions(margins = PageMargins.STANDARD)

        val entries = items.map { (no, paper) ->
            CitationFormatter.format(paper, styleId, templates, no).bibliography
        }
        bibliography(entries)
    }

    fun prisma(
        counts: PrismaCounts,
        diagram: RenderedImage,
        papers: List<Paper>,
        styleId: String,
        templates: List<CustomTemplate>
    ): ExportDocument = exportDocument("Laporan Seleksi Literatur PRISMA 2020") {
        subtitle = "Systematic Literature Review Flow & Ringkasan Seleksi"
        options = DocxOptions(margins = PageMargins.STANDARD)

        heading(1, "Diagram Alur PRISMA 2020")
        image(
            bytes = diagram.bytes,
            widthPx = diagram.widthPx,
            heightPx = diagram.heightPx,
            fileName = "prisma_2020_flow.png",
            caption = "Gambar 1. Diagram Alur Seleksi Studi PRISMA 2020"
        )

        heading(1, "Rekapitulasi Kuantitatif")
        val summaryRows = listOf(
            listOf("Identification", "Database records", counts.databaseRecords.toString()),
            listOf("Identification", "Register records", counts.registerRecords.toString()),
            listOf("Identification", "Duplicates removed", counts.duplicatesRemoved.toString()),
            listOf("Identification", "Marked ineligible by automation", counts.automationIneligible.toString()),
            listOf("Identification", "Removed for other reasons", counts.otherRemoved.toString()),
            listOf("Screening", "Records screened", counts.recordsScreened.toString()),
            listOf("Screening", "Records excluded (title/abstract)", counts.recordsExcluded.toString()),
            listOf("Screening", "Reports sought for retrieval", counts.reportsSought.toString()),
            listOf("Screening", "Reports not retrieved", counts.reportsNotRetrieved.toString()),
            listOf("Screening", "Reports assessed for eligibility", counts.reportsAssessed.toString()),
            listOf("Screening", "Reports excluded (full-text)", counts.reportsExcludedTotal.toString()),
            listOf("Included", "Studies included in review", counts.studiesIncluded.toString())
        )
        table(listOf("Tahap", "Indikator", "Jumlah (n)"), summaryRows, "Tabel 1. Ringkasan Tahapan PRISMA 2020", listOf(0.25f, 0.55f, 0.20f))

        if (counts.reportsExcluded.isNotEmpty()) {
            heading(2, "Alasan Eksklusi Full-Text")
            bullets(counts.reportsExcluded.map { (reason, n) -> "${e(reason)} (n = $n)" })
        }

        val included = papers.filter { it.stage == ScreeningStage.INCLUDED }.numbered()
        if (included.isNotEmpty()) {
            pageBreak()
            heading(1, "Daftar Studi yang Dimasukkan (Included)")
            bibliography(included.map { (no, p) -> CitationFormatter.format(p, styleId, templates, no).bibliography })
        }
    }

    fun chat(paper: Paper, messages: List<ChatMessage>): ExportDocument =
        exportDocument("Transkrip Tanya-Jawab Jurnal") {
            subtitle = "${AuthorUtil.short(paper)} (${paper.year ?: "n.d."}) — ${paper.title}"
            options = DocxOptions(margins = PageMargins.STANDARD)

            messages.forEach { msg ->
                val sender = if (msg.fromUser) "Peneliti" else if (msg.online) "Asisten AI (Online)" else "Asisten AI (Offline)"
                val pageRef = if (msg.pages.isNotEmpty()) " [hal. ${msg.pages.joinToString(", ")}]" else ""
                heading(2, "$sender$pageRef")
                paragraph(e(msg.text), Align.LEFT)
            }
        }
}
