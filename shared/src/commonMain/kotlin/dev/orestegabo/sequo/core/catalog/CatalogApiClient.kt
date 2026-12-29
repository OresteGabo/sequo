package dev.orestegabo.sequo.core.catalog

import androidx.compose.ui.graphics.Color
import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.model.CatalogSubcategory
import dev.orestegabo.sequo.model.ProductOptionGroup
import dev.orestegabo.sequo.model.ProductVariantMatrix
import dev.orestegabo.sequo.model.SequoProduct
import dev.orestegabo.sequo.model.SequoProductListing
import dev.orestegabo.sequo.model.SequoProductLibraryItem
import dev.orestegabo.sequo.model.SequoPromo
import dev.orestegabo.sequo.model.SequoShop
import dev.orestegabo.sequo.model.SequoShopType
import dev.orestegabo.sequo.reference.HumanReference
import dev.orestegabo.sequo.reference.PublicReferenceKind
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable

internal class CatalogApiClient(
    private val httpClient: HttpClient = createSequoHttpClient(),
) {
    suspend fun home(category: String? = null, subcategory: String? = null): CatalogSnapshot =
        loadHome(category = category, subcategory = subcategory)

    suspend fun homePreview(): CatalogSnapshot = loadHome(preview = true)

    suspend fun productPage(
        limit: Int,
        offset: Int,
        category: String? = null,
        merchantId: String? = null,
    ): CatalogSnapshot = loadHome(category = category, merchantId = merchantId, limit = limit, offset = offset)

    private suspend fun loadHome(
        category: String? = null,
        subcategory: String? = null,
        merchantId: String? = null,
        preview: Boolean = false,
        limit: Int? = null,
        offset: Int? = null,
    ): CatalogSnapshot {
        val response = httpClient.get("/api/catalog/home") {
            url {
                category?.let { parameters.append("category", it) }
                subcategory?.let { parameters.append("subcategory", it) }
                merchantId?.let { parameters.append("merchantId", it) }
                if (preview) parameters.append("preview", "true")
                limit?.let { parameters.append("limit", it.toString()) }
                offset?.let { parameters.append("offset", it.toString()) }
            }
        }.body<CommerceHomeResponse>()

        return response.toCatalogSnapshot()
    }

    suspend fun product(productId: String): SequoProduct? = try {
        httpClient.get("/api/catalog/products/${productId.encodeURLPathPart()}") {
            header(HttpHeaders.CacheControl, "no-cache")
        }.body<CatalogProductResponse>().toProduct().also { check(matchesRequestedOffer(productId, it.id, it.publicReference)) }
    } catch (error: SequoApiException) {
        if (error.statusCode == 404) null else throw error
    }

    suspend fun shop(merchantId: String): SequoShop? = try {
        httpClient.get("/api/catalog/merchants/${merchantId.encodeURLPathPart()}") {
            header(HttpHeaders.CacheControl, "no-cache")
        }.body<MerchantStorefrontResponse>().toShop().also { check(matchesRequestedOffer(merchantId, it.id, it.publicReference)) }
    } catch (error: SequoApiException) {
        if (error.statusCode == 404) null else throw error
    }

    suspend fun offersByPublicReference(value: String): List<SequoProductListing> {
        val reference = requireNotNull(catalogPublicReference(value))
        if (reference.first() == PublicReferenceKind.MERCHANT.prefix) {
            val storefront = shop(reference) ?: return emptyList()
            return storefront.products.map { SequoProductListing(storefront, it) }
        }
        val product = product(reference) ?: return emptyList()
        val storefront = product.merchantId?.let { shop(it) } ?: return emptyList()
        return listOf(SequoProductListing(storefront, product))
    }

    suspend fun findPublishedPacks(query: String): List<SequoProductLibraryItem> =
        httpClient.get("/api/catalog/packaged-items") {
            url {
                parameters.append("q", query.trim().take(160))
                parameters.append("limit", "6")
            }
        }.body<PublishedPackMatchesResponse>().items

    suspend fun exactPackOffers(itemId: String, page: Int): ExactPackOffersPage {
        val response = httpClient.get("/api/catalog/packaged-items/${itemId.encodeURLPathPart()}/offers") {
            url {
                parameters.append("page", page.toString())
                parameters.append("limit", "20")
            }
            header(HttpHeaders.CacheControl, "no-cache")
        }.body<ExactPackOffersResponse>()
        check(response.item.id == itemId && response.page == page)
        return ExactPackOffersPage(
            item = response.item,
            items = response.offers.map { it.toListing(response.item) },
            page = response.page,
            hasMore = response.hasMore,
        )
    }

    suspend fun weeklyRanking(): WeeklyMarketRanking =
        httpClient.get("/api/catalog/weekly-ranking").body()
}

internal data class ExactPackOffersPage(
    val item: SequoProductLibraryItem,
    val items: List<SequoProductListing>,
    val page: Int,
    val hasMore: Boolean,
)

@Serializable
private data class PublishedPackMatchesResponse(val items: List<SequoProductLibraryItem>)

@Serializable
private data class ExactPackOffersResponse(
    val item: SequoProductLibraryItem,
    val offers: List<ExactPackOfferResponse>,
    val page: Int,
    val hasMore: Boolean,
)

@Serializable
private data class ExactPackOfferResponse(
    val productId: String,
    val productPublicReference: String? = null,
    val merchantId: String,
    val merchantName: String,
    val merchantPublicReference: String? = null,
    val area: String? = null,
    val priceCfa: Int? = null,
    val outOfStock: Boolean,
    val estimatedRestockDate: String? = null,
    val canAcceptOrders: Boolean,
    val orderingMode: String? = null,
) {
    fun toListing(item: SequoProductLibraryItem): SequoProductListing {
        val sources = item.offerGallerySources(productId)
        val product = CatalogProductResponse(
            id = productId,
            merchantId = merchantId,
            name = item.name,
            category = item.category,
            subcategory = item.subcategory,
            detail = item.description,
            priceCfa = priceCfa,
            imageUrl = sources.firstOrNull(),
            imageUrls = sources.drop(1),
            outOfStock = outOfStock,
            estimatedRestockDate = estimatedRestockDate,
            publicReference = productPublicReference,
            canAcceptOrders = canAcceptOrders,
            orderingMode = orderingMode,
            productLibraryItemId = item.id,
            productLibraryItem = item,
        )
        val shop = MerchantStorefrontResponse(
            id = merchantId,
            name = merchantName,
            area = area,
            status = "ACTIVE",
            publicReference = merchantPublicReference,
            canAcceptOrders = canAcceptOrders,
            scheduledDeliveryOnly = orderingMode == "SCHEDULED_ONLY",
        ).toShop()
        return SequoProductListing(shop, product.toProduct())
    }
}

internal data class CatalogSnapshot(
    val categories: List<SequoShopType>,
    val shops: List<SequoShop>,
    val products: List<SequoProductListingRecord>,
    val promotions: List<SequoPromo>,
    val isPreview: Boolean = false,
    val productPage: CatalogProductPage? = null,
) {
    val defaultCategoryKey: String = categories.firstOrNull()?.key.orEmpty()

    fun categoryFor(key: String): SequoShopType =
        categories.firstOrNull { it.key == key } ?: categories.firstOrNull() ?: fallbackCategory

    fun shopsForCategory(key: String): List<SequoShop> {
        if (key.isBlank()) return shops
        val categoryIds = products.filter { it.category == key }.map { it.product.id }.toSet()
        return shops.mapNotNull { shop ->
            val matchingProducts = shop.products.filter { it.id in categoryIds }
            matchingProducts.takeIf { it.isNotEmpty() }?.let { shop.copy(products = it) }
        }
    }

    fun featuredProductsFor(categoryKey: String): List<Pair<SequoShop, SequoProduct>> {
        val sourceShops = shopsForCategory(categoryKey)
        return sourceShops
            .flatMap { shop -> shop.products.map { product -> shop to product } }
            .sortedWith(
                compareByDescending<Pair<SequoShop, SequoProduct>> { it.second.hasDiscount }
                    .thenByDescending { it.second.isNegotiable }
                    .thenBy { it.first.distanceKm ?: Double.POSITIVE_INFINITY },
            )
            .take(8)
    }
}

@Serializable
internal data class CatalogProductPage(val total: Int, val nextOffset: Int? = null)

internal data class SequoProductListingRecord(
    val shop: SequoShop?,
    val product: SequoProduct,
    val category: String?,
    val subcategory: String?,
)

@Serializable
private data class CommerceHomeResponse(
    val categories: List<CatalogCategoryResponse> = emptyList(),
    val merchants: List<MerchantStorefrontResponse> = emptyList(),
    val products: List<CatalogProductResponse> = emptyList(),
    val promotions: List<CatalogPromotionResponse> = emptyList(),
    val preview: Boolean = false,
    val productPage: CatalogProductPage? = null,
)

@Serializable
private data class CatalogCategoryResponse(
    val key: String,
    val title: String,
    val supportLabel: String,
    val accentHex: String,
    val titleFr: String? = null,
    val aliases: List<String> = emptyList(),
    val subcategories: List<CatalogSubcategory> = emptyList(),
)

@Serializable
private data class MerchantStorefrontResponse(
    val id: String,
    val name: String,
    val status: String,
    val area: String? = null,
    val kind: String? = null,
    val distanceKm: Double? = null,
    val eta: String? = null,
    val photoStatus: String? = null,
    val openStatus: String? = null,
    val rating: String? = null,
    val consolidation: String? = null,
    val products: List<CatalogProductResponse> = emptyList(),
    val description: String? = null,
    val contactEmail: String? = null,
    val contactPhone: String? = null,
    val logoUrl: String? = null,
    val coverUrl: String? = null,
    val publicReference: String? = null,
    val canAcceptOrders: Boolean? = null,
    val scheduledDeliveryOnly: Boolean = false,
    val orderingStatus: String? = null,
    val logoThumbnailUrl: String? = null,
    val coverThumbnailUrl: String? = null,
)

@Serializable
private data class CatalogProductResponse(
    val id: String,
    val merchantId: String? = null,
    val name: String,
    val kind: String? = null,
    val category: String? = null,
    val subcategory: String? = null,
    val detail: String? = null,
    val priceCfa: Int? = null,
    val optionHint: String? = null,
    val originalPriceCfa: Int? = null,
    val bargainingEnabled: Boolean = false,
    val cameraVerified: Boolean = false,
    val capturedAtLabel: String? = null,
    val imageUrl: String? = null,
    val imageUrls: List<String> = emptyList(),
    val customizations: List<ProductOptionGroup> = emptyList(),
    val productReference: dev.orestegabo.sequo.model.SharedProductReference? = null,
    val preparationNotesAllowed: Boolean = false,
    val outOfStock: Boolean = false,
    val estimatedRestockDate: String? = null,
    val publicReference: String? = null,
    val canAcceptOrders: Boolean? = null,
    val orderingMode: String? = null,
    val subcategoryTitle: String? = null,
    val subcategoryTitleFr: String? = null,
    val packQuantity: Int? = null,
    val thumbnailUrl: String? = null,
    val variantMatrix: ProductVariantMatrix? = null,
    val productLibraryItemId: String? = null,
    val productLibraryItem: SequoProductLibraryItem? = null,
)

@Serializable
private data class CatalogPromotionResponse(
    val id: String,
    val headline: String,
    val title: String,
    val subtitle: String,
    val productId: String,
)

private fun CommerceHomeResponse.toCatalogSnapshot(): CatalogSnapshot {
    val mappedCategories = categories.map { it.toShopType() }
    val taxonomy = mappedCategories.associateBy { it.key }
    val mappedProducts = products.map { it.toProduct(taxonomy) }
    val pagedProductsByMerchant = if (preview || productPage != null) {
        mappedProducts.filter { it.merchantId != null }.groupBy { it.merchantId }
    } else null
    val mappedShops = merchants.map { merchant ->
        val shop = merchant.toShop(taxonomy)
        if (pagedProductsByMerchant == null) shop else shop.copy(products = pagedProductsByMerchant[shop.id].orEmpty())
    }
    val shopsByProductId = mappedShops
        .flatMap { shop -> shop.products.mapNotNull { product -> product.id.takeIf { it.isNotBlank() }?.let { it to shop } } }
        .toMap()
    val listings = mappedProducts.map { product ->
        SequoProductListingRecord(
            shop = shopsByProductId[product.id],
            product = product,
            category = product.categoryKey,
            subcategory = product.subcategory.takeIf(String::isNotBlank),
        )
    }
    val promotionsByProductId = products.associateBy { it.id }
    val promotionsByProductIdListing = listings.associateBy { it.product.id }
    val mappedPromotions = promotions.mapNotNull { promo ->
        val productResponse = promotionsByProductId[promo.productId] ?: return@mapNotNull null
        val listing = promotionsByProductIdListing[productResponse.id] ?: return@mapNotNull null
        val shop = listing.shop ?: return@mapNotNull null
        SequoPromo(
            headline = promo.headline,
            title = promo.title,
            subtitle = promo.subtitle,
            shop = shop,
            product = listing.product,
        )
    }
    return CatalogSnapshot(
        categories = mappedCategories.ifEmpty { listOf(fallbackCategory) },
        shops = mappedShops,
        products = listings,
        promotions = mappedPromotions,
        isPreview = preview,
        productPage = productPage,
    )
}

private fun CatalogCategoryResponse.toShopType(): SequoShopType =
    SequoShopType(
        key = key,
        title = title,
        supportLabel = supportLabel,
        accent = accentHex.toColorOrDefault(),
        titleFr = titleFr,
        aliases = aliases,
        subcategories = subcategories,
    )

private fun MerchantStorefrontResponse.toShop(taxonomy: Map<String, SequoShopType> = emptyMap()): SequoShop =
    SequoShop(
        name = name,
        area = area?.takeIf { it.isNotBlank() },
        kind = kind?.takeIf { it.isNotBlank() },
        distanceKm = distanceKm?.takeIf { it.isFinite() && it >= 0.0 },
        eta = eta?.takeIf { it.isNotBlank() },
        photoStatus = photoStatus?.takeIf { it.isNotBlank() },
        openStatus = openStatus?.takeIf { it.isNotBlank() },
        rating = rating?.takeIf { it.isNotBlank() },
        consolidation = consolidation?.takeIf { it.isNotBlank() },
        products = products.map { it.toProduct(taxonomy) },
        id = id.takeIf(String::isNotBlank),
        description = description?.takeIf(String::isNotBlank),
        contactEmail = contactEmail?.takeIf(String::isNotBlank),
        contactPhone = contactPhone?.takeIf(String::isNotBlank),
        logoUrl = logoUrl?.takeIf(String::isNotBlank),
        coverUrl = coverUrl?.takeIf(String::isNotBlank),
        publicReference = publicReference.normalizedReference(PublicReferenceKind.MERCHANT),
        canAcceptOrders = canAcceptOrders,
        scheduledDeliveryOnly = scheduledDeliveryOnly,
        orderingStatus = orderingStatus,
        logoThumbnailUrl = logoThumbnailUrl,
        coverThumbnailUrl = coverThumbnailUrl,
    )

private fun CatalogProductResponse.toProduct(taxonomy: Map<String, SequoShopType> = emptyMap()): SequoProduct {
    val selectedCategory = category?.let { value ->
        taxonomy[value] ?: taxonomy.values.firstOrNull {
            value.equals(it.title, ignoreCase = true) || it.aliases.any { alias -> value.equals(alias, ignoreCase = true) }
        }
    }
    val selectedSubcategory = subcategory?.let { code ->
        val entries = selectedCategory?.subcategories.orEmpty()
        entries.firstOrNull { it.key == code } ?: entries.firstOrNull {
            code.equals(it.title, ignoreCase = true) || code.equals(it.titleFr, ignoreCase = true) ||
                it.aliases.any { alias -> code.equals(alias, ignoreCase = true) }
        }
    }
    return SequoProduct(
        id = id,
        merchantId = merchantId,
        name = name,
        detail = detail.orEmpty(),
        priceCfa = priceCfa ?: 0,
        hasKnownPrice = priceCfa != null,
        label = selectedSubcategory?.title ?: subcategoryTitle ?: subcategory ?: category ?: "Catalog",
        optionHint = optionHint.orEmpty(),
        isNegotiable = bargainingEnabled && !outOfStock && (priceCfa ?: 0) > 1,
        subcategory = selectedSubcategory?.key ?: subcategory.orEmpty(),
        originalPriceCfa = originalPriceCfa,
        isCameraVerified = cameraVerified,
        capturedAtLabel = capturedAtLabel,
        imageUrl = imageUrl,
        imageUrls = imageUrls,
        customizations = customizations,
        productReference = productReference,
        preparationNotesAllowed = preparationNotesAllowed,
        outOfStock = outOfStock,
        estimatedRestockDate = estimatedRestockDate.takeIf { outOfStock },
        publicReference = publicReference.normalizedReference(PublicReferenceKind.PRODUCT),
        categoryKey = selectedCategory?.key ?: category?.takeIf(String::isNotBlank),
        canAcceptOrders = canAcceptOrders,
        orderingMode = orderingMode,
        subcategoryTitle = selectedSubcategory?.title ?: subcategoryTitle,
        subcategoryTitleFr = selectedSubcategory?.titleFr ?: subcategoryTitleFr,
        packQuantity = packQuantity,
        thumbnailUrl = thumbnailUrl,
        variantMatrix = variantMatrix,
        isStandardProduct = kind == "GenericSealedItem",
        productLibraryItemId = productLibraryItemId,
        productLibraryItem = productLibraryItem?.takeIf { it.id == productLibraryItemId },
    )
}

private fun matchesRequestedOffer(requested: String, id: String?, reference: String?): Boolean =
    requested == id || (reference != null && catalogPublicReference(requested) == reference)

private fun String?.normalizedReference(kind: PublicReferenceKind): String? =
    this?.let(HumanReference::normalize)?.takeIf { it.first() == kind.prefix }

private val fallbackCategory = SequoShopType(
    key = "all",
    title = "All",
    supportLabel = "Catalog",
    accent = Color(0xFF286A46),
)

private fun String.toColorOrDefault(): Color {
    val sanitized = removePrefix("#")
    return runCatching { Color(sanitized.toLong(16) or 0xFF000000) }
        .getOrDefault(Color(0xFF286A46))
}
