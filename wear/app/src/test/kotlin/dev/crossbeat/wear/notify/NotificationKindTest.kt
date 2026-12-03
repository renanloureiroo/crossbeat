package dev.crossbeat.wear.notify

import dev.crossbeat.wear.ancs.AncsCategory
import dev.crossbeat.wear.ancs.IphoneNotification
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationKindTest {
    private fun notification(
        category: AncsCategory,
        title: String = "Ana",
        subtitle: String = "",
        message: String = "Chego em 10 minutos.",
    ) = IphoneNotification(
        uid = 7,
        category = category,
        flags = 0,
        appId = "com.example.app",
        appName = "App",
        title = title,
        subtitle = subtitle,
        message = message,
        positiveLabel = null,
        negativeLabel = null,
    )

    @Test
    fun `incoming call uses the call style`() {
        assertEquals(NotificationKind.Call, notificationKindOf(notification(AncsCategory.IncomingCall)))
        // Even without a caller or a text.
        assertEquals(NotificationKind.Call, notificationKindOf(notification(AncsCategory.IncomingCall, title = "", message = "")))
    }

    @Test
    fun `social notification with a sender and a text is a conversation`() {
        assertEquals(NotificationKind.Conversation, notificationKindOf(notification(AncsCategory.Social)))
        assertEquals(
            NotificationKind.Conversation,
            notificationKindOf(notification(AncsCategory.Social, subtitle = "Família", message = "")),
        )
    }

    @Test
    fun `social notification without a sender or a text stays regular`() {
        assertEquals(NotificationKind.Regular, notificationKindOf(notification(AncsCategory.Social, title = " ")))
        assertEquals(NotificationKind.Regular, notificationKindOf(notification(AncsCategory.Social, message = "")))
    }

    @Test
    fun `other categories keep the regular style`() {
        AncsCategory.entries
            .filter { it != AncsCategory.IncomingCall && it != AncsCategory.Social }
            .forEach { assertEquals(it.name, NotificationKind.Regular, notificationKindOf(notification(it))) }
    }

    @Test
    fun `body joins subtitle and message`() {
        assertEquals("Família\nChego em 10 minutos.", messageBodyOf(notification(AncsCategory.Social, subtitle = "Família")))
        assertEquals("Chego em 10 minutos.", messageBodyOf(notification(AncsCategory.Social)))
        assertEquals("", messageBodyOf(notification(AncsCategory.Social, message = " ")))
    }
}
