package com.jurnalcore.slr.prisma

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Draws a publication-standard PRISMA 2020 flow diagram from [PrismaCounts].
 * Bitmap and SVG output share one layout so both are visually identical.
 * Call the bitmap/PNG functions from a background thread.
 */
object PrismaDiagramRenderer {

    const val DEFAULT_WIDTH = 2400
    const val DEFAULT_HEIGHT = 3000
    const val DEFAULT_TITLE = "PRISMA 2020 Flow Diagram"
    const val DEFAULT_SUBTITLE = "Identification of studies via databases and local library"

    fun renderBitmap(
        counts: PrismaCounts,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
        title: String = DEFAULT_TITLE,
        subtitle: String = DEFAULT_SUBTITLE
    ): Bitmap {
        val layout = layoutFor(counts, title, subtitle)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor(PrismaPalette.BACKGROUND))
        canvas.scale(width / layout.width, height / layout.height)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = PrismaPalette.BOX_STROKE_WIDTH
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = PrismaPalette.ARROW_STROKE_WIDTH
            strokeCap = Paint.Cap.BUTT
            color = Color.parseColor(PrismaPalette.ARROW)
        }
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor(PrismaPalette.ARROW)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
        val boldFace = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val regularFace = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

        fun drawText(t: PlacedText) {
            textPaint.textSize = t.size
            textPaint.typeface = if (t.bold) boldFace else regularFace
            textPaint.color = Color.parseColor(t.color)
            textPaint.textAlign = if (t.anchor == TextAnchor.MIDDLE) Paint.Align.CENTER else Paint.Align.LEFT
            canvas.drawText(t.text, t.x, t.y, textPaint)
        }

        drawText(layout.title)
        drawText(layout.subtitle)

        for (band in layout.bands) {
            fillPaint.color = Color.parseColor(PrismaPalette.BAND_FILL)
            canvas.drawRoundRect(
                RectF(band.x, band.y, band.x + band.w, band.y + band.h),
                PrismaPalette.BAND_RADIUS, PrismaPalette.BAND_RADIUS, fillPaint
            )
            val cx = band.x + band.w / 2f
            val cy = band.y + band.h / 2f
            canvas.save()
            canvas.rotate(-90f, cx, cy)
            drawText(
                PlacedText(
                    band.label, cx, cy + PrismaPalette.BAND_FONT_SIZE * 0.35f,
                    PrismaPalette.BAND_FONT_SIZE, true, TextAnchor.MIDDLE, PrismaPalette.BAND_TEXT
                )
            )
            canvas.restore()
        }

        for (box in layout.boxes) {
            val rect = RectF(box.x, box.y, box.x + box.w, box.y + box.h)
            fillPaint.color = Color.parseColor(PrismaPalette.fill(box.style))
            canvas.drawRoundRect(rect, PrismaPalette.CORNER_RADIUS, PrismaPalette.CORNER_RADIUS, fillPaint)
            strokePaint.color = Color.parseColor(PrismaPalette.stroke(box.style))
            canvas.drawRoundRect(rect, PrismaPalette.CORNER_RADIUS, PrismaPalette.CORNER_RADIUS, strokePaint)
            box.texts.forEach { drawText(it) }
        }

        for (arrow in layout.arrows) {
            val shape = arrowShape(arrow.x1, arrow.y1, arrow.x2, arrow.y2)
            canvas.drawLine(arrow.x1, arrow.y1, shape.endX, shape.endY, linePaint)
            val head = Path()
            head.moveTo(shape.head[0], shape.head[1])
            head.lineTo(shape.head[2], shape.head[3])
            head.lineTo(shape.head[4], shape.head[5])
            head.close()
            canvas.drawPath(head, headPaint)
        }

        layout.footer.forEach { drawText(it) }
        return bitmap
    }

    fun writePng(
        counts: PrismaCounts,
        output: OutputStream,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
        title: String = DEFAULT_TITLE,
        subtitle: String = DEFAULT_SUBTITLE
    ) {
        val bitmap = renderBitmap(counts, width, height, title, subtitle)
        try {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            output.flush()
        } finally {
            bitmap.recycle()
        }
    }

    fun savePng(
        counts: PrismaCounts,
        file: File,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
        title: String = DEFAULT_TITLE,
        subtitle: String = DEFAULT_SUBTITLE
    ): File {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { writePng(counts, it, width, height, title, subtitle) }
        return file
    }

    fun pngBytes(
        counts: PrismaCounts,
        width: Int = DEFAULT_WIDTH,
        height: Int = DEFAULT_HEIGHT,
        title: String = DEFAULT_TITLE,
        subtitle: String = DEFAULT_SUBTITLE
    ): ByteArray {
        val buffer = ByteArrayOutputStream(1 shl 20)
        writePng(counts, buffer, width, height, title, subtitle)
        return buffer.toByteArray()
    }

    fun renderSvg(
        counts: PrismaCounts,
        title: String = DEFAULT_TITLE,
        subtitle: String = DEFAULT_SUBTITLE
    ): String {
        val layout = layoutFor(counts, title, subtitle)
        val sb = StringBuilder(48 * 1024)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"")
            .append(fmt(layout.width)).append("\" height=\"").append(fmt(layout.height))
            .append("\" viewBox=\"0 0 ").append(fmt(layout.width)).append(' ').append(fmt(layout.height)).append("\">\n")
        sb.append("<rect x=\"0\" y=\"0\" width=\"100%\" height=\"100%\" fill=\"").append(PrismaPalette.BACKGROUND).append("\"/>\n")

        svgText(sb, layout.title)
        svgText(sb, layout.subtitle)

        for (band in layout.bands) {
            sb.append("<rect x=\"").append(fmt(band.x)).append("\" y=\"").append(fmt(band.y))
                .append("\" width=\"").append(fmt(band.w)).append("\" height=\"").append(fmt(band.h))
                .append("\" rx=\"").append(fmt(PrismaPalette.BAND_RADIUS)).append("\" ry=\"").append(fmt(PrismaPalette.BAND_RADIUS))
                .append("\" fill=\"").append(PrismaPalette.BAND_FILL).append("\"/>\n")
            val cx = band.x + band.w / 2f
            val cy = band.y + band.h / 2f
            sb.append("<text transform=\"rotate(-90 ").append(fmt(cx)).append(' ').append(fmt(cy))
                .append(")\" x=\"").append(fmt(cx)).append("\" y=\"").append(fmt(cy + PrismaPalette.BAND_FONT_SIZE * 0.35f))
                .append("\" font-family=\"Arial, Helvetica, sans-serif\" font-size=\"").append(fmt(PrismaPalette.BAND_FONT_SIZE))
                .append("\" font-weight=\"700\" fill=\"").append(PrismaPalette.BAND_TEXT)
                .append("\" text-anchor=\"middle\">").append(xmlEscape(band.label)).append("</text>\n")
        }

        for (box in layout.boxes) {
            sb.append("<rect x=\"").append(fmt(box.x)).append("\" y=\"").append(fmt(box.y))
                .append("\" width=\"").append(fmt(box.w)).append("\" height=\"").append(fmt(box.h))
                .append("\" rx=\"").append(fmt(PrismaPalette.CORNER_RADIUS)).append("\" ry=\"").append(fmt(PrismaPalette.CORNER_RADIUS))
                .append("\" fill=\"").append(PrismaPalette.fill(box.style))
                .append("\" stroke=\"").append(PrismaPalette.stroke(box.style))
                .append("\" stroke-width=\"").append(fmt(PrismaPalette.BOX_STROKE_WIDTH)).append("\"/>\n")
            box.texts.forEach { svgText(sb, it) }
        }

        for (arrow in layout.arrows) {
            val shape = arrowShape(arrow.x1, arrow.y1, arrow.x2, arrow.y2)
            sb.append("<line x1=\"").append(fmt(arrow.x1)).append("\" y1=\"").append(fmt(arrow.y1))
                .append("\" x2=\"").append(fmt(shape.endX)).append("\" y2=\"").append(fmt(shape.endY))
                .append("\" stroke=\"").append(PrismaPalette.ARROW)
                .append("\" stroke-width=\"").append(fmt(PrismaPalette.ARROW_STROKE_WIDTH)).append("\"/>\n")
            sb.append("<polygon points=\"")
                .append(fmt(shape.head[0])).append(',').append(fmt(shape.head[1])).append(' ')
                .append(fmt(shape.head[2])).append(',').append(fmt(shape.head[3])).append(' ')
                .append(fmt(shape.head[4])).append(',').append(fmt(shape.head[5]))
                .append("\" fill=\"").append(PrismaPalette.ARROW).append("\"/>\n")
        }

        layout.footer.forEach { svgText(sb, it) }
        sb.append("</svg>\n")
        return sb.toString()
    }

    fun saveSvg(
        counts: PrismaCounts,
        file: File,
        title: String = DEFAULT_TITLE,
        subtitle: String = DEFAULT_SUBTITLE
    ): File {
        file.parentFile?.mkdirs()
        file.writeText(renderSvg(counts, title, subtitle), Charsets.UTF_8)
        return file
    }

    private fun layoutFor(counts: PrismaCounts, title: String, subtitle: String): PrismaLayout {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return PrismaLayoutBuilder.build(
            counts,
            title,
            subtitle,
            listOf(
                "Adapted from: Page MJ, et al. The PRISMA 2020 statement. BMJ 2021;372:n71. doi:10.1136/bmj.n71",
                "Generated by JurnalCore SLR on $date"
            )
        )
    }

    private fun svgText(sb: StringBuilder, t: PlacedText) {
        sb.append("<text x=\"").append(fmt(t.x)).append("\" y=\"").append(fmt(t.y))
            .append("\" font-family=\"Arial, Helvetica, sans-serif\" font-size=\"").append(fmt(t.size))
            .append("\" font-weight=\"").append(if (t.bold) "700" else "400")
            .append("\" fill=\"").append(t.color)
            .append("\" text-anchor=\"").append(if (t.anchor == TextAnchor.MIDDLE) "middle" else "start")
            .append("\">").append(xmlEscape(t.text)).append("</text>\n")
    }

    private fun fmt(value: Float): String = String.format(Locale.US, "%.1f", value.toDouble())

    private fun xmlEscape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("\u00A0", "&#160;")
}
