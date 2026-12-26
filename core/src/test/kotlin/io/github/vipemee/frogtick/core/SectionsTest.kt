package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionsTest {
    private fun Book.shown(id: String, sort: Sort) =
        docs.getValue(id).let { d -> d.arrange(d.toPick(), sort).map { (h, list) -> h to list.map { it.name.value } } }

    private fun week() = Book().let { b ->
        val list = b.create(Kind.LIST, "Week", "shopping")
        listOf("Milk", "Zeste", "Bread", "apples", "Butter").forEach { b.add(list.id, it) }
        b to list.id
    }

    @Test fun knownWordsFindTheirSectionInTheirLanguage() {
        assertEquals("Bakery", Sections.of("shopping", "bread"))
        assertEquals("Boulangerie", Sections.of("shopping", "Pain"))
        assertEquals("Just before leaving", Sections.of("travel", "Toothbrush"))
        assertEquals("", Sections.of("travel", "Bread"))
    }

    @Test fun eachSortShowsTheSameEntriesItsWay() {
        val (b, id) = week()
        assertEquals(
            listOf("" to listOf("Zeste", "apples"), "Bakery" to listOf("Bread"), "Dairy and eggs" to listOf("Milk", "Butter")),
            b.shown(id, Sort.SECTION),
        )
        assertEquals(listOf("Butter", "Milk"), b.shown(id, Sort.SECTION_AZ).last().second)
        assertEquals(listOf("" to listOf("Milk", "Zeste", "Bread", "apples", "Butter")), b.shown(id, Sort.ADDED))
        assertEquals(listOf("" to listOf("apples", "Bread", "Butter", "Milk", "Zeste")), b.shown(id, Sort.AZ))
    }

    @Test fun aChosenSectionIsRememberedForTheItem() {
        val (b, id) = week()
        val apples = b.docs.getValue(id).active().first { it.name.value == "apples" }
        b.setSection(id, apples.id, "Market")
        val other = b.create(Kind.LIST, "Next", "shopping")
        assertEquals("Market", b.add(other.id, "Apples")!!.section.value)
    }

    @Test fun justBeforeLeavingComesAfterTheUsersOwnSections() {
        val b = Book()
        val list = b.create(Kind.LIST, "Trip", "travel")
        b.add(list.id, "Toothbrush")
        b.add(list.id, "Kite", section = "Beach")
        b.add(list.id, "Socks")
        assertEquals(listOf("Clothes", "Beach", "Just before leaving"), b.shown(list.id, Sort.SECTION).map { it.first })
    }

    @Test fun providedTemplatesHaveSectionsAlsoWhenSeededBefore() {
        val b = Book().apply { seedProvided("en") }
        val travel = Provided.templates[0].id
        assertTrue(b.docs.getValue(travel).active().all { it.section.value.isNotEmpty() })
        // As saved by an earlier version: no sections.
        val d = b.docs.getValue(travel)
        b.docs[travel] = d.copy(entries = d.entries.mapValues { it.value.copy(section = Reg("", Stamp(0, ""))) })
        assertTrue(b.seedProvided("en"))
        assertTrue(b.docs.getValue(travel).active().all { it.section.value.isNotEmpty() })
        // One the user cleared stays cleared.
        val first = b.docs.getValue(travel).active().first()
        b.setSection(travel, first.id, "")
        b.seedProvided("en")
        assertEquals("", b.docs.getValue(travel).entries.getValue(first.id).section.value)
    }

    @Test fun sectionsAndSortSurviveARestartAndACopy() {
        val (b, id) = week()
        b.sortOf[id] = Sort.AZ
        val again = Codec.book(Codec.book(b))
        assertEquals(Sort.AZ, again.sortOf[id])
        val copy = again.create(Kind.TEMPLATE, "Copy", "shopping", again.docs.getValue(id))
        assertEquals("Bakery", copy.active().first { it.name.value == "Bread" }.section.value)
        assertEquals(Sort.AZ, again.sortOf[copy.id])
    }
}
