package com.jurnalcore.nativebridge

import android.content.Context
import android.graphics.Bitmap
import java.io.File

data class TessInstall(val rootDir: File, val languages: String)

object TessData {
    /** Copies assets/tessdata/*.traineddata into app storage. Returns null when no language data is bundled. */
    fun ensureInstalled(context: Context): TessInstall? {
        val names = context.assets.list("tessdata")
            ?.filter { it.endsWith(".traineddata") }
            .orEmpty()
        if (names.isEmpty()) return null
        val root = File(context.filesDir, "ocr")
        val dir = File(root, "tessdata").apply { mkdirs() }
        for (name in names) {
            val target = File(dir, name)
            if (!target.exists() || target.length() == 0L) {
                context.assets.open("tessdata/$name").use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        return TessInstall(root, names.joinToString("+") { it.removeSuffix(".traineddata") })
    }
}

object OcrEngine {
    fun recognize(bitmap: Bitmap, install: TessInstall): String {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val gray = ByteArray(width * height)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            gray[i] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
        }
        return NativeBridge.ocrGray(gray, width, height, install.rootDir.absolutePath, install.languages)
    }
}
