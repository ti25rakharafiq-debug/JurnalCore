package com.jurnalcore.slr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.jurnalcore.domain.model.ProcessingStatus
import com.jurnalcore.nativebridge.NativeBridge
import com.jurnalcore.nativebridge.OcrEngine
import com.jurnalcore.nativebridge.TessData
import com.jurnalcore.nativebridge.TextBlock
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class ExtractedText(val text: String, val pageCount: Int, val usedOcr: Boolean)

interface PdfTextExtractor {
    suspend fun extract(file: File, onStage: suspend (ProcessingStatus) -> Unit = {}): ExtractedText
}

class PdfBoxTextExtractor(private val context: Context) : PdfTextExtractor {
    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    override suspend fun extract(file: File, onStage: suspend (ProcessingStatus) -> Unit): ExtractedText =
        withContext(Dispatchers.IO) {
            var pages = 0
            val layoutText = PDDocument.load(file).use { doc ->
                pages = doc.numberOfPages
                val stripper = ColumnAwareStripper()
                stripper.getText(doc)
                stripper.result.toString()
            }
            val enough = layoutText.trim().length >= MIN_CHARS_PER_PAGE * max(1, pages)
            if (enough) return@withContext ExtractedText(layoutText, pages, false)

            if (NativeBridge.isOcrAvailable()) {
                onStage(ProcessingStatus.OCR)
                val ocr = ocrPdf(file)
                if (ocr.trim().length > layoutText.trim().length) return@withContext ExtractedText(ocr, pages, true)
            }
            if (layoutText.isBlank()) {
                error("No text layer found and the OCR engine or language data is not bundled in this build")
            }
            ExtractedText(layoutText, pages, false)
        }

    private suspend fun ocrPdf(file: File): String {
        val install = TessData.ensureInstalled(context) ?: return ""
        val sb = StringBuilder()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                val count = min(renderer.pageCount, MAX_OCR_PAGES)
                for (i in 0 until count) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    renderer.openPage(i).use { page ->
                        val scale = min(OCR_SCALE, OCR_MAX_DIMENSION / max(page.width, page.height).toFloat())
                        val bitmap = Bitmap.createBitmap(
                            (page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1),
                            Bitmap.Config.ARGB_8888
                        )
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        sb.append(OcrEngine.recognize(bitmap, install)).append('\n')
                        bitmap.recycle()
                    }
                }
            }
        }
        return sb.toString()
    }

    private class Word(val x: Float, val y: Float, val w: Float, val size: Float, val text: String)
    private class Line(val x: Float, val top: Float, val w: Float, val h: Float, val text: String)

    /** Collects words, rebuilds lines/segments and orders them with the native multi-column analyser. */
    private class ColumnAwareStripper : PDFTextStripper() {
        val result = StringBuilder()
        private val words = ArrayList<Word>()

        init {
            sortByPosition = true
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (text.isBlank() || textPositions.isEmpty()) return
            val first = textPositions.first()
            val last = textPositions.last()
            words += Word(
                first.xDirAdj,
                first.yDirAdj,
                last.xDirAdj + last.widthDirAdj - first.xDirAdj,
                textPositions.maxOf { it.fontSizeInPt },
                text.trim()
            )
        }

        override fun endPage(page: PDPage) {
            val lines = buildLines()
            words.clear()
            if (lines.isEmpty()) return
            val pageWidth = page.mediaBox.width
            val layout = NativeBridge.orderBlocks(lines.map { TextBlock(it.x, it.top, it.w, it.h) }, pageWidth)
            var previous: Line? = null
            for (index in layout.order) {
                val line = lines[index]
                if (previous != null) {
                    val gap = line.top - (previous.top + previous.h)
                    val sameColumn = abs(line.x - previous.x) < 0.1f * pageWidth
                    result.append(if (line.top > previous.top && gap > 0.55f * previous.h && sameColumn) "\n\n" else "\n")
                }
                result.append(line.text)
                previous = line
            }
            result.append('\n')
        }

        private fun buildLines(): List<Line> {
            if (words.isEmpty()) return emptyList()
            val sorted = words.sortedWith(compareBy({ it.y }, { it.x }))
            val groups = ArrayList<MutableList<Word>>()
            var baseline = Float.NaN
            for (w in sorted) {
                val current = groups.lastOrNull()
                if (current == null || abs(w.y - baseline) > 0.45f * w.size) {
                    groups += mutableListOf(w)
                    baseline = w.y
                } else {
                    current += w
                }
            }
            val lines = ArrayList<Line>()
            for (group in groups) {
                val ordered = group.sortedBy { it.x }
                var segment = mutableListOf(ordered.first())
                for (i in 1 until ordered.size) {
                    val previous = ordered[i - 1]
                    val next = ordered[i]
                    val gap = next.x - (previous.x + previous.w)
                    if (gap > 0.9f * max(previous.size, next.size)) {
                        lines += toLine(segment)
                        segment = mutableListOf(next)
                    } else {
                        segment += next
                    }
                }
                lines += toLine(segment)
            }
            return lines
        }

        private fun toLine(segment: List<Word>): Line {
            val first = segment.first()
            val last = segment.last()
            val size = segment.maxOf { it.size }
            return Line(first.x, first.y - size, last.x + last.w - first.x, size, segment.joinToString(" ") { it.text })
        }
    }

    private companion object {
        const val MIN_CHARS_PER_PAGE = 120
        const val MAX_OCR_PAGES = 60
        const val OCR_SCALE = 2.8f
        const val OCR_MAX_DIMENSION = 2600f
    }
}
