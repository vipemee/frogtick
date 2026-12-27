package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceivedTest {
    private fun read(line: String) = Received.split(line).let { it.name to it.quantity }

    @Test fun quantitiesAreTakenApart() {
        assertEquals("farine" to "200 g", read("200 g de farine"))
        assertEquals("flour" to "200g", read("200g flour"))
        assertEquals("oeufs" to "3", read("3 oeufs"))
        assertEquals("huile d'olive" to "2 c. à soupe", read("2 c. à soupe d'huile d'olive"))
        assertEquals("lait" to "1,5 l", read("1,5 l de lait"))
        assertEquals("citron" to "1/2", read("1/2 citron"))
        assertEquals("sel" to "1 pincée", read("une pincée de sel"))
        assertEquals("apples" to "2-3", read("2-3 apples"))
        assertEquals("grosses tomates" to "2", read("2 grosses tomates"))
        assertEquals("noix" to "2", read("2 noix"))
        assertEquals("beurre" to "1 noix", read("1 noix de beurre"))
        assertEquals("Farine" to "200 g", read("Farine : 200 g"))
        assertEquals("Sucre" to "50 g", read("Sucre (50 g)"))
        assertEquals("sel, poivre" to "", read("sel, poivre."))
        assertEquals("7up" to "", read("7up"))
    }

    @Test fun aSharedListIsReadAndRepeatsAreOne() {
        val drafts = Received.read("- 200 g de farine\n- sel\n- 100 g de Farine\n- lait × 1 l\n")
        assertEquals(listOf("farine" to "300 g", "sel" to "", "lait" to "1 l"), drafts.map { it.name to it.quantity })
        assertEquals(listOf("eggs", "milk"), Received.read("eggs\nmilk").map { it.name })
    }

    @Test fun aFinalSDoesNotMakeAnotherThing() {
        val incoming = Received.read("- 2 oeufs\n- 1 oeuf\n- riz\n- pois")
        assertEquals(listOf("oeufs" to "3", "riz" to "", "pois" to ""), incoming.map { it.name to it.quantity })
        val book = Book()
        val list = book.create(Kind.LIST, "Courses", "shopping").id
        book.add(list, "Egg", "2")
        book.add(list, "Oeufs", "6")
        book.add(list, "Os")
        val added = Received.add(book, list, Received.read("- 3 eggs\n- 1 oeuf\n- o"))
        assertEquals(Received.Added(1, 2), added)
        val all = book.docs.getValue(list).active().associate { it.name.value to it.quantity.value }
        assertEquals("nothing is renamed", mapOf("Egg" to "5", "Oeufs" to "7", "Os" to "", "o" to ""), all)
    }

    @Test fun whatIsOnTheListIsMergedNotWrittenTwice() {
        val book = Book()
        val list = book.create(Kind.LIST, "Courses", "shopping").id
        book.add(list, "Farine", "500 g")
        val eggs = book.add(list, "oeufs", "6")!!
        book.setChecked(list, eggs.id, true)
        book.add(list, "Sel")
        val added = Received.add(book, list, Received.read("- 200 g de farine\n- 3 oeufs\n- sel\n- 20 cl de crème"))
        assertEquals(Received.Added(1, 3), added)
        val all = book.docs.getValue(list).active().associate { it.name.value to (it.quantity.value to it.checked.value) }
        assertEquals("700 g" to false, all["Farine"])
        assertEquals("already bought: wanted again in the new quantity", "3" to false, all["oeufs"])
        assertEquals("" to false, all["Sel"])
        assertEquals("20 cl" to false, all["crème"])
        assertEquals(4, all.size)
        assertEquals("1 + 2 cuillères", Received.sum("1", "2 cuillères"))
    }
}
