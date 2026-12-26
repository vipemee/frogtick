package io.github.vipemee.frogtick.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeFiles : GroupFiles {
    val data = LinkedHashMap<String, ByteArray>()
    private var version = 0
    private val tags = HashMap<String, String>()
    override fun list(folder: String) = data.keys.filter { it.startsWith("$folder/") }
        .map { it.removePrefix("$folder/").substringBefore('/') }.distinct()
        .map { it to (tags["$folder/$it"] ?: "d") }
    override fun get(path: String) = data.getValue(path)
    override fun put(path: String, data: ByteArray) {
        this.data[path] = data
        tags[path] = "v${++version}"
    }
    override fun mkdir(folder: String) {}
}

private class Keys(override var epoch: Long = 1, val known: MutableSet<Long> = mutableSetOf(1)) : GroupKeys {
    override fun key(epoch: Long) = if (epoch in known) ByteArray(32) { epoch.toByte() } else null
}

class ListSyncTest {
    private var t = 1000L
    private fun book(c: Char) = Book(c.toString().repeat(32)) { t++ }
    private val files = FakeFiles()
    private fun sync(b: Book, k: Keys, m: SyncMemory) = ListSync(b, "g", files, k, m).run()

    @Test fun sharedListsTravelEncryptedAndMerge() {
        val a = book('a')
        val b = book('b')
        val ka = Keys()
        val kb = Keys()
        val ma = SyncMemory()
        val mb = SyncMemory()
        val l = a.create(Kind.LIST, "Secret shop", "shopping")
        a.add(l.id, "Potatoes")
        val private = a.create(Kind.LIST, "Diary", "other")
        a.share(l.id, "g")
        assertEquals(1, sync(a, ka, ma).sent)
        assertFalse(files.data.values.any { String(it, Charsets.ISO_8859_1).contains("Potatoes") })
        assertFalse(files.data.keys.any { it.contains(private.id) })
        assertEquals(1, sync(b, kb, mb).received)
        val e = b.docs.getValue(l.id).active().single()
        b.setChecked(l.id, e.id, true)
        sync(b, kb, mb)
        sync(a, ka, ma)
        assertTrue(a.docs.getValue(l.id).active().single().checked.value)
        sync(b, kb, mb)
        sync(a, ka, ma)
        assertEquals("settles", 0, sync(a, ka, ma).sent + sync(b, kb, mb).sent)
    }

    @Test fun newEpochRewritesAndNewcomerReads() {
        val a = book('a')
        val ka = Keys()
        val ma = SyncMemory()
        val l = a.create(Kind.LIST, "Trip", "travel")
        a.share(l.id, "g")
        sync(a, ka, ma)
        val c = book('c')
        val kc = Keys(2, mutableSetOf(2))
        val mc = SyncMemory()
        assertEquals(1, sync(c, kc, mc).unreadable)
        ka.epoch = 2
        ka.known.add(2)
        assertEquals(1, sync(a, ka, ma).sent)
        assertEquals(1, sync(c, kc, mc).received)
    }

    @Test fun aMovedFileIsIgnored() {
        val a = book('a')
        val l = a.create(Kind.LIST, "Trip", "travel")
        a.share(l.id, "g")
        sync(a, Keys(), SyncMemory())
        val (path, bytes) = files.data.entries.first().toPair()
        files.data.clear()
        files.put(path.replace(a.memberId, "d".repeat(32)), bytes)
        val b = book('b')
        assertEquals(1, sync(b, Keys(), SyncMemory()).unreadable)
        assertTrue(b.docs.isEmpty())
    }

    @Test fun stopSharingLeavesACopyToTheOthers() {
        val a = book('a')
        val b = book('b')
        val ka = Keys()
        val kb = Keys()
        val ma = SyncMemory()
        val mb = SyncMemory()
        val l = a.create(Kind.LIST, "Trip", "travel")
        a.share(l.id, "g")
        sync(a, ka, ma)
        sync(b, kb, mb)
        a.withdraw(l.id)
        sync(a, ka, ma)
        assertNull(a.groupOf[l.id])
        sync(b, kb, mb)
        assertNull(b.groupOf[l.id])
        assertEquals(1, b.visible(Kind.LIST).size)
        a.share(l.id, "g")
        a.add(l.id, "Hat")
        sync(a, ka, ma)
        sync(b, kb, mb)
        assertEquals("g", b.groupOf[l.id])
        assertEquals(1, b.docs.getValue(l.id).active().size)
    }
}
