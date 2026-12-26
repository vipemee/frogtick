package io.github.vipemee.frogtick.core

/** The sections of the provided templates, in the order they are shown. */
enum class Section(val en: String, val fr: String) {
    DOCUMENTS("Documents", "Documents"),
    BAKERY("Bakery", "Boulangerie"),
    PRODUCE("Fruit and vegetables", "Fruits et légumes"),
    DAIRY("Dairy and eggs", "Crèmerie"),
    GROCERY("Grocery", "Épicerie"),
    HOUSEHOLD("Household and hygiene", "Entretien et hygiène"),
    CLOTHES("Clothes", "Vêtements"),
    TOILETRIES("Toiletries", "Toilette"),
    AFTER("After the session", "Après la séance"),
    LAST("Just before leaving", "Juste avant de partir");

    fun label(lang: String) = if (lang == "fr") fr else en
}

object Sections {
    /** Known sections in their natural order; the user's own after them; "just before leaving" last. */
    fun rank(key: String): Int {
        if (key.isEmpty()) return -1
        val known = Section.entries.firstOrNull { Names.key(it.en) == key || Names.key(it.fr) == key } ?: return 500
        return if (known == Section.LAST) 1000 else known.ordinal
    }

    /** The section of a word of the provided templates, in the language the word is written in. */
    fun of(category: String, name: String): String {
        val key = Names.key(name)
        for (t in Provided.templates.filter { it.category == category }) {
            for (lang in listOf("en", "fr")) {
                val i = t.entries(lang).indexOfFirst { Names.key(it) == key }
                if (i >= 0) return t.sections[i].label(lang)
            }
        }
        return ""
    }
}
