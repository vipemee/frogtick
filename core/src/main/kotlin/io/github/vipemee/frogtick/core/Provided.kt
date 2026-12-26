package io.github.vipemee.frogtick.core

/** Built-in templates, English and French. Read-only: using or editing one makes the user's own copy. */
object Provided {
    class Template(val category: String, private val en: Pair<String, String>, private val fr: Pair<String, String>) {
        fun name(lang: String) = if (lang == "fr") fr.first else en.first
        fun entries(lang: String): List<String> = (if (lang == "fr") fr.second else en.second).split("|")
    }

    val templates = listOf(
        Template(
            "travel",
            "Travel" to "Passport or ID card|Tickets|Phone charger|Socks|Underwear|Pants|T-shirts|Sweater|Pyjamas|Shoes|Toothbrush|Toothpaste|Shampoo|Medication|Sunglasses",
            "Voyage" to "Passeport ou carte d'identité|Billets|Chargeur de téléphone|Chaussettes|Sous-vêtements|Pantalons|T-shirts|Pull|Pyjama|Chaussures|Brosse à dents|Dentifrice|Shampoing|Médicaments|Lunettes de soleil",
        ),
        Template(
            "shopping",
            "Weekly shopping" to "Bread|Milk|Eggs|Butter|Cheese|Potatoes|Vegetables|Fruit|Pasta|Rice|Coffee|Toilet paper",
            "Courses de la semaine" to "Pain|Lait|Œufs|Beurre|Fromage|Pommes de terre|Légumes|Fruits|Pâtes|Riz|Café|Papier toilette",
        ),
        Template(
            "sport",
            "Sport bag" to "Sports shoes|Shorts|T-shirt|Socks|Towel|Water bottle|Shower gel|Change of clothes",
            "Sac de sport" to "Chaussures de sport|Short|T-shirt|Chaussettes|Serviette|Gourde|Gel douche|Vêtements de rechange",
        ),
    )
}
