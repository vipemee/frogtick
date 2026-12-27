package io.github.vipemee.frogtick.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The backup file on a server, where another phone may be faster. */
private class OneFile : SavedFile {
    var data: ByteArray? = null
    var version = 0
    var writes = 0
    var reads = 0
    var offline = false
    var before: () -> Unit = {}
    override fun tag(): String? {
        if (offline) throw IOException("offline")
        return data?.let { "v$version" }
    }
    override fun read(): ByteArray = data!!.also { reads++ }
    override fun write(data: ByteArray, tag: String?): String? {
        before()
        if (tag() != tag) throw SavedFile.Changed()
        this.data = data
        writes++
        return "v${++version}"
    }
    val text get() = String(data!!)
}

class SavedTest {
    private var t = 1000L
    private val server = OneFile()

    private inner class Phone(name: Char, val groups: Set<String> = setOf("g"), language: String = "en") {
        val book = Book(name.toString().repeat(32)) { t++ }.apply { seedProvided(language) }
        private var tag: String? = null
        private var mark: String? = null
        fun sync(limit: Int = 1_000_000) = SavedSync(book, groups, server, tag, mark, limit).let {
            it.run()
            tag = it.tag
            mark = it.mark
        }
        fun lists() = book.visible(Kind.LIST).map { it.name.value }.sorted()
        fun names(id: String) = book.docs.getValue(id).active().map { it.name.value }.sorted()
        fun list(name: String, vararg items: String) = book.create(Kind.LIST, name, "shopping").id.also { l -> items.forEach { book.add(l, it) } }
        /** The files of a group carry the whole document. */
        fun gets(id: String, from: Phone) = book.receive(from.book.docs.getValue(id), "g")
        fun onlyCopy() = book.visible(Kind.LIST).single { it.id in book.copyOf }.id
    }

    /** Both have nothing left to say. */
    private fun quiet(vararg phones: Phone) {
        repeat(3) { phones.forEach { it.sync() } }
        val before = server.writes
        phones.forEach { it.sync() }
        assertEquals("settled", before, server.writes)
    }

    @Test fun aNewPhoneGetsEverythingBack() {
        val a = Phone('a')
        val l = a.list("Week", "Milk")
        a.book.setChecked(l, a.book.docs.getValue(l).active().single().id, true)
        val garden = a.book.addCategory("Garden")
        a.book.remember("Seeds", garden.id, "3")
        a.book.delete(a.book.create(Kind.TEMPLATE, "Old", "other").id)
        a.book.delete(Provided.templates[0].id)
        a.sync()
        val b = Phone('b')
        b.sync()
        assertEquals(a.book.docs[l], b.book.docs[l])
        assertEquals(1, b.book.docs.getValue(l).picked().size)
        assertEquals(a.book.items, b.book.items)
        assertEquals("Garden", b.book.categories.getValue(garden.id).name)
        assertEquals("provided templates are not doubled", 2, b.book.visible(Kind.TEMPLATE).size)
        assertEquals(setOf("Old", "Travel"), b.book.trashedTemplates().map { it.name.value }.toSet())
        assertEquals("an empty phone only read", 1, server.writes)
        quiet(a, b)
    }

    @Test fun nothingIsSentWhenNothingChanged() {
        val a = Phone('a')
        a.list("Week")
        repeat(5) { a.sync() }
        assertEquals(1, server.writes)
        assertEquals(0, server.reads)
    }

    @Test fun twoPhonesStayAlike() {
        val a = Phone('a')
        val b = Phone('b', language = "fr")
        val l = a.list("Week", "Milk", "Bread")
        a.sync()
        b.sync()
        val milk = b.book.docs.getValue(l).active().first { it.name.value == "Milk" }
        b.book.setChecked(l, milk.id, true)
        b.book.add(l, "Tea")
        a.book.add(l, "Tea")
        a.book.remove(l, a.book.docs.getValue(l).active().first { it.name.value == "Bread" }.id)
        val gone = a.list("Gone")
        quiet(a, b)
        assertEquals(listOf("Milk", "Tea"), b.names(l))
        assertEquals(a.book.docs[l], b.book.docs[l])
        b.book.delete(gone)
        quiet(a, b)
        assertEquals(listOf("Week"), a.lists())
        assertEquals(3, a.book.visible(Kind.TEMPLATE).size)
        assertEquals(3, b.book.visible(Kind.TEMPLATE).size)
    }

    @Test fun deletedForGoodIsDeletedEverywhereAndLeavesNoWords() {
        val a = Phone('a')
        val b = Phone('b')
        val template = a.book.create(Kind.TEMPLATE, "Secret plan", "other").id
        a.book.add(template, "Balloon")
        val list = a.list("Party", "Candles")
        quiet(a, b)
        assertTrue("Balloon" in b.book.items.values.map { it.name })
        a.book.delete(template)
        a.book.delete(list)
        a.book.items.values.filter { it.name in listOf("Balloon", "Candles") }.forEach { a.book.forget(it) }
        quiet(a, b)
        assertEquals(listOf(template), b.book.trashedTemplates().map { it.id })
        assertEquals(2, b.book.itemTrash.size)
        a.book.emptyTrash()
        quiet(a, b)
        assertTrue(b.book.trashedTemplates().isEmpty())
        assertTrue(b.book.itemTrash.isEmpty())
        assertTrue(b.lists().isEmpty())
        for (word in listOf("Secret plan", "Balloon", "Party", "Candles")) assertFalse(word, word.lowercase() in server.text.lowercase())
        // Used again, they are back.
        b.book.remember("Balloon", "other", "")
        b.book.restore(template)
        quiet(a, b)
        assertEquals("Balloon", a.book.items.values.single { it.name == "Balloon" }.name)
        assertTrue(a.book.visible(Kind.TEMPLATE).any { it.name.value == "Secret plan" })
    }

    @Test fun anItemRenamedOrRestoredFollows() {
        val a = Phone('a')
        val b = Phone('b')
        a.book.remember("Sock", "travel", "2")
        quiet(a, b)
        a.book.editItem(a.book.items.values.single(), "Socks", setOf("travel", "sport"), "3", "Bag")
        quiet(a, b)
        assertEquals(a.book.items.toMap(), b.book.items.toMap())
        assertEquals(2, b.book.items.size)
        val key = b.book.forget(b.book.items.values.first())
        quiet(a, b)
        assertEquals(1, a.book.itemTrash.size)
        a.book.restoreItem(key)
        quiet(a, b)
        assertEquals(2, b.book.items.size)
    }

    @Test fun whoComesSecondReadsAgainAndNothingIsLost() {
        val a = Phone('a')
        val b = Phone('b')
        a.list("From a")
        b.list("From b")
        server.before = {
            server.before = {}
            b.sync()
        }
        a.sync()
        assertEquals(listOf("From a", "From b"), a.lists())
        b.sync()
        assertEquals(a.lists(), b.lists())
        // Always too late: it gives up without writing.
        a.list("More")
        server.before = { server.version++ }
        assertThrows(SavedFile.Changed::class.java) { a.sync() }
        server.before = {}
        quiet(a, b)
        assertEquals(3, b.lists().size)
    }

    @Test fun whatCannotBeReadIsLeftAlone() {
        val a = Phone('a')
        a.list("Week", "Milk")
        a.sync()
        val good = server.data!!
        val newer = JSONObject(server.text).put("v", 2).toString().toByteArray()
        val otherIds = server.text.replace("\"id\":\"", "\"id\":\"../").toByteArray()
        val bad = listOf(
            good.copyOf(good.size / 2), ByteArray(0), "null".toByteArray(), "{}".toByteArray(),
            Backup.export(a.book).toByteArray(), byteArrayOf(-1, -2), otherIds, newer,
        )
        for (file in bad) {
            server.data = file
            server.version++
            val b = Phone('b')
            b.list("Local")
            val before = Codec.book(b.book)
            val e = assertThrows(SavedUnreadable::class.java) { b.sync() }
            assertEquals(file === newer, e.newer)
            assertNull("no word of the content", e.cause)
            assertFalse("Milk" in e.message!!)
            assertTrue(server.data === file)
            assertEquals(before, Codec.book(b.book))
        }
        server.data = good
        server.version++
        server.offline = true
        assertThrows(IOException::class.java) { Phone('b').sync() }
        server.offline = false
        assertTrue(server.data === good)
        a.list("Another")
        assertThrows(SavedTooLarge::class.java) { a.sync(limit = 100) }
        assertTrue(server.data === good)
    }

    @Test fun aSharedListIsSavedAsAMarkedCopyWithoutTheGroup() {
        val group = "0123456789abcdef".repeat(2)
        val a = Phone('a', setOf(group))
        val l = a.list("Week", "Milk")
        a.sync()
        a.book.share(l, group)
        a.sync()
        assertFalse(group in server.text)
        assertEquals(setOf("format", "v", "private", "shared", "edits", "items", "itemTrash", "itemsGone", "categories"), JSONObject(server.text).keySet())
        assertEquals(l, JSONObject(server.text).getJSONArray("shared").getJSONObject(0).getString("id"))
        val c = Phone('c', emptySet())
        c.sync()
        assertEquals(listOf("Week"), c.lists())
        val copy = c.onlyCopy()
        assertEquals(l, c.book.copyOf[copy])
        assertEquals(listOf("Milk"), c.names(copy))
        assertTrue(c.book.groupOf.isEmpty())
        // It follows the group's list, and what is changed in it never reaches that list.
        a.book.add(l, "Bread")
        c.book.add(copy, "Surprise")
        c.book.setChecked(copy, c.book.docs.getValue(copy).active().single { it.name.value == "Milk" }.id, true)
        quiet(a, c)
        assertEquals(listOf("Bread", "Milk", "Surprise"), c.names(copy))
        assertEquals(listOf("Bread", "Milk"), a.names(l))
        assertTrue(a.book.docs.getValue(l).picked().isEmpty())
        // A third phone sees one list, with both.
        val d = Phone('d', emptySet())
        d.sync()
        assertEquals(listOf("Week"), d.lists())
        assertEquals(listOf("Bread", "Milk", "Surprise"), d.names(copy))
        // The same words added on both sides are one entry.
        a.book.add(l, "Surprise")
        quiet(a, c, d)
        assertEquals(3, c.names(copy).size)
        val again = Codec.book(Codec.book(c.book))
        assertEquals(c.book.docs[copy], again.docs[copy])
        assertEquals(c.book.copyOf, again.copyOf)
        assertEquals(c.book.touched, again.touched)
    }

    @Test fun joiningTheGroupReplacesTheCopy() {
        for (changed in listOf(false, true)) {
            server.data = null
            val a = Phone('a')
            val l = a.list("Week", "Milk")
            a.book.share(l, "g")
            a.sync()
            val c = Phone('c')
            c.sync()
            if (changed) c.book.add(c.onlyCopy(), "Surprise")
            a.book.add(l, "Bread")
            assertTrue(c.gets(l, a))
            assertEquals("g", c.book.groupOf[l])
            assertTrue(c.book.copyOf.isEmpty())
            assertEquals(listOf("Bread", "Milk"), c.names(l))
            quiet(a, c)
            assertEquals(if (changed) 2 else 1, c.lists().size)
            if (changed) {
                val mine = c.book.visible(Kind.LIST).single { it.id != l }
                assertEquals(listOf("Milk", "Surprise"), c.names(mine.id))
                assertFalse(mine.id in c.book.groupOf)
                assertEquals("private on the other phone too", 2, a.lists().size)
            }
            assertEquals(listOf("Bread", "Milk"), a.names(l))
        }
    }

    @Test fun aListSharedByMyOtherPhoneIsNotDoubled() {
        val a = Phone('a')
        val b = Phone('b')
        val l = a.list("Week", "Milk")
        quiet(a, b)
        // b is offline and goes on with the list, while a shares it.
        b.book.add(l, "Offline")
        a.book.share(l, "g")
        a.sync()
        b.sync()
        val copy = b.onlyCopy()
        assertEquals(1, b.lists().size)
        assertEquals(l, b.book.copyOf[copy])
        assertEquals(copy, b.book.here(l))
        assertEquals(listOf("Milk", "Offline"), b.names(copy))
        quiet(a, b)
        assertEquals("never in the group's list", listOf("Milk"), a.names(l))
        // Private again: one list on both, with what was added.
        a.book.withdraw(l)
        a.book.makePrivate(l)
        quiet(a, b)
        assertEquals(listOf("Week"), b.lists())
        assertEquals(listOf("Milk", "Offline"), a.names(l))
        assertEquals(a.book.docs[l], b.book.docs[l])
        assertTrue(b.book.copyOf.isEmpty())
        assertEquals(l, b.book.here(copy))
        // And shared once more.
        a.book.share(l, "g")
        quiet(a, b)
        assertEquals(1, b.book.copyOf.size)
        assertEquals(listOf("Week"), b.lists())
    }

    @Test fun theGroupMayBeFasterThanTheBackup() {
        val a = Phone('a')
        val b = Phone('b')
        val l = a.list("Week", "Milk")
        quiet(a, b)
        a.book.share(l, "g")
        assertTrue(b.gets(l, a))
        assertEquals(listOf("Week"), b.lists())
        quiet(a, b)
        assertEquals("g", b.book.groupOf[l])
        assertEquals(listOf("Week"), b.lists())
    }

    @Test fun afterLeavingEachPhoneKeepsWhatItHas() {
        val a = Phone('a')
        val b = Phone('b')
        val l = a.list("Week", "Milk")
        a.book.share(l, "g")
        b.gets(l, a)
        quiet(a, b)
        val ofTheGroup = b.book.docs.getValue(l)
        // Only a leaves: the same list is private there, and still shared on b.
        a.book.leaveGroup("g")
        a.book.add(l, "Private")
        quiet(a, b)
        assertEquals(listOf("Milk"), b.names(l))
        assertEquals("g", b.book.groupOf[l])
        assertEquals(listOf("Milk", "Private"), a.names(l))
        // Both are out: one list.
        b.book.leaveGroup("g")
        quiet(a, b)
        assertEquals(a.book.docs[l], b.book.docs[l])
        val c = Phone('c')
        c.sync()
        assertEquals(listOf("Week"), c.lists())
        // Deleted: it does not come back from the former copy.
        a.book.delete(l)
        quiet(a, b)
        val d = Phone('d')
        d.sync()
        assertTrue(d.lists().isEmpty())
        assertFalse("\"name\":[\"Week\"" in server.text)
        // Back in the group, its list is shown again.
        assertTrue(b.book.receive(ofTheGroup, "g"))
        assertEquals("g", b.book.groupOf[l])
        assertEquals(listOf("Week"), b.lists())
    }

    @Test fun aListDeletedForTheGroupTakesItsCopyAlong() {
        val a = Phone('a')
        val plain = a.list("Plain", "Milk")
        val used = a.list("Used", "Milk")
        a.book.share(plain, "g")
        a.book.share(used, "g")
        a.sync()
        val c = Phone('c', emptySet())
        c.sync()
        c.book.add(c.book.visible(Kind.LIST).single { it.name.value == "Used" }.id, "Mine")
        a.book.delete(plain)
        a.book.delete(used)
        quiet(a, c)
        val left = c.book.visible(Kind.LIST).single()
        assertEquals("Used", left.name.value)
        assertFalse(left.id in c.book.copyOf)
        assertEquals(listOf("Milk", "Mine"), c.names(left.id))
        // The deletion is undone: the copy is there again.
        a.book.restore(plain)
        quiet(a, c)
        assertEquals(listOf("Plain", "Used"), c.lists())
    }

    @Test fun deletingACopyOnlyConcernsThatPhone() {
        val a = Phone('a')
        val l = a.list("Week", "Milk")
        a.book.share(l, "g")
        a.sync()
        val c = Phone('c', emptySet())
        c.sync()
        c.book.delete(c.onlyCopy())
        a.book.add(l, "Bread")
        quiet(a, c)
        assertTrue(c.lists().isEmpty())
        val d = Phone('d', emptySet())
        d.sync()
        assertEquals(listOf("Week"), d.lists())
        assertEquals(listOf("Week"), a.lists())
    }

    @Test fun sharingACopySharesAListOfItsOwn() {
        val a = Phone('a')
        val l = a.list("Week", "Milk")
        a.book.share(l, "g")
        a.sync()
        val c = Phone('c', setOf("h"))
        c.sync()
        val shared = c.book.share(c.onlyCopy(), "h")
        assertTrue(shared != l && shared !in c.book.copyOf)
        quiet(a, c)
        assertEquals(listOf("Week"), c.lists())
        assertEquals("h", c.book.groupOf[shared])
        assertEquals("g", a.book.groupOf[l])
    }

    @Test fun listsOfAnotherAccountsGroupAreLeftOut() {
        val a = Phone('a', emptySet())
        val l = a.list("Private", "Milk")
        val paused = a.list("Of the other account", "Bread")
        a.book.share(paused, "elsewhere")
        a.sync()
        assertTrue(l in server.text)
        assertFalse(paused in server.text)
        assertFalse("Of the other account" in server.text)
    }

    @Test fun anOldImportJoinsTheCopyAndLosesNothingOfIt() {
        val a = Phone('a')
        val l = a.list("Week", "Milk")
        val export = Backup.export(a.book)
        a.book.share(l, "g")
        a.book.add(l, "Bread")
        a.sync()
        val c = Phone('c', emptySet()) // a is lost
        Backup.restore(c.book, Backup.read(export.toByteArray()))
        c.sync()
        c.sync()
        assertEquals(listOf("Week"), c.lists())
        assertEquals(listOf("Bread", "Milk"), c.names(c.onlyCopy()))
        assertTrue("Bread" in server.text)
        assertEquals(l, c.book.copyOf.values.single())
    }

    @Test fun aBookOfBeta9IsRead() {
        val old = JSONObject(Codec.book(Phone('a').apply { list("Week", "Milk") }.book))
        listOf("since", "copyOf", "touched", "itemTimes", "itemsGone").forEach { old.remove(it) }
        val b = Codec.book(old.toString())
        assertEquals(NEVER, b.items.values.single().stamp)
        assertEquals(1, b.visible(Kind.LIST).size)
    }
}
