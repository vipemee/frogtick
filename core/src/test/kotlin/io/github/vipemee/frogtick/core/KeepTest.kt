package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lists that are used again and again. */
class KeepTest {
    private var t = 1000L
    private fun book(c: Char) = Book(c.toString().repeat(32)) { t++ }
    private fun Book.shop(vararg items: String) = create(Kind.LIST, "Shop", "shopping").id.also { l -> items.forEach { add(l, it) } }
    private fun Book.names(id: String) = docs.getValue(id).active().map { it.name.value }.toSet()

    @Test fun aKeptListIsNotDeletedUntilItIsReleased() {
        val b = book('a')
        val l = b.shop("Milk")
        b.setKept(l, true)
        b.delete(l)
        assertEquals(1, b.visible(Kind.LIST).size)
        b.setKept(l, false)
        b.delete(l)
        assertTrue(b.visible(Kind.LIST).isEmpty())
    }

    @Test fun itIsKeptForTheWholeGroupAndAnyoneCanReleaseIt() {
        val a = book('a')
        val b = book('b')
        val l = a.shop("Milk")
        a.share(l, "g")
        b.receive(a.docs.getValue(l), "g")
        a.setKept(l, true)
        assertTrue(b.receive(a.docs.getValue(l), "g"))
        b.delete(l)
        assertEquals(1, b.visible(Kind.LIST).size)
        b.setKept(l, false)
        a.receive(b.docs.getValue(l), "g")
        assertFalse(a.isKept(l))
    }

    @Test fun anOlderVersionThatDoesNotKnowItDoesNotReleaseIt() {
        val a = book('a')
        val l = a.shop("Milk")
        a.share(l, "g")
        a.setKept(l, true)
        val old = Codec.doc(Codec.doc(a.docs.getValue(l)).also { it.remove("kept") })
        assertFalse(old.kept.value)
        assertFalse("nothing new", a.receive(old, "g"))
        assertTrue(a.isKept(l))
    }

    @Test fun itIsWrittenOnlyOnceUsedAndSurvivesARestartAndAnExport() {
        val b = book('a')
        val l = b.shop("Milk")
        assertFalse("not uploaded again after the update", Codec.doc(b.docs.getValue(l)).has("kept"))
        b.setKept(l, true)
        assertTrue(Codec.book(Codec.book(b)).isKept(l))
        val other = book('b')
        Backup.restore(other, Backup.read(Backup.export(b).toByteArray()))
        assertTrue(other.isKept(l))
    }

    @Test fun anImportedKeptListIsSharedOnceAndStaysKept() {
        val a = book('a')
        val l = a.shop("Milk")
        a.setKept(l, true)
        val b = book('b')
        Backup.restore(b, Backup.read(Backup.export(a).toByteArray()))
        val shared = b.share(l, "g")
        assertEquals(listOf(shared), b.visible(Kind.LIST).map { it.id })
        assertTrue(b.isKept(shared))
    }

    @Test fun theBackupBringsItToAnotherPhoneWhereACopyCanStillGo() {
        val a = book('a')
        val mine = a.shop("Milk")
        val group = a.create(Kind.LIST, "Common", "shopping").id
        a.share(group, "g")
        listOf(mine, group).forEach { a.setKept(it, true) }
        val saved = Saved.read(Saved().also { it.take(a, setOf("g")) }.text().toByteArray())
        val b = book('b')
        b.absorb(saved)
        assertTrue(b.isKept(mine))
        val copy = b.copyOf.keys.single()
        assertFalse(b.isKept(copy))
        b.delete(copy)
        assertEquals(listOf(mine), b.visible(Kind.LIST).map { it.id })
    }

    @Test fun removingAllItemsLeavesTheListAndCanBeUndone() {
        val b = book('a')
        val l = b.shop("Milk", "Bread")
        b.setKept(l, true)
        b.share(l, "g")
        val milk = b.docs.getValue(l).active().single { it.name.value == "Milk" }
        b.setChecked(l, milk.id, true)
        val undo = b.removeAll(l)
        assertTrue(b.names(l).isEmpty())
        assertEquals("Shop", b.visible(Kind.LIST).single().name.value)
        assertEquals("g", b.groupOf[l])
        assertEquals("still suggested", listOf("Milk"), b.suggestions("shopping", "mi", 5).map { it.name })
        undo()
        assertEquals(setOf("Milk", "Bread"), b.names(l))
        assertEquals(listOf("Milk"), b.docs.getValue(l).picked().map { it.name.value })
        // Emptied, then filled again: nothing comes back ticked.
        b.removeAll(l)
        b.add(l, "Milk")
        assertEquals(listOf("Milk"), b.docs.getValue(l).toPick().map { it.name.value })
    }

    @Test fun whatSomeoneAddsMeanwhileStays() {
        val a = book('a')
        val b = book('b')
        val l = a.shop("Milk")
        a.share(l, "g")
        b.receive(a.docs.getValue(l), "g")
        b.add(l, "Eggs")
        a.removeAll(l)
        a.receive(b.docs.getValue(l), "g")
        b.receive(a.docs.getValue(l), "g")
        assertEquals(setOf("Eggs"), a.names(l))
        assertEquals(setOf("Eggs"), b.names(l))
    }
}
