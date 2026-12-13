package com.pixelpatcher.app

import android.app.Application
import com.pixelpatcher.core.privilege.shizuku.PrivilegeProcessBootstrap
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PixelPatcherApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PrivilegeProcessBootstrap.initialize(packageName)
    }
}
