package com.jurnalcore.export

import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.LiteratureMatrixRow
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.model.PrismaState
import com.jurnalcore.domain.model.TemplatePreset
import com.jurnalcore.parser.CitationFormatter
import com.jurnalcore.parser.ThesisTemplateEngine

class ReviewDocumentBuilder {

    private class Extra(val fallbackTitle: String, val before: List<Block> = emptyList(), val after: List<Block>)

    fun build(
        title: String,
        preset: TemplatePreset,
        citationOverride: CitationStyle?,
        papers: List<PaperDocument>,
        matrix: List<LiteratureMatrixRow>,
        prisma: PrismaState
    ): ExportDocument {
        val style = citationOverride ?: preset.citationStyle
        val variables = mapOf(
            "title" to title,
            "identified" to prisma.identifiedCount.toString(),
            "duplicates" to prisma.duplicatesRemoved.toString(),
            "screened" to prisma.screenedTitleAbstract.toString(),
            "excluded_screening" to prisma.excludedScreeningCount.toString(),
            "full_text" to prisma.fullTextAssessed.toString(),
            "excluded_full_text" to prisma.excludedFullTextCount.toString(),
            "included" to prisma.includedCount.toString(),
            "paper_count" to papers.size.toString(),
            "citation_style" to style.name
        )

        val extras = linkedMapOf<String, Extra>()
        extras["methods_prisma"] = Extra("Study Selection (PRISMA 2020)", after = prismaBlocks(prisma))
        extras["results_studies"] = Extra(
            "Included Studies",
            after = listOf(Block.Bullets(papers.map { p ->
                val type = p.imradSections.researchType.takeIf { it.isNotBlank() && it != "Not specified" }
                "${CitationFormatter.authorYearLabel(p).plainStars()} — ${p.title.plainStars()}" + (type?.let { " ($it)" } ?: "")
            }))
        )
        extras["results_matrix"] = Extra(
            "Literature Matrix",
            before = listOf(Block.SectionBreak(landscape = true)),
            after = listOf(
                Block.Table(
                    header = listOf("Study", "Title", "Objective", "Method & design", "Sample / dataset", "Key findings", "Research gap"),
                    rows = matrix.map {
                        listOf(it.authorYear, it.title, it.objective, it.methodAndDesign, it.sampleOrDataset, it.keyFindings, it.researchGap)
                            .map { cell -> cell.plainStars() }
                    }
                ),
                Block.SectionBreak(landscape = false)
            )
        )
        val gaps = matrix.filter { it.researchGap.isNotBlank() && !it.researchGap.startsWith("Not stated") }
        extras["discussion_gaps"] = Extra(
            "Research Gaps",
            after = if (gaps.isEmpty()) emptyList()
            else listOf(Block.Bullets(gaps.map { "${it.authorYear.plainStars()}: ${it.researchGap.plainStars()}" }))
        )
        extras["references"] = Extra(
            "References",
            after = CitationFormatter.bibliography(papers, style, preset).map { Block.Paragraph(it) }
        )

        val used = mutableSetOf<String>()
        val blocks = mutableListOf<Block>()
        for (section in ThesisTemplateEngine.render(preset, variables)) {
            val extra = extras[section.key]
            if (extra != null) {
                used += section.key
                blocks += extra.before
            }
            blocks += Block.Heading(section.level, section.title)
            section.body.split(Regex("\\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
                .forEach { blocks += Block.Paragraph(it) }
            if (extra != null) blocks += extra.after
        }
        for ((key, extra) in extras) {
            if (key in used || extra.after.isEmpty()) continue
            blocks += extra.before
            blocks += Block.Heading(1, extra.fallbackTitle)
            blocks += extra.after
        }

        return ExportDocument(
            title = title,
            subtitle = "Generated with JurnalCore · ${style.name.replace('_', ' ')}",
            blocks = blocks,
            style = DocStyle(preset.fontFamily, preset.fontSizePt, preset.lineSpacing)
        )
    }

    private fun prismaBlocks(state: PrismaState): List<Block> {
        val blocks = mutableListOf<Block>(
            Block.Table(listOf("PRISMA 2020 stage", "Records"), state.flowRows().map { listOf(it.first, it.second) })
        )
        if (state.exclusionReasonsMap.isNotEmpty()) {
            blocks += Block.Paragraph("**Reasons for exclusion**")
            blocks += Block.Bullets(
                state.exclusionReasonsMap.entries.sortedByDescending { it.value }.map { "${it.key} (n = ${it.value})" }
            )
        }
        return blocks
    }

    private fun String.plainStars(): String = replace('*', '∗')
}
