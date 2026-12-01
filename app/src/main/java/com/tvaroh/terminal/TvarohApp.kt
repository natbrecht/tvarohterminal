package com.tvaroh.terminal

import android.app.Application
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.work.Notifier
import com.tvaroh.terminal.work.Scheduler

class TvarohApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Repo.init(this)
        Notifier.createChannels(this)
        Scheduler.ensure(this)
    }
}
