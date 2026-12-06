package com.jurnalcore.slr.prisma

import com.jurnalcore.slr.model.ExclusionReasons
import java.util.Locale

sealed class PaperRef {
    data class Number(val n: Int) : PaperRef()
    object Current : PaperRef()
}

sealed class VoiceCommand {
    data class Include(val ref: PaperRef) : VoiceCommand()
    data class Exclude(val ref: PaperRef, val reason: String) : VoiceCommand()
    object Next : VoiceCommand()
    object Previous : VoiceCommand()
    object Undo : VoiceCommand()
}

/** Rule-based English and Indonesian interpreter for transcripts coming from `core-ai` speech recognition. */
object PrismaVoiceInterpreter {

    private val includeWords = listOf("include", "accept", "keep", "approve", "masukkan", "terima", "lolos", "sertakan")
    private val excludeWords = listOf("exclude", "reject", "drop", "remove", "discard", "kecualikan", "tolak", "buang", "singkirkan", "eliminasi")
    private val nextWords = listOf("next", "skip", "lanjut", "berikutnya", "selanjutnya")
    private val previousWords = listOf("previous", "back", "sebelumnya")
    private val undoWords = listOf("undo", "revert", "batalkan", "urungkan")
    private val numberRegex = Regex("\\b(\\d{1,3})\\b")
    private val customReasonRegex = Regex("(?:because|karena|reason|alasan)\\s+(.+)")

    fun parse(transcript: String): VoiceCommand? {
        val t = transcript.lowercase(Locale.ROOT).trim()
        if (t.isEmpty()) return null

        if (containsAny(t, undoWords)) return VoiceCommand.Undo

        val ref = numberRegex.find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?.let { PaperRef.Number(it) as PaperRef }
            ?: PaperRef.Current

        if (containsAny(t, excludeWords)) return VoiceCommand.Exclude(ref, detectReason(t))
        if (containsAny(t, includeWords)) return VoiceCommand.Include(ref)
        if (containsAny(t, previousWords)) return VoiceCommand.Previous
        if (containsAny(t, nextWords)) return VoiceCommand.Next
        return null
    }

    private fun containsAny(text: String, words: List<String>): Boolean =
        words.any { Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(text) }

    private fun detectReason(t: String): String {
        val nonEmpirical = listOf("non-empirical", "non empirical", "not empirical", "tidak empiris", "bukan empiris", "nonempiris", "theoretical", "editorial", "opinion", "empiris", "empirical")
        val population = listOf("population", "populasi", "participants", "sample", "sampel")
        val year = listOf("year", "tahun", "outdated", "too old", "terlalu lama")
        val language = listOf("language", "bahasa")
        val fullText = listOf("full text", "full-text", "teks lengkap", "no pdf", "tidak ada pdf")
        val topic = listOf("topic", "topik", "irrelevant", "not relevant", "tidak relevan", "off topic")

        return when {
            nonEmpirical.any { t.contains(it) } -> ExclusionReasons.NON_EMPIRICAL
            population.any { t.contains(it) } -> ExclusionReasons.IRRELEVANT_POPULATION
            year.any { t.contains(it) } -> ExclusionReasons.WRONG_YEAR
            language.any { t.contains(it) } -> ExclusionReasons.WRONG_LANGUAGE
            fullText.any { t.contains(it) } -> ExclusionReasons.NO_FULL_TEXT
            topic.any { t.contains(it) } -> ExclusionReasons.IRRELEVANT_TOPIC
            else -> {
                val custom = customReasonRegex.find(t)?.groupValues?.get(1)?.trim().orEmpty()
                if (custom.isNotEmpty()) {
                    custom.take(80).replaceFirstChar { it.uppercase() }
                } else {
                    ExclusionReasons.OTHER
                }
            }
        }
    }
}
