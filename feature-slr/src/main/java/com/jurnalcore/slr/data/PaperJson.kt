package com.jurnalcore.slr.data

import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.ResearchType
import com.jurnalcore.slr.model.SlrStatus
import org.json.JSONArray
import org.json.JSONObject

internal object PaperJson {

    fun toJson(p: PaperRecord): JSONObject {
        val o = JSONObject()
        o.put("id", p.id)
        o.put("sha256", p.sha256)
        o.put("filePath", p.filePath)
        o.put("fileName", p.fileName)
        o.put("sourceLabel", p.sourceLabel)
        o.put("title", p.title)
        o.put("authors", JSONArray(p.authors))
        o.put("year", p.year ?: JSONObject.NULL)
        o.put("doi", p.doi ?: JSONObject.NULL)
        o.put("journal", p.journal ?: JSONObject.NULL)
        o.put("abstractText", p.abstractText)
        o.put("keywords", JSONArray(p.keywords))
        o.put("tags", JSONArray(p.tags))
        o.put("researchType", p.researchType.name)
        o.put("objective", p.objective)
        o.put("methodology", p.methodology)
        o.put("population", p.population)
        o.put("keyFindings", p.keyFindings)
        o.put("gaps", p.gaps)
        o.put("hasEmpiricalMethod", p.hasEmpiricalMethod)
        o.put("status", p.status.name)
        o.put("exclusionReason", p.exclusionReason ?: JSONObject.NULL)
        o.put("duplicateOf", p.duplicateOf ?: JSONObject.NULL)
        o.put("pageCount", p.pageCount)
        o.put("addedAt", p.addedAt)
        return o
    }

    fun fromJson(o: JSONObject): PaperRecord = PaperRecord(
        id = o.getString("id"),
        sha256 = o.optString("sha256", ""),
        filePath = o.optString("filePath", ""),
        fileName = o.optString("fileName", ""),
        sourceLabel = o.optString("sourceLabel", "Local library"),
        title = o.optString("title", ""),
        authors = stringList(o.optJSONArray("authors")),
        year = if (o.isNull("year")) null else o.optInt("year"),
        doi = if (o.isNull("doi")) null else o.optString("doi"),
        journal = if (o.isNull("journal")) null else o.optString("journal"),
        abstractText = o.optString("abstractText", ""),
        keywords = stringList(o.optJSONArray("keywords")),
        tags = stringList(o.optJSONArray("tags")),
        researchType = runCatching { ResearchType.valueOf(o.optString("researchType")) }
            .getOrDefault(ResearchType.UNKNOWN),
        objective = o.optString("objective", ""),
        methodology = o.optString("methodology", ""),
        population = o.optString("population", ""),
        keyFindings = o.optString("keyFindings", ""),
        gaps = o.optString("gaps", ""),
        hasEmpiricalMethod = o.optBoolean("hasEmpiricalMethod", false),
        status = runCatching { SlrStatus.valueOf(o.optString("status")) }
            .getOrDefault(SlrStatus.UNSCREENED),
        exclusionReason = if (o.isNull("exclusionReason")) null else o.optString("exclusionReason"),
        duplicateOf = if (o.isNull("duplicateOf")) null else o.optString("duplicateOf"),
        pageCount = o.optInt("pageCount", 0),
        addedAt = o.optLong("addedAt", System.currentTimeMillis())
    )

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
    }
}
