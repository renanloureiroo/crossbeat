package dev.crossbeat.wear

import android.content.Context
import dev.crossbeat.wear.channel.CrossbeatChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

/**
 * Process-wide singletons. Spec 002 owns [channel]; health (specs 003/004) only consumes it.
 */
object AppGraph {
    lateinit var appContext: Context
        private set

    /** Lives as long as the process. */
    val scope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default + dev.crossbeat.wear.diag.ErrorLog.coroutineHandler)

    /** The Crossbeat GATT service session with the iPhone app. Set during [init]. */
    lateinit var channel: CrossbeatChannel
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        channel = dev.crossbeat.wear.channel.ChannelFactory.create(appContext, scope)
    }
}
