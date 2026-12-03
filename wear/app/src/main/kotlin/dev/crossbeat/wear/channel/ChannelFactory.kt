package dev.crossbeat.wear.channel

import android.content.Context
import dev.crossbeat.wear.link.LinkModule
import kotlinx.coroutines.CoroutineScope

/**
 * Builds the link layer (spec 002) and returns its [CrossbeatChannel]. Called once from
 * `AppGraph.init`; the channel is [ChannelState.Unavailable] until a session with the iPhone app
 * exists, and attaches to every new GATT session by itself.
 */
object ChannelFactory {
    fun create(context: Context, scope: CoroutineScope): CrossbeatChannel {
        LinkModule.init(context, scope)
        return LinkModule.channel
    }
}
