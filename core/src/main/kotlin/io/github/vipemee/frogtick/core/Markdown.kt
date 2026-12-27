package io.github.vipemee.frogtick.core

import java.text.Normalizer

/**
 * Templates and items as Markdown checklists, to exchange with other apps (docs/FORMAT.md).
 * Reading is lenient: any bullet, numbered or checkbox list, or plain text with one item per line.
 */
object Markdown {
    /** A first-level heading and what is under it: a template, or (with [items]) entries of the item library. */
    data class Block(val name: String, val category: String?, val items: Boolean, val lines: List<Draft>)

    data class Imported(val templates: Int, val items: Int)

    private val ENGLISH = mapOf("shopping" to "Shopping", "travel" to "Travel", "sport" to "Sport", "other" to "Other")
    private val FRENCH = mapOf("courses" to "shopping", "voyage" to "travel", "sport" to "sport", "autre" to "other")
    private const val QUANTITY = " × "

    /** One template. Exports up to 0.1.0-beta9 held all of them, and the items: [parse] still reads both. */
    fun export(book: Book, t: Doc): String {
        val out = StringBuilder()
        val category = t.category.value
        out.append("# ").append(oneLine(t.name.value)).append("\n\n")
        out.append("Category: ").append(oneLine(ENGLISH[category] ?: book.categories[category]?.name ?: category)).append('\n')
        // Lines without a section first, then one sub-heading per section.
        t.active().sortedWith(compareBy({ it.order }, { it.id })).groupBy { oneLine(it.section.value) }
            .entries.sortedBy { Sections.rank(Names.key(it.key)) }.forEach { (place, inPlace) ->
                out.append('\n')
                if (place.isNotEmpty()) out.append("## ").append(place).append("\n\n")
                inPlace.forEach {
                    out.append("- [ ] ").append(oneLine(it.name.value))
                    if (it.quantity.value.isNotEmpty()) out.append(QUANTITY).append(oneLine(it.quantity.value))
                    out.append('\n')
                }
            }
        return out.toString()
    }

    /**
     * A file name for each of [names], without what some systems refuse, and different from each other and from
     * those [taken] (whatever the case: some storages do not tell "Bag" from "bag").
     */
    fun fileNames(names: List<String>, taken: Collection<String>): List<String> {
        fun same(name: String) = Normalizer.normalize(name, Normalizer.Form.NFC).lowercase()
        val used = taken.mapTo(HashSet(), ::same)
        return names.map { name ->
            var base = Normalizer.normalize(name, Normalizer.Form.NFC).map { if (it.isISOControl() || it in "/\\:*?\"<>|") '-' else it }
                .joinToString("").take(LONGEST_NAME)
            if (base.lastOrNull()?.isHighSurrogate() == true) base = base.dropLast(1)
            base = base.trim { it.isWhitespace() || it == '.' }.ifEmpty { "template" }
            if (RESERVED.matches(base)) base = "_$base"
            generateSequence(1) { it + 1 }.map { if (it == 1) "$base.md" else "$base ($it).md" }.first { used.add(same(it)) }
        }
    }

    private const val LONGEST_NAME = 80
    private val RESERVED = Regex("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")

    private fun oneLine(text: String) = text.replace('\n', ' ').replace('\r', ' ').trim()

    private val HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*$")
    private val BULLET = Regex("^\\s*(?:[-*+•]|\\d+[.)])\\s+(?:\\[[ xX]?]\\s*)?(.*)$")
    private val BOX = Regex("^\\s*(?:\\[[ xX]?]|[☐☑☒])\\s*(.*)$")
    private val META = Regex("^(category|catégorie|type)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)

    /** [fallbackName] names the entries that come before any heading (usually the file name). */
    fun parse(text: String, fallbackName: String): List<Block> {
        var rows = text.removePrefix("\uFEFF").lines()
        // Front matter, as written by some note apps.
        if (rows.firstOrNull()?.trim() == "---") {
            val end = rows.drop(1).indexOfFirst { it.trim() == "---" }
            if (end >= 0) rows = rows.drop(end + 2)
        }
        // When the file has lists, other text is prose; when it has none, every line is an entry.
        val hasLists = rows.any { BULLET.matches(it) || BOX.matches(it) }
        val blocks = ArrayList<Block>()
        // A sub-heading is a section of the first-level heading above it; without one it starts a block.
        var titled = false
        var place = ""
        var name = fallbackName
        var category: String? = null
        var items = false
        val lines = ArrayList<Draft>()
        fun close() {
            if (lines.isNotEmpty()) blocks.add(Block(name, category, items, lines.toList()))
            lines.clear()
            category = null
            items = false
            place = ""
        }
        for (row in rows) {
            val heading = HEADING.matchEntire(row.trim())
            if (heading != null) {
                val top = heading.groupValues[1].length == 1
                if (!top && titled) {
                    place = heading.groupValues[2]
                } else {
                    close()
                    titled = top
                    name = heading.groupValues[2].ifBlank { fallbackName }
                }
                continue
            }
            val meta = META.matchEntire(row.trim())
            if (meta != null) {
                if (meta.groupValues[1].lowercase() == "type") items = meta.groupValues[2].trim().lowercase() == "items"
                else category = meta.groupValues[2].trim()
                continue
            }
            val entry = BULLET.matchEntire(row)?.groupValues?.get(1)
                ?: BOX.matchEntire(row)?.groupValues?.get(1)
                ?: if (hasLists) null else row
            val clean = entry?.trim().orEmpty()
            if (clean.isEmpty()) continue
            val cut = clean.lastIndexOf(QUANTITY)
            lines.add(
                if (cut > 0) Draft(clean.substring(0, cut).trim(), clean.substring(cut + QUANTITY.length).trim(), place)
                else Draft(clean, section = place),
            )
        }
        close()
        return blocks
    }

    /**
     * Only adds. A private template with the same name and category receives the entries it lacks;
     * nothing is removed or changed. Returns how many templates and items were new or completed.
     */
    fun import(book: Book, blocks: List<Block>): Imported {
        var templates = 0
        var items = 0
        for (s in blocks) {
            val category = categoryId(book, s.category)
            if (s.items) {
                s.lines.forEach { line ->
                    val known = book.items.values.any { it.category == category && Names.key(it.name) == Names.key(line.name) }
                    if (!known && Names.key(line.name).isNotEmpty()) {
                        book.remember(line.name, category, line.quantity, line.section)
                        items++
                    }
                }
                continue
            }
            val existing = book.visible(Kind.TEMPLATE).firstOrNull {
                book.groupOf[it.id] == null && it.category.value == category && Names.key(it.name.value) == Names.key(s.name)
            }
            val target = existing ?: book.create(Kind.TEMPLATE, s.name.ifBlank { "Import" }, category)
            val present = target.active().mapTo(HashSet()) { Names.key(it.name.value) }
            val missing = s.lines.filter { present.add(Names.key(it.name)) }
            missing.forEach { book.add(target.id, it.name, it.quantity, it.section) }
            if (existing == null || missing.isNotEmpty()) templates++
        }
        return Imported(templates, items)
    }

    private fun categoryId(book: Book, name: String?): String {
        val key = Names.key(name.orEmpty())
        if (key.isEmpty()) return "other"
        ENGLISH.entries.firstOrNull { Names.key(it.value) == key }?.let { return it.key }
        FRENCH[key]?.let { return it }
        return book.addCategory(name!!).id
    }
}
