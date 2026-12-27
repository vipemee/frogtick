package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun read(book: Book, text: String, name: String = "file") = Markdown.import(book, Markdown.parse(text, name))

    private fun template(book: Book, name: String) = book.visible(Kind.TEMPLATE).single { it.name.value == name }

    private fun lines(book: Book, name: String) =
        template(book, name).active().sortedWith(compareBy({ it.order }, { it.id })).map { Draft(it.name.value, it.quantity.value, it.section.value) }

    private fun export(book: Book) = book.visible(Kind.TEMPLATE).map { Markdown.export(book, it) }

    @Test fun roundTripKeepsTheTemplateAndItsCategory() {
        val a = Book()
        val garden = a.addCategory("Garden")
        val t = a.create(Kind.TEMPLATE, "Spring", garden.id)
        a.add(t.id, "Seeds", "3 bags")
        a.add(t.id, "Gloves (old)")
        a.remember("Milk", "shopping", "1 l")

        val b = Book()
        assertFalse("Milk" in export(a).single())
        read(b, export(a).single())

        assertEquals(listOf(Draft("Seeds", "3 bags"), Draft("Gloves (old)")), lines(b, "Spring"))
        assertEquals("Garden", b.categories.getValue(template(b, "Spring").category.value).name)
        assertEquals(2, b.items.size)
        assertEquals(1, b.visible(Kind.TEMPLATE).size)
    }

    @Test fun importingTwiceChangesNothing() {
        val a = Book().apply { seedProvided("fr") }
        val files = export(a)
        assertEquals(3, files.size)
        val before = a.visible(Kind.TEMPLATE).size
        files.forEach { assertEquals(Markdown.Imported(0, 0), read(a, it)) }
        assertEquals(before, a.visible(Kind.TEMPLATE).size)
    }

    @Test fun readsListsFromOtherApps() {
        val b = Book()
        val text = "---\ntags: x\n---\n# Camping\nDo not forget:\n* [x] Tent\n+ Stove\n1. Lamp\n☐ Map\n"
        read(b, text)
        assertEquals(listOf("Tent", "Stove", "Lamp", "Map"), lines(b, "Camping").map { it.name })
        assertEquals("other", template(b, "Camping").category.value)
    }

    @Test fun readsPlainTextNamedAfterTheFile() {
        val b = Book()
        read(b, "\uFEFFBread\r\n\r\nMilk\r\n", "Groceries")
        assertEquals(listOf("Bread", "Milk"), lines(b, "Groceries").map { it.name })
    }

    @Test fun onlyAddsToAnExistingTemplate() {
        val b = Book()
        val t = b.create(Kind.TEMPLATE, "Bag", "sport")
        b.add(t.id, "Towel", "2")
        read(b, "# bag\nCatégorie: Sport\n- towel × 5\n- Shoes\n")
        assertEquals(listOf(Draft("Towel", "2", "After the session"), Draft("Shoes")), lines(b, "Bag"))
    }

    @Test fun anExportOfBeta9WithItemsIsStillRead() {
        val b = Book()
        read(b, "# Travel\n\nCategory: Travel\n\n- [ ] Socks × 3\n\n# Bag\n\nCategory: Sport\n\n- [ ] Towel\n\n# Items: Shopping\n\nCategory: Shopping\nType: items\n\n## Dairy\n\n- Milk × 1 l\n")
        assertEquals(setOf("Travel", "Bag"), b.visible(Kind.TEMPLATE).map { it.name.value }.toSet())
        assertEquals("1 l", b.items.values.single { it.name == "Milk" }.quantity)
    }

    @Test fun fileNamesAreSafeAndNeverTheSame() {
        fun names(vararg names: String, taken: List<String> = emptyList()) = Markdown.fileNames(names.toList(), taken)
        assertEquals(listOf("Été.md", "Bag.md", "bag (2).md", "Bag (3).md"), names("Été", "Bag", "bag", "Bag"))
        assertEquals(listOf("Bag (2).md"), names("Bag", taken = listOf("BAG.md", "other")))
        assertEquals(listOf("Bag (3).md"), names("Bag", taken = listOf("Bag.md", "Bag (2).md")))
        assertEquals(listOf("a-b-c-.md", "template.md", "template (2).md", "_CON.md", "hidden.md"), names("a/b\\c?", "..", "  ", "CON", ".hidden"))
        assertEquals("composed or not, the same", 2, names("Été", "E\u0301te\u0301").toSet().size)
        assertEquals("Été (2).md", names("E\u0301te\u0301", taken = listOf("Été.md")).single())
        val long = names("😀".repeat(200)).single()
        assertTrue(long.toByteArray().size < 200)
        assertFalse(long.removeSuffix(".md").last().isHighSurrogate())
    }

    @Test fun headingsWithoutEntriesAreSkipped() {
        assertTrue(Markdown.parse("# Title\n\n## Empty\n", "f").isEmpty())
    }

    @Test fun sectionsGoThereAndBack() {
        val a = Book()
        val t = a.create(Kind.TEMPLATE, "Week", "shopping")
        a.add(t.id, "Soap", section = "Corner shop")
        a.add(t.id, "Bread")
        a.add(t.id, "Thing")
        val b = Book()
        read(b, export(a).single())
        assertEquals(listOf(Draft("Soap", section = "Corner shop"), Draft("Bread", section = "Bakery"), Draft("Thing")).toSet(), lines(b, "Week").toSet())
        assertEquals(1, b.visible(Kind.TEMPLATE).size)
    }
}
