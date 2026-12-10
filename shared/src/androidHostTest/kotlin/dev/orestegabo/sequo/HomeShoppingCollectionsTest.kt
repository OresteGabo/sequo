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
