package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.model.SequoProductListing

internal enum class HomeShoppingNeed {
    BackToSchool, SetUpHome, WorkFromHome, WelcomeBaby, GiftsAndCelebrations, CookAMeal, GetActive,
}

internal data class HomeShoppingCollection(
    val need: HomeShoppingNeed,
    val listings: List<SequoProductListing>,
)

internal fun CatalogSnapshot.homeShoppingCollections(): List<HomeShoppingCollection> {
    val offers = products.mapNotNull { record ->
        val shop = record.shop ?: return@mapNotNull null
        val product = record.product
        if (product.id.isBlank() || !product.hasKnownPrice || product.priceCfa < 0) return@mapNotNull null

        HomeShoppingOffer(
            listing = SequoProductListing(shop, product),
            category = record.category.orEmpty().collectionText(),
            subcategory = record.subcategory.orEmpty().collectionText(),
            name = product.name.collectionText(),
        )
    }

    return HomeShoppingNeed.entries.mapNotNull { need ->
        val listings = offers.filter { it.matches(need) }.map { it.listing }.distinctBy { it.product.id }
        listings.takeIf { it.isNotEmpty() }?.let { HomeShoppingCollection(need, it) }
    }
}

private data class HomeShoppingOffer(
    val listing: SequoProductListing,
    val category: String,
    val subcategory: String,
    val name: String,
) {
    fun matches(need: HomeShoppingNeed): Boolean = when (need) {
        HomeShoppingNeed.BackToSchool ->
            isStationery() || isSchoolBag() || isLaptop() ||
                inSection("home", "maison et cuisine") && named("boite repas", "gourde", "kit dejeuner")

        HomeShoppingNeed.SetUpHome ->
            isHomeEquipment() ||
                inSection("accessories", "electronique du quotidien") &&
                named("reveil", "mini ventilateur", "balance de cuisine", "diffuseur d arome", "veilleuse", "thermometre d interieur") ||
                isPowerStrip()

        HomeShoppingNeed.WorkFromHome ->
            isStationery() || isLaptop() ||
                inSection("electronics", "accessoires electroniques") && named("souris", "clavier", "hub usb") ||
                inSection("electronics", "peripheriques") && named("ecran pc", "webcam", "lampe de bureau", "kit visio") ||
                inSection("electronics", "audio") && named("microphone usb") ||
                inSection("electronics", "connectique") && named("adaptateur usb c vers hdmi") ||
                inSection("electronics", "reseau et stockage") && named("routeur wi fi") ||
                isPowerStrip()

        HomeShoppingNeed.WelcomeBaby ->
            category == "baby" ||
                inSection("fashion", "bebes", "baby clothes") || inSection("footwear", "bebes", "baby shoes") ||
                inSection("fashion", "vetements enfants") && named("body bebe") ||
                inSection("home", "puericulture", "nursery") ||
                inSection("pharmacy", "soins bebe", "baby care")

        HomeShoppingNeed.GiftsAndCelebrations ->
            category in setOf("gifts", "party") ||
                inSection("home", "articles de fete", "party supplies") ||
                inSection("accessories", "bijoux", "montres", "portefeuilles et porte cartes", "cravates et accessoires") ||
                inSection("accessories", "sacs et etuis") && named("sac bandouliere en raphia") ||
                inSection("accessories", "electronique du quotidien") &&
                named("cadre photo numerique", "mini imprimante photo", "diffuseur d arome") ||
                inSection("pharmacy", "parfums")

        HomeShoppingNeed.CookAMeal -> isCookingIngredient() || isKitchenEquipment()

        HomeShoppingNeed.GetActive -> isAthleticFootwear() || isSportsApparel() || isSportsEquipment()
    }

    private fun isCookingIngredient(): Boolean =
        inSection(
            "grocery", "fruits", "fruits et legumes", "produce", "grains et cereales", "grains and cereals",
            "legumes secs", "pulses", "farines", "flour", "epices", "epices et condiments", "spices and herbs",
            "huiles alimentaires", "cooking oils", "viandes crues", "raw meat", "poissons frais", "fresh fish",
        ) || inSection("grocery", "pantry", "epicerie", "produits laitiers", "dairy") && (
            named(
                "lait frais", "fresh milk", "lait de coco", "coconut milk", "oeufs", "eggs", "beurre", "butter",
                "farine", "flour", "lentilles", "lentils", "tomates en conserve", "canned tomatoes",
                "epices", "spices", "sel", "salt", "poivre", "pepper", "vinaigre", "vinegar",
                "riz blanc", "riz parfume", "white rice", "brown rice", "pates seches", "dried pasta",
                "haricots secs", "dried beans", "sucre", "sugar", "levure", "yeast",
            ) || isCookingOil()
        ) || inSection("grocery", "boissons et huiles", "drinks and oils") && isCookingOil()

    private fun isCookingOil(): Boolean = named(
        "huile arachide", "huile d arachide", "huile tournesol", "huile de tournesol", "huile de soja",
        "huile d olive", "huile de colza", "huile de palme", "huile de sesame", "huile vegetale",
        "cooking oil", "vegetable oil", "peanut oil", "sunflower oil", "soybean oil", "olive oil",
        "rapeseed oil", "palm oil", "sesame oil",
    )

    private fun isKitchenEquipment(): Boolean =
        inSection(
            "home", "ustensiles de cuisine", "batterie de cuisine", "cookware", "kitchen utensils", "bakeware",
        ) || inSection("home", "maison et cuisine", "kitchen") && named(
            "spatule", "passoire", "louche", "torchon", "torchons", "casserole", "poele", "fouet",
            "couteau de cuisine", "planche a decouper", "saladier", "balance de cuisine",
            "spatula", "colander", "ladle", "saucepan", "frying pan", "whisk", "kitchen knife",
            "cutting board", "mixing bowl", "kitchen scale",
        ) || inSection("accessories", "electronique du quotidien") && named("balance de cuisine", "kitchen scale") ||
            inSection("electronics", "appareils de cuisine", "kitchen appliances")

    private fun isAthleticFootwear(): Boolean =
        inSection("footwear", "sport", "chaussures de sport", "athletic shoes", "running", "randonnee", "hiking") ||
            (category == "footwear" || inSection("fashion", "chaussures", "shoes")) && named(
                "baskets sport", "baskets de sport", "chaussures de course", "chaussures de trail",
                "chaussures de randonnee", "sandales de marche", "running shoes", "trail running shoes",
                "training shoes", "hiking shoes", "hiking boots", "walking sandals",
            )

    private fun isSportsApparel(): Boolean =
        inSection("fashion", "sport", "vetements de sport", "sportswear", "activewear") ||
            category == "fashion" && named(
                "pantalon de jogging", "tenue de sport", "short de sport", "legging de sport", "brassiere de sport",
                "running shorts", "training shorts", "sports bra",
            )

    private fun isSportsEquipment(): Boolean =
        category == "sport" || category == "sports" || category == "sporting goods" ||
            inSection("accessories", "accessoires de sport", "sports accessories") ||
            inSection("accessories", "gants", "gloves") && named("gants de velo", "cycling gloves") ||
            (inSection("accessories", "electronique du quotidien") ||
                inSection("electronics", "objets connectes", "wearables")) &&
            named("bracelet d activite", "fitness tracker", "activity tracker")

    private fun isOfficeOrSchoolSupply(): Boolean =
        category == "office" || category == "school" ||
            inSection("home", "quotidien et bureau", "papeterie", "stationery", "fournitures scolaires", "school supplies")

    private fun isStationery(): Boolean =
        isOfficeOrSchoolSupply() && named(
            "carnet", "cahier", "notebook", "stylos", "stylo", "pen", "trousse", "pencil case",
            "calculatrice", "calculator", "pochette documents", "mini agrafeuse", "kit prise de notes",
        )

    private fun isSchoolBag(): Boolean =
        (isOfficeOrSchoolSupply() || inSection("accessories", "sacs et etuis", "sacs scolaires")) &&
            named("cartable", "sac scolaire", "sac a dos scolaire", "school bag", "school backpack")

    private fun isLaptop(): Boolean = inSection("electronics", "laptops", "ordinateurs portables")

    private fun isHomeEquipment(): Boolean =
        inSection(
            "home", "maison et cuisine", "mobilier", "meubles", "furniture", "literie", "bedding",
            "salle de bain", "bathroom", "bath", "rangement", "storage", "linge de maison",
        ) || category == "home" && named(
            "chaise", "chair", "lit", "bed", "serviette", "towel", "brosse menage", "panier rangement",
        )

    private fun isPowerStrip(): Boolean =
        inSection("electronics", "charge et alimentation") && named("multiprise")

    private fun inSection(category: String, vararg subcategories: String): Boolean =
        this.category == category && subcategory in subcategories

    private fun named(vararg prefixes: String): Boolean = prefixes.any { name == it || name.startsWith("$it ") }
}

private fun String.collectionText(): String =
    searchText().split(' ').filter(String::isNotBlank).joinToString(" ")
