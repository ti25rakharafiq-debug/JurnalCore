package com.jurnalcore.export

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val exportModule = module {
    single { ExportService(androidContext()) }
    single { ReviewDocumentBuilder() }
}
