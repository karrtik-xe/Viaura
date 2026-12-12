package com.example

import android.app.Application
import com.example.util.CrashReporter

/**
 * Installs Viaura's crash handler at process startup before any Activity, Service, or native player initializes.
 */
class ViauraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
    }
}
