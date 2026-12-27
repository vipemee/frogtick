package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashTest {
    private fun Book.item(name: String) = items.values.single { it.name == name }

    @Test fun anItemCanBeRenamedAndPutInSeveralCategories() {
        val b = Book()
        b.remember("Sock", "travel", "2")
        b.editItem(b.item("Sock"), "Socks", setOf("travel", "sport"), "3", "Bag")
        assertEquals(setOf("travel", "sport"), b.categoriesOf("socks"))
        val sport = b.items.values.single { it.category == "sport" }
        assertEquals("Clothes", sport.section)
        assertEquals("Bag", b.items.values.single { it.category == "travel" }.section)
        b.editItem(sport, "Socks", setOf("sport"), "1", "Kit")
        assertEquals(setOf("sport"), b.categoriesOf("Socks"))
        assertTrue(b.itemTrash.isEmpty())
    }

    @Test fun renamingToAnExistingItemMergesThem() {
        val b = Book()
        b.remember("Milk", "shopping", "1 l")
        b.remember("Mlk", "shopping", "")
        b.editItem(b.item("Mlk"), "milk", setOf("shopping"), "2 l", "")
        assertEquals(listOf("milk" to 2), b.items.values.map { it.name to it.uses })
    }

    @Test fun anEntryMovesToAnotherListAndBack() {
        val b = Book()
        val a = b.create(Kind.LIST, "Shop A", "shopping")
        val other = b.create(Kind.LIST, "Shop B", "shopping")
        val milk = b.add(a.id, "Milk", "2")!!
        val undo = b.transfer(a.id, milk.id, other.id)
        assertTrue(b.docs.getValue(a.id).active().isEmpty())
        assertEquals(listOf("Milk" to "2"), b.docs.getValue(other.id).active().map { it.name.value to it.quantity.value })
        undo()
        assertEquals(1, b.docs.getValue(a.id).active().size)
        assertTrue(b.docs.getValue(other.id).active().isEmpty())
    }

    @Test fun movingWhatIsAlreadyThereDoesNotDuplicateIt() {
        val b = Book()
        val a = b.create(Kind.LIST, "Shop A", "shopping")
        val other = b.create(Kind.LIST, "Shop B", "shopping")
        val there = b.add(other.id, "milk", "6")!!
        b.setChecked(other.id, there.id, true)
        val milk = b.add(a.id, "Milk", "2")!!
        val undo = b.transfer(a.id, milk.id, other.id)
        val entry = b.docs.getValue(other.id).active().single()
        assertEquals("6" to false, entry.quantity.value to entry.checked.value)
        undo()
        assertEquals(true, b.docs.getValue(other.id).active().single().checked.value)
        assertEquals(1, b.docs.getValue(a.id).active().size)
    }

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
        assertEquals(milk, b.item("Milk").copy(stamp = milk.stamp))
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
