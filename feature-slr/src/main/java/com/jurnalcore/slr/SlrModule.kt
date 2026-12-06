package com.jurnalcore.slr

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.io.File

val slrModule = module {
    single<PdfTextExtractor> { PdfBoxTextExtractor(androidContext()) }
    single { DeduplicationEngine(get()) }
    single {
        PaperIngestPipeline(
            repository = get(),
            extractor = get(),
            dedup = get(),
            ai = get(),
            papersDir = File(androidContext().filesDir, "papers").apply { mkdirs() }
        )
    }
    single { BatchPaperProcessor(get()) }
    single { LiteratureMatrixGenerator(get()) }
    single { PrismaEngine(get(), get()) }
}
