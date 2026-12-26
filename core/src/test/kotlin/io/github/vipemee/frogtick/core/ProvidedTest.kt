package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvidedTest {
    private val travel = Provided.templates[0]

    private fun names(book: Book, id: String = travel.id) =
        book.docs.getValue(id).active().sortedBy { it.order }.map { it.name.value }

    private fun book(lang: String = "en") = Book().apply { seedProvided(lang) }

    @Test fun seededOnceAsOrdinaryTemplates() {
        val b = book()
        assertEquals(3, b.visible(Kind.TEMPLATE).size)
        assertFalse(b.seedProvided("en"))
        assertEquals(travel.entries("en"), names(b))
    }

    @Test fun deletedOnesStayDeletedUntilRestored() {
        val b = book()
        b.delete(travel.id)
        b.seedProvided("en")
        assertEquals(2, b.visible(Kind.TEMPLATE).size)
        b.restoreProvided("en")
        assertEquals(3, b.visible(Kind.TEMPLATE).size)
    }

    @Test fun restoreUndoesEveryChange() {
        val b = book()
        val first = b.docs.getValue(travel.id).active().minBy { it.order }
        b.rename(travel.id, "Holidays")
        b.setName(travel.id, first.id, "Visa")
        b.add(travel.id, "Snorkel")
        b.remove(travel.id, b.docs.getValue(travel.id).active().first { it.name.value == "Socks" }.id)
        b.restoreProvided("en")
        assertEquals("Travel", b.docs.getValue(travel.id).name.value)
        assertEquals(travel.entries("en"), names(b))
    }

    @Test fun restoreDoesNotTouchOtherTemplates() {
        val b = book()
        val mine = b.create(Kind.TEMPLATE, "Mine", "travel")
        b.add(mine.id, "Hat")
        b.restoreProvided("en")
        assertEquals(listOf("Hat"), names(b, mine.id))
    }

    @Test fun importKeepsChangesAndMakesNoDuplicates() {
        val old = book("fr")
        old.rename(travel.id, "Vacances")
        val new = book("en")
        Backup.restore(new, old)
        assertEquals(3, new.visible(Kind.TEMPLATE).size)
        assertEquals("Vacances", new.docs.getValue(travel.id).name.value)
        assertEquals(travel.entries("en").size, names(new).size)
    }

    @Test fun sharingOneSharesACopyThatRestoreLeavesAlone() {
        val b = book()
        b.rename(travel.id, "Ours")
        val shared = b.share(travel.id, "g")
        assertNotEquals(travel.id, shared)
        assertTrue(shared.matches(Regex("[0-9a-f]{32}")))
        assertTrue(b.docs.getValue(travel.id).deleted.value)
        b.restoreProvided("en")
        assertEquals("Ours", b.docs.getValue(shared).name.value)
        assertEquals("g", b.groupOf[shared])
        assertEquals(null, b.groupOf[travel.id])
    }
}
