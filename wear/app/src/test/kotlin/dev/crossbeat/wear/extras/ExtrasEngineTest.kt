package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.AppCatalog
import dev.crossbeat.protocol.v1.AppInfo
import dev.crossbeat.protocol.v1.CameraPreview
import dev.crossbeat.protocol.v1.CameraState
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Contact
import dev.crossbeat.protocol.v1.ContactsList
import dev.crossbeat.protocol.v1.DeviceStatus
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.FindDevice
import dev.crossbeat.protocol.v1.NotificationFilter
import dev.crossbeat.protocol.v1.PhoneNumber
import dev.crossbeat.wear.channel.ChannelState
import dev.crossbeat.wear.channel.CrossbeatChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExtrasEngineTest {
    private class FakeChannel : CrossbeatChannel {
        override val state = MutableStateFlow<ChannelState>(ChannelState.Unavailable)
        override val incoming = MutableSharedFlow<Envelope>(extraBufferCapacity = 16)
        val sent = mutableListOf<Envelope>()

        override suspend fun send(envelope: Envelope): Boolean {
            if (state.value !is ChannelState.Ready) return false
            sent += envelope
            return true
        }
    }

    private class FakeHost : ExtrasHost {
        var battery: DeviceStatus? = DeviceStatus(battery_percent = 50, charging = false)
        val catalog = AppCatalog(apps = listOf(AppInfo("com.whatsapp", "WhatsApp")))
        val rings = mutableListOf<Boolean>()
        val cameraStates = mutableListOf<CameraState>()
        val previews = mutableListOf<CameraPreview>()
        val contactLists = mutableListOf<List<Contact>>()
        val filters = mutableListOf<NotificationFilter>()
        val peer = mutableListOf<DeviceStatus>()
        var sessionsEnded = 0

        override fun watchBattery() = battery
        override suspend fun catalog() = catalog
        override fun onFindDevice(ring: Boolean) { rings += ring }
        override fun onCameraState(state: CameraState) { cameraStates += state }
        override fun onCameraPreview(preview: CameraPreview) { previews += preview }
        override suspend fun onContacts(contacts: List<Contact>) { contactLists += contacts }
        override suspend fun onNotificationFilter(filter: NotificationFilter) { filters += filter }
        override suspend fun onPeerStatus(status: DeviceStatus) { peer += status }
        override fun onSessionEnded() { sessionsEnded++ }
    }

    private val allCapabilities = setOf(
        Capability.CAPABILITY_FIND_DEVICE,
        Capability.CAPABILITY_CAMERA,
        Capability.CAPABILITY_CONTACTS,
        Capability.CAPABILITY_NOTIFICATION_FILTER,
    )

    private fun ready(capabilities: Set<Capability> = allCapabilities) =
        ChannelState.Ready(peerName = "iPhone", peerAppVersion = "1.0", capabilities = capabilities)

    private fun TestScope.started(): Triple<FakeChannel, FakeHost, ExtrasEngine> {
        val channel = FakeChannel()
        val host = FakeHost()
        val engine = ExtrasEngine(channel, backgroundScope, host)
        engine.start()
        runCurrent()
        return Triple(channel, host, engine)
    }

    @Test
    fun `session start sends DeviceStatus then AppCatalog`() = runTest {
        val (channel, host, _) = started()
        channel.state.value = ready()
        runCurrent()
        assertEquals(
            listOf(Envelope(device_status = host.battery), Envelope(app_catalog = host.catalog)),
            channel.sent,
        )
    }

    @Test
    fun `no AppCatalog without the filter capability`() = runTest {
        val (channel, host, engine) = started()
        channel.state.value = ready(setOf(Capability.CAPABILITY_FIND_DEVICE))
        runCurrent()
        assertEquals(listOf(Envelope(device_status = host.battery)), channel.sent)
        assertEquals(false, engine.publishCatalog())
    }

    @Test
    fun `battery changes are reported only when meaningful`() = runTest {
        val (channel, _, engine) = started()
        channel.state.value = ready(emptySet())
        runCurrent()
        channel.sent.clear()

        engine.onWatchBattery(DeviceStatus(battery_percent = 48, charging = false))
        runCurrent()
        assertTrue(channel.sent.isEmpty())

        engine.onWatchBattery(DeviceStatus(battery_percent = 45, charging = false))
        runCurrent()
        engine.onWatchBattery(DeviceStatus(battery_percent = 45, charging = true))
        runCurrent()
        assertEquals(
            listOf(
                DeviceStatus(battery_percent = 45, charging = false),
                DeviceStatus(battery_percent = 45, charging = true),
            ),
            channel.sent.map { it.device_status },
        )
    }

    @Test
    fun `battery is not sent without a session, and is sent again on the next one`() = runTest {
        val (channel, host, engine) = started()
        engine.onWatchBattery(DeviceStatus(battery_percent = 10, charging = false))
        runCurrent()
        assertTrue(channel.sent.isEmpty())

        channel.state.value = ready(emptySet())
        runCurrent()
        channel.state.value = ChannelState.Unavailable
        runCurrent()
        assertEquals(1, host.sessionsEnded)
        channel.state.value = ready(emptySet())
        runCurrent()
        assertEquals(2, channel.sent.count { it.device_status != null })
    }

    @Test
    fun `incoming messages are dispatched`() = runTest {
        val (channel, host, _) = started()
        channel.state.value = ready()
        runCurrent()
        channel.sent.clear()

        channel.incoming.emit(Envelope(find_device = FindDevice(ring = true)))
        channel.incoming.emit(Envelope(camera_state = CameraState(ready = true)))
        channel.incoming.emit(Envelope(camera_preview = CameraPreview(sequence = 7)))
        channel.incoming.emit(Envelope(notification_filter = NotificationFilter(muted_app_ids = listOf("a"))))
        channel.incoming.emit(Envelope(device_status = DeviceStatus(battery_percent = 87, charging = true)))
        channel.incoming.emit(Envelope(find_device = FindDevice(ring = false)))
        runCurrent()

        assertEquals(listOf(true, false), host.rings)
        assertEquals(listOf(CameraState(ready = true)), host.cameraStates)
        assertEquals(listOf(CameraPreview(sequence = 7)), host.previews)
        assertEquals(listOf(NotificationFilter(muted_app_ids = listOf("a"))), host.filters)
        assertEquals(listOf(DeviceStatus(battery_percent = 87, charging = true)), host.peer)
        // The watch answers a NotificationFilter with the catalog it applied.
        assertEquals(1, channel.sent.count { it.app_catalog != null })
    }

    @Test
    fun `contacts pages are joined and an incomplete reply is dropped on disconnect`() = runTest {
        val (channel, host, _) = started()
        fun page(id: String, last: Boolean) = Envelope(
            contacts_list = ContactsList(
                contacts = listOf(Contact(id = id, display_name = id, phones = listOf(PhoneNumber(number = "1")))),
                last = last,
            ),
        )
        channel.state.value = ready()
        runCurrent()
        channel.incoming.emit(page("lost", last = false))
        runCurrent()
        channel.state.value = ChannelState.Unavailable
        runCurrent()
        channel.state.value = ready()
        runCurrent()

        channel.incoming.emit(page("a", last = false))
        channel.incoming.emit(page("b", last = true))
        runCurrent()
        assertEquals(listOf(listOf("a", "b")), host.contactLists.map { list -> list.map { it.id } })
    }

    @Test
    fun `a failing host does not stop the dispatcher`() = runTest {
        val channel = FakeChannel()
        val host = object : ExtrasHost by FakeHost() {
            val rings = mutableListOf<Boolean>()
            override fun onCameraState(state: CameraState) = error("boom")
            override fun onFindDevice(ring: Boolean) { rings += ring }
        }
        ExtrasEngine(channel, backgroundScope, host).start()
        runCurrent()
        channel.incoming.emit(Envelope(camera_state = CameraState()))
        channel.incoming.emit(Envelope(find_device = FindDevice(ring = true)))
        runCurrent()
        assertEquals(listOf(true), host.rings)
    }
}
