package io.github.vipemee.frogtick.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.nio.ByteBuffer

/**
 * The backup in the user's own Murena space (docs/DESIGN.md, 7.1): what brings a new phone back to where the
 * former one was, and keeps two phones of one account alike. It is NOT end-to-end encrypted.
 *
 * It holds nothing about the account, the groups, their members or their keys. A list shared with a group is
 * in [shared], written by the phones that are in the group. For them the group is the reference: they never read
 * it back. A phone that is not in the group shows it as a private copy ([Book.copyOf]), whose own changes go to
 * [edits], so that they never pass for the group's.
 *
 * A phone first takes what is here ([Book.absorb]), then adds what it knows ([take]). Both merge by the time of
 * each change. When two times are equal each side keeps its own, so that phones do not answer each other for ever.
 */
class Saved {
    /** A private document: [doc], or only when it was deleted for good ([gone]), or neither once it went into a group. */
    class Place(val since: Stamp, val doc: Doc? = null, val gone: Stamp? = null) {
        val left get() = doc == null && gone == null
    }

    val private = LinkedHashMap<String, Place>()
    val shared = LinkedHashMap<String, Place>()
    val edits = LinkedHashMap<String, Doc>()
    val items = LinkedHashMap<String, Item>()
    val itemTrash = LinkedHashMap<String, Item>()

    /** By a digest of the item's key: what is deleted for good does not leave its name here. */
    val itemsGone = LinkedHashMap<String, Stamp>()
    val categories = LinkedHashMap<String, Category>()

    /** Adds what [book] knows. [groups]: those of the account signed in; lists of any other group are left out. */
    fun take(book: Book, groups: Set<String>) {
        for ((id, d) in book.docs) {
            val group = book.groupOf[id]
            when {
                id in book.copyOf -> takeCopy(book, d)
                group == null -> takePrivate(id, d, book.since[id] ?: NEVER, forGood = d.kind == Kind.LIST || id in book.purged)
                group in groups -> takeShared(id, d, book.since[id] ?: NEVER)
            }
        }
        fun known(k: String) = (items[k] ?: itemTrash[k])?.stamp ?: itemsGone[Book.digest(k)]
        fun put(k: String, item: Item, into: MutableMap<String, Item>) {
            val here = known(k)
            if (here != null && item.stamp <= here) return
            forget(k)
            into[k] = item
        }
        book.items.forEach { (k, item) -> put(k, item, items) }
        book.itemTrash.forEach { (k, item) -> put(k, item, itemTrash) }
        book.itemsGone.forEach { (k, at) ->
            if ((k in items || k in itemTrash) && at > known(k)!!) {
                forget(k)
                itemsGone[Book.digest(k)] = at
            }
        }
        book.categories.values.filter { it.id !in Book.BUILT_IN }.forEach { categories.putIfAbsent(it.id, it) }
    }

    private fun forget(itemKey: String) {
        items.remove(itemKey)
        itemTrash.remove(itemKey)
        itemsGone.remove(Book.digest(itemKey))
    }

    private fun takeCopy(book: Book, d: Doc) {
        val original = book.copyOf.getValue(d.id)
        // Deleting a copy only concerns the phone it is on.
        if (d.id !in book.touched || d.deleted.value || shared[original]?.doc?.covers(d) == true) return
        val mine = d.copy(id = original, deleted = NOT, unshared = NOT)
        edits[original] = edits[original]?.merge(mine) ?: mine
    }

    private fun takeShared(id: String, d: Doc, since: Stamp) {
        val p = private[id]
        if (p != null && (p.since < since || !p.left && p.since == since)) private[id] = Place(since)
        val before = shared[id]
        shared[id] = if (d.deleted.value) {
            if (before == null && p == null || (before?.gone ?: NEVER) >= d.deleted.stamp) return
            Place(NEVER, gone = d.deleted.stamp)
        } else {
            if ((before?.gone ?: NEVER) > d.deleted.stamp) return
            Place(NEVER, before?.doc?.merge(d) ?: d)
        }
    }

    private fun takePrivate(id: String, d: Doc, since: Stamp, forGood: Boolean) {
        val p = private[id]
        if (p != null && p.left && p.since >= since) return // another phone shared it since: see absorb
        // It just came out of its group on this phone. A phone still in there puts the copy back.
        val wasShared = since > NEVER && (p == null || p.left) && shared.remove(id) != null
        edits.remove(id)
        val gone = if (d.deleted.value && forGood) d.deleted.stamp else null
        if (gone != null) {
            if (p == null && !wasShared || p?.doc != null && p.doc.deleted.stamp > gone || (p?.gone ?: NEVER) >= gone) return
            private[id] = Place(maxOf(since, p?.since ?: NEVER), gone = gone)
            shared.remove(id)
        } else {
            if (p?.gone != null && p.gone >= d.deleted.stamp) return
            private[id] = Place(maxOf(since, p?.since ?: NEVER), p?.doc?.merge(d) ?: d)
        }
    }

    fun text(): String {
        fun places(m: Map<String, Place>) = JSONArray().also { a ->
            m.forEach { (id, p) ->
                val o = JSONObject().put("id", id).put("since", Codec.time(p.since))
                p.doc?.let { o.put("doc", Codec.doc(it)) }
                p.gone?.let { o.put("gone", Codec.time(it)) }
                a.put(o)
            }
        }
        fun items(m: Map<String, Item>) = JSONArray().also { a ->
            m.values.forEach {
                a.put(
                    JSONObject().put("name", it.name).put("category", it.category).put("quantity", it.quantity)
                        .put("uses", it.uses).put("section", it.section).put("time", Codec.time(it.stamp)),
                )
            }
        }
        return JSONObject().put("format", FORMAT).put("v", VERSION)
            .put("private", places(private)).put("shared", places(shared))
            .put("edits", JSONArray().also { a -> edits.values.forEach { a.put(Codec.doc(it)) } })
            .put("items", items(items)).put("itemTrash", items(itemTrash)).put("itemsGone", Codec.times(itemsGone))
            .put("categories", JSONArray().also { a -> categories.values.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)) } })
            .toString()
    }

    companion object {
        private const val FORMAT = "FrogTick backup"
        private const val VERSION = 1
        internal val NOT = Reg(false, NEVER)

        /** Throws [SavedUnreadable], which says nothing of the content: other errors would quote it, and end in the journal. */
        fun read(file: ByteArray): Saved {
            val o = try {
                JSONObject(Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString()).also { require(it.getString("format") == FORMAT) }
            } catch (e: Exception) {
                throw SavedUnreadable(newer = false)
            }
            if (o.optInt("v") > VERSION) throw SavedUnreadable(newer = true)
            return try {
                read(o)
            } catch (e: Exception) {
                throw SavedUnreadable(newer = false)
            }
        }

        private fun read(o: JSONObject): Saved {
            require(o.getInt("v") == VERSION)
            val s = Saved()
            fun JSONObject.list(name: String) = getJSONArray(name).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            fun time(a: JSONArray) = Codec.time(a).also { Backup.checkedTime(it.at) }
            fun places(name: String, into: MutableMap<String, Place>) = o.list(name).forEach { p ->
                val id = Backup.checkedId(p.getString("id"))
                val doc = if (p.has("doc")) Backup.checked(Codec.doc(p.getJSONObject("doc"))).also { require(it.id == id) } else null
                into[id] = Place(time(p.getJSONArray("since")), doc, if (p.has("gone")) time(p.getJSONArray("gone")) else null)
            }
            places("private", s.private)
            places("shared", s.shared)
            o.list("edits").map { Backup.checked(Codec.doc(it)) }.forEach { s.edits[it.id] = it }
            fun items(name: String, into: MutableMap<String, Item>) = o.list(name).forEach { i ->
                val item = Item(
                    i.getString("name"), i.getString("category"), i.getString("quantity"), i.getInt("uses"), i.getString("section"),
                    time(i.getJSONArray("time")),
                )
                into[item.category + "\n" + Names.key(item.name)] = item
            }
            items("items", s.items)
            items("itemTrash", s.itemTrash)
            Codec.times(o.getJSONObject("itemsGone"), s.itemsGone)
            s.itemsGone.values.forEach { Backup.checkedTime(it.at) }
            o.list("categories").forEach { s.categories[it.getString("id")] = Category(it.getString("id"), it.getString("name")) }
            return s
        }
    }
}

/** The file is left as it is: [newer] when a later version of FrogTick wrote it, else it is damaged. */
class SavedUnreadable(val newer: Boolean) : IOException(if (newer) "backup of a newer version" else "backup unreadable")

class SavedTooLarge : IOException("backup too large")

/** Takes what the backup says, as it would from a group. Safe to repeat. Documents of a group are never touched. */
fun Book.absorb(s: Saved) {
    s.categories.values.forEach { categories.putIfAbsent(it.id, it) }
    for ((id, p) in s.private) {
        if (id in groupOf || id in copyOf) continue
        val here = docs[id]
        val at = since[id] ?: NEVER
        val saved = p.doc
        when {
            p.left -> if (here != null && p.since >= at) becomeCopy(id)
            saved != null -> place(id, here?.merge(saved) ?: saved)
            here != null && here.deleted.stamp <= p.gone!! -> {
                place(id, here.copy(deleted = Reg(true, p.gone)))
                if (here.kind == Kind.TEMPLATE) purged.add(id)
            }
        }
        if (id in docs && p.since > at) since[id] = p.since
    }
    for (id in s.shared.keys + s.edits.keys + copyOf.values) {
        if (id in groupOf) continue // the group is the reference
        // Brought here by an import, while another phone shares it.
        if (id in docs && since[id] == null && id !in s.private && s.shared[id]?.doc != null) becomeCopy(id)
        val copy = Book.copyId(id)
        val here = docs[id]
        val edits = s.edits[id]
        if (here != null && !here.deleted.value) {
            // Private again on a phone of this account: changes made to the copy join it.
            fun join(d: Doc) = place(id, docs.getValue(id).let { it.merge(d.copy(id = id, deleted = it.deleted, unshared = it.unshared)) })
            edits?.let { join(it) }
            if (copy in copyOf) {
                docs.getValue(copy).let { if (copy in touched && !it.deleted.value) join(it) }
                dropCopy(copy)
            }
            continue
        }
        val shared = s.shared[id]
        val place = s.private[id]
        val incoming = listOfNotNull(shared?.doc, edits).reduceOrNull { a, b -> a.merge(b) }
        when {
            // Deleted for the whole group. What was changed here stays, as a private list.
            shared?.gone != null || shared == null && copy in copyOf && place?.left == true -> if (copy in copyOf) {
                if (copy in touched && !docs.getValue(copy).deleted.value) detach(copy) else hide(copy)
            }
            // The user deleted the list after it came out of the group.
            place?.gone != null && (incoming == null || incoming.newest() <= place.gone) -> if (copy in copyOf && copy !in touched) hide(copy)
            incoming != null && (copy !in docs || copy in copyOf) -> {
                val mine = incoming.copy(id = copy, deleted = Saved.NOT, unshared = Saved.NOT)
                place(copy, docs[copy]?.takeIf { it.deleted != HIDDEN }?.merge(mine) ?: mine)
                copyOf[copy] = id
                if (edits != null || shared?.doc?.covers(docs.getValue(copy)) != true) touched.add(copy) else touched.remove(copy)
            }
        }
    }
    fun known(k: String) = (items[k] ?: itemTrash[k])?.stamp ?: itemsGone[k]
    fun put(k: String, item: Item, into: MutableMap<String, Item>) {
        val here = known(k)
        if (here != null && item.stamp <= here) return
        listOf(items, itemTrash, itemsGone).forEach { it.remove(k) }
        into[k] = item
        clock = maxOf(clock, item.stamp.at)
    }
    s.items.forEach { (k, item) -> put(k, item, items) }
    s.itemTrash.forEach { (k, item) -> put(k, item, itemTrash) }
    if (s.itemsGone.isNotEmpty()) for (k in items.keys + itemTrash.keys) {
        val gone = s.itemsGone[Book.digest(k)] ?: continue
        if (gone <= known(k)!!) continue
        items.remove(k)
        itemTrash.remove(k)
        itemsGone[k] = gone
    }
}

private fun Book.place(id: String, d: Doc) {
    // In the trash again after a restore: it is offered there again.
    if (docs[id]?.deleted != d.deleted) purged.remove(id)
    docs[id] = d
    clock = maxOf(clock, d.newest().at, d.deleted.stamp.at, d.unshared.stamp.at, d.kept.stamp.at)
    categories.getOrPut(d.category.value) { Category(d.category.value, d.categoryName.value) }
}

private val HIDDEN = Reg(true, NEVER)

/** Gone with the list it is a copy of. It stays in the book, unseen: a screen may show it at this moment. */
private fun Book.hide(copy: String) {
    if (docs.getValue(copy).deleted.value) return
    docs[copy] = docs.getValue(copy).copy(deleted = HIDDEN)
    purged.add(copy)
}

/** Another phone of this account shared it with a group. */
private fun Book.becomeCopy(id: String) {
    val d = docs.remove(id)!!
    val copy = Book.copyId(id)
    sortOf.remove(id)?.let { sortOf[copy] = it }
    listOf(imported, purged).forEach { it.remove(id) }
    since.remove(id)
    if (d.deleted.value) return
    val mine = d.copy(id = copy, deleted = Saved.NOT, unshared = Saved.NOT)
    docs[copy] = docs[copy]?.merge(mine) ?: mine
    copyOf[copy] = id
    moved[id] = copy
    touched.add(copy) // looked at more closely when the shared one is read
}

/** The backup file. [tag] changes with each version of it. */
interface SavedFile {
    /** Null when there is none; throws when that is not certain. */
    fun tag(): String?
    fun read(): ByteArray
    /** Replaces the version [tag] and no other (null: only if there is no file). Returns the new tag if known. */
    fun write(data: ByteArray, tag: String?): String?

    class Changed : IOException("the backup changed meanwhile")
}

/** Reads, merges, and writes only when something is new. [tag] and [mark]: what the last round left. */
class SavedSync(
    private val book: Book,
    private val groups: Set<String>,
    private val file: SavedFile,
    var tag: String?,
    var mark: String?,
    private val maxBytes: Int,
) {
    /** What to absorb on the phone, or null when nothing changed on either side. */
    fun run(): Saved? {
        repeat(ATTEMPTS) {
            val current = file.tag()
            if (current != null && current == tag && mark == mark()) return null
            val saved = if (current == null) Saved() else Saved.read(file.read())
            val before = saved.text()
            book.absorb(saved)
            saved.take(book, groups)
            val after = saved.text()
            var now = current
            if (current == null || after != before) {
                val data = after.toByteArray()
                if (data.size > maxBytes) throw SavedTooLarge()
                try {
                    now = file.write(data, current)
                } catch (e: SavedFile.Changed) {
                    return@repeat // another phone was faster: once more with what it wrote
                }
            }
            book.absorb(saved)
            tag = now
            mark = mark()
            return saved
        }
        throw SavedFile.Changed()
    }

    private fun mark() = Book.digest(Saved().also { it.take(book, groups) }.text())

    private companion object {
        const val ATTEMPTS = 4
    }
}
