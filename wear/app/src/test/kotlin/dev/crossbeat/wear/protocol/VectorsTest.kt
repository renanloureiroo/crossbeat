package dev.crossbeat.wear.protocol

import dev.crossbeat.protocol.v1.CameraAction
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.wear.TestVectors
import dev.crossbeat.wear.hexToBytes
import dev.crossbeat.wear.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Wire-generated code must decode and re-encode every message vector byte for byte (ADR 0006). */
class VectorsTest {
    private val messages = TestVectors.json.getJSONArray("messages")

    @Test
    fun vectorsFileIsV1() {
        assertEquals("crossbeat.v1", TestVectors.json.getString("protocol"))
        assertEquals(1, TestVectors.json.getInt("framing_version"))
        assertTrue(messages.length() > 0)
    }

    @Test
    fun everyMessageVectorRoundTrips() {
        for (i in 0 until messages.length()) {
            val vector = messages.getJSONObject(i)
            val name = vector.getString("name")
            val hex = vector.getString("hex")
            val envelope = Envelope.ADAPTER.decode(hex.hexToBytes())
            assertEquals("$name: protocol_version", 1, envelope.protocol_version)
            val encoded = envelope.encode()
            // Whatever Wire writes must decode to the same message.
            assertEquals("$name: semantic round trip", envelope, Envelope.ADAPTER.decode(encoded))
            assertEquals("$name: re-encoded bytes", hex, encoded.toHex())
            // The body named in the vector is the one that was decoded.
            val body = vector.getJSONObject("value").keys().asSequence().first { it != "protocol_version" }
            assertNotNull("$name: body $body", bodyOf(envelope, body))
        }
    }

    @Test
    fun helloVectorFields() {
        val hex = vector("hello").getString("hex")
        val hello = Envelope.ADAPTER.decode(hex.hexToBytes()).hello!!
        assertEquals("1.0.0", hello.app_version)
        assertEquals(listOf(1), hello.supported_versions)
        assertEquals(
            listOf(
                Capability.CAPABILITY_HEALTH,
                Capability.CAPABILITY_FIND_DEVICE,
                Capability.CAPABILITY_CONTACTS,
                Capability.CAPABILITY_NOTIFICATION_FILTER,
            ),
            hello.capabilities,
        )
        assertEquals("Galaxy Watch8", hello.device_name)
    }

    @Test
    fun cameraPreviewVectors() {
        val on = Envelope.ADAPTER.decode(vector("camera_preview_on").getString("hex").hexToBytes()).camera_command!!
        assertEquals(CameraAction.CAMERA_ACTION_PREVIEW_ON, on.action)
        val frame = Envelope.ADAPTER.decode(vector("camera_preview").getString("hex").hexToBytes()).camera_preview!!
        assertEquals(7, frame.sequence)
        assertEquals("ffd8ffd9", frame.jpeg.hex())
    }

    private fun vector(name: String) =
        (0 until messages.length()).map { messages.getJSONObject(it) }.first { it.getString("name") == name }

    private fun bodyOf(e: Envelope, name: String): Any? = when (name) {
        "hello" -> e.hello
        "device_status" -> e.device_status
        "health_batch" -> e.health_batch
        "health_ack" -> e.health_ack
        "find_device" -> e.find_device
        "camera_command" -> e.camera_command
        "camera_state" -> e.camera_state
        "camera_preview" -> e.camera_preview
        "contacts_request" -> e.contacts_request
        "contacts_list" -> e.contacts_list
        "call_contact" -> e.call_contact
        "app_catalog" -> e.app_catalog
        "notification_filter" -> e.notification_filter
        else -> error("unknown body $name")
    }
}
