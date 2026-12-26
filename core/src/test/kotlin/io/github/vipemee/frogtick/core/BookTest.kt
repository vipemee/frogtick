package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTest {
    private var t = 1000L
    private fun book(member: Char = 'a') = Book(member.toString().repeat(32)) { t++ }
    private fun names(l: List<Entry>) = l.map { it.name.value }

    @Test fun tickedGoDownAndComeBackToTheirPlace() {
        val b = book()
        val l = b.create(Kind.LIST, "Shop", "shopping")
        val (bread, milk) = listOf("Bread", "Milk", "Eggs").map { b.add(l.id, it)!! }
        b.setChecked(l.id, bread.id, true)
        b.setChecked(l.id, milk.id, true)
        assertEquals(listOf("Eggs"), names(b.docs.getValue(l.id).toPick()))
        assertEquals(listOf("Milk", "Bread"), names(b.docs.getValue(l.id).picked()))
        b.setChecked(l.id, bread.id, false)
        assertEquals(listOf("Bread", "Eggs"), names(b.docs.getValue(l.id).toPick()))
        b.untickAll(l.id)
        assertEquals(listOf("Bread", "Milk", "Eggs"), names(b.docs.getValue(l.id).toPick()))
    }

    @Test fun itemsAreSuggestedOnlyInTheirCategory() {
        val b = book()
        b.add(b.create(Kind.LIST, "Shop", "shopping").id, "Potatoes")
        b.add(b.create(Kind.LIST, "Trip", "travel").id, "Pants")
        assertEquals(listOf("Pants"), b.suggestions("travel", "p", 5).map { it.name })
        assertEquals(listOf("Potatoes"), b.suggestions("shopping", "pot", 5).map { it.name })
    }

    @Test fun namesIgnoreCaseAccentsAndSpaces() {
        val b = book()
        val l = b.create(Kind.LIST, "Courses", "shopping")
        val e = b.add(l.id, "Pâtes")!!
        b.setChecked(l.id, e.id, true)
        b.add(l.id, "  pates ")
        assertEquals(1, b.docs.getValue(l.id).active().size)
        assertFalse(b.docs.getValue(l.id).active().single().checked.value)
        assertEquals(1, b.items.size)
    }

    @Test fun removedThenAddedAgainAndRenamedSlot() {
        val b = book()
        val l = b.create(Kind.LIST, "x", "other")
        val e = b.add(l.id, "Tent")!!
        b.remove(l.id, e.id)
        assertTrue(b.docs.getValue(l.id).active().isEmpty())
        b.add(l.id, "Tent")
        b.setName(l.id, e.id, "Big tent")
        b.add(l.id, "Tent")
        assertEquals(listOf("Big tent", "Tent"), names(b.docs.getValue(l.id).toPick()))
    }

    @Test fun templateIsACopyWithoutTicks() {
        val b = book()
        val l = b.create(Kind.LIST, "Trip", "travel")
        val socks = b.add(l.id, "Socks", "4")!!
        b.setChecked(l.id, socks.id, true)
        val tpl = b.saveAsTemplate(l.id, "My trip")
        assertEquals("4", tpl.active().single().quantity.value)
        assertFalse(tpl.active().single().checked.value)
        val again = b.create(Kind.LIST, "Next", "travel", tpl)
        b.add(again.id, "Hat")
        assertEquals(1, b.docs.getValue(tpl.id).active().size)
    }

    @Test fun twoPhonesMergeWithoutLosingAnything() {
        val a = book('a')
        val b = book('b')
        val l = a.create(Kind.LIST, "Shop", "shopping")
        val bread = a.add(l.id, "Bread")!!
        a.share(l.id, "g")
        assertTrue(b.receive(a.docs.getValue(l.id), "g"))
        a.add(l.id, "Milk")
        b.add(l.id, "milk")
        b.setChecked(l.id, bread.id, true)
        val fromA = a.docs.getValue(l.id)
        val fromB = b.docs.getValue(l.id)
        a.receive(fromB, "g")
        b.receive(fromA, "g")
        assertEquals(a.docs.getValue(l.id), b.docs.getValue(l.id))
        assertEquals(2, a.docs.getValue(l.id).active().size)
        assertEquals(listOf("Bread"), names(a.docs.getValue(l.id).picked()))
    }

    @Test fun aPrivateListIsNeverOverwrittenByAGroup() {
        val a = book()
        val l = a.create(Kind.LIST, "Mine", "other")
        val forged = l.copy(name = Reg("Hacked", Stamp(Long.MAX_VALUE / 2, "b")))
        assertFalse(a.receive(forged, "g"))
        assertEquals("Mine", a.docs.getValue(l.id).name.value)
    }

    @Test fun bookAndBackupRoundTrip() {
        val b = book()
        val l = b.create(Kind.LIST, "Été", b.addCategory("Camping").id)
        b.add(l.id, "Lampe", "2")
        val copy = Codec.book(Codec.book(b))
        assertEquals(b.docs, copy.docs)
        assertEquals(b.items, copy.items)
        val file = Backup.export(b, "secret".toCharArray(), 1000)
        assertFalse(String(file, Charsets.ISO_8859_1).contains("Lampe"))
        assertEquals(b.docs, Backup.read(file, "secret".toCharArray()).docs)
        assertThrows(Exception::class.java) { Backup.read(file, "wrong".toCharArray()) }
        val other = book('b')
        Backup.restore(other, Backup.read(file, "secret".toCharArray()))
        assertEquals(1, other.visible(Kind.LIST).size)
    }
}
