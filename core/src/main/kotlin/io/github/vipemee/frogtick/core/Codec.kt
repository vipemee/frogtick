package io.github.vipemee.frogtick.core

import org.json.JSONArray
import org.json.JSONObject

/** JSON form of documents (what is encrypted and shared) and of the whole book (kept on the phone). */
object Codec {
    private fun reg(r: Reg<*>) = JSONArray().put(r.value).put(r.stamp.at).put(r.stamp.by)
    private fun stamp(a: JSONArray) = Stamp(a.getLong(1), a.getString(2))
    fun time(s: Stamp): JSONArray = JSONArray().put(s.at).put(s.by)
    fun time(a: JSONArray) = Stamp(a.getLong(0), a.getString(1))
    fun times(m: Map<String, Stamp>) = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, time(v)) } }
    fun times(o: JSONObject?, into: MutableMap<String, Stamp>) = o?.keys()?.forEach { into[it] = time(o.getJSONArray(it)) }
    private fun string(o: JSONObject, k: String) = o.getJSONArray(k).let { Reg(it.getString(0), stamp(it)) }
    private fun bool(o: JSONObject, k: String) = o.getJSONArray(k).let { Reg(it.getBoolean(0), stamp(it)) }
    private fun strings(a: JSONArray, into: MutableSet<String>) = (0 until a.length()).forEach { into.add(a.getString(it)) }
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    fun doc(d: Doc): JSONObject = JSONObject()
        .put("id", d.id).put("kind", d.kind.name)
        .put("name", reg(d.name)).put("category", reg(d.category)).put("categoryName", reg(d.categoryName))
        .put("deleted", reg(d.deleted)).put("unshared", reg(d.unshared))
        .put("entries", JSONArray().also { a ->
            d.entries.values.sortedBy { it.id }.forEach {
                a.put(
                    JSONObject().put("id", it.id).put("order", it.order).put("name", reg(it.name))
                        .put("quantity", reg(it.quantity)).put("checked", reg(it.checked))
                        .put("removed", reg(it.removed)).put("actor", reg(it.actor))
                        .put("section", reg(it.section))
                )
            }
        })
        // Only once it was used: what is already in a group or a backup stays the same, and is not written again.
        .also { o -> if (d.kept.stamp != NEVER) o.put("kept", reg(d.kept)) }

    fun doc(o: JSONObject): Doc {
        val entries = o.getJSONArray("entries").objects().map {
            Entry(
                it.getString("id"), it.getLong("order"), string(it, "name"), string(it, "quantity"),
                bool(it, "checked"), bool(it, "removed"), string(it, "actor"),
                if (it.has("section")) string(it, "section") else Reg("", Stamp(0, "")),
            )
        }.associateBy { it.id }
        return Doc(
            o.getString("id"), Kind.valueOf(o.getString("kind")), string(o, "name"), string(o, "category"),
            string(o, "categoryName"), bool(o, "deleted"), bool(o, "unshared"), entries,
            if (o.has("kept")) bool(o, "kept") else Reg(false, NEVER),
        )
    }

    /** Items had a quantity up to 0.1.0-beta15, whose readers still require one. What they wrote there is ignored. */
    const val NO_QUANTITY = ""

    private fun items(items: Collection<Item>) = JSONArray().also { a ->
        items.forEach {
            a.put(JSONObject().put("name", it.name).put("category", it.category).put("quantity", NO_QUANTITY).put("uses", it.uses).put("section", it.section))
        }
    }

    private fun read(a: JSONArray, into: MutableMap<String, Item>) = a.objects().forEach {
        val item = Item(it.getString("name"), it.getString("category"), it.getInt("uses"), it.optString("section"))
        into[item.category + "\n" + Names.key(item.name)] = item
    }

    /** The lists, templates and items alone: nothing about this phone or its groups. */
    fun content(b: Book): JSONObject = JSONObject().put("v", 1)
        .put("docs", JSONArray().also { a -> b.docs.values.forEach { a.put(doc(it)) } })
        .put("items", items(b.items.values))
        .put("itemTrash", items(b.itemTrash.values))
        .put("purged", JSONArray(b.purged.sorted()))
        .put("categories", JSONArray().also { a ->
            b.categories.values.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)) }
        })

    fun book(b: Book): String = content(b)
        .put("memberId", b.memberId).put("clock", b.clock)
        .put("imported", JSONArray(b.imported.sorted()))
        .put("sortOf", JSONObject().also { s -> b.sortOf.forEach { (k, v) -> s.put(k, v.name) } })
        .put("groupOf", JSONObject().also { g -> b.groupOf.forEach { (k, v) -> g.put(k, v) } })
        .put("since", times(b.since))
        .put("copyOf", JSONObject().also { c -> b.copyOf.forEach { (k, v) -> c.put(k, v) } })
        .put("touched", JSONArray(b.touched.sorted()))
        .put("itemTimes", times((b.items + b.itemTrash).mapValues { it.value.stamp }.filterValues { it != NEVER }))
        .put("itemsGone", times(b.itemsGone))
        .toString()

    /** Reads what [content] wrote into [b]. */
    fun content(o: JSONObject, b: Book): Book {
        require(o.getInt("v") == 1) { "unknown version" }
        o.getJSONArray("categories").objects().forEach {
            b.categories[it.getString("id")] = Category(it.getString("id"), it.getString("name"))
        }
        o.getJSONArray("docs").objects().map { doc(it) }.forEach { b.docs[it.id] = it }
        read(o.getJSONArray("items"), b.items)
        o.optJSONArray("itemTrash")?.let { read(it, b.itemTrash) }
        o.optJSONArray("purged")?.let { strings(it, b.purged) }
        return b
    }

    fun book(json: String, now: () -> Long = System::currentTimeMillis): Book {
        val o = JSONObject(json)
        val b = content(o, Book(o.getString("memberId"), now))
        b.clock = o.getLong("clock")
        o.optJSONArray("imported")?.let { strings(it, b.imported) }
        o.optJSONObject("sortOf")?.let { s ->
            s.keys().forEach { k -> Sort.entries.firstOrNull { it.name == s.getString(k) }?.let { b.sortOf[k] = it } }
        }
        val g = o.getJSONObject("groupOf")
        g.keys().forEach { b.groupOf[it] = g.getString(it) }
        times(o.optJSONObject("since"), b.since)
        o.optJSONObject("copyOf")?.let { c -> c.keys().forEach { b.copyOf[it] = c.getString(it) } }
        o.optJSONArray("touched")?.let { strings(it, b.touched) }
        times(o.optJSONObject("itemsGone"), b.itemsGone)
        val times = HashMap<String, Stamp>().also { times(o.optJSONObject("itemTimes"), it) }
        for (items in listOf(b.items, b.itemTrash)) items.entries.forEach { e -> times[e.key]?.let { e.setValue(e.value.copy(stamp = it)) } }
        return b
    }
}
