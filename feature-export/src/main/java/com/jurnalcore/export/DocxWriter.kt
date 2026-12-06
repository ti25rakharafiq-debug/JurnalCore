package com.jurnalcore.export

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Minimal dependency-free OOXML (.docx) writer: headings, paragraphs, bullets, tables, orientation sections. */
object DocxWriter {
    private const val NS = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
    private const val MARGIN = 1440

    fun write(doc: ExportDocument, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            zip.entry("[Content_Types].xml", CONTENT_TYPES)
            zip.entry("_rels/.rels", ROOT_RELS)
            zip.entry("word/_rels/document.xml.rels", DOC_RELS)
            zip.entry("word/styles.xml", styles(doc.style))
            zip.entry("word/document.xml", document(doc))
        }
    }

    private fun ZipOutputStream.entry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun document(doc: ExportDocument): String {
        val body = StringBuilder()
        body.append("<w:p><w:pPr><w:pStyle w:val=\"Title\"/></w:pPr>").append(runs(doc.title)).append("</w:p>")
        if (doc.subtitle.isNotBlank()) {
            body.append("<w:p><w:pPr><w:pStyle w:val=\"Subtitle\"/></w:pPr>").append(runs(doc.subtitle)).append("</w:p>")
        }
        var landscape = doc.landscape
        for (block in doc.blocks) {
            when (block) {
                is Block.Heading -> body.append("<w:p><w:pPr><w:pStyle w:val=\"Heading${block.level.coerceIn(1, 3)}\"/></w:pPr>")
                    .append(runs(block.text)).append("</w:p>")
                is Block.Paragraph -> body.append("<w:p>").append(runs(block.text)).append("</w:p>")
                is Block.Bullets -> block.items.forEach {
                    body.append("<w:p><w:pPr><w:ind w:left=\"567\" w:hanging=\"283\"/></w:pPr>")
                        .append(runs("•  $it")).append("</w:p>")
                }
                is Block.Table -> body.append(table(block, textWidth(landscape)))
                is Block.SectionBreak -> {
                    body.append("<w:p><w:pPr>").append(sectPr(landscape)).append("</w:pPr></w:p>")
                    landscape = block.landscape
                }
            }
        }
        body.append(sectPr(landscape))
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document $NS><w:body>$body</w:body></w:document>"
    }

    private fun textWidth(landscape: Boolean): Int = (if (landscape) 16838 else 11906) - 2 * MARGIN

    private fun sectPr(landscape: Boolean): String {
        val size = if (landscape) "w:w=\"16838\" w:h=\"11906\" w:orient=\"landscape\"" else "w:w=\"11906\" w:h=\"16838\""
        return "<w:sectPr><w:pgSz $size/><w:pgMar w:top=\"$MARGIN\" w:right=\"$MARGIN\" w:bottom=\"$MARGIN\" " +
            "w:left=\"$MARGIN\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr>"
    }

    private fun table(block: Block.Table, width: Int): String {
        val cols = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0, 1)
        val colWidth = width / cols
        val sb = StringBuilder()
        sb.append("<w:tbl><w:tblPr><w:tblStyle w:val=\"TableGrid\"/><w:tblW w:w=\"$width\" w:type=\"dxa\"/>")
            .append("<w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>")
        repeat(cols) { sb.append("<w:gridCol w:w=\"$colWidth\"/>") }
        sb.append("</w:tblGrid>")
        if (block.header.isNotEmpty()) sb.append(row(block.header, cols, colWidth, header = true))
        block.rows.forEach { sb.append(row(it, cols, colWidth, header = false)) }
        sb.append("</w:tbl><w:p/>")
        return sb.toString()
    }

    private fun row(cells: List<String>, cols: Int, colWidth: Int, header: Boolean): String {
        val sb = StringBuilder("<w:tr>")
        if (header) sb.append("<w:trPr><w:tblHeader/></w:trPr>")
        for (i in 0 until cols) {
            val text = cells.getOrElse(i) { "" }
            sb.append("<w:tc><w:tcPr><w:tcW w:w=\"$colWidth\" w:type=\"dxa\"/>")
            if (header) sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"D9E2F3\"/>")
            sb.append("</w:tcPr><w:p><w:pPr><w:spacing w:before=\"20\" w:after=\"20\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr>")
                .append(runs(text, sizeHalfPoints = 18, forceBold = header))
                .append("</w:p></w:tc>")
        }
        return sb.append("</w:tr>").toString()
    }

    private fun runs(text: String, sizeHalfPoints: Int? = null, forceBold: Boolean = false): String {
        val out = StringBuilder()
        val buffer = StringBuilder()
        var bold = false
        var italic = false

        fun flush() {
            if (buffer.isEmpty()) return
            out.append("<w:r><w:rPr>")
            if (bold || forceBold) out.append("<w:b/>")
            if (italic) out.append("<w:i/>")
            if (sizeHalfPoints != null) out.append("<w:sz w:val=\"$sizeHalfPoints\"/><w:szCs w:val=\"$sizeHalfPoints\"/>")
            out.append("</w:rPr><w:t xml:space=\"preserve\">").append(escape(buffer.toString())).append("</w:t></w:r>")
            buffer.clear()
        }

        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> { flush(); bold = !bold; i += 2 }
                text[i] == '*' -> { flush(); italic = !italic; i++ }
                text[i] == '\n' -> { flush(); out.append("<w:r><w:br/></w:r>"); i++ }
                else -> { buffer.append(text[i]); i++ }
            }
        }
        flush()
        return out.toString()
    }

    private fun escape(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) {
            when {
                c == '&' -> sb.append("&amp;")
                c == '<' -> sb.append("&lt;")
                c == '>' -> sb.append("&gt;")
                c == '"' -> sb.append("&quot;")
                c.code < 0x20 && c != '\t' -> Unit
                c.code == 0xFFFE || c.code == 0xFFFF -> Unit
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun styles(style: DocStyle): String {
        val size = style.fontSizePt * 2
        val line = (style.lineSpacing * 240).toInt().coerceAtLeast(240)
        val font = escape(style.fontFamily)
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:styles $NS>" +
            "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"$font\" w:hAnsi=\"$font\" w:cs=\"$font\" w:eastAsia=\"$font\"/>" +
            "<w:sz w:val=\"$size\"/><w:szCs w:val=\"$size\"/><w:lang w:val=\"en-US\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"$line\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Normal\"/><w:qFormat/>" +
            "<w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"240\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"${size + 8}\"/></w:rPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Subtitle\"><w:name w:val=\"Subtitle\"/><w:basedOn w:val=\"Normal\"/><w:qFormat/>" +
            "<w:pPr><w:jc w:val=\"center\"/></w:pPr><w:rPr><w:i/></w:rPr></w:style>" +
            heading(1, size + 4, bold = true, italic = false) +
            heading(2, size + 2, bold = true, italic = false) +
            heading(3, size, bold = true, italic = true) +
            "<w:style w:type=\"table\" w:styleId=\"TableGrid\"><w:name w:val=\"Table Grid\"/><w:basedOn w:val=\"TableNormal\"/>" +
            "<w:tblPr><w:tblBorders>" +
            listOf("top", "left", "bottom", "right", "insideH", "insideV")
                .joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"808080\"/>" } +
            "</w:tblBorders><w:tblCellMar><w:left w:w=\"80\" w:type=\"dxa\"/><w:right w:w=\"80\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr></w:style>" +
            "<w:style w:type=\"table\" w:default=\"1\" w:styleId=\"TableNormal\"><w:name w:val=\"Normal Table\"/>" +
            "<w:tblPr><w:tblInd w:w=\"0\" w:type=\"dxa\"/></w:tblPr></w:style>" +
            "</w:styles>"
    }

    private fun heading(level: Int, size: Int, bold: Boolean, italic: Boolean): String =
        "<w:style w:type=\"paragraph\" w:styleId=\"Heading$level\"><w:name w:val=\"heading $level\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/>" +
            "<w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"120\"/><w:outlineLvl w:val=\"${level - 1}\"/></w:pPr>" +
            "<w:rPr>${if (bold) "<w:b/>" else ""}${if (italic) "<w:i/>" else ""}<w:sz w:val=\"$size\"/></w:rPr></w:style>"

    private const val CONTENT_TYPES =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
            "</Types>"

    private const val ROOT_RELS =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
            "</Relationships>"

    private const val DOC_RELS =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
            "</Relationships>"
}
