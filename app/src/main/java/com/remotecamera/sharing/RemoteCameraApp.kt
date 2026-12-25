package com.remotecamera.sharing

import android.app.Application
import com.remotecamera.sharing.di.AppContainer

class RemoteCameraApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
