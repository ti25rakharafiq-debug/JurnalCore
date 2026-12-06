package com.jurnalcore.slr.prisma

import android.content.Context
import com.jurnalcore.slr.data.LibraryRepository
import com.jurnalcore.slr.library.LibraryDeduplicator
import com.jurnalcore.slr.model.ExclusionReasons
import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.SlrStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * PRISMA 2020 state machine. Counts are always derived from record statuses in the
 * library, so the flow diagram can never drift from the underlying decisions.
 */
class PrismaSlrEngine(
    context: Context,
    private val repository: LibraryRepository,
    private val deduplicator: LibraryDeduplicator,
    scope: CoroutineScope
) {

    private data class UndoEntry(val paperId: String, val status: SlrStatus, val reason: String?)

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _stage = MutableStateFlow(loadStage())
    private val _config = MutableStateFlow(PrismaConfig.fromJson(prefs.getString(KEY_CONFIG, null)))
    private val _cursor = MutableStateFlow(0)
    private val undoStack = ArrayDeque<UndoEntry>()
    private val decisionMutex = Mutex()

    val stage: StateFlow<PrismaStage> = _stage.asStateFlow()
    val config: StateFlow<PrismaConfig> = _config.asStateFlow()

    /** Zero-based cursor into [stageQueue] used by "this paper" voice commands. */
    val cursor: StateFlow<Int> = _cursor.asStateFlow()

    val snapshot: StateFlow<PrismaSnapshot> = combine(
        repository.papers,
        repository.purgedDuplicates,
        _stage,
        _config
    ) { papers, purged, stage, config ->
        buildSnapshot(papers, purged, stage, config)
    }.stateIn(
        scope,
        SharingStarted.Eagerly,
        buildSnapshot(repository.papers.value, repository.purgedDuplicates.value, _stage.value, _config.value)
    )

    fun currentCounts(): PrismaCounts = snapshot.value.counts

    fun updateConfig(transform: (PrismaConfig) -> PrismaConfig) {
        val updated = transform(_config.value)
        _config.value = updated
        prefs.edit().putString(KEY_CONFIG, updated.toJson()).apply()
    }

    /** Records visible in the current stage, in a stable order; voice numbers are 1-based indexes into this list. */
    fun stageQueue(stage: PrismaStage = _stage.value): List<PaperRecord> {
        val all = repository.snapshot().sortedWith(compareBy<PaperRecord>({ it.addedAt }, { it.id }))
        return when (stage) {
            PrismaStage.IDENTIFICATION -> all.filter { it.status != SlrStatus.DUPLICATE }
            PrismaStage.SCREENING -> all.filter { it.status in SCREENABLE }
            PrismaStage.ELIGIBILITY -> all.filter { it.status in FULLTEXT_SET }
            PrismaStage.INCLUDED -> all.filter { it.status == SlrStatus.INCLUDED }
        }
    }

    // ---------------------------------------------------------------- stage transitions

    suspend fun finalizeIdentification(autoMergeDuplicates: Boolean = true): TransitionResult =
        decisionMutex.withLock {
            if (_stage.value != PrismaStage.IDENTIFICATION) {
                return@withLock TransitionResult(false, _stage.value, "Identification is already finalized.")
            }
            if (repository.snapshot().isEmpty()) {
                return@withLock TransitionResult(false, _stage.value, "No records identified yet.")
            }
            var merged = 0
            if (autoMergeDuplicates) {
                val groups = deduplicator.scanLibrary(repository.snapshot())
                merged = repository.applyMerges(deduplicator.mergeAll(groups))
            }
            setStage(PrismaStage.SCREENING)
            TransitionResult(true, PrismaStage.SCREENING, "Identification finalized; $merged duplicate record(s) merged.")
        }

    suspend fun finalizeScreening(): TransitionResult = decisionMutex.withLock {
        if (_stage.value != PrismaStage.SCREENING) {
            return@withLock TransitionResult(false, _stage.value, "Not in the Screening stage.")
        }
        val pending = repository.snapshot().count { it.status == SlrStatus.UNSCREENED }
        if (pending > 0) {
            return@withLock TransitionResult(false, _stage.value, "$pending record(s) still await a screening decision.")
        }
        setStage(PrismaStage.ELIGIBILITY)
        TransitionResult(true, PrismaStage.ELIGIBILITY, "Screening finalized.")
    }

    suspend fun finalizeEligibility(): TransitionResult = decisionMutex.withLock {
        if (_stage.value != PrismaStage.ELIGIBILITY) {
            return@withLock TransitionResult(false, _stage.value, "Not in the Eligibility stage.")
        }
        val pending = repository.snapshot().count { it.status == SlrStatus.SCREENING_PASSED }
        if (pending > 0) {
            return@withLock TransitionResult(false, _stage.value, "$pending full-text article(s) still await an eligibility decision.")
        }
        setStage(PrismaStage.INCLUDED)
        TransitionResult(true, PrismaStage.INCLUDED, "Eligibility finalized; included studies are locked in.")
    }

    suspend fun reopen(target: PrismaStage): TransitionResult = decisionMutex.withLock {
        if (target.ordinal >= _stage.value.ordinal) {
            return@withLock TransitionResult(false, _stage.value, "Only an earlier stage can be reopened.")
        }
        setStage(target)
        TransitionResult(true, target, "${target.label} reopened.")
    }

    // ---------------------------------------------------------------- automated screening

    suspend fun runAutoScreening(
        autoAdvancePassing: Boolean = true,
        rules: List<ScreeningRule> = DefaultScreeningRules.all()
    ): AutoScreeningReport = decisionMutex.withLock {
        if (_stage.value != PrismaStage.SCREENING) {
            return@withLock AutoScreeningReport(emptyMap(), 0, 0, "Automated screening runs only in the Screening stage.")
        }
        val cfg = _config.value
        val excluded = HashMap<String, Int>()
        var advanced = 0
        var undetermined = 0

        repository.mutate { list ->
            list.map { paper ->
                if (paper.status != SlrStatus.UNSCREENED) return@map paper
                var note: String? = null
                for (rule in rules) {
                    when (val verdict = rule.evaluate(paper, cfg)) {
                        is RuleVerdict.Exclude -> {
                            excluded[verdict.reason] = (excluded[verdict.reason] ?: 0) + 1
                            return@map paper.copy(
                                status = SlrStatus.EXCLUDED_SCREENING,
                                exclusionReason = verdict.reason
                            )
                        }
                        is RuleVerdict.Undetermined -> if (note == null) note = verdict.note
                        is RuleVerdict.Pass -> Unit
                    }
                }
                if (note != null) {
                    undetermined++
                    paper
                } else if (autoAdvancePassing) {
                    advanced++
                    paper.copy(status = SlrStatus.SCREENING_PASSED, exclusionReason = null)
                } else {
                    paper
                }
            }
        }

        val totalExcluded = excluded.values.sum()
        AutoScreeningReport(
            excludedByReason = excluded,
            advanced = advanced,
            undetermined = undetermined,
            message = "Auto-screening: $totalExcluded excluded, $advanced advanced, $undetermined need manual review."
        )
    }

    // ---------------------------------------------------------------- manual decisions

    suspend fun decideScreening(paperId: String, include: Boolean, reason: String? = null): Boolean =
        decisionMutex.withLock {
            if (_stage.value != PrismaStage.SCREENING) return@withLock false
            applyDecision(paperId, SCREENABLE) { p ->
                if (include) {
                    p.copy(status = SlrStatus.SCREENING_PASSED, exclusionReason = null)
                } else {
                    p.copy(status = SlrStatus.EXCLUDED_SCREENING, exclusionReason = reason ?: ExclusionReasons.OTHER)
                }
            }
        }

    suspend fun decideFullText(paperId: String, include: Boolean, reason: String? = null): Boolean =
        decisionMutex.withLock {
            if (_stage.value != PrismaStage.ELIGIBILITY) return@withLock false
            applyDecision(paperId, FULLTEXT_SET) { p ->
                if (include) {
                    p.copy(status = SlrStatus.INCLUDED, exclusionReason = null)
                } else {
                    p.copy(status = SlrStatus.FULLTEXT_EXCLUDED, exclusionReason = reason ?: ExclusionReasons.OTHER)
                }
            }
        }

    suspend fun decideFullTextBulk(paperIds: Set<String>, include: Boolean, reason: String? = null): Int {
        var applied = 0
        for (id in paperIds) {
            if (decideFullText(id, include, reason)) applied++
        }
        return applied
    }

    suspend fun markRemovedOther(paperId: String, reason: String): Boolean = decisionMutex.withLock {
        if (_stage.value == PrismaStage.INCLUDED) return@withLock false
        applyDecision(paperId, SlrStatus.values().toSet() - SlrStatus.DUPLICATE) { p ->
            p.copy(status = SlrStatus.REMOVED_OTHER, exclusionReason = reason)
        }
    }

    suspend fun undoLastDecision(): Boolean = decisionMutex.withLock {
        val entry = undoStack.removeLastOrNull() ?: return@withLock false
        repository.update(entry.paperId) { it.copy(status = entry.status, exclusionReason = entry.reason) } != null
    }

    // ---------------------------------------------------------------- voice-driven screening

    suspend fun applyVoiceTranscript(transcript: String): VoiceScreeningResult {
        val command = PrismaVoiceInterpreter.parse(transcript)
            ?: return VoiceScreeningResult(false, "Command not recognised: \"$transcript\"")
        val stage = _stage.value
        if (stage != PrismaStage.SCREENING && stage != PrismaStage.ELIGIBILITY) {
            return VoiceScreeningResult(false, "Voice decisions are available only during Screening or Eligibility.")
        }
        val queue = stageQueue(stage)
        if (queue.isEmpty()) return VoiceScreeningResult(false, "There are no records to review in this stage.")

        return when (command) {
            is VoiceCommand.Next -> {
                _cursor.value = (_cursor.value + 1).coerceAtMost(queue.size - 1)
                describeCursor(queue)
            }
            is VoiceCommand.Previous -> {
                _cursor.value = (_cursor.value - 1).coerceAtLeast(0)
                describeCursor(queue)
            }
            is VoiceCommand.Undo -> {
                if (undoLastDecision()) {
                    VoiceScreeningResult(true, "Last decision undone.")
                } else {
                    VoiceScreeningResult(false, "Nothing to undo.")
                }
            }
            is VoiceCommand.Include -> voiceDecision(stage, queue, command.ref, true, null)
            is VoiceCommand.Exclude -> voiceDecision(stage, queue, command.ref, false, command.reason)
        }
    }

    /** Feeds a transcript stream (for example from `core-ai` speech recognition) into screening. */
    fun attachVoiceSource(
        transcripts: Flow<String>,
        scope: CoroutineScope,
        onResult: (VoiceScreeningResult) -> Unit = {}
    ): Job = scope.launch {
        transcripts.collect { onResult(applyVoiceTranscript(it)) }
    }

    private suspend fun voiceDecision(
        stage: PrismaStage,
        queue: List<PaperRecord>,
        ref: PaperRef,
        include: Boolean,
        reason: String?
    ): VoiceScreeningResult {
        val index = when (ref) {
            is PaperRef.Number -> ref.n - 1
            is PaperRef.Current -> _cursor.value.coerceIn(0, queue.size - 1)
        }
        val paper = queue.getOrNull(index)
            ?: return VoiceScreeningResult(false, "No record numbered ${index + 1} in this stage (1-${queue.size}).")

        val ok = if (stage == PrismaStage.SCREENING) {
            decideScreening(paper.id, include, reason)
        } else {
            decideFullText(paper.id, include, reason)
        }
        if (!ok) return VoiceScreeningResult(false, "Could not update record ${index + 1}.", paper.id)

        _cursor.value = (index + 1).coerceAtMost(queue.size - 1)
        val verdict = if (include) "included" else "excluded (${reason ?: ExclusionReasons.OTHER})"
        return VoiceScreeningResult(true, "Record ${index + 1} $verdict: ${paper.title.take(70)}", paper.id)
    }

    private fun describeCursor(queue: List<PaperRecord>): VoiceScreeningResult {
        val index = _cursor.value.coerceIn(0, queue.size - 1)
        val paper = queue[index]
        return VoiceScreeningResult(true, "Record ${index + 1} of ${queue.size}: ${paper.title.take(70)}", paper.id)
    }

    // ---------------------------------------------------------------- internals

    private suspend fun applyDecision(
        paperId: String,
        allowedFrom: Set<SlrStatus>,
        transform: (PaperRecord) -> PaperRecord
    ): Boolean {
        val before = repository.snapshot().firstOrNull { it.id == paperId } ?: return false
        if (before.status !in allowedFrom) return false
        val after = repository.update(paperId, transform) ?: return false
        if (after.status != before.status || after.exclusionReason != before.exclusionReason) {
            undoStack.addLast(UndoEntry(paperId, before.status, before.exclusionReason))
            while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        }
        return true
    }

    private fun setStage(target: PrismaStage) {
        _stage.value = target
        _cursor.value = 0
        undoStack.clear()
        prefs.edit().putString(KEY_STAGE, target.name).apply()
    }

    private fun loadStage(): PrismaStage =
        runCatching { PrismaStage.valueOf(prefs.getString(KEY_STAGE, null) ?: "") }
            .getOrDefault(PrismaStage.IDENTIFICATION)

    private fun buildSnapshot(
        papers: List<PaperRecord>,
        purged: Int,
        stage: PrismaStage,
        config: PrismaConfig
    ): PrismaSnapshot {
        val counts = computeCounts(papers, purged)
        val blockers = ArrayList<String>()
        when (stage) {
            PrismaStage.IDENTIFICATION ->
                if (counts.identified == 0) blockers.add("No records identified yet.")
            PrismaStage.SCREENING ->
                if (counts.pendingScreening > 0) blockers.add("${counts.pendingScreening} record(s) still await a screening decision.")
            PrismaStage.ELIGIBILITY ->
                if (counts.pendingEligibility > 0) blockers.add("${counts.pendingEligibility} full-text article(s) still await an eligibility decision.")
            PrismaStage.INCLUDED -> Unit
        }
        return PrismaSnapshot(
            stage = stage,
            counts = counts,
            config = config,
            canAdvance = stage != PrismaStage.INCLUDED && blockers.isEmpty(),
            blockers = blockers
        )
    }

    companion object {
        private const val PREFS_NAME = "slr_prisma_state"
        private const val KEY_STAGE = "stage"
        private const val KEY_CONFIG = "config"
        private const val MAX_UNDO = 100
        private const val MERGED_DUPLICATES_LABEL = "Merged duplicate records"

        private val SCREENABLE = setOf(
            SlrStatus.UNSCREENED,
            SlrStatus.SCREENING_PASSED,
            SlrStatus.EXCLUDED_SCREENING
        )

        private val FULLTEXT_SET = setOf(
            SlrStatus.SCREENING_PASSED,
            SlrStatus.FULLTEXT_EXCLUDED,
            SlrStatus.INCLUDED
        )

        /**
         * Invariants: identified = duplicatesRemoved + removedOtherReasons + pendingScreening + screened,
         * screened = excludedScreening + fullTextAssessed,
         * fullTextAssessed = pendingEligibility + fullTextExcluded + included.
         */
        fun computeCounts(papers: List<PaperRecord>, purgedDuplicates: Int): PrismaCounts {
            val duplicates = papers.count { it.status == SlrStatus.DUPLICATE } + purgedDuplicates
            val otherRemoved = papers.filter { it.status == SlrStatus.REMOVED_OTHER }
            val pendingScreening = papers.count { it.status == SlrStatus.UNSCREENED }
            val excludedScreening = papers.filter { it.status == SlrStatus.EXCLUDED_SCREENING }
            val pendingEligibility = papers.count { it.status == SlrStatus.SCREENING_PASSED }
            val fullTextExcluded = papers.filter { it.status == SlrStatus.FULLTEXT_EXCLUDED }
            val included = papers.filter { it.status == SlrStatus.INCLUDED }

            val fullTextAssessed = pendingEligibility + fullTextExcluded.size + included.size
            val screened = excludedScreening.size + fullTextAssessed

            val bySource = HashMap<String, Int>()
            for (p in papers) bySource[p.sourceLabel] = (bySource[p.sourceLabel] ?: 0) + 1
            if (purgedDuplicates > 0) bySource[MERGED_DUPLICATES_LABEL] = purgedDuplicates

            return PrismaCounts(
                identified = papers.size + purgedDuplicates,
                identifiedBySource = bySource,
                duplicatesRemoved = duplicates,
                removedOtherReasons = otherRemoved.size,
                removedOtherBreakdown = otherRemoved.groupingBy { it.exclusionReason ?: ExclusionReasons.OTHER }.eachCount(),
                screened = screened,
                pendingScreening = pendingScreening,
                excludedScreening = excludedScreening.size,
                screeningExclusionReasons = excludedScreening.groupingBy { it.exclusionReason ?: ExclusionReasons.OTHER }.eachCount(),
                fullTextAssessed = fullTextAssessed,
                pendingEligibility = pendingEligibility,
                fullTextExcluded = fullTextExcluded.size,
                fullTextExclusionReasons = fullTextExcluded.groupingBy { it.exclusionReason ?: ExclusionReasons.OTHER }.eachCount(),
                included = included.size,
                includedByResearchType = included.groupingBy { it.researchType }.eachCount()
            )
        }
    }
}
