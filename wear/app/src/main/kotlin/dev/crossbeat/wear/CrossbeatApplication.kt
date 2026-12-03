package dev.crossbeat.wear

import android.app.Application
import dev.crossbeat.wear.diag.ErrorLog
import dev.crossbeat.wear.extras.ExtrasModule
import dev.crossbeat.wear.health.HealthModule

class CrossbeatApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ErrorLog.install(this)
        // Each start is isolated: a failure in one feature must not keep the others (or the UI) from starting.
        guarded("app graph") { AppGraph.init(this) }
        guarded("health") { HealthModule.start(this) }
        guarded("extras") { ExtrasModule.start(this) }
    }

    private inline fun guarded(where: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            ErrorLog.record("startup: $where", e)
        }
    }
}
