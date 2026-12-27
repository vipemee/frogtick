package io.github.vipemee.frogtick.core

import java.security.MessageDigest
import java.util.UUID

/** Everything one phone holds. [groupOf] (document to group) never leaves the phone. */
class Book(
    var memberId: String = newId(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    val docs = LinkedHashMap<String, Doc>()
    val items = LinkedHashMap<String, Item>()
    val categories = LinkedHashMap<String, Category>()

    /** Deleted items, kept until restored or the trash is emptied. Same keys as [items]. */
    val itemTrash = LinkedHashMap<String, Item>()

    /** Deleted documents no longer offered in the trash. The deletion marker itself stays, for sync. */
    val purged = HashSet<String>()

    /** Private documents that came from an export: another phone has them under the same id, and may share them. */
    val imported = HashSet<String>()

    /** The sort chosen for a document, on this phone only. */
    val sortOf = HashMap<String, Sort>()
    val groupOf = HashMap<String, String>()
    var clock = 0L

    init {
        BUILT_IN.forEach { categories[it] = Category(it, it) }
    }

    fun tick(): Stamp {
        clock = maxOf(now(), clock + 1)
        return Stamp(clock, memberId)
    }

    private fun <T> reg(value: T) = Reg(value, tick())

    fun addCategory(name: String): Category {
        val key = Names.key(name)
        require(key.isNotEmpty())
        categories.values.firstOrNull { Names.key(it.name) == key }?.let { return it }
        return Category("c:$key", name.trim()).also { categories[it.id] = it }
    }

    // ── lists and templates ────────────────────────────────────────────────

    fun create(kind: Kind, name: String, category: String, from: Doc? = null): Doc {
        require(name.isNotBlank())
        val doc = Doc(
            id = newId(), kind = kind, name = reg(name.trim()), category = reg(category),
            categoryName = reg(categories[category]?.name ?: category),
            deleted = reg(false), unshared = reg(false),
        )
        docs[doc.id] = doc
        from?.active()?.sortedBy { it.order }?.forEach { add(doc.id, it.name.value, it.quantity.value, it.section.value) }
        from?.let { f -> sortOf[f.id]?.let { sortOf[doc.id] = it } }
        return docs.getValue(doc.id)
    }

    /** A copy as a template, without the ticks. */
    fun saveAsTemplate(docId: String, name: String): Doc {
        val d = docs.getValue(docId)
        return create(Kind.TEMPLATE, name, d.category.value, d)
    }

    fun rename(docId: String, name: String) {
        if (name.isBlank()) return
        update(docId) { it.copy(name = reg(name.trim())) }
    }

    fun delete(docId: String) = update(docId) { it.copy(deleted = reg(true)) }

    fun restore(docId: String) {
        purged.remove(docId)
        update(docId) { it.copy(deleted = reg(false)) }
    }

    fun trashedTemplates(): List<Doc> =
        docs.values.filter { it.kind == Kind.TEMPLATE && it.deleted.value && it.id !in purged }

    fun emptyTrash() {
        purged.addAll(trashedTemplates().map { it.id })
        itemTrash.clear()
    }

    fun visible(kind: Kind): List<Doc> = docs.values.filter { it.kind == kind && !it.deleted.value }

    // ── provided templates ─────────────────────────────────────────────────

    /**
     * Puts the provided templates that were never here into the book, as ordinary templates. Their
     * stamp is the oldest possible, so that any change made to them, here or in an imported export,
     * wins over a freshly seeded one. Deleted ones stay deleted. Returns true when something was added.
     */
    fun seedProvided(lang: String): Boolean {
        val missing = Provided.templates.filter { it.id !in docs }
        missing.forEach { docs[it.id] = provided(it, lang) { Stamp(0, "") } }
        // Templates seeded before sections existed get them, unless one was ever set or cleared.
        var completed = false
        Provided.templates.forEach { t ->
            val d = docs.getValue(t.id)
            val filled = d.entries.mapValues { (_, e) ->
                val place = if (e.section.stamp.at == 0L && e.section.value.isEmpty()) Sections.of(t.category, e.name.value) else ""
                if (place.isEmpty()) e else e.copy(section = Reg(place, Stamp(0, "")))
            }
            if (filled != d.entries) {
                docs[t.id] = d.copy(entries = filled)
                completed = true
            }
        }
        return missing.isNotEmpty() || completed
    }

    /** Puts the provided templates back as they were, undoing changes, renaming and deletion. */
    fun restoreProvided(lang: String) {
        Provided.templates.forEach { t ->
            purged.remove(t.id)
            val fresh = provided(t, lang, ::tick)
            val extra = docs[t.id]?.entries.orEmpty()
                .filterKeys { it !in fresh.entries }
                .mapValues { (_, e) -> e.copy(removed = reg(true)) }
            docs[t.id] = fresh.copy(entries = fresh.entries + extra)
        }
    }

    private fun provided(t: Provided.Template, lang: String, stamp: () -> Stamp): Doc {
        fun <T> at(value: T) = Reg(value, stamp())
        // Entry ids follow the position, not the word, so that English and French copies merge.
        val entries = t.entries(lang).mapIndexed { i, name ->
            Entry(entryId(t.id, "#$i"), i.toLong(), at(name), at(""), at(false), at(false), at(memberId), at(t.sections[i].label(lang)))
        }.associateBy { it.id }
        return Doc(t.id, Kind.TEMPLATE, at(t.name(lang)), at(t.category), at(t.category), at(false), at(false), entries)
    }

    // ── entries ────────────────────────────────────────────────────────────

    /**
     * Adds [name]; the same name added on two phones becomes one entry. Also feeds the item library.
     * Without a [section], the entry takes the one this item had last, or that of the provided templates.
     */
    fun add(docId: String, name: String, quantity: String = "", section: String = ""): Entry? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val doc = docs.getValue(docId)
        val key = Names.key(clean)
        val same = doc.active().firstOrNull { Names.key(it.name.value) == key }
        val category = doc.category.value
        val place = section.trim()
            .ifEmpty { items[itemKey(category, clean)]?.section ?: itemTrash[itemKey(category, clean)]?.section ?: "" }
            .ifEmpty { Sections.of(category, clean) }
        remember(clean, category, quantity, place)
        if (same != null) {
            // Already there: adding it again means it is wanted again.
            if (same.checked.value) setChecked(docId, same.id, false)
            if (quantity.isNotBlank()) setQuantity(docId, same.id, quantity)
            if (section.isNotBlank()) setSection(docId, same.id, section)
            return docs.getValue(docId).entries.getValue(same.id)
        }
        var id = entryId(docId, key)
        val old = doc.entries[id]
        if (old != null && Names.key(old.name.value) != key) id = newId() // that slot was renamed
        val previous = doc.entries[id]
        val entry = Entry(
            id = id, order = previous?.order ?: tick().at, name = reg(clean), quantity = reg(quantity.trim()),
            checked = reg(false), removed = reg(false), actor = reg(memberId), section = reg(place),
        )
        update(docId) { it.copy(entries = it.entries + (id to entry)) }
        return entry
    }

    fun setChecked(docId: String, entryId: String, checked: Boolean) =
        entry(docId, entryId) { it.copy(checked = reg(checked), actor = reg(memberId)) }

    fun setName(docId: String, entryId: String, name: String) {
        if (name.isBlank()) return
        entry(docId, entryId) { it.copy(name = reg(name.trim())) }
        remember(name.trim(), docs.getValue(docId).category.value, "")
    }

    fun setQuantity(docId: String, entryId: String, quantity: String) =
        entry(docId, entryId) { it.copy(quantity = reg(quantity.trim())) }

    /** Also remembered for the item, for the next time it is added. */
    fun setSection(docId: String, entryId: String, section: String) {
        entry(docId, entryId) { it.copy(section = reg(section.trim())) }
        val d = docs.getValue(docId)
        val name = d.entries[entryId]?.name?.value ?: return
        val k = itemKey(d.category.value, name)
        items[k]?.let { items[k] = it.copy(section = section.trim()) }
    }

    fun remove(docId: String, entryId: String) = entry(docId, entryId) { it.copy(removed = reg(true)) }

    /**
     * Moves an entry to another list. One already there is not written twice: it is unticked and
     * keeps its own quantity and subcategory. Returns what undoes the move.
     */
    fun transfer(fromId: String, entryId: String, toId: String): () -> Unit {
        val nothing = {}
        if (fromId == toId) return nothing
        val e = docs.getValue(fromId).entries[entryId]?.takeIf { !it.removed.value } ?: return nothing
        val present = docs.getValue(toId).active().firstOrNull { Names.key(it.name.value) == Names.key(e.name.value) }
        val target = add(
            toId, e.name.value,
            if (present?.quantity?.value.isNullOrEmpty()) e.quantity.value else "",
            if (present?.section?.value.isNullOrEmpty()) e.section.value else "",
        ) ?: return nothing
        remove(fromId, entryId)
        return {
            restoreEntry(fromId, entryId)
            if (present == null) {
                remove(toId, target.id)
            } else {
                setChecked(toId, present.id, present.checked.value)
                setQuantity(toId, present.id, present.quantity.value)
            }
        }
    }

    fun restoreEntry(docId: String, entryId: String) = entry(docId, entryId) { it.copy(removed = reg(false)) }

    fun untickAll(docId: String) =
        docs.getValue(docId).picked().forEach { setChecked(docId, it.id, false) }

    private fun entry(docId: String, entryId: String, change: (Entry) -> Entry) =
        update(docId) { d ->
            val e = d.entries[entryId] ?: return@update d
            d.copy(entries = d.entries + (entryId to change(e)))
        }

    private fun update(docId: String, change: (Doc) -> Doc) {
        docs[docId] = change(docs.getValue(docId))
    }

    // ── item library ───────────────────────────────────────────────────────

    private fun itemKey(category: String, name: String) = category + "\n" + Names.key(name)

    fun remember(name: String, category: String, quantity: String, section: String = "") {
        if (Names.key(name).isEmpty()) return
        val k = itemKey(category, name)
        // Using a deleted item again brings it back.
        val old = items[k] ?: itemTrash[k]
        itemTrash.remove(k)
        val place = section.trim().ifEmpty { old?.section.orEmpty() }.ifEmpty { Sections.of(category, name) }
        items[k] = if (old == null) Item(name.trim(), category, quantity.trim(), section = place)
        else old.copy(uses = old.uses + 1, quantity = quantity.trim().ifEmpty { old.quantity }, section = place)
    }

    /** Moves an item to the trash; returns its key, for [restoreItem]. */
    fun forget(item: Item): String {
        val k = itemKey(item.category, item.name)
        items.remove(k)?.let { itemTrash[k] = it }
        return k
    }

    /** The categories an item of this name is in: the same word can be in several. */
    fun categoriesOf(name: String): Set<String> =
        items.values.filter { Names.key(it.name) == Names.key(name) }.mapTo(LinkedHashSet()) { it.category }

    /**
     * Renames [item] and chooses the categories it is in. [quantity] and [section] are those of the
     * category it was edited in; its other categories keep theirs, and new ones get the usual
     * subcategory there. Lists and templates already written do not change. Returns the keys.
     */
    fun editItem(item: Item, name: String, categories: Set<String>, quantity: String, section: String): List<String> {
        val clean = name.trim()
        if (Names.key(clean).isEmpty() || categories.isEmpty()) return emptyList()
        val before = items.values.filter { Names.key(it.name) == Names.key(item.name) }.associateBy { it.category }
        before.keys.forEach { items.remove(itemKey(it, item.name)) }
        return categories.map { c ->
            val k = itemKey(c, clean)
            val old = before[c]
            val other = items[k] // the new name may already be an item: the two become one
            val edited = c == item.category
            itemTrash.remove(k)
            items[k] = Item(
                clean, c,
                quantity = if (edited) quantity.trim() else old?.quantity ?: other?.quantity ?: quantity.trim(),
                uses = maxOf(1, (old?.uses ?: 0) + (other?.uses ?: 0)),
                section = if (edited) section.trim() else old?.section ?: other?.section ?: Sections.of(c, clean),
            )
            k
        }
    }

    fun restoreItem(key: String) {
        itemTrash.remove(key)?.let { items[key] = it }
    }

    /** Items of the SAME category whose name (or one of its words) starts with [typed]; most used first. */
    fun suggestions(category: String, typed: String, limit: Int): List<Item> {
        val t = Names.key(typed)
        if (t.isEmpty()) return emptyList()
        return items.values.filter { it.category == category }
            .filter { i -> Names.key(i.name).let { k -> k.startsWith(t) || k.split(' ').any { w -> w.startsWith(t) } } }
            .sortedWith(compareByDescending<Item> { it.uses }.thenBy { Names.key(it.name) })
            .take(limit)
    }

    // ── merging what others wrote ──────────────────────────────────────────

    /** Merges a copy received from [groupId]. Returns true when something changed here. */
    fun receive(remote: Doc, groupId: String): Boolean {
        val known = docs[remote.id]
        // A copy that came from an export gives its id back to the shared one.
        val copy = known?.takeIf {
            remote.id in imported && remote.id !in groupOf && !remote.unshared.value && !remote.deleted.value
        }
        val local = if (copy == null) known else null
        // A document already private, or shared with another group, is never overwritten.
        // Exception: a list its owner stopped sharing and now shares again.
        val sharedAgain = local != null && groupOf[remote.id] == null && local.unshared.value &&
            !remote.unshared.value && remote.unshared.stamp > local.unshared.stamp
        if (local != null && groupOf[remote.id] != groupId && !sharedAgain) return false
        if (local == null && (remote.unshared.value || remote.deleted.value)) return false
        val merged = local?.merge(remote) ?: remote
        val stamps = listOf(merged.name.stamp, merged.category.stamp) +
            merged.entries.values.flatMap { listOf(it.name.stamp, it.quantity.stamp, it.checked.stamp, it.removed.stamp, it.section.stamp) }
        clock = maxOf(clock, stamps.maxOf { it.at })
        if (merged == local) return false
        if (copy != null) {
            imported.remove(copy.id)
            // Kept as a private list only when it says something the shared one does not.
            if (!copy.deleted.value && copy.merge(remote) != remote) {
                val id = newId()
                docs[id] = copy.copy(id = id)
                sortOf[copy.id]?.let { sortOf[id] = it }
            }
        }
        docs[merged.id] = merged
        groupOf[merged.id] = groupId
        val cat = merged.category.value
        if (cat !in categories) categories[cat] = Category(cat, merged.categoryName.value)
        merged.active().forEach {
            val k = itemKey(cat, it.name.value)
            if (k !in items && k !in itemTrash) items[itemKey(cat, it.name.value)] = Item(it.name.value, cat, it.quantity.value, section = it.section.value)
        }
        if (merged.unshared.value) groupOf.remove(merged.id)
        return true
    }

    /**
     * Returns the id under which the document is shared. A provided template is shared as a copy with
     * an id of its own: its fixed id exists on every phone, and restoring it must not reach the group.
     * So is an imported document: the phone it came from has it too, and would refuse the shared one.
     */
    fun share(docId: String, groupId: String): String {
        var id = docId
        if (docId in imported || Provided.templates.any { it.id == docId }) {
            id = newId()
            docs[id] = docs.getValue(docId).copy(id = id)
            sortOf[docId]?.let { sortOf[id] = it }
            delete(docId)
            purged.add(docId) // replaced by the copy, not something the user threw away
        }
        update(id) { it.copy(unshared = reg(false)) }
        groupOf[id] = groupId
        return id
    }

    /** Marks the shared copy as withdrawn; the next sync uploads it once and makes it private. */
    fun withdraw(docId: String) = update(docId) { it.copy(unshared = reg(true)) }

    fun makePrivate(docId: String) {
        groupOf.remove(docId)
    }

    /** Leaving a group keeps the copies, private. */
    fun leaveGroup(groupId: String) {
        groupOf.entries.removeAll { it.value == groupId }
    }

    companion object {
        val BUILT_IN = listOf("shopping", "travel", "sport", "other")

        fun newId(): String = UUID.randomUUID().toString().replace("-", "")

        private fun entryId(docId: String, nameKey: String): String =
            MessageDigest.getInstance("SHA-256").digest("$docId\n$nameKey".toByteArray())
                .take(16).joinToString("") { "%02x".format(it) }
    }
}
