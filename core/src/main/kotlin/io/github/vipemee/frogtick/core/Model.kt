package io.github.vipemee.frogtick.core

import java.text.Normalizer

/** Logical time of one field change. The higher one wins; the member id breaks ties. */
data class Stamp(val at: Long, val by: String) : Comparable<Stamp> {
    override fun compareTo(other: Stamp): Int = compareValuesBy(this, other, { it.at }, { it.by })
}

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
) {
    fun merge(o: Entry) = copy(
        order = minOf(order, o.order),
        name = name.merge(o.name),
        quantity = quantity.merge(o.quantity),
        checked = checked.merge(o.checked),
        removed = removed.merge(o.removed),
        actor = actor.merge(o.actor),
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
        )
    }

    fun active(): List<Entry> = entries.values.filter { !it.removed.value }

    /** Unticked, in list order. */
    fun toPick(): List<Entry> = active().filter { !it.checked.value }.sortedWith(compareBy({ it.order }, { it.id }))

    /** Ticked, most recently ticked first. */
    fun picked(): List<Entry> = active().filter { it.checked.value }.sortedByDescending { it.checked.stamp }
}

data class Item(val name: String, val category: String, val quantity: String = "", val uses: Int = 1)

data class Category(val id: String, val name: String)

object Names {
    private val MARKS = Regex("\\p{Mn}+")

    /** Compare names ignoring case, accents and outer or repeated spaces. */
    fun key(name: String): String =
        Normalizer.normalize(name.trim(), Normalizer.Form.NFD).replace(MARKS, "")
            .lowercase().replace(Regex("\\s+"), " ")
}
