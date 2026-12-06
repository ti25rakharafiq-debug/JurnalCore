package com.jurnalcore.app

import android.app.Application
import com.jurnalcore.ai.aiModule
import com.jurnalcore.app.di.appModule
import com.jurnalcore.domain.domainModule
import com.jurnalcore.export.exportModule
import com.jurnalcore.slr.slrModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class JurnalCoreApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@JurnalCoreApp)
            modules(domainModule, aiModule, slrModule, exportModule, appModule)
        }
    }
}
