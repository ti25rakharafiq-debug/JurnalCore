package com.jurnalcore.slr.data

import android.content.Context
import com.jurnalcore.slr.library.DuplicateMatch
import com.jurnalcore.slr.library.LibraryDeduplicator
import com.jurnalcore.slr.library.MergeOutcome
import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.SlrStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class LibraryRepository private constructor(
    private val storeFile: File,
    val pdfDir: File
) {

    sealed class InsertOutcome {
        abstract val record: PaperRecord

        data class Inserted(override val record: PaperRecord) : InsertOutcome()

        data class FlaggedDuplicate(
            override val record: PaperRecord,
            val match: DuplicateMatch
        ) : InsertOutcome()
    }

    private val mutex = Mutex()
    private val _papers = MutableStateFlow<List<PaperRecord>>(emptyList())
    private val _purged = MutableStateFlow(0)

    val papers: StateFlow<List<PaperRecord>> = _papers.asStateFlow()

    /** Number of duplicate records that were merged or removed (kept for PRISMA counts). */
    val purgedDuplicates: StateFlow<Int> = _purged.asStateFlow()

    init {
        load()
    }

    fun snapshot(): List<PaperRecord> = _papers.value

    fun findBySha(sha256: String): PaperRecord? {
        val all = _papers.value
        return all.firstOrNull { it.sha256 == sha256 && it.status != SlrStatus.DUPLICATE }
            ?: all.firstOrNull { it.sha256 == sha256 }
    }

    fun isPathReferenced(path: String): Boolean = _papers.value.any { it.filePath == path }

    suspend fun insertWithDedup(
        candidate: PaperRecord,
        deduplicator: LibraryDeduplicator
    ): InsertOutcome = mutex.withLock {
        val pool = _papers.value.filter { it.status != SlrStatus.DUPLICATE }
        val match = deduplicator.findMatch(candidate, pool)
        val stored = if (match != null) {
            candidate.copy(status = SlrStatus.DUPLICATE, duplicateOf = match.keepId)
        } else {
            candidate
        }
        _papers.value = _papers.value + stored
        persistLocked()
        if (match != null) InsertOutcome.FlaggedDuplicate(stored, match) else InsertOutcome.Inserted(stored)
    }

    suspend fun insertRaw(record: PaperRecord) = mutex.withLock {
        _papers.value = _papers.value + record
        persistLocked()
    }

    suspend fun mutate(block: (List<PaperRecord>) -> List<PaperRecord>) = mutex.withLock {
        _papers.value = block(_papers.value)
        persistLocked()
    }

    suspend fun update(id: String, transform: (PaperRecord) -> PaperRecord): PaperRecord? = mutex.withLock {
        var result: PaperRecord? = null
        _papers.value = _papers.value.map {
            if (it.id == id) {
                val changed = transform(it)
                result = changed
                changed
            } else {
                it
            }
        }
        if (result != null) persistLocked()
        result
    }

    suspend fun updateMany(ids: Set<String>, transform: (PaperRecord) -> PaperRecord) = mutex.withLock {
        _papers.value = _papers.value.map { if (it.id in ids) transform(it) else it }
        persistLocked()
    }

    /** Merges metadata into keepers, then removes the merged duplicates (counted for PRISMA). */
    suspend fun applyMerges(outcomes: List<MergeOutcome>): Int = mutex.withLock {
        if (outcomes.isEmpty()) return@withLock 0
        val mergedById = outcomes.associate { it.merged.id to it.merged }
        _papers.value = _papers.value.map { mergedById[it.id] ?: it }
        removeAsDuplicatesLocked(outcomes.flatMap { it.duplicateIds }.toSet())
    }

    /** Bulk removal of duplicates without merging metadata (counted for PRISMA). */
    suspend fun removeAsDuplicates(ids: Set<String>): Int = mutex.withLock {
        removeAsDuplicatesLocked(ids)
    }

    suspend fun purgeFlaggedDuplicates(): Int = mutex.withLock {
        val ids = _papers.value.filter { it.status == SlrStatus.DUPLICATE }.map { it.id }.toSet()
        removeAsDuplicatesLocked(ids)
    }

    /** Hard delete of records that are not duplicates (not counted as merged duplicates). */
    suspend fun delete(ids: Set<String>): Int = mutex.withLock {
        if (ids.isEmpty()) return@withLock 0
        val removed = _papers.value.filter { it.id in ids }
        val kept = _papers.value.filter { it.id !in ids }
        _papers.value = kept
        persistLocked()
        deleteUnreferencedFiles(removed, kept)
        removed.size
    }

    private suspend fun removeAsDuplicatesLocked(ids: Set<String>): Int {
        if (ids.isEmpty()) return 0
        val removed = _papers.value.filter { it.id in ids }
        val kept = _papers.value.filter { it.id !in ids }
        _papers.value = kept
        _purged.value = _purged.value + removed.size
        persistLocked()
        deleteUnreferencedFiles(removed, kept)
        return removed.size
    }

    private suspend fun deleteUnreferencedFiles(removed: List<PaperRecord>, kept: List<PaperRecord>) =
        withContext(Dispatchers.IO) {
            val stillUsed = kept.map { it.filePath }.toSet()
            removed.map { it.filePath }
                .distinct()
                .filter { it.isNotEmpty() && it !in stillUsed }
                .forEach { runCatching { File(it).delete() } }
        }

    private suspend fun persistLocked() = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        _papers.value.forEach { arr.put(PaperJson.toJson(it)) }
        val root = JSONObject()
        root.put("version", 1)
        root.put("purgedDuplicates", _purged.value)
        root.put("papers", arr)

        val parent = storeFile.parentFile
        parent?.mkdirs()
        val tmp = File(parent, storeFile.name + ".tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(storeFile)) {
            storeFile.delete()
            tmp.renameTo(storeFile)
        }
    }

    private fun load() {
        if (!storeFile.exists()) return
        try {
            val root = JSONObject(storeFile.readText())
            _purged.value = root.optInt("purgedDuplicates", 0)
            val arr = root.optJSONArray("papers") ?: JSONArray()
            _papers.value = (0 until arr.length()).map { PaperJson.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            storeFile.renameTo(File(storeFile.parentFile, storeFile.name + ".corrupt"))
        }
    }

    companion object {
        @Volatile
        private var instance: LibraryRepository? = null

        fun get(context: Context): LibraryRepository {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: create(context.applicationContext).also { instance = it }
            }
        }

        private fun create(context: Context): LibraryRepository {
            val pdfDir = File(context.filesDir, "slr_pdfs")
            pdfDir.mkdirs()
            return LibraryRepository(File(context.filesDir, "slr_library.json"), pdfDir)
        }
    }
}
