package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CatalogApiClient
import dev.orestegabo.sequo.core.catalog.CategoryBrowseFilters
import dev.orestegabo.sequo.core.catalog.CategoryBrowseSort
import dev.orestegabo.sequo.core.catalog.categoryBrowseChoices
import dev.orestegabo.sequo.core.catalog.categoryListings
import dev.orestegabo.sequo.core.catalog.filterCategoryListings
import dev.orestegabo.sequo.core.catalog.StorefrontPhotoKind
import dev.orestegabo.sequo.core.catalog.catalogCameraVersion
import dev.orestegabo.sequo.core.catalog.catalogPhotoRequestUrl
import dev.orestegabo.sequo.core.catalog.catalogPhotoSources
import dev.orestegabo.sequo.core.catalog.marketShopDirectory
import dev.orestegabo.sequo.core.catalog.searchProducts
import dev.orestegabo.sequo.core.catalog.selectedColor
import dev.orestegabo.sequo.core.catalog.storefrontPhotoUrl
import dev.orestegabo.sequo.core.catalog.thumbnailFor
import dev.orestegabo.sequo.core.network.NetworkConfig
import dev.orestegabo.sequo.ui.markets.marketKey
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.*

class CatalogApiClientTest {
    private val product = """{"id":"product-new","merchantId":"merchant-new","name":"Gourde publiée","detail":"Article standard","priceCfa":2200}"""
    private fun response(extra: String = "", merchantProducts: String = product, globalProducts: String = product) = """{
      "merchants":[{"id":"merchant-new","name":"Vraie boutique","status":"ACTIVE"$extra,"products":[$merchantProducts]}],
      "products":[$globalProducts]
    }"""
    private suspend fun <T> withCatalog(payload: String, test: suspend (CatalogApiClient) -> T): T =
        withCatalog({ payload }, test = test)

    private suspend fun <T> withCatalog(
        payload: () -> String,
        verifyRequest: (Url) -> Unit = {},
        test: suspend (CatalogApiClient) -> T,
    ): T {
        val http = HttpClient(MockEngine { request ->
            assertEquals("/api/catalog/home", request.url.encodedPath)
            verifyRequest(request.url)
            respond(payload(), HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
        }) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } }
        return try { test(CatalogApiClient(http)) } finally { http.close() }
    }

    @Test fun compactPageRequestsTwelveOffersAndJoinsItsMerchantMetadataInServerOrder() = runBlocking {
        val secondProduct = product.replace("product-new", "product-second")
        val compactPage = response(merchantProducts = "", globalProducts = "$secondProduct,$product")
            .dropLast(1) + ""","productPage":{"total":26,"nextOffset":24}}"""
        withCatalog(
            payload = { compactPage },
            verifyRequest = { url ->
                assertEquals("footwear", url.parameters["category"])
                assertEquals("12", url.parameters["limit"])
                assertEquals("12", url.parameters["offset"])
            },
        ) { client ->
            val catalog = client.productPage(limit = 12, offset = 12, category = "footwear")
            val expected = listOf("product-second", "product-new")
            assertEquals(expected, catalog.products.map { it.product.id })
            assertEquals(expected, catalog.shops.single().products.map { it.id })
            assertSame(catalog.shops.single(), catalog.products.first().shop)
            assertEquals(26, catalog.productPage?.total)
            assertEquals(24, catalog.productPage?.nextOffset)
        }
    }

    @Test fun homePreviewJoinsCompactPromotionsAndRecognizesTheOldServerResponse() = runBlocking {
        val compactPreview = response(merchantProducts = "").dropLast(1) +
            ""","preview":true,"promotions":[{"id":"promo-new","headline":"Offer","title":"Gourde","subtitle":"Today","productId":"product-new"}]}"""
        withCatalog(
            payload = { compactPreview },
            verifyRequest = { url -> assertEquals("true", url.parameters["preview"]) },
        ) { client ->
            val catalog = client.homePreview()
            assertTrue(catalog.isPreview)
            assertSame(catalog.shops.single(), catalog.promotions.single().shop)
            assertEquals("product-new", catalog.promotions.single().product.id)
        }
        withCatalog(response()) { client ->
            val catalog = client.homePreview()
            assertFalse(catalog.isPreview)
            assertNull(catalog.productPage)
            assertSame(catalog.shops.single(), catalog.products.single().shop)
        }
    }

    @Test fun taxonomyKeysDriveFiltersAndBilingualSearchWhileLegacyLabelsStayDiscoverable() = runBlocking {
        fun offer(id: String, name: String, fields: String) =
            """{"id":"$id","merchantId":"merchant-new","name":"$name","priceCfa":2000,${fields.removeSurrounding("{", "}")}}"""
        val shoe = offer("shoe", "Sprint ZX", """{"category":"footwear","subcategory":"Trainers"}""")
        val meal = offer("meal", "Plat du chef", """{"category":"food","subcategory":"hot-meals","preparationNotesAllowed":true}""")
        val grain = offer("grain", "Mil entier", """{"category":"grocery","subcategory":"Pantry","packQuantity":3}""")
        val legacy = offer("legacy", "Atelier test", """{"category":"grocery","subcategory":"Legacy shelf"}""")
        val products = listOf(shoe, meal, grain, legacy).joinToString(",")
        val payload = response(merchantProducts = products, globalProducts = products).dropLast(1) + """,
            "categories":[
                {"key":"footwear","title":"Footwear","titleFr":"Chaussures","aliases":["shoes"],
                 "supportLabel":"Shoes","accentHex":"#224433","subcategories":[{"key":"sneakers","title":"Sneakers","titleFr":"Baskets","aliases":["trainers"]}]},
                {"key":"food","title":"Food","titleFr":"Restauration","supportLabel":"Hot food","accentHex":"#224433",
                 "subcategories":[{"key":"hot-meals","title":"Hot meals","titleFr":"Plats chauds"}]},
                {"key":"grocery","title":"Grocery","titleFr":"Épicerie","supportLabel":"Groceries","accentHex":"#224433",
                 "subcategories":[{"key":"pantry","title":"Pantry","titleFr":"Épicerie sèche"}]}
            ]}"""
        withCatalog(payload) { client ->
            val snapshot = client.home()
            assertEquals(listOf("shoe"), snapshot.searchProducts("Chaussures Baskets").map { it.product.id })
            assertEquals(listOf("shoe"), snapshot.searchProducts("trainers").map { it.product.id })
            assertEquals(listOf("meal"), snapshot.searchProducts("plats chauds").map { it.product.id })
            assertEquals(listOf("grain"), snapshot.searchProducts("epicerie seche").map { it.product.id })
            assertEquals(listOf("legacy"), snapshot.searchProducts("legacy shelf").map { it.product.id })
            val grocery = snapshot.categoryListings("grocery")
            val filtered = filterCategoryListings(grocery, CategoryBrowseFilters(productType = "pantry"), CategoryBrowseSort.Featured)
            assertEquals(listOf("grain"), filtered.map { it.product.id })
            assertEquals(3, filtered.single().product.packQuantity)
            assertEquals("Baskets", categoryBrowseChoices(snapshot.categoryListings("footwear")).productTypeLabels["sneakers"]?.titleFr)
            assertTrue(snapshot.categoryListings("food").single().product.preparationNotesAllowed)
        }
    }

    @Test fun missingPriceIsDistinguishedFromAnExplicitZeroForSearchSorting() = runBlocking {
        val missing = product.replace("2200", "null")
        withCatalog(response(merchantProducts = missing, globalProducts = missing)) { client ->
            assertFalse(client.home().products.single().product.hasKnownPrice)
        }
        val free = product.replace("2200", "0")
        withCatalog(response(merchantProducts = free, globalProducts = free)) { client ->
            val actual = client.home().products.single().product
            assertTrue(actual.hasKnownPrice)
            assertEquals(0, actual.priceCfa)
        }
    }

    @Test fun productPhotoGalleryKeepsTheCoverFirstAndShowsOnlyServerSuppliedPhotos() = runBlocking {
        val cover = "/api/catalog/products/product-new/image"
        val firstSupplement = "https://fixtures.invalid/shoe-side.jpg"
        val secondSupplement = "https://fixtures.invalid/shoe-sole.jpg"
        val listedPhotos = listOf(firstSupplement, cover, firstSupplement, "", "/api/catalog/products/other-product/image", secondSupplement)
        val photoJson = listedPhotos.joinToString(",") { "\"$it\"" }
        val galleryProduct = product.dropLast(1) + ""","imageUrl":"$cover","imageUrls":[$photoJson]}"""
        withCatalog(response(merchantProducts = galleryProduct, globalProducts = galleryProduct)) { client ->
            val catalog = client.home()
            val expected = listOf(cover, firstSupplement, secondSupplement)
            assertEquals(expected, catalog.products.single().product.catalogPhotoSources())
            assertEquals(expected, catalog.shops.single().products.single().catalogPhotoSources())
        }
    }

    @Test fun listImagesUseOnlyTheMatchingThumbnailAndKeepOriginalGalleryUrls() = runBlocking {
        val cover = "/api/catalog/products/product-new/image"
        val thumbnail = "$cover?variant=thumbnail"
        val supplement = "https://fixtures.invalid/detail.jpg"
        val withThumbnail = product.dropLast(1) + """,
            "imageUrl":"$cover","imageUrls":["$cover","$supplement"],"thumbnailUrl":"$thumbnail",
            "cameraVerified":true,"capturedAtLabel":"2026-11-09T12:00:00Z"}"""
        val shopLogo = "/api/catalog/merchant-images/merchant-new/logo/01234567-89ab-cdef-0123-456789abcdef"
        withCatalog(response(extra = ",\"logoUrl\":\"$shopLogo\",\"logoThumbnailUrl\":\"$shopLogo?variant=thumbnail\"",
            merchantProducts = withThumbnail, globalProducts = withThumbnail)) { client ->
            val snapshot = client.home()
            val item = snapshot.products.single().product
            val shop = snapshot.shops.single()
            val root = NetworkConfig.BaseUrl.trimEnd('/')
            assertEquals(listOf(cover, supplement), item.catalogPhotoSources())
            assertEquals(thumbnail, item.thumbnailFor(cover))
            val originalRequest = catalogPhotoRequestUrl(item.id, cover, item.catalogCameraVersion)!!
            val version = originalRequest.substringAfter("?v=")
            assertEquals("$root$thumbnail&v=$version", catalogPhotoRequestUrl(item.id, thumbnail, item.catalogCameraVersion))
            assertNull(item.thumbnailFor(supplement))
            assertNull(item.copy(thumbnailUrl = "/api/catalog/products/another/image?variant=thumbnail").thumbnailFor(cover))
            assertNull(catalogPhotoRequestUrl(item.id, "$thumbnail&redirect=other"))
            assertEquals("$root$shopLogo?variant=thumbnail", shop.storefrontPhotoUrl(StorefrontPhotoKind.Logo, thumbnail = true))
            assertEquals("$root$shopLogo", shop.storefrontPhotoUrl(StorefrontPhotoKind.Logo))
        }
        withCatalog(response()) { client ->
            assertNull(client.home().products.single().product.thumbnailFor(cover))
        }
    }

    @Test fun colorPhotosFollowActiveOptionsWhileOldCatalogEntriesKeepTheirCover() = runBlocking {
        val cover = "/api/catalog/products/product-new/image"
        val bluePhoto = "https://fixtures.invalid/shirt-blue.jpg"
        val redPhoto = "https://fixtures.invalid/shirt-red.jpg"
        val listing = product.dropLast(1) + """,
            "imageUrl":"$cover","cameraVerified":true,
            "customizations":[
                {"id":"size","name":"Taille","type":"SIZE","minChoices":1,"maxChoices":1,"options":[
                    {"id":"m","name":"M","active":true,"priceDeltaCfa":0,"imageUrl":"$redPhoto"}
                ]},
                {"id":"color","name":"Couleur","type":"COLOR","minChoices":1,"maxChoices":1,"options":[
                    {"id":"blue","name":"Bleu","active":true,"priceDeltaCfa":0,"imageUrl":"$bluePhoto"},
                    {"id":"red","name":"Rouge","active":true,"priceDeltaCfa":0,"imageUrl":"$redPhoto"},
                    {"id":"black","name":"Noir","active":true,"priceDeltaCfa":0},
                    {"id":"white","name":"Blanc","active":false,"priceDeltaCfa":0,"imageUrl":"$redPhoto"},
                    {"id":"cream","name":"Crème","active":true,"priceDeltaCfa":0,"imageUrl":"http://fixtures.invalid/unsafe.jpg"}
                ]}
            ]}"""
        withCatalog(response(merchantProducts = listing, globalProducts = listing)) { client ->
            val item = client.home().products.single().product
            val size = mapOf("size" to setOf("m"))
            assertNull(item.selectedColor(size))
            val blue = item.selectedColor(size + ("color" to setOf("blue")))
            assertEquals("blue", blue?.optionId)
            assertEquals("Bleu", blue?.name)
            assertEquals(bluePhoto, blue?.imageSource)
            assertEquals(redPhoto, item.selectedColor(size + ("color" to setOf("red")))?.imageSource)
            val black = item.selectedColor(size + ("color" to setOf("black")))
            assertEquals("black", black?.optionId)
            assertNull(black?.imageSource)
            assertNull(item.selectedColor(size + ("color" to setOf("cream")))?.imageSource)
            assertNull(item.selectedColor(size + ("color" to setOf("white"))))
            assertNull(item.selectedColor(size + ("color" to setOf("blue", "red"))))
            assertNull(item.selectedColor(emptyMap()))
            assertEquals(listOf(cover), item.catalogPhotoSources())
            assertTrue(item.isCameraVerified)
        }
    }

    @Test fun replacingCameraPhotoChangesCardAndDetailRequestForTheSameServerPath() = runBlocking {
        val cover = "/api/catalog/products/product-new/image"
        val supplement = "https://fixtures.invalid/bottle-side.jpg"
        fun photo(capturedAt: String) = product.dropLast(1) +
            ""","imageUrl":"$cover","cameraVerified":true,"capturedAtLabel":"$capturedAt","imageUrls":["$supplement"]}"""
        var listed = photo("2026-11-09T12:00:00Z")
        withCatalog({ response(merchantProducts = listed, globalProducts = listed) }) { client ->
            val before = client.home().products.single().product
            listed = photo("2026-11-09T12:01:00Z")
            val after = client.home().shops.single().products.single()
            assertEquals(listOf(cover, supplement), before.catalogPhotoSources())
            assertEquals(before.catalogPhotoSources(), after.catalogPhotoSources())
            val base = NetworkConfig.BaseUrl.trimEnd('/') + cover
            assertEquals("$base?v=1794225600.0", catalogPhotoRequestUrl(before.id, cover, before.catalogCameraVersion))
            assertEquals("$base?v=1794225660.0", catalogPhotoRequestUrl(after.id, cover, after.catalogCameraVersion))
            assertEquals(supplement, catalogPhotoRequestUrl(after.id, supplement, after.catalogCameraVersion))
            assertNull(catalogPhotoRequestUrl(after.id, "/api/catalog/products/other/image", after.catalogCameraVersion))
        }
    }

    @Test fun catalogRefreshUsesTheServerSelectedCoverAndNewGalleryOrder() = runBlocking {
        val front = "https://fixtures.invalid/bottle-front.jpg"
        val side = "https://fixtures.invalid/bottle-side.jpg"
        val label = "https://fixtures.invalid/bottle-label.jpg"
        var orderedPhotos = listOf(front, side, label)
        withCatalog({
            val listing = genericGalleryProduct(orderedPhotos)
            response(merchantProducts = listing, globalProducts = listing)
        }) { client ->
            val original = client.home()
            assertEquals(front, original.products.single().product.catalogPhotoSources().first())
            assertEquals(orderedPhotos, original.shops.single().products.single().catalogPhotoSources())

            orderedPhotos = listOf(label, side, front)
            val refreshed = client.home()
            val cardProduct = refreshed.products.single().product
            val detailProduct = refreshed.shops.single().products.single()
            assertEquals(label, cardProduct.imageUrl)
            assertEquals(label, cardProduct.catalogPhotoSources().first())
            assertEquals(orderedPhotos, detailProduct.catalogPhotoSources())
            assertFalse(cardProduct.isCameraVerified)
            assertNull(detailProduct.catalogCameraVersion)
            assertEquals("reference-bottle", detailProduct.productReference?.id)
        }
    }

    @Test fun removingCoverKeepsTheRemainingOrderAndDoesNotInventVerification() = runBlocking {
        val removedCover = "https://fixtures.invalid/bottle-front.jpg"
        val cap = "https://fixtures.invalid/bottle-cap.jpg"
        val label = "https://fixtures.invalid/bottle-label.jpg"
        var orderedPhotos = listOf(removedCover, cap, label)
        withCatalog({
            val listing = genericGalleryProduct(orderedPhotos)
            response(merchantProducts = listing, globalProducts = listing)
        }) { client ->
            assertEquals(removedCover, client.home().products.single().product.catalogPhotoSources().first())

            orderedPhotos = listOf(cap, label)
            val refreshed = client.home()
            val cardProduct = refreshed.products.single().product
            val detailProduct = refreshed.shops.single().products.single()
            assertEquals(cap, cardProduct.catalogPhotoSources().first())
            assertEquals(listOf(cap, label), detailProduct.catalogPhotoSources())
            assertFalse(detailProduct.isCameraVerified)
            assertNull(detailProduct.catalogCameraVersion)
            assertEquals("reference-bottle", detailProduct.productReference?.id)

            orderedPhotos = emptyList()
            val emptyGallery = client.home().products.single().product
            assertNull(emptyGallery.imageUrl)
            assertTrue(emptyGallery.catalogPhotoSources().isEmpty())
            assertFalse(emptyGallery.isCameraVerified)
            assertTrue(emptyGallery.isStandardProduct)
        }
    }

    private fun genericGalleryProduct(orderedPhotos: List<String>): String {
        val cover = orderedPhotos.firstOrNull()?.let { "\"$it\"" } ?: "null"
        val photos = orderedPhotos.joinToString(",") { "\"$it\"" }
        return product.dropLast(1) + """,
            "kind":"GenericSealedItem","imageUrl":$cover,"imageUrls":[$photos],"cameraVerified":false,
            "productReference":{"id":"reference-bottle","name":"Gourde publiée","category":"general"}}"""
    }

    @Test fun oldCatalogResponsesKeepShowingTheirSinglePhoto() = runBlocking {
        val cover = "https://fixtures.invalid/bottle.jpg"
        val singlePhoto = product.dropLast(1) + ""","imageUrl":"$cover"}"""
        withCatalog(response(merchantProducts = singlePhoto, globalProducts = singlePhoto)) { client ->
            assertEquals(listOf(cover), client.home().products.single().product.catalogPhotoSources())
        }
        withCatalog(response()) { client ->
            val oldProduct = client.home().products.single().product
            assertTrue(oldProduct.catalogPhotoSources().isEmpty())
            assertFalse(oldProduct.isStandardProduct)
        }
    }

    @Test fun merchantWithoutOptionalStorefrontRemainsVisibleWithoutInventedPublicClaims() = runBlocking {
        withCatalog(response()) { client ->
            val actual = client.home()
            val shop = actual.shops.single()
            assertEquals("Vraie boutique", shop.name)
            assertNull(shop.area); assertNull(shop.kind); assertNull(shop.distanceKm); assertNull(shop.eta)
            assertNull(shop.rating); assertNull(shop.openStatus); assertNull(shop.photoStatus); assertNull(shop.consolidation)
            assertNull(shop.description); assertNull(shop.contactEmail); assertNull(shop.contactPhone)
            assertNull(shop.logoUrl); assertNull(shop.coverUrl)
            val found = actual.searchProducts("gourde vraie boutique").single()
            assertSame(shop, found.shop)
            assertEquals("product-new", found.product.id)
            assertEquals("merchant-new", found.product.merchantId)
            assertEquals(2200, found.product.priceCfa)
            assertEquals("product-new", actual.featuredProductsFor("").single().second.id)
        }
    }

    @Test fun storefrontRefreshUsesTheSameShopKeyAndDisplaysOnlyThatShopsApprovedDetails() = runBlocking {
        val otherProduct = product.replace("product-new", "product-other").replace("merchant-new", "merchant-other")
        val logo = "/api/catalog/merchant-images/merchant-new/logo/2ac58191-fcfc-49a6-8a7f-d39352e21490"
        val cover = "/api/catalog/merchant-images/merchant-new/cover/2ac58191-fcfc-49a6-8a7f-d39352e21491"
        var saved = false
        withCatalog({
            val name = if (saved) "Atelier Tokoin" else "Vraie boutique"
            val details = if (saved) """,
                "area":"Tokoin","description":"Sacs fabriqués sur place","contactEmail":"shop@example.test",
                "contactPhone":"+22890000000","logoUrl":"$logo","coverUrl":"$cover"""" else ""
            """{"merchants":[
              {"id":"merchant-new","name":"$name","status":"ACTIVE"$details,"products":[$product]},
              {"id":"merchant-other","name":"Autre boutique","status":"ACTIVE","products":[$otherProduct]}
            ],"products":[$product,$otherProduct]}"""
        }) { client ->
            val original = client.home().marketShopDirectory().shops.single { it.name == "Vraie boutique" }
            saved = true
            val refreshed = client.home()
            val selected = refreshed.marketShopDirectory(area = "Tokoin").shops.single()
            val detail = refreshed.shops.single { it.marketKey == original.marketKey }
            assertSame(selected, detail)
            assertEquals("Atelier Tokoin", detail.name)
            assertEquals("Sacs fabriqués sur place", detail.description)
            assertEquals("shop@example.test", detail.contactEmail)
            assertEquals("+22890000000", detail.contactPhone)
            assertEquals(NetworkConfig.BaseUrl + logo, detail.storefrontPhotoUrl(StorefrontPhotoKind.Logo))
            assertEquals(NetworkConfig.BaseUrl + cover, detail.storefrontPhotoUrl(StorefrontPhotoKind.Cover))
            assertSame(detail, refreshed.searchProducts("gourde atelier tokoin").single().shop)
            val unrelated = refreshed.shops.single { it.marketKey == "merchant-other" }
            assertNull(unrelated.description)
            assertNull(unrelated.contactPhone)
            assertNull(unrelated.copy(logoUrl = logo).storefrontPhotoUrl(StorefrontPhotoKind.Logo))
            assertNull(detail.copy(coverUrl = logo).storefrontPhotoUrl(StorefrontPhotoKind.Cover))
            assertNull(detail.copy(logoUrl = "https://example.test/unapproved.jpg").storefrontPhotoUrl(StorefrontPhotoKind.Logo))
        }
    }

    @Test fun knownMetadataIncludingRealZeroDistanceIsPreservedAndSortsBeforeUnknownDistance() = runBlocking {
        val knownProduct = product.replace("product-new", "product-known").replace("merchant-new", "merchant-known")
        val payload = """{"merchants":[
          {"id":"merchant-new","name":"Vraie boutique","status":"ACTIVE","products":[$product]},
          {"id":"merchant-known","name":"Boutique connue","status":"ACTIVE","area":"Tokoin","kind":"Commerce","distanceKm":0.0,"eta":"35–45 min","photoStatus":"Photos validées","openStatus":"Open","rating":"4.8","consolidation":"SEQUO","products":[$knownProduct]}
        ],"products":[$product,$knownProduct]}"""
        withCatalog(payload) { client ->
            val actual = client.home()
            val known = actual.shops.last()
            assertEquals("Tokoin", known.area); assertEquals("Commerce", known.kind)
            assertEquals(0.0, known.distanceKm); assertEquals("35–45 min", known.eta)
            assertEquals("4.8", known.rating); assertEquals("Photos validées", known.photoStatus)
            assertEquals("Open", known.openStatus); assertEquals("SEQUO", known.consolidation)
            assertEquals(listOf("product-known", "product-new"), actual.featuredProductsFor("").map { it.second.id })
        }
    }

    @Test fun blankOrInvalidMetadataDoesNotBecomeAnAvailableNearbyShopOrCreateAFallbackMerchant() = runBlocking {
        withCatalog(response(",\"area\":\"\",\"kind\":\" \",\"distanceKm\":-1.0,\"eta\":\"\",\"rating\":\"\",\"openStatus\":\"\",\"photoStatus\":\"\",\"consolidation\":\"\"")) { client ->
            val shop = client.home().shops.single()
            assertNull(shop.area); assertNull(shop.kind); assertNull(shop.distanceKm); assertNull(shop.eta)
            assertNull(shop.rating); assertNull(shop.openStatus); assertNull(shop.photoStatus); assertNull(shop.consolidation)
        }
        withCatalog("""{"merchants":[],"products":[$product]}""") { client ->
            val actual = client.home()
            assertTrue(actual.shops.isEmpty()); assertNull(actual.products.single().shop)
            assertTrue(actual.searchProducts("gourde").isEmpty())
        }
    }
}
