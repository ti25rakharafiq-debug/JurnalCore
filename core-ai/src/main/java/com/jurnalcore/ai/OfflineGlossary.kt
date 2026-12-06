package com.jurnalcore.ai

import android.content.Context

/** Terminology-level EN<->ID glossary shipped in assets. Not a full machine translator. */
class OfflineGlossary(private val context: Context) {
    private val enToId: Map<String, String> by lazy { load() }
    private val idToEn: Map<String, String> by lazy { enToId.entries.associate { it.value to it.key } }
    private val enRegex: Regex by lazy { buildRegex(enToId.keys) }
    private val idRegex: Regex by lazy { buildRegex(idToEn.keys) }

    private fun load(): Map<String, String> =
        runCatching {
            context.assets.open("offline_glossary_en_id.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.map { it.trim() }
                    .filter { it.isNotEmpty() && it.contains('=') }
                    .associate { it.substringBefore('=').trim().lowercase() to it.substringAfter('=').trim().lowercase() }
            }
        }.getOrDefault(emptyMap())

    private fun buildRegex(keys: Collection<String>): Regex {
        if (keys.isEmpty()) return Regex("(?!)")
        val alternation = keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        return Regex("\\b($alternation)\\b", RegexOption.IGNORE_CASE)
    }

    fun translate(text: String, from: String, to: String): String {
        val (map, regex) = when {
            from == "en" && to == "id" -> enToId to enRegex
            from == "id" && to == "en" -> idToEn to idRegex
            else -> return text
        }
        return regex.replace(text) { match ->
            val replacement = map[match.value.lowercase()] ?: match.value
            if (match.value.first().isUpperCase()) replacement.replaceFirstChar { it.uppercase() } else replacement
        }
    }
}
