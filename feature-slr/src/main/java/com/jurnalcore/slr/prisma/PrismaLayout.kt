package com.jurnalcore.slr.prisma

import kotlin.math.max
import kotlin.math.sqrt

internal enum class BoxStyle { MAIN, EXCLUSION, INCLUDED }

internal enum class TextAnchor { MIDDLE, START }

internal data class PlacedText(
    val text: String,
    val x: Float,
    val y: Float,
    val size: Float,
    val bold: Boolean,
    val anchor: TextAnchor,
    val color: String
)

internal data class LayoutBox(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val style: BoxStyle,
    val texts: List<PlacedText>
)

internal data class LayoutBand(
    val label: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
)

internal data class LayoutArrow(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float
)

internal data class PrismaLayout(
    val width: Float,
    val height: Float,
    val title: PlacedText,
    val subtitle: PlacedText,
    val bands: List<LayoutBand>,
    val boxes: List<LayoutBox>,
    val arrows: List<LayoutArrow>,
    val footer: List<PlacedText>
)

internal data class LineSpec(val text: String, val size: Float, val bold: Boolean)

internal data class ArrowShape(val endX: Float, val endY: Float, val head: FloatArray)

internal object PrismaPalette {
    const val BACKGROUND = "#FFFFFF"
    const val TEXT = "#111111"
    const val SUBTLE_TEXT = "#4A4A4A"
    const val BAND_FILL = "#2F5D8C"
    const val BAND_TEXT = "#FFFFFF"
    const val ARROW = "#2B2B2B"
    const val BAND_FONT_SIZE = 46f
    const val BOX_STROKE_WIDTH = 5f
    const val ARROW_STROKE_WIDTH = 6f
    const val CORNER_RADIUS = 30f
    const val BAND_RADIUS = 28f

    fun fill(style: BoxStyle): String = when (style) {
        BoxStyle.MAIN -> "#EAF1FA"
        BoxStyle.EXCLUSION -> "#F4F4F4"
        BoxStyle.INCLUDED -> "#E4F2DC"
    }

    fun stroke(style: BoxStyle): String = when (style) {
        BoxStyle.MAIN -> "#2F5D8C"
        BoxStyle.EXCLUSION -> "#808080"
        BoxStyle.INCLUDED -> "#4E8A3E"
    }
}

internal fun arrowShape(x1: Float, y1: Float, x2: Float, y2: Float, length: Float = 36f, half: Float = 17f): ArrowShape {
    val dx = x2 - x1
    val dy = y2 - y1
    val distance = sqrt(dx * dx + dy * dy)
    if (distance == 0f) return ArrowShape(x2, y2, floatArrayOf(x2, y2, x2, y2, x2, y2))
    val ux = dx / distance
    val uy = dy / distance
    val baseX = x2 - ux * length
    val baseY = y2 - uy * length
    val px = -uy
    val py = ux
    return ArrowShape(
        baseX,
        baseY,
        floatArrayOf(
            x2, y2,
            baseX + px * half, baseY + py * half,
            baseX - px * half, baseY - py * half
        )
    )
}

internal object PrismaLayoutBuilder {

    const val W = 2400f
    const val H = 3000f

    private const val BAND_X = 70f
    private const val BAND_W = 170f
    private const val MAIN_X = 560f
    private const val MAIN_W = 920f
    private const val SIDE_X = 1600f
    private const val SIDE_W = 730f
    private const val PAD = 36f
    private const val LINE_FACTOR = 1.30f
    private const val MIN_ROW_H = 360f
    private const val BAND_PAD = 50f
    private const val TOP = 290f
    private const val BOTTOM = 2880f

    private const val NB = "\u00A0"

    private class RowSpec(
        val band: String,
        val main: List<LineSpec>,
        val mainStyle: BoxStyle,
        val side: List<LineSpec>?
    )

    fun build(counts: PrismaCounts, title: String, subtitle: String, footer: List<String>): PrismaLayout {
        val rows = listOf(
            RowSpec("Identification", identificationMain(counts), BoxStyle.MAIN, identificationSide(counts)),
            RowSpec(
                "Screening",
                screeningMain(counts),
                BoxStyle.MAIN,
                exclusionLines("Records excluded", counts.excludedScreening, counts.screeningExclusionReasons)
            ),
            RowSpec(
                "Eligibility",
                eligibilityMain(counts),
                BoxStyle.MAIN,
                exclusionLines("Full-text articles excluded", counts.fullTextExcluded, counts.fullTextExclusionReasons)
            ),
            RowSpec("Included", includedMain(counts), BoxStyle.INCLUDED, null)
        )

        val wrappedMain = rows.map { wrapAll(it.main, MAIN_W - 2 * PAD) }
        val wrappedSide = rows.map { r -> r.side?.let { wrapAll(it, SIDE_W - 2 * PAD) } }

        val rowHeights = rows.indices.map { i ->
            val mainH = textHeight(wrappedMain[i]) + 2 * PAD
            val sideH = wrappedSide[i]?.let { textHeight(it) + 2 * PAD } ?: 0f
            max(MIN_ROW_H, max(mainH, sideH))
        }

        val blocksHeight = rowHeights.sum() + rows.size * 2 * BAND_PAD
        val gap = ((BOTTOM - TOP - blocksHeight) / (rows.size - 1)).coerceAtLeast(30f)

        val bands = ArrayList<LayoutBand>()
        val boxes = ArrayList<LayoutBox>()
        val arrows = ArrayList<LayoutArrow>()
        val mainCenterX = MAIN_X + MAIN_W / 2f

        var cursorY = TOP
        var previousMainBottom = 0f

        for (i in rows.indices) {
            val rowH = rowHeights[i]
            val blockH = rowH + 2 * BAND_PAD
            val rowTop = cursorY + BAND_PAD
            val row = rows[i]

            bands.add(LayoutBand(row.band, BAND_X, cursorY, BAND_W, blockH))

            boxes.add(
                LayoutBox(
                    MAIN_X, rowTop, MAIN_W, rowH, row.mainStyle,
                    placeTexts(wrappedMain[i], mainCenterX, rowTop, rowH, TextAnchor.MIDDLE)
                )
            )

            val sideLines = wrappedSide[i]
            if (sideLines != null) {
                boxes.add(
                    LayoutBox(
                        SIDE_X, rowTop, SIDE_W, rowH, BoxStyle.EXCLUSION,
                        placeTexts(sideLines, SIDE_X + PAD, rowTop, rowH, TextAnchor.START)
                    )
                )
                val centerY = rowTop + rowH / 2f
                arrows.add(LayoutArrow(MAIN_X + MAIN_W, centerY, SIDE_X, centerY))
            }

            if (i > 0) {
                arrows.add(LayoutArrow(mainCenterX, previousMainBottom, mainCenterX, rowTop))
            }
            previousMainBottom = rowTop + rowH
            cursorY += blockH + gap
        }

        val titleText = PlacedText(title, W / 2f, 120f, 74f, true, TextAnchor.MIDDLE, PrismaPalette.TEXT)
        val subtitleText = PlacedText(subtitle, W / 2f, 192f, 40f, false, TextAnchor.MIDDLE, PrismaPalette.SUBTLE_TEXT)

        val footerTexts = footer.mapIndexed { index, line ->
            val y = H - 40f - (footer.size - 1 - index) * 48f
            PlacedText(line, W / 2f, y, 34f, false, TextAnchor.MIDDLE, PrismaPalette.SUBTLE_TEXT)
        }

        return PrismaLayout(W, H, titleText, subtitleText, bands, boxes, arrows, footerTexts)
    }

    private fun n(value: Int): String = "(n$NB=$NB$value)"

    private fun identificationMain(c: PrismaCounts): List<LineSpec> {
        val out = ArrayList<LineSpec>()
        out.add(LineSpec("Records identified from databases / folders ${n(c.identified)}", 46f, true))
        val sources = c.identifiedBySource.entries.sortedByDescending { it.value }
        if (sources.size > 1) {
            sources.take(3).forEach { out.add(LineSpec("•$NB${it.key} ${n(it.value)}", 38f, false)) }
            val rest = sources.drop(3).sumOf { it.value }
            if (rest > 0) out.add(LineSpec("•${NB}Other sources ${n(rest)}", 38f, false))
        }
        return out
    }

    private fun identificationSide(c: PrismaCounts): List<LineSpec> = listOf(
        LineSpec("Records removed before screening:", 42f, true),
        LineSpec("•${NB}Duplicate records removed ${n(c.duplicatesRemoved)}", 38f, false),
        LineSpec("•${NB}Records removed for other reasons ${n(c.removedOtherReasons)}", 38f, false)
    )

    private fun screeningMain(c: PrismaCounts): List<LineSpec> {
        val out = ArrayList<LineSpec>()
        out.add(LineSpec("Records screened ${n(c.screened)}", 46f, true))
        if (c.pendingScreening > 0) out.add(LineSpec("Awaiting decision ${n(c.pendingScreening)}", 36f, false))
        return out
    }

    private fun eligibilityMain(c: PrismaCounts): List<LineSpec> {
        val out = ArrayList<LineSpec>()
        out.add(LineSpec("Full-text articles assessed for eligibility ${n(c.fullTextAssessed)}", 46f, true))
        if (c.pendingEligibility > 0) out.add(LineSpec("Awaiting decision ${n(c.pendingEligibility)}", 36f, false))
        return out
    }

    private fun includedMain(c: PrismaCounts): List<LineSpec> {
        val out = ArrayList<LineSpec>()
        out.add(LineSpec("Studies included in qualitative / quantitative synthesis ${n(c.included)}", 46f, true))
        c.includedByResearchType.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .forEach { out.add(LineSpec("•$NB${it.key.label} ${n(it.value)}", 38f, false)) }
        return out
    }

    private fun exclusionLines(header: String, total: Int, reasons: Map<String, Int>): List<LineSpec> {
        val out = ArrayList<LineSpec>()
        out.add(LineSpec("$header ${n(total)}", 42f, true))
        if (total == 0) {
            out.add(LineSpec("No records excluded", 38f, false))
            return out
        }
        val sorted = reasons.entries.sortedByDescending { it.value }
        sorted.take(4).forEach { out.add(LineSpec("•$NB${it.key} ${n(it.value)}", 38f, false)) }
        val rest = sorted.drop(4).sumOf { it.value }
        if (rest > 0) out.add(LineSpec("•${NB}Other reasons ${n(rest)}", 38f, false))
        return out
    }

    private fun wrapAll(lines: List<LineSpec>, maxWidth: Float): List<LineSpec> =
        lines.flatMap { wrap(it, maxWidth) }

    private fun wrap(spec: LineSpec, maxWidth: Float): List<LineSpec> {
        val charWidth = spec.size * (if (spec.bold) 0.60f else 0.55f)
        val maxChars = max(8, (maxWidth / charWidth).toInt())
        val words = spec.text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val out = ArrayList<LineSpec>()
        var line = StringBuilder()
        for (word in words) {
            if (line.isEmpty()) {
                line.append(word)
            } else if (line.length + 1 + word.length <= maxChars) {
                line.append(' ').append(word)
            } else {
                out.add(LineSpec(line.toString(), spec.size, spec.bold))
                line = StringBuilder(word)
            }
        }
        if (line.isNotEmpty()) out.add(LineSpec(line.toString(), spec.size, spec.bold))
        return out
    }

    private fun textHeight(lines: List<LineSpec>): Float = lines.sumOf { (it.size * LINE_FACTOR).toDouble() }.toFloat()

    private fun placeTexts(
        lines: List<LineSpec>,
        x: Float,
        top: Float,
        height: Float,
        anchor: TextAnchor
    ): List<PlacedText> {
        val total = textHeight(lines)
        var y = top + (height - total) / 2f
        val placed = ArrayList<PlacedText>()
        for (line in lines) {
            placed.add(PlacedText(line.text, x, y + line.size * 0.98f, line.size, line.bold, anchor, PrismaPalette.TEXT))
            y += line.size * LINE_FACTOR
        }
        return placed
    }
}
