package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashTest {
    private fun Book.item(name: String) = items.values.single { it.name == name }

    @Test fun aDeletedTemplateWaitsInTheTrash() {
        val b = Book()
        val t = b.create(Kind.TEMPLATE, "Camp", "travel")
        val list = b.create(Kind.LIST, "Trip", "travel")
        b.delete(t.id)
        b.delete(list.id)
        assertEquals(listOf(t.id), b.trashedTemplates().map { it.id })
        b.restore(t.id)
        assertTrue(b.trashedTemplates().isEmpty())
        assertEquals(1, b.visible(Kind.TEMPLATE).size)
    }

    @Test fun aDeletedItemIsRestoredAsItWas() {
        val b = Book()
        b.remember("Milk", "shopping", "1 l")
        b.remember("Milk", "shopping", "")
        val milk = b.item("Milk")
        val key = b.forget(milk)
        assertTrue(b.items.isEmpty())
        assertTrue(b.suggestions("shopping", "mi", 5).isEmpty())
        b.restoreItem(key)
        assertEquals(milk, b.item("Milk"))
        assertTrue(b.itemTrash.isEmpty())
    }

    @Test fun usingADeletedItemAgainTakesItOutOfTheTrash() {
        val b = Book()
        b.remember("Milk", "shopping", "1 l")
        b.forget(b.item("Milk"))
        val list = b.create(Kind.LIST, "Week", "shopping")
        b.add(list.id, "milk")
        assertTrue(b.itemTrash.isEmpty())
        assertEquals("1 l", b.items.values.single().quantity)
    }

    @Test fun syncDoesNotBringADeletedItemBack() {
        val other = Book()
        val list = other.create(Kind.LIST, "Week", "shopping")
        other.add(list.id, "Milk")
        val me = Book()
        me.remember("Milk", "shopping", "")
        me.forget(me.item("Milk"))
        me.receive(other.docs.getValue(list.id), "g")
        assertTrue(me.items.isEmpty())
    }

    @Test fun theTrashSurvivesARestartAndCanBeEmptied() {
        val b = Book()
        val t = b.create(Kind.TEMPLATE, "Camp", "travel")
        b.delete(t.id)
        b.remember("Milk", "shopping", "")
        b.forget(b.item("Milk"))
        val again = Codec.book(Codec.book(b))
        assertEquals(1, again.trashedTemplates().size)
        assertEquals(1, again.itemTrash.size)
        again.emptyTrash()
        val after = Codec.book(Codec.book(again))
        assertTrue(after.trashedTemplates().isEmpty())
        assertTrue(after.itemTrash.isEmpty())
    }

    @Test fun aSharedProvidedTemplateDoesNotShowInTheTrash() {
        val b = Book().apply { seedProvided("en") }
        b.share(Provided.templates[0].id, "g")
        assertTrue(b.trashedTemplates().isEmpty())
    }

    @Test fun aRemovedEntryCanBePutBack() {
        val b = Book()
        val list = b.create(Kind.LIST, "Week", "shopping")
        val entry = b.add(list.id, "Milk")!!
        b.remove(list.id, entry.id)
        b.restoreEntry(list.id, entry.id)
        assertEquals(listOf("Milk"), b.docs.getValue(list.id).active().map { it.name.value })
    }
}
