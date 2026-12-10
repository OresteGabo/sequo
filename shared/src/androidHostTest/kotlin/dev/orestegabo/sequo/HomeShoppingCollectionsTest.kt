package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CatalogSnapshot
import dev.orestegabo.sequo.core.catalog.HomeShoppingNeed
import dev.orestegabo.sequo.core.catalog.SequoProductListingRecord
import dev.orestegabo.sequo.core.catalog.homeShoppingCollections
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoShop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class HomeShoppingCollectionsTest {
    @Test
    fun applicableOffersCanAppearInMultipleCollectionsAndKeepTheirIdentity() {
        val notes = offer("notes", "Kit prise de notes, carnet et stylos", "home", "Quotidien et bureau")
        val lunch = offer("lunch", "Boîte repas", "home", "Maison et cuisine")
        val productFromAnotherShop = notes.copy(
            shop = shop.copy(name = "Other shop"), product = notes.product.copy(id = "notes-other"),
        )
        val collections = snapshot(notes, lunch, notes, productFromAnotherShop).homeShoppingCollections()

        assertEquals(
            listOf(HomeShoppingNeed.BackToSchool, HomeShoppingNeed.SetUpHome, HomeShoppingNeed.WorkFromHome),
            collections.map { it.need },
        )
        val (school, home, work) = collections
        assertEquals(listOf("notes", "lunch", "notes-other"), school.listings.map { it.product.id })
        assertEquals(listOf("lunch"), home.listings.map { it.product.id })
        assertEquals(listOf("notes", "notes-other"), work.listings.map { it.product.id })
        assertSame(notes.shop, work.listings.first().shop)
        assertSame(notes.product, work.listings.first().product)
    }

    @Test
    fun matchingOffersWithoutPhotosRemainEligible() {
        val baby = offer("baby", "Body bébé en coton", "fashion", "Vetements enfants", imageUrl = null)
        val webcam = offer("webcam", "Webcam USB", "electronics", "Périphériques", imageUrl = null)
        val gift = offer("gift", "Cadre photo numérique", "accessories", "Électronique du quotidien", imageUrl = null)
        val collections = snapshot(
            baby,
            webcam,
            gift,
            offer("wrong-baby-section", "Body bébé en coton", "home", "Quotidien et bureau"),
            offer("not-for-work", "Télécommande universelle", "electronics", "Périphériques"),
            offer("wrong-section", "Webcam USB", "electronics", "Phones"),
            offer("unknown-price", "Créoles en acier doré", "accessories", "Bijoux")
                .let { it.copy(product = it.product.copy(hasKnownPrice = false)) },
            offer("no-shop", "Trousse zippée", "home", "Quotidien et bureau").copy(shop = null),
        ).homeShoppingCollections()

        val (work, babyCollection, gifts) = collections
        assertEquals(
            listOf(HomeShoppingNeed.WorkFromHome, HomeShoppingNeed.WelcomeBaby, HomeShoppingNeed.GiftsAndCelebrations),
            collections.map { it.need },
        )
        assertEquals(listOf("webcam"), work.listings.map { it.product.id })
        assertEquals(listOf("baby"), babyCollection.listings.map { it.product.id })
        assertEquals(listOf("gift"), gifts.listings.map { it.product.id })
        assertNull(work.listings.single().product.imageUrl)
    }

    @Test
    fun bilingualSchoolAndHomeEssentialsUseScopedCategories() {
        val collections = snapshot(
            offer("laptop", "Ordinateur portable 15 pouces", "electronics", "Laptops"),
            offer("locker", "Meuble à chaussures", "home", "Furniture"),
            offer("game", "Console de jeu", "electronics", "Consoles"),
            offer("notebook", "Notebook, ruled", "office", "Stationery"),
            offer("cahier", "Cahier grand format", "home", "Papeterie"),
            offer("calculator", "Calculator, basic", "school", "Supplies"),
            offer("calculatrice", "Calculatrice solaire", "home", "Quotidien et bureau"),
            offer("bag", "Cartable enfant", "accessories", "Sacs et étuis"),
            offer("wrong-bag", "Sac courses", "home", "Quotidien et bureau"),
            offer("wrong-calculator", "Calculator watch", "accessories", "Montres"),
            offer("chair", "Chaise pliante", "home", "Intérieur"),
            offer("bed", "Bed frame 140 cm", "home", "Intérieur"),
            offer("towel", "Serviette coton", "home", "Salle de bain"),
            offer("sheet", "Drap housse", "home", "Literie"),
            offer("storage", "Organisateur mural", "home", "Storage"),
            offer("wrong-furniture", "Chaise en chocolat", "food", "Chocolats"),
            offer("wrong-bed", "Bed cover", "footwear", "Sport"),
            offer("nursery", "Veilleuse bébé", "home", "Puériculture"),
            offer("party", "Guirlande multicolore", "home", "Articles de fête"),
        ).homeShoppingCollections().associateBy { it.need }

        assertEquals(
            listOf("laptop", "notebook", "cahier", "calculator", "calculatrice", "bag"),
            collections.getValue(HomeShoppingNeed.BackToSchool).listings.map { it.product.id },
        )
        assertEquals(
            listOf("locker", "chair", "bed", "towel", "sheet", "storage"),
            collections.getValue(HomeShoppingNeed.SetUpHome).listings.map { it.product.id },
        )
        assertEquals(
            listOf("laptop", "notebook", "cahier", "calculator", "calculatrice"),
            collections.getValue(HomeShoppingNeed.WorkFromHome).listings.map { it.product.id },
        )
        assertEquals(
            listOf("nursery"),
            collections.getValue(HomeShoppingNeed.WelcomeBaby).listings.map { it.product.id },
        )
        assertEquals(
            listOf("wrong-calculator", "party"),
            collections.getValue(HomeShoppingNeed.GiftsAndCelebrations).listings.map { it.product.id },
        )
    }

    @Test
    fun cookAMealIncludesIngredientsAndToolsAcrossDepartments() {
        val kitchenScale = offer("scale", "Balance de cuisine numérique", "accessories", "Électronique du quotidien")
        val collections = snapshot(
            offer("tomatoes", "Tomates", "grocery", "Fruits et légumes"),
            offer("rice", "Riz parfumé", "grocery", "Grains et céréales"),
            offer("milk", "Lait frais 1L", "grocery", "Pantry"),
            offer("oil", "Huile d’arachide", "grocery", "Boissons et huiles"),
            offer("pepper", "Black pepper", "grocery", "Spices and herbs"),
            offer("colander", "Passoire inox 20 cm", "home", "Maison et cuisine"),
            offer("pot", "Stockpot 5 L", "home", "Cookware"),
            kitchenScale,
            kitchenScale,
            offer("prepared-dish", "Riz au poulet", "food", "Repas chauds"),
            offer("prepared-pantry-dish", "Riz au poulet", "grocery", "Pantry"),
            offer("juice", "Jus de mangue", "grocery", "Boissons et huiles"),
            offer("ginger-drink", "Gingembre", "grocery", "Boissons et huiles"),
            offer("wrong-oil", "Huile de massage", "grocery", "Boissons et huiles"),
            offer("mug", "Mug céramique", "home", "Maison et cuisine"),
            offer("wrong-scale", "Balance de cuisine numérique", "electronics", "Phones"),
            offer("wrong-grocery", "Pagne wax", "grocery", ""),
        ).homeShoppingCollections()
        val cooking = collections.single { it.need == HomeShoppingNeed.CookAMeal }

        assertEquals(
            listOf("tomatoes", "rice", "milk", "oil", "pepper", "colander", "pot", "scale"),
            cooking.listings.map { it.product.id },
        )
        assertSame(kitchenScale.product, cooking.listings.last().product)
    }

    @Test
    fun getActiveIncludesSportingGoodsAndExcludesGenericShoesAndAccessories() {
        val active = snapshot(
            offer("running-shoes", "Chaussures de course légères", "footwear", "Sport"),
            offer("walking-sandals", "Sandales de marche à scratch", "footwear", "Hommes"),
            offer("legacy-sport-shoes", "Baskets sport", "fashion", "Chaussures"),
            offer("sportswear", "Running shorts", "fashion", "Vêtements adultes"),
            offer("equipment", "Tapis de yoga", "sports", "Fitness"),
            offer("cycling-gloves", "Gants de vélo sans doigts", "accessories", "Gants"),
            offer("activity-tracker", "Bracelet d’activité", "accessories", "Électronique du quotidien"),
            offer("urban-sneakers", "Baskets urbaines", "footwear", "Quotidien"),
            offer("fashion-sneakers", "Baskets en toile", "footwear", "Unisexe"),
            offer("everyday-gloves", "Gants en coton fin", "accessories", "Gants"),
            offer("everyday-watch", "Montre numérique", "accessories", "Montres"),
            offer("unrelated-sport", "Jus Sport", "grocery", "Sport"),
            offer("wrong-shoe-category", "Running shoes by Sequo", "grocery", "Produce"),
        ).homeShoppingCollections().single { it.need == HomeShoppingNeed.GetActive }

        assertEquals(
            listOf("running-shoes", "walking-sandals", "legacy-sport-shoes", "sportswear", "equipment",
                "cycling-gloves", "activity-tracker"),
            active.listings.map { it.product.id },
        )
    }

    private val shop = SequoShop(
        name = "Shop", area = null, kind = null, distanceKm = null, eta = null, photoStatus = null,
        openStatus = null, rating = null, consolidation = null, products = emptyList(),
    )

    private fun snapshot(vararg offers: SequoProductListingRecord) =
        CatalogSnapshot(emptyList(), listOf(shop), offers.toList(), emptyList())

    private fun offer(
        id: String,
        name: String,
        category: String,
        subcategory: String,
        imageUrl: String? = "https://example.test/cover.jpg",
    ) = SequoProductListingRecord(
        shop = shop,
        product = SequoProduct(
            id = id, name = name, detail = "", priceCfa = 500, label = "", optionHint = "", imageUrl = imageUrl,
        ),
        category = category,
        subcategory = subcategory,
    )
}
