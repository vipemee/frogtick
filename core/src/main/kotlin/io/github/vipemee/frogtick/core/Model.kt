package io.github.vipemee.frogtick.core

import java.text.Normalizer

/** Logical time of one field change. The higher one wins; the member id breaks ties. */
data class Stamp(val at: Long, val by: String) : Comparable<Stamp> {
    override fun compareTo(other: Stamp): Int = compareValuesBy(this, other, { it.at }, { it.by })
}

/** Older than any change. */
val NEVER = Stamp(0, "")

/** A value that merges by "last writer wins". */
data class Reg<T>(val value: T, val stamp: Stamp) {
    fun merge(other: Reg<T>): Reg<T> = if (other.stamp > stamp) other else this
}

enum class Kind { LIST, TEMPLATE }

data class Entry(
    val id: String,
    val order: Long,
    val name: Reg<String>,
    val quantity: Reg<String>,
    val checked: Reg<Boolean>,
    val removed: Reg<Boolean>,
    /** Member who last added or ticked it (shown as an animal). */
    val actor: Reg<String>,
    /** Aisle or moment ("Bakery", "Just before leaving"); empty when none. */
    val section: Reg<String> = Reg("", Stamp(0, "")),
) {
    fun regs(): List<Reg<*>> = listOf(name, quantity, checked, removed, actor, section)

    fun merge(o: Entry) = copy(
        order = minOf(order, o.order),
        name = name.merge(o.name),
        quantity = quantity.merge(o.quantity),
        checked = checked.merge(o.checked),
        removed = removed.merge(o.removed),
        actor = actor.merge(o.actor),
        section = section.merge(o.section),
    )
}

/** A list or a template: the unit that is private or shared with one group. */
data class Doc(
    val id: String,
    val kind: Kind,
    val name: Reg<String>,
    val category: Reg<String>,
    /** Display name of a user category, so it travels with the list. */
    val categoryName: Reg<String>,
    val deleted: Reg<Boolean>,
    /** Set by whoever stops sharing: receivers keep their copy, now private. */
    val unshared: Reg<Boolean>,
    val entries: Map<String, Entry> = emptyMap(),
    /** Used again and again: not to be deleted until this is switched off. Never set before 0.1.0-beta15. */
    val kept: Reg<Boolean> = Reg(false, NEVER),
) {
    fun merge(o: Doc): Doc {
        require(o.id == id) { "different documents" }
        val all = LinkedHashMap(entries)
        for ((k, v) in o.entries) all[k] = all[k]?.merge(v) ?: v
        return copy(
            name = name.merge(o.name),
            category = category.merge(o.category),
            categoryName = categoryName.merge(o.categoryName),
            deleted = deleted.merge(o.deleted),
            unshared = unshared.merge(o.unshared),
            entries = all,
            kept = kept.merge(o.kept),
        )
    }

    /** The time of its last change of content. */
    fun newest(): Stamp = (listOf(name, category, categoryName) + entries.values.flatMap { it.regs() }).maxOf { it.stamp }

    /** Whether [o] says nothing that this one does not know, deletion, keeping and sharing aside. */
    fun covers(o: Doc): Boolean = merge(o.copy(id = id, deleted = deleted, unshared = unshared, kept = kept)) == this

    fun active(): List<Entry> = entries.values.filter { !it.removed.value }

    /** Unticked, in list order. */
    fun toPick(): List<Entry> = active().filter { !it.checked.value }.sortedWith(compareBy({ it.order }, { it.id }))

    /**
     * [entries] (in list order) as shown: groups of header to entries. The header is empty for
     * entries without a section, and always for the sorts that ignore sections.
     */
    fun arrange(entries: List<Entry>, sort: Sort): List<Pair<String, List<Entry>>> {
        val ordered = if (sort == Sort.AZ || sort == Sort.SECTION_AZ) entries.sortedBy { Names.key(it.name.value) } else entries
        if (entries.isEmpty()) return emptyList()
        if (sort == Sort.ADDED || sort == Sort.AZ) return listOf("" to ordered)
        // Sections keep their place whatever the sort inside them and whatever is ticked.
        val first = HashMap<String, Long>()
        active().forEach { e -> Names.key(e.section.value).let { k -> first[k] = minOf(first[k] ?: e.order, e.order) } }
        return ordered.groupBy { Names.key(it.section.value) }.entries
            .sortedWith(compareBy({ Sections.rank(it.key) }, { first[it.key] ?: 0L }, { it.key }))
            .map { (_, list) -> list.first().section.value to list }
    }

    /** Ticked, most recently ticked first. */
    fun picked(): List<Entry> = active().filter { it.checked.value }.sortedByDescending { it.checked.stamp }
}

/** Something of the library. It has no quantity: that belongs to a list or a template. */
data class Item(
    val name: String, val category: String, val uses: Int = 1, val section: String = "",
    /** Of its last change, in the library or the trash. Zero when it dates from before 0.1.0-beta10. */
    val stamp: Stamp = NEVER,
)

/** An entry about to be written: what a template, a selection of items or an imported file holds. */
data class Draft(val name: String, val quantity: String = "", val section: String = "")

/** How one phone displays one list or template. */
enum class Sort { SECTION, SECTION_AZ, ADDED, AZ }

data class Category(val id: String, val name: String)

object Names {
    private val MARKS = Regex("\\p{Mn}+")

    /** Compare names ignoring case, accents and outer or repeated spaces. */
    fun key(name: String): String =
        Normalizer.normalize(name.trim(), Normalizer.Form.NFD).replace(MARKS, "")
            .lowercase().replace(Regex("\\s+"), " ")
}
