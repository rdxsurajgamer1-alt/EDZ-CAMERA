package com.rdx.camerapro

import android.app.Application
import com.rdx.camerapro.utils.RdxCrashHandler

class RdxCameraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RdxCrashHandler.install(this)
    }
}
