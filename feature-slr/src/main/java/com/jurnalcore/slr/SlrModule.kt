package com.jurnalcore.slr

import android.content.Context
import com.jurnalcore.slr.data.LibraryRepository
import com.jurnalcore.slr.library.LibraryDeduplicator
import com.jurnalcore.slr.matrix.GeminiSynthesisProvider
import com.jurnalcore.slr.matrix.GeminiTextClient
import com.jurnalcore.slr.matrix.LiteratureMatrixEngine
import com.jurnalcore.slr.matrix.OfflineSynthesizer
import com.jurnalcore.slr.matrix.SynthesisLanguage
import com.jurnalcore.slr.prisma.PrismaSlrEngine
import com.jurnalcore.slr.spi.PaperIndexer
import com.jurnalcore.slr.spi.PaperParser
import com.jurnalcore.slr.spi.SlrServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Single entry point that wires the feature-slr singletons together. */
object SlrModule {

    private val lock = Any()

    @Volatile
    private var ready = false

    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var repository: LibraryRepository
        private set

    lateinit var deduplicator: LibraryDeduplicator
        private set

    lateinit var matrixEngine: LiteratureMatrixEngine
        private set

    lateinit var prismaEngine: PrismaSlrEngine
        private set

    fun init(
        context: Context,
        paperParser: PaperParser? = null,
        geminiClient: GeminiTextClient? = null,
        paperIndexer: PaperIndexer? = null,
        synthesisLanguage: SynthesisLanguage = SynthesisLanguage.ID
    ) {
        synchronized(lock) {
            if (paperParser != null) SlrServices.paperParser = paperParser
            if (geminiClient != null) {
                SlrServices.synthesisProvider = GeminiSynthesisProvider(geminiClient, synthesisLanguage)
            }
            if (paperIndexer != null) SlrServices.paperIndexer = paperIndexer
            if (ready) return

            val app = context.applicationContext
            repository = LibraryRepository.get(app)
            deduplicator = LibraryDeduplicator()
            matrixEngine = LiteratureMatrixEngine(OfflineSynthesizer(synthesisLanguage))
            prismaEngine = PrismaSlrEngine(app, repository, deduplicator, scope)
            ready = true
        }
    }
}
