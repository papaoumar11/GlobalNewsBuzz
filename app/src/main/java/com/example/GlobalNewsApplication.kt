package com.example

import android.app.Application
import com.example.logging.AppLogger
import timber.log.Timber

class GlobalNewsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLogger.init(isDebug = BuildConfig.DEBUG)
        Timber.tag(AppLogger.TAG_APP).i("GlobalNewsBuzz initialized (debug=%s)", BuildConfig.DEBUG)
    }
}
