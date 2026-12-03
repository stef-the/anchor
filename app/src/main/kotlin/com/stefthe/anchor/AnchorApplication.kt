package com.stefthe.anchor

import android.app.Application
import com.stefthe.anchor.app.AppServices

/** Builds the services and resumes any persisted session at every process start, so blocking survives process death. */
class AnchorApplication : Application() {
    val services: AppServices by lazy { AppServices(this) }

    override fun onCreate() {
        super.onCreate()
        services.runtime.restore()
    }
}
