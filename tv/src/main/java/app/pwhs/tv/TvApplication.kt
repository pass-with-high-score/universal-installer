package app.pwhs.tv

import android.app.Application
import app.pwhs.core.network.VirusDetecHttpHelper
import app.pwhs.core.network.sync.CloudSyncSessionRefresher
import app.pwhs.tv.di.flavorModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import timber.log.Timber

class TvApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        VirusDetecHttpHelper.defaultAppFlavor = "tv_${BuildConfig.FLAVOR}"
        Timber.plant(if (BuildConfig.DEBUG) Timber.DebugTree() else Timber.DebugTree())
        startKoin {
            androidLogger()
            androidContext(this@TvApplication)
            modules(flavorModule)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            CloudSyncSessionRefresher.refreshIfSignedIn(this@TvApplication)
        }
    }
}
