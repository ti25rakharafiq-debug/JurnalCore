package com.jurnalcore.ai

import com.jurnalcore.domain.ai.AiOrchestrator
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val aiModule = module {
    single { AiSettingsStore(androidContext()) }
    single { NetworkMonitor(androidContext()) }
    single { GeminiClient() }
    single { OfflineGlossary(androidContext()) }
    single { OfflineEngine(get()) }
    single<AiOrchestrator> { HybridAiOrchestrator(get(), get(), get(), get()) }
    factory { VoiceCommandController(androidContext()) }
}
