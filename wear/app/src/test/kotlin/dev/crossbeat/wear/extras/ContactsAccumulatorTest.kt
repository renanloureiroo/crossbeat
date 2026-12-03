package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.Contact
import dev.crossbeat.protocol.v1.ContactsList
import dev.crossbeat.protocol.v1.PhoneNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactsAccumulatorTest {
    private fun contact(id: String, vararg numbers: String) =
        Contact(id = id, display_name = "Name $id", phones = numbers.map { PhoneNumber(label = "_\$!<Mobile>!\$_", number = it) })

    @Test
    fun `pages are joined until last`() {
        val acc = ContactsAccumulator()
        assertNull(acc.add(ContactsList(contacts = listOf(contact("1", "111")), last = false)))
        assertNull(acc.add(ContactsList(contacts = listOf(contact("2", "222")), last = false)))
        val result = acc.add(ContactsList(contacts = listOf(contact("3", "333")), last = true))
        assertEquals(listOf("1", "2", "3"), result?.map { it.id })
        // The next reply starts from scratch.
        assertEquals(listOf("4"), acc.add(ContactsList(contacts = listOf(contact("4", "444")), last = true))?.map { it.id })
    }

    @Test
    fun `reset drops an incomplete reply`() {
        val acc = ContactsAccumulator()
        acc.add(ContactsList(contacts = listOf(contact("1", "111")), last = false))
        acc.reset()
        assertEquals(listOf("2"), acc.add(ContactsList(contacts = listOf(contact("2", "222")), last = true))?.map { it.id })
    }

    @Test
    fun `contacts without numbers and duplicates are dropped, blank numbers removed`() {
        val acc = ContactsAccumulator()
        val result = acc.add(
            ContactsList(
                contacts = listOf(contact("1"), contact("2", "", "222"), contact("2", "999"), contact("3", " ")),
                last = true,
            ),
        )
        assertEquals(1, result?.size)
        assertEquals(listOf("222"), result?.single()?.phones?.map { it.number })
    }

    @Test
    fun `empty last page gives an empty list`() {
        assertEquals(emptyList<Contact>(), ContactsAccumulator().add(ContactsList(last = true)))
    }

    @Test
    fun `list is capped`() {
        val acc = ContactsAccumulator(maxContacts = 2)
        val result = acc.add(ContactsList(contacts = (1..5).map { contact("$it", "$it") }, last = true))
        assertEquals(2, result?.size)
    }

    @Test
    fun `codec round trip`() {
        val list = listOf(contact("1", "111", "112"), contact("2", "222"))
        assertEquals(list, ContactsCodec.decode(ContactsCodec.encode(list)))
        assertEquals(emptyList<Contact>(), ContactsCodec.decode(null))
    }

    @Test
    fun `phone labels`() {
        assertEquals("Celular", displayPhoneLabel("_\$!<Mobile>!\$_"))
        assertEquals("Trabalho", displayPhoneLabel("work"))
        assertEquals("Academia", displayPhoneLabel("Academia"))
        assertEquals("", displayPhoneLabel(""))
    }
}
