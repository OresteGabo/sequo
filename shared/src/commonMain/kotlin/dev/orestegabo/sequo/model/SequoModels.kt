package dev.orestegabo.sequo.model

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.orestegabo.sequo.data.*
import dev.orestegabo.sequo.domain.*
import dev.orestegabo.sequo.logic.*
import dev.orestegabo.sequo.model.*
import dev.orestegabo.sequo.theme.*
import dev.orestegabo.sequo.ui.account.*
import dev.orestegabo.sequo.ui.app.*
import dev.orestegabo.sequo.ui.basket.*
import dev.orestegabo.sequo.ui.catalog.*
import dev.orestegabo.sequo.ui.chrome.*
import dev.orestegabo.sequo.ui.components.*
import dev.orestegabo.sequo.ui.home.*
import dev.orestegabo.sequo.ui.markets.*
import dev.orestegabo.sequo.ui.orders.*
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.painterResource
import sequo.shared.generated.resources.*

internal enum class SequoSection(val label: String, val icon: ImageVector) {
    Markets("Markets", Icons.Filled.Storefront),
    Basket("Cart", Icons.Filled.ShoppingBasket),
    Home("Sequo", Icons.Filled.Home),
    Orders("Orders", Icons.AutoMirrored.Filled.ReceiptLong),
    Notifications("Notifications", Icons.Filled.Notifications),
    Settings("Settings", Icons.Filled.Settings),
}

internal val sequoPrimaryDestinations = listOf(
    SequoSection.Markets,
    SequoSection.Basket,
    SequoSection.Home,
    SequoSection.Orders,
    SequoSection.Settings,
)

internal data class SequoProduct(
    val id: String = "",
    val merchantId: String? = null,
    val name: String,
    val detail: String,
    val priceCfa: Int,
    val label: String,
    val optionHint: String,
    val bargainNote: String? = null,
    val isNegotiable: Boolean = bargainNote != null,
    val subcategory: String = "",
    val originalPriceCfa: Int? = null,
    val isCameraVerified: Boolean = false,
    val capturedAtLabel: String? = null,
    val imageUrl: String? = null,
    val customizations: List<ProductOptionGroup> = emptyList(),
    val productReference: SharedProductReference? = null,
    val hasKnownPrice: Boolean = true,
    val imageUrls: List<String> = emptyList(),
    val preparationNotesAllowed: Boolean = false,
    val outOfStock: Boolean = false,
    val publicReference: String? = null,
    val categoryKey: String? = null,
    val canAcceptOrders: Boolean? = null,
    val orderingMode: String? = null,
    val subcategoryTitle: String? = null,
    val subcategoryTitleFr: String? = null,
    val packQuantity: Int? = null,
    val thumbnailUrl: String? = null,
    val variantMatrix: ProductVariantMatrix? = null,
    val isStandardProduct: Boolean = false,
    val productLibraryItemId: String? = null,
    val productLibraryItem: SequoProductLibraryItem? = null,
    val estimatedRestockDate: String? = null,
) {
    val needsDetailsBeforeAdding: Boolean
        get() = customizations.isNotEmpty() || preparationNotesAllowed

    val requiredChoicesUnavailable: Boolean
        get() = customizations.any { group -> group.options.count { it.active } < group.minChoices } ||
            (variantMatrix?.enforceCombinations == true && variantMatrix.combinations.none { it.available })

    val availableForPurchase: Boolean
        get() = !outOfStock && !requiredChoicesUnavailable && canAcceptOrders != false

    val hasDiscount: Boolean
        get() = originalPriceCfa != null && originalPriceCfa > priceCfa
}

internal data class SequoShop(
    val name: String,
    val area: String?,
    val kind: String?,
    val distanceKm: Double?,
    val eta: String?,
    val photoStatus: String?,
    val openStatus: String?,
    val rating: String?,
    val consolidation: String?,
    val products: List<SequoProduct>,
    val id: String? = null,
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

internal data class SequoProductListing(
    val shop: SequoShop,
    val product: SequoProduct,
)

internal data class SequoShopType(
    val key: String,
    val title: String,
    val supportLabel: String,
    val accent: Color,
    val titleFr: String? = null,
    val aliases: List<String> = emptyList(),
    val subcategories: List<CatalogSubcategory> = emptyList(),
)

@Serializable
internal data class CatalogSubcategory(
    val key: String,
    val title: String,
    val titleFr: String? = null,
    val aliases: List<String> = emptyList(),
)

internal data class SequoPromo(
    val headline: String,
    val title: String,
    val subtitle: String,
    val shop: SequoShop,
    val product: SequoProduct,
)

@Serializable
internal data class ProductOption(
    val id: String, val name: String, val priceDeltaCfa: Int, val active: Boolean,
    val measureAmount: String? = null,
    val imageUrl: String? = null,
    val thumbnailUrl: String? = null,
)

@Serializable
internal data class ProductOptionGroup(
    val id: String, val name: String, val minChoices: Int, val maxChoices: Int, val options: List<ProductOption>,
    val type: String = "PREPARATION", val unit: String? = null,
)

@Serializable
internal data class ProductOptionSelection(val groupId: String, val optionIds: Set<String>)

@Serializable
internal data class ProductVariantMatrix(
    val combinations: List<ProductVariantCombination> = emptyList(),
    val enforceCombinations: Boolean = false,
    val defaultColorOptionId: String? = null,
)

@Serializable
internal data class ProductVariantCombination(
    val sizeOptionId: String,
    val colorOptionId: String,
    val available: Boolean,
    val priceDeltaCfa: Int = 0,
)

internal data class BasketEntry(
    val shop: SequoShop,
    val product: SequoProduct,
    val quantity: Int,
)

internal enum class SequoOrderState(val label: String) {
    Ordered("Ordered"),
    PaymentPending("Payment pending"),
    Paid("Paid"),
    MerchantAccepted("Merchant accepted"),
    MerchantDeclined("Merchant declined"),
    Preparing("Preparing"),
    ReadyForPickup("Ready for pickup"),
    PickedUp("Picked up"),
    InDelivery("In delivery"),
    DeliveryAttempted("Delivery attempted"),
    Delivered("Delivered"),
    ReturnRequested("Return requested"),
    ReturnInInspection("Return inspection"),
    RefundIssued("Refund issued"),
    ReturnRejected("Return rejected"),
    CancelledByCustomer("Cancelled by customer"),
    CancelledByMerchant("Cancelled by merchant"),
    CancelledBySequo("Cancelled by Sequo"),
}

internal data class OrderItem(
    val name: String,
    val quantity: Int,
)

internal data class OrderTimelineEvent(
    val state: SequoOrderState,
    val time: String,
    val detail: String,
    val isCurrent: Boolean,
)

internal enum class OrderDetailTab(val label: String) {
    Status("Status"),
    Details("Details"),
}

internal data class SequoOrder(
    val id: String,
    val sellers: List<String>,
    val items: List<OrderItem>,
    val state: SequoOrderState,
    val dateLine: String,
    val note: String,
    val amountCfa: Int,
    val paymentMethod: String,
    val pickupCode: String,
)

internal data class AppBarAction(
    val icon: ImageVector,
    val contentDescription: String,
    val emphasized: Boolean = false,
    val badge: String? = null,
)

@kotlinx.serialization.Serializable
internal data class SharedProductReference(val id: String, val name: String, val category: String,
    val aliases: List<String> = emptyList())
