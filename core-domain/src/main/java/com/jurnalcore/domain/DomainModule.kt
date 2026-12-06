package com.jurnalcore.domain

import com.jurnalcore.domain.db.JurnalDatabase
import com.jurnalcore.domain.db.PaperRepositoryImpl
import com.jurnalcore.domain.db.PrismaRepositoryImpl
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.domain.repository.PrismaRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val domainModule = module {
    single { JurnalDatabase.build(androidContext()) }
    single { get<JurnalDatabase>().paperDao() }
    single { get<JurnalDatabase>().duplicateDao() }
    single<PaperRepository> { PaperRepositoryImpl(get(), get()) }
    single<PrismaRepository> { PrismaRepositoryImpl(get(), get()) }
}
