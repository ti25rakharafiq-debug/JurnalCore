package com.jurnalcore.app.di

import com.jurnalcore.app.ui.detail.PaperDetailViewModel
import com.jurnalcore.app.ui.export.ExportViewModel
import com.jurnalcore.app.ui.library.LibraryViewModel
import com.jurnalcore.app.ui.settings.SettingsViewModel
import com.jurnalcore.app.ui.settings.VoiceViewModel
import com.jurnalcore.app.ui.slr.SlrViewModel
import org.koin.android.ext.koin.androidApplication
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    viewModel { LibraryViewModel(androidApplication(), get()) }
    viewModel { (id: Long) -> PaperDetailViewModel(id, get(), get()) }
    viewModel { SlrViewModel(get(), get(), get()) }
    viewModel { ExportViewModel(androidApplication(), get(), get(), get(), get(), get()) }
    viewModel { SettingsViewModel(get(), get()) }
    viewModel { VoiceViewModel(get()) }
}
