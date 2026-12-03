package dev.crossbeat.wear.ancs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class DataSourceAssemblerTest {
    private fun attr(id: Int, value: String): ByteArray {
        val v = value.toByteArray(Charsets.UTF_8)
        return byteArrayOf(id.toByte(), (v.size and 0xFF).toByte(), (v.size shr 8).toByte()) + v
    }

    private fun notificationResponse(uid: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, uid.toByte(), (uid shr 8).toByte(), (uid shr 16).toByte(), (uid shr 24).toByte()))
        out.write(attr(Ancs.ATTR_APP_IDENTIFIER, "net.whatsapp.WhatsApp"))
        out.write(attr(Ancs.ATTR_TITLE, "Maria"))
        out.write(attr(Ancs.ATTR_SUBTITLE, ""))
        out.write(attr(Ancs.ATTR_MESSAGE, "Olá! Vamos almoçar às 12h? ".repeat(8)))
        out.write(attr(Ancs.ATTR_POSITIVE_ACTION_LABEL, "Responder"))
        out.write(attr(Ancs.ATTR_NEGATIVE_ACTION_LABEL, "Limpar"))
        return out.toByteArray()
    }

    @Test
    fun singlePacketResponse() {
        val r = DataSourceAssembler.forNotification().append(notificationResponse(42))
            as DataSourceResponse.NotificationAttributes
        assertEquals(42, r.uid)
        assertEquals("net.whatsapp.WhatsApp", r.attributes[Ancs.ATTR_APP_IDENTIFIER])
        assertEquals("Maria", r.attributes[Ancs.ATTR_TITLE])
        assertEquals("", r.attributes[Ancs.ATTR_SUBTITLE])
        assertEquals("Responder", r.attributes[Ancs.ATTR_POSITIVE_ACTION_LABEL])
        assertEquals("Limpar", r.attributes[Ancs.ATTR_NEGATIVE_ACTION_LABEL])
    }

    @Test
    fun responseSplitAcrossPackets() {
        val full = notificationResponse(0x7FFF0001)
        // MTU 23 notifications carry 20 bytes each, splitting headers and UTF-8 sequences.
        val assembler = DataSourceAssembler.forNotification()
        var result: DataSourceResponse? = null
        full.toList().chunked(20).forEachIndexed { i, chunk ->
            val r = assembler.append(chunk.toByteArray())
            if (i < (full.size - 1) / 20) assertNull("packet $i completed early", r) else result = r
        }
        val n = result as DataSourceResponse.NotificationAttributes
        assertEquals(0x7FFF0001, n.uid)
        assertEquals("Olá! Vamos almoçar às 12h? ".repeat(8), n.attributes[Ancs.ATTR_MESSAGE])
    }

    @Test
    fun appAttributesAcrossPackets() {
        val out = ByteArrayOutputStream()
        out.write(1)
        out.write("com.apple.MobileSMS".toByteArray())
        out.write(0)
        out.write(attr(Ancs.APP_ATTR_DISPLAY_NAME, "Mensagens"))
        val full = out.toByteArray()
        val a = DataSourceAssembler.forApp()
        assertNull(a.append(full.copyOfRange(0, 10)))
        assertNull(a.append(full.copyOfRange(10, 22)))
        val r = a.append(full.copyOfRange(22, full.size)) as DataSourceResponse.AppAttributes
        assertEquals("com.apple.MobileSMS", r.appId)
        assertEquals("Mensagens", r.attributes[Ancs.APP_ATTR_DISPLAY_NAME])
    }

    @Test
    fun mismatchedCommandFails() {
        val a = DataSourceAssembler.forApp()
        assertNull(a.append(notificationResponse(1)))
        assertTrue(a.failed)
    }
}
