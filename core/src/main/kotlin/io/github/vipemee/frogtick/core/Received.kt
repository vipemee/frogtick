package io.github.vipemee.frogtick.core

/** Lines shared by another app ("200 g de farine"), put on a list with their quantity apart. */
object Received {
    private const val NUMBER = "(?:\\d+(?:[.,]\\d+)?(?:\\s*/\\s*\\d+)?(?:\\s*[½¼¾⅓⅔])?|[½¼¾⅓⅔])"
    private const val AMOUNT = "$NUMBER(?:\\s*(?:-|–|à|to)\\s*$NUMBER)?"
    private const val UNIT = "(?:kg|g|gr|mg|cl|ml|dl|l|litres?|liters?|grammes?|grams?|c\\.\\s?à\\s?(?:soupe|café|s\\.?|c\\.?)|" +
        "(?:cuillères?|cuill\\.)\\s+à\\s+(?:soupe|café)|càs|càc|cas|cac|cs|cc|tbsp|tsp|tablespoons?|teaspoons?|cups?|tasses?|verres?|" +
        "pincées?|pinch(?:es)?|gousses?|cloves?|tranches?|slices?|sachets?|boîtes?|boites?|cans?|tins?|pots?|briques?|bottes?|" +
        "bunch(?:es)?|brins?|sprigs?|feuilles?|leaves|poignées?|handfuls?|oz|lbs?|paquets?|packets?|rouleaux?|noix|cm)(?![\\p{L}])\\.?"

    private val LEADING = Regex("(?i)^($AMOUNT(?:\\s*$UNIT)?)(?![\\p{L}\\d])\\s*(?:(?:de|of)\\s+|d['’]\\s*)?(.*)$")
    private val ARTICLE = Regex("(?i)^(?:une?|an?)\\s+($UNIT)\\s*(?:(?:de|of)\\s+|d['’]\\s*)?(.+)$")
    private val TRAILING = Regex("(?i)^(.*?\\p{L}.*?)\\s*(?::\\s*|\\()($AMOUNT(?:\\s*$UNIT)?)\\)?$")
    private val SUMMABLE = Regex("^($NUMBER)\\s*(.*)$")

    /** "200 g de farine" is farine, 200 g. A line that does not read so is a name as a whole. */
    fun split(line: String): Draft {
        val text = line.trim().trimEnd('.', ',', ';')
        ARTICLE.matchEntire(text)?.let { return Draft(it.groupValues[2].trim(), "1 " + it.groupValues[1]) }
        LEADING.matchEntire(text)?.let {
            val (quantity, name) = it.destructured
            if (name.isNotBlank()) return Draft(name.trim(), quantity.trim())
            // "2 noix": the word taken for a unit is what is wanted.
            val word = quantity.substringAfter(' ', "")
            if (word.isNotEmpty()) return Draft(word, quantity.substringBefore(' '))
        }
        TRAILING.matchEntire(text)?.let { return Draft(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        return Draft(text)
    }

    /**
     * What names are compared by here: "oeuf" and "oeufs" are one thing to buy. Only a final "s" is set aside,
     * not in very short words; nothing is renamed.
     */
    fun match(name: String): String {
        val key = Names.key(name)
        return if (key.length > 3 && key.endsWith('s')) key.dropLast(1) else key
    }

    /** The entries of a shared text; a name given twice is one entry, with both quantities. */
    fun read(text: String): List<Draft> {
        val out = LinkedHashMap<String, Draft>()
        for (line in Markdown.parse(text, "").flatMap { it.lines }) {
            val draft = if (line.quantity.isEmpty()) split(line.name) else Draft(line.name, line.quantity)
            val key = match(draft.name)
            if (key.isEmpty()) continue
            val before = out[key]
            out[key] = if (before == null) draft else Draft(before.name, sum(before.quantity, draft.quantity))
        }
        return out.values.toList()
    }

    /** "200 g" and "100 g" make "300 g"; what cannot be added up is written side by side. */
    fun sum(a: String, b: String): String {
        if (a.isBlank()) return b
        if (b.isBlank()) return a
        val x = SUMMABLE.matchEntire(a)
        val y = SUMMABLE.matchEntire(b)
        if (x != null && y != null && x.groupValues[2].lowercase() == y.groupValues[2].lowercase()) {
            val m = x.groupValues[1].replace(',', '.').toBigDecimalOrNull()
            val n = y.groupValues[1].replace(',', '.').toBigDecimalOrNull()
            if (m != null && n != null) {
                var total = (m + n).stripTrailingZeros().toPlainString()
                if (',' in a || ',' in b) total = total.replace('.', ',')
                return "$total ${x.groupValues[2]}".trim()
            }
        }
        return "$a + $b"
    }

    data class Added(val new: Int, val merged: Int)

    /**
     * One already on the list is not written twice: ticked, it is wanted again in the new quantity; still to
     * pick, the quantities add up.
     */
    fun add(book: Book, listId: String, drafts: List<Draft>): Added {
        var new = 0
        var merged = 0
        for (d in drafts) {
            val active = book.docs.getValue(book.here(listId)).active()
            // Written the same way first: a list may hold both.
            val there = active.firstOrNull { Names.key(it.name.value) == Names.key(d.name) }
                ?: active.firstOrNull { match(it.name.value) == match(d.name) }
            val quantity = when {
                there == null || there.checked.value -> d.quantity
                d.quantity.isBlank() -> ""
                else -> sum(there.quantity.value, d.quantity)
            }
            // The one already there keeps its name.
            if (book.add(listId, there?.name?.value ?: d.name, quantity, d.section) == null) continue
            if (there == null) new++ else merged++
        }
        return Added(new, merged)
    }
}
