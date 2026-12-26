package io.github.vipemee.frogtick.core

/** The templates every phone starts with, English and French; see [Book.seedProvided]. */
object Provided {
    class Template(
        val id: String, val category: String, private val en: Pair<String, String>, private val fr: Pair<String, String>,
        /** One per entry, in the same order. */
        val sections: List<Section>,
    ) {
        fun name(lang: String) = if (lang == "fr") fr.first else en.first
        fun entries(lang: String): List<String> = (if (lang == "fr") fr.second else en.second).split("|")
    }

    val templates = listOf(
        Template(
            "00000000000000000000000000000001", "travel",
            "Travel" to "Passport or ID card|Tickets|Phone charger|Socks|Underwear|Pants|T-shirts|Sweater|Pyjamas|Shoes|Toothbrush|Toothpaste|Shampoo|Medication|Sunglasses",
            "Voyage" to "Passeport ou carte d'identité|Billets|Chargeur de téléphone|Chaussettes|Sous-vêtements|Pantalons|T-shirts|Pull|Pyjama|Chaussures|Brosse à dents|Dentifrice|Shampoing|Médicaments|Lunettes de soleil",
            listOf(Section.DOCUMENTS, Section.DOCUMENTS, Section.LAST, Section.CLOTHES, Section.CLOTHES, Section.CLOTHES, Section.CLOTHES, Section.CLOTHES, Section.CLOTHES, Section.CLOTHES, Section.LAST, Section.LAST, Section.TOILETRIES, Section.LAST, Section.CLOTHES),
        ),
        Template(
            "00000000000000000000000000000002", "shopping",
            "Weekly shopping" to "Bread|Milk|Eggs|Butter|Cheese|Potatoes|Vegetables|Fruit|Pasta|Rice|Coffee|Toilet paper",
            "Courses de la semaine" to "Pain|Lait|Œufs|Beurre|Fromage|Pommes de terre|Légumes|Fruits|Pâtes|Riz|Café|Papier toilette",
            listOf(Section.BAKERY, Section.DAIRY, Section.DAIRY, Section.DAIRY, Section.DAIRY, Section.PRODUCE, Section.PRODUCE, Section.PRODUCE, Section.GROCERY, Section.GROCERY, Section.GROCERY, Section.HOUSEHOLD),
        ),
        Template(
            "00000000000000000000000000000003", "sport",
            "Sport bag" to "Sports shoes|Shorts|T-shirt|Socks|Towel|Water bottle|Shower gel|Change of clothes",
            "Sac de sport" to "Chaussures de sport|Short|T-shirt|Chaussettes|Serviette|Gourde|Gel douche|Vêtements de rechange",
            listOf(Section.CLOTHES, Section.CLOTHES, Section.CLOTHES, Section.CLOTHES, Section.AFTER, Section.LAST, Section.AFTER, Section.AFTER),
        ),
    )
}
