package com.jurnalcore.slr

import com.jurnalcore.domain.model.DuplicateReason
import com.jurnalcore.domain.repository.PaperRepository
import java.io.File
import java.security.MessageDigest

object Sha256 {
    fun of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

data class DuplicateVerdict(val reason: DuplicateReason, val matchedId: Long)

class DeduplicationEngine(private val repository: PaperRepository) {

    suspend fun checkDoi(doi: String, selfId: Long): DuplicateVerdict? {
        if (doi.isBlank()) return null
        val match = repository.findByDoi(doi) ?: return null
        return if (match.id != selfId) DuplicateVerdict(DuplicateReason.SAME_DOI, match.id) else null
    }

    suspend fun checkTitle(title: String, selfId: Long): DuplicateVerdict? {
        val tokens = tokens(title)
        if (tokens.size < 5) return null
        for ((id, other) in repository.idTitles()) {
            if (id == selfId) continue
            if (jaccard(tokens, tokens(other)) >= TITLE_THRESHOLD) {
                return DuplicateVerdict(DuplicateReason.SIMILAR_TITLE, id)
            }
        }
        return null
    }

    companion object {
        private const val TITLE_THRESHOLD = 0.9

        fun tokens(title: String): Set<String> =
            title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.toSet()

        fun jaccard(a: Set<String>, b: Set<String>): Double {
            if (a.isEmpty() || b.isEmpty()) return 0.0
            val intersection = a.count { it in b }
            return intersection.toDouble() / (a.size + b.size - intersection)
        }
    }
}
