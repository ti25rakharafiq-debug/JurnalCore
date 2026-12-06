package com.jurnalcore.ai.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.util.TextTools
import kotlinx.coroutines.tasks.await

class OfflineModelUnavailableException(message: String) : Exception(message)

class OfflineTranslator {

    private fun mlKitCode(l: LanguageCode): String = when (l) {
        LanguageCode.ENGLISH -> TranslateLanguage.ENGLISH
        LanguageCode.INDONESIAN -> TranslateLanguage.INDONESIAN
    }

    suspend fun isModelReady(language: LanguageCode): Boolean {
        val model = TranslateRemoteModel.Builder(mlKitCode(language)).build()
        return RemoteModelManager.getInstance().isModelDownloaded(model).await()
    }

    suspend fun isPairReady(source: LanguageCode, target: LanguageCode): Boolean =
        isModelReady(source) && isModelReady(target)

    /** Downloads the EN and ID packs once (needs a connection); afterwards translation is fully offline. */
    suspend fun prepareModels(requireWifi: Boolean = true) {
        val conditions = DownloadConditions.Builder().apply { if (requireWifi) requireWifi() }.build()
        val manager = RemoteModelManager.getInstance()
        for (lang in LanguageCode.values()) {
            val model = TranslateRemoteModel.Builder(mlKitCode(lang)).build()
            manager.download(model, conditions).await()
        }
    }

    suspend fun translate(text: String, source: LanguageCode, target: LanguageCode): String {
        if (source == target || text.isBlank()) return text
        if (!isPairReady(source, target)) {
            throw OfflineModelUnavailableException(
                "ML Kit models for ${source.tag}->${target.tag} are not downloaded yet"
            )
        }
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(mlKitCode(source))
            .setTargetLanguage(mlKitCode(target))
            .build()
        val translator = Translation.getClient(options)
        try {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            val paragraphs = text.split(Regex("\\n{2,}"))
            val out = ArrayList<String>(paragraphs.size)
            for (paragraph in paragraphs) {
                if (paragraph.isBlank()) continue
                val pieces = splitForTranslation(paragraph, 1000)
                val translated = ArrayList<String>(pieces.size)
                for (piece in pieces) translated.add(translator.translate(piece).await())
                out.add(translated.joinToString(" "))
            }
            return out.joinToString("\n\n")
        } finally {
            translator.close()
        }
    }

    private fun splitForTranslation(paragraph: String, maxChars: Int): List<String> {
        val flat = paragraph.replace(Regex("\\s+"), " ").trim()
        if (flat.length <= maxChars) return listOf(flat)
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (s in TextTools.splitSentences(flat)) {
            if (s.length > maxChars) {
                if (cur.isNotEmpty()) {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                var i = 0
                while (i < s.length) {
                    out.add(s.substring(i, minOf(s.length, i + maxChars)))
                    i += maxChars
                }
                continue
            }
            if (cur.length + s.length + 1 > maxChars) {
                out.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(s)
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}
