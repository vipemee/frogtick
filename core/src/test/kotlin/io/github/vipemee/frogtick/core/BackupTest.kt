package io.github.vipemee.frogtick.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

class BackupTest {
    private var t = 1000L
    private fun book(member: Char = 'a') = Book(member.toString().repeat(32)) { t++ }
    private fun file(b: Book) = Backup.export(b).toByteArray()
    private fun move(from: Book, into: Book) = Backup.restore(into, Backup.read(file(from)))
    private fun lists(b: Book) = b.visible(Kind.LIST).map { it.name.value }
    private val group = "9".repeat(32)

    /** An export does not tell when an item changed. */
    private fun Map<String, Item>.plain() = mapValues { it.value.copy(stamp = NEVER) }

    @Test fun everythingTravelsInReadableText() {
        val a = book().apply { seedProvided("en") }
        val l = a.create(Kind.LIST, "Été", a.addCategory("Camping").id)
        a.add(l.id, "Lampe", "2")
        a.setChecked(l.id, a.add(l.id, "Tente")!!.id, true)
        a.delete(a.create(Kind.TEMPLATE, "Old", "other").id)
        a.remember("Gone", "shopping", "")
        a.forget(a.items.values.first { it.name == "Gone" })
        assertTrue("Lampe" in Backup.export(a))
        val b = book('b')
        move(a, b)
        assertEquals(a.docs, b.docs)
        assertEquals(a.items.plain(), b.items.plain())
        assertEquals(a.itemTrash.plain(), b.itemTrash.plain())
        assertEquals(a.categories, b.categories)
        assertEquals("b".repeat(32), b.memberId)
        // A second time changes nothing, and what is written next is later than all that came.
        val before = Codec.book(b)
        move(a, b)
        assertEquals(before, Codec.book(b))
        assertTrue(b.tick().at > a.clock - 1)
    }

    @Test fun nothingAboutTheGroupsOrThePhoneIsWritten() {
        val a = book()
        a.share(a.create(Kind.LIST, "Week", "shopping").id, group)
        val text = Backup.export(a)
        assertFalse(group in text)
        assertEquals(setOf("format", "v", "docs", "items", "itemTrash", "purged", "categories"), JSONObject(text).keySet())
    }

    @Test fun aBadFileIsRefused() {
        val a = book()
        val l = a.create(Kind.LIST, "Week", "shopping")
        a.add(l.id, "Milk")
        val good = Backup.export(a)
        Backup.read(("\uFEFF" + good).toByteArray())
        fun refused(file: ByteArray) {
            assertThrows(Exception::class.java) { Backup.read(file) }
        }
        listOf(
            "", "{}", "[]", "# Travel\n- [ ] Socks", good.dropLast(good.length / 2),
            good.replace("FrogTick export", "Something else"), good.replace("\"v\": 1", "\"v\": 2"),
            good.replace(l.id, "../" + l.id.drop(3)), good.replace("LIST", "OTHER"),
            good.replace(l.name.stamp.at.toString(), Long.MAX_VALUE.toString()), good.replace(l.name.stamp.at.toString(), "-5"),
        ).forEach {
            assertNotEquals(good, it)
            refused(it.toByteArray())
        }
        refused(good.toByteArray().also { it[good.indexOf("Milk")] = 0xFF.toByte() })
        refused(old)
    }

    /** Written by the code of 0.1.0-beta6. */
    private val old = javaClass.getResource("/beta6-export.ftx")!!.readBytes()

    @Test fun anEncryptedExportOfBeta6IsRead() {
        assertTrue(Backup.isEncrypted(old))
        assertFalse(Backup.isEncrypted(file(book())))
        assertThrows(AEADBadTagException::class.java) { Backup.read(old, "wrong".toCharArray()) }
        assertThrows(Exception::class.java) { Backup.read(old.copyOf(20), "old passphrase".toCharArray()) }
        val b = book('b').apply { seedProvided("en") }
        Backup.restore(b, Backup.read(old, "old passphrase".toCharArray()))
        assertEquals(setOf("Été", "Week"), lists(b).toSet())
        val camping = b.docs.values.single { it.name.value == "Été" }
        assertEquals(listOf("Lamp"), camping.picked().map { it.name.value })
        assertEquals("2", camping.toPick().single().quantity.value)
        assertEquals("Camping", b.categories.getValue(camping.category.value).name)
        assertEquals(3, b.visible(Kind.TEMPLATE).size)
        assertEquals(listOf("Old"), b.trashedTemplates().map { it.name.value })
        assertTrue(b.itemTrash.values.any { it.name == "Gone" })
        assertTrue(b.groupOf.isEmpty())
    }

    @Test fun aSharedListImportedBeforeJoiningIsReplacedByTheSharedOne() {
        val a = book()
        val l = a.create(Kind.LIST, "Week", "shopping")
        a.add(l.id, "Milk")
        a.share(l.id, group)
        val b = book('b')
        move(a, b)
        assertEquals(listOf("Week"), lists(b))
        assertTrue("private until it joins", b.groupOf.isEmpty())
        a.add(l.id, "Bread")
        val again = Codec.book(Codec.book(b)) // the app was closed in between
        assertTrue(again.receive(a.docs.getValue(l.id), group))
        assertEquals("not twice", listOf("Week"), lists(again))
        assertEquals(group, again.groupOf[l.id])
        assertEquals(2, again.docs.getValue(l.id).active().size)
    }

    @Test fun whatWasChangedInAnImportedListStaysPrivate() {
        val a = book()
        val l = a.create(Kind.LIST, "Week", "shopping")
        a.share(l.id, group)
        val b = book('b')
        move(a, b)
        b.add(l.id, "Surprise")
        b.receive(a.docs.getValue(l.id), group)
        assertTrue(b.docs.getValue(l.id).active().isEmpty())
        val mine = b.visible(Kind.LIST).single { it.id != l.id }
        assertEquals("Surprise", mine.active().single().name.value)
        assertFalse(mine.id in b.groupOf)
    }

    @Test fun anImportDoesNotChangeWhatAGroupSees() {
        val a = book()
        val l = a.create(Kind.LIST, "Week", "shopping")
        a.share(l.id, group)
        val b = book('b')
        b.receive(a.docs.getValue(l.id), group)
        val before = b.docs.getValue(l.id)
        // a leaves the group, then deletes its own copy.
        a.leaveGroup(group)
        a.delete(l.id)
        move(a, b)
        assertEquals(before, b.docs.getValue(l.id))
        assertEquals(group, b.groupOf[l.id])
    }

    @Test fun anImportedListCanBeSharedWithThePhoneItCameFrom() {
        val a = book()
        val l = a.create(Kind.LIST, "Week", "shopping")
        a.add(l.id, "Milk")
        val b = book('b')
        move(a, b)
        val shared = b.share(l.id, group)
        assertNotEquals(l.id, shared)
        assertEquals(listOf("Week"), lists(b))
        assertTrue(a.receive(b.docs.getValue(shared), group))
        assertEquals(group, a.groupOf[shared])
        assertFalse("a's own list stays private", l.id in a.groupOf)
        // And the other way round.
        a.share(l.id, group)
        assertTrue(b.receive(a.docs.getValue(l.id), group))
        assertEquals(2, lists(b).size)
    }

    @Test fun aLargeBookIsWithinTheDefaultLimit() {
        val b = book()
        repeat(200) { n ->
            val l = b.create(Kind.LIST, "List $n", "other")
            repeat(60) { b.add(l.id, "Item number $it of the list $n", "2 kg", "Vegetables") }
        }
        assertTrue(file(b).size < 32 * 1024 * 1024)
        assertEquals(b.docs, Backup.read(file(b)).docs)
    }
}
