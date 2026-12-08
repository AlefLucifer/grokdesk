package com.marvarid.advisors

import android.app.Application
import com.marvarid.advisors.data.AppRepository
import com.marvarid.advisors.data.AuthService
import com.marvarid.advisors.notify.Notifications
import com.marvarid.advisors.work.MonitorWorker
import java.io.File

class MarvaridApp : Application() {

    lateinit var repository: AppRepository
        private set
    lateinit var auth: AuthService
        private set

    override fun onCreate() {
        super.onCreate()
        repository = AppRepository(File(filesDir, "marvarid_state.json"))
        auth = AuthService(repository)
        Notifications.ensureChannel(this)
        MonitorWorker.schedule(this)
    }
}
