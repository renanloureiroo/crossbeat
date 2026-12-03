package dev.crossbeat.probe

import android.app.Application
import dev.crossbeat.probe.log.EventLog
import dev.crossbeat.probe.log.Session

/** Opens the event log before any component (service, listener, activity) runs. */
class ProbeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.load(this)
        EventLog.init(this)
    }
}
