package com.jurnalcore.nativebridge

data class TextBlock(val x: Float, val y: Float, val width: Float, val height: Float)

data class LayoutResult(val order: IntArray, val columnCount: Int)

object NativeBridge {
    private val loaded: Boolean = try {
        System.loadLibrary("jurnalcore_native")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    val isLoaded: Boolean get() = loaded

    private external fun nativeCleanTranscript(input: ByteArray): ByteArray
    private external fun nativeOrderBlocks(blocks: FloatArray, pageWidth: Float): IntArray
    private external fun nativeOcrAvailable(): Boolean
    private external fun nativeOcrGray(gray: ByteArray, width: Int, height: Int, dataDir: String, lang: String): ByteArray
    private external fun nativeReleaseOcr()

    fun cleanTranscript(text: String): String {
        if (!loaded) return fallbackClean(text)
        return String(nativeCleanTranscript(text.toByteArray(Charsets.UTF_8)), Charsets.UTF_8)
    }

    fun orderBlocks(blocks: List<TextBlock>, pageWidth: Float): LayoutResult {
        if (blocks.isEmpty()) return LayoutResult(IntArray(0), 1)
        if (!loaded) {
            val order = blocks.indices.sortedWith(compareBy({ blocks[it].y }, { blocks[it].x })).toIntArray()
            return LayoutResult(order, 1)
        }
        val flat = FloatArray(blocks.size * 4)
        blocks.forEachIndexed { i, b ->
            flat[4 * i] = b.x
            flat[4 * i + 1] = b.y
            flat[4 * i + 2] = b.width
            flat[4 * i + 3] = b.height
        }
        val raw = nativeOrderBlocks(flat, pageWidth)
        // raw[0] = column count, raw[1..] = block indices in reading order
        return LayoutResult(raw.copyOfRange(1, raw.size), raw[0])
    }

    fun isOcrAvailable(): Boolean = loaded && nativeOcrAvailable()

    fun ocrGray(gray: ByteArray, width: Int, height: Int, dataDir: String, lang: String): String {
        if (!isOcrAvailable()) return ""
        return String(nativeOcrGray(gray, width, height, dataDir, lang), Charsets.UTF_8)
    }

    fun releaseOcr() {
        if (loaded) nativeReleaseOcr()
    }

    private fun fallbackClean(text: String): String =
        text.replace("\r\n", "\n")
            .replace(Regex("-\\n(?=\\p{Ll})"), "")
            .replace(Regex("(?<!\\n)\\n(?!\\n)"), " ")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
}
