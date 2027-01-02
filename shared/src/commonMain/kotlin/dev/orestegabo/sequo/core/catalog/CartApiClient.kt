package dev.orestegabo.sequo.core.catalog

import dev.orestegabo.sequo.core.network.SequoApiException
import dev.orestegabo.sequo.core.network.createSequoHttpClient
import dev.orestegabo.sequo.core.network.defaultNetworkJson
import dev.orestegabo.sequo.core.auth.SavedDeliveryAddress
import dev.orestegabo.sequo.model.ProductOptionSelection
import dev.orestegabo.sequo.logic.normalizedPreparationNote
import dev.orestegabo.sequo.model.ProductOptionGroup
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
internal data class CartItemBlock(val cartItemId: String, val productName: String, val reason: String)

internal open class CartItemsBlocked(
    cause: SequoApiException,
    val code: String,
    val items: List<CartItemBlock>,
    val cartItemIds: List<String>,
    val productId: String? = null,
) : Exception(cause)

internal class MerchantNotAcceptingOrders(
    cause: SequoApiException,
    cartItemIds: List<String> = emptyList(),
    items: List<CartItemBlock> = emptyList(),
) : CartItemsBlocked(cause, "merchant_not_accepting_orders", items, cartItemIds)

internal class CartBatchSaveUnavailable(cause: SequoApiException) : Exception(cause)

internal class DeliveryOptionUnavailable(cause: SequoApiException) : Exception(cause)

internal class DeliveryAddressOutsideZone(cause: SequoApiException) : Exception(cause)

internal class DeliveryModeRequired(
    cause: SequoApiException,
    val unavailableModes: List<DeliveryModeRestriction>,
) : Exception(cause)

@Serializable
private data class CartQuoteRejection(val code: String, val details: CartQuoteRejectionDetails? = null)

@Serializable
private data class CartQuoteRejectionDetails(
    val cartItemIds: List<String> = emptyList(),
    val items: List<CartItemBlock> = emptyList(),
    val productId: String? = null,
    val unavailableDeliveryModes: List<DeliveryModeRestriction> = emptyList(),
)

internal class CartApiClient(private val client: HttpClient = createSequoHttpClient()) {
    suspend fun cart(token: String): CartSnapshot = client.get("/api/cart") { bearerAuth(token) }.body()

    suspend fun put(
        token: String,
        productId: String,
        quantity: Int,
        selections: List<ProductOptionSelection>,
        bargainingThreadId: String? = null,
        preparationNote: String? = null,
    ): CartSnapshot = client.put("/api/cart/items") {
        bearerAuth(token)
        setBody(CartItemRequest(productId, quantity, selections, bargainingThreadId, preparationNote.normalizedPreparationNote()))
    }.body()

    suspend fun saveAddress(token: String, id: String?, address: DeliveryAddressInput): SavedDeliveryAddress =
        (if (id == null) client.post("/api/customer/addresses") { bearerAuth(token); setBody(address) }
        else client.put("/api/customer/addresses/$id") { bearerAuth(token); setBody(address) }).body()

    suspend fun setQuantity(token: String, lineId: String, quantity: Int): CartSnapshot =
        client.put("/api/cart/items/$lineId/quantity") {
            bearerAuth(token)
            setBody(CartQuantityRequest(quantity))
        }.body()

    suspend fun setSavedForLater(token: String, lineId: String, savedForLater: Boolean): CartSnapshot =
        client.put("/api/cart/items/$lineId/saved-for-later") {
            bearerAuth(token)
            setBody(CartSaveForLaterRequest(savedForLater))
        }.body()

    suspend fun setSavedForLater(token: String, lineIds: List<String>, savedForLater: Boolean): CartSnapshot {
        lineIds.singleOrNull()?.let { return setSavedForLater(token, it, savedForLater) }
        return try {
            client.put("/api/cart/items/saved-for-later") {
                bearerAuth(token)
                setBody(CartBatchSaveForLaterRequest(lineIds, savedForLater))
            }.body()
        } catch (error: SequoApiException) {
            if (lineIds.size > 1 && (error.statusCode == HttpStatusCode.NotFound.value ||
                    error.statusCode == HttpStatusCode.MethodNotAllowed.value)
            ) throw CartBatchSaveUnavailable(error)
            throw error
        }
    }

    suspend fun remove(token: String, lineId: String): CartSnapshot =
        client.delete("/api/cart/items/$lineId") { bearerAuth(token) }.body()

    suspend fun clear(token: String): CartSnapshot =
        client.delete("/api/cart") { bearerAuth(token) }.body()

    suspend fun quote(
        token: String,
        addressId: String?,
        relayPointId: String? = null,
        deliveryMode: String? = null,
        redeemLoyaltyPoints: Boolean = false,
        deliveryRequestId: String? = null,
    ): CartQuote = try {
        client.get("/api/cart/quote") {
            bearerAuth(token)
            addressId?.let { parameter("addressId", it) }
            relayPointId?.let { parameter("relayPointId", it) }
            deliveryRequestId?.let { parameter("deliveryRequestId", it) }
            deliveryMode?.let { parameter("deliveryMode", it) }
            if (redeemLoyaltyPoints) parameter("redeemLoyaltyPoints", true)
        }.body<CartQuote>().copy(redeemLoyaltyPoints = redeemLoyaltyPoints)
    } catch (error: SequoApiException) {
        val rejection = error.responseBody?.let { body ->
            runCatching { defaultNetworkJson.decodeFromString<CartQuoteRejection>(body) }.getOrNull()
        }
        val code = rejection?.code.takeIf { error.statusCode == 400 }
        val details = rejection?.details
        throw when (code) {
            "merchant_not_accepting_orders" -> MerchantNotAcceptingOrders(error, details?.cartItemIds.orEmpty(), details?.items.orEmpty())
            "product_out_of_stock", "product_selection_unavailable", "product_unavailable", "relay_items_not_supported" ->
                CartItemsBlocked(error, code, details?.items.orEmpty(), details?.cartItemIds.orEmpty(), details?.productId)
            "delivery_option_unavailable" -> DeliveryOptionUnavailable(error)
            "delivery_address_outside_zone" -> DeliveryAddressOutsideZone(error)
            "delivery_mode_required" -> DeliveryModeRequired(error, details?.unavailableDeliveryModes.orEmpty())
            else -> error
        }
    }

    suspend fun loyalty(token: String): LoyaltyBalance? = try {
        client.get("/api/customer/loyalty") { bearerAuth(token) }.body()
    } catch (error: SequoApiException) {
        if (error.statusCode == 404) null else throw error
    }

    suspend fun referralCode(token: String): String? = try {
        client.get("/api/referrals/code") { bearerAuth(token) }.body<CustomerReferralCode>().code
    } catch (error: SequoApiException) {
        if (error.statusCode == 404) null else throw error
    }

    suspend fun claimReferral(token: String, code: String): CustomerReferralClaim =
        client.post("/api/referrals/claim") {
            bearerAuth(token)
            setBody(CustomerReferralCode(code))
        }.body()

    suspend fun relayPoints(token: String): List<RelayDestination> = client.get("/api/cart/relay-points") { bearerAuth(token) }.body()

    suspend fun benefits(token: String): CustomerBenefits =
        client.get("/api/subscriptions/benefits") { bearerAuth(token) }.body<CustomerBenefits>().also {
            require(it.status in setOf("ACTIVE", "NO_APPROVED_SUBSCRIPTION", "PENDING_VERIFICATION", "EXPIRED") &&
                it.currency == "XOF" && it.availableReferralCreditCfa >= 0) { "Delivery benefits are unavailable." }
        }

    suspend fun paymentProviders(): List<CheckoutProvider> =
        client.get("/api/payments/providers").body()

    suspend fun checkout(token: String, quote: CartQuote, paymentProvider: String): CheckoutSummary =
        client.post("/api/orders/checkouts") {
            bearerAuth(token)
            setBody(
                CartCheckoutRequest(
                    quoteRevision = quote.revision,
                    paymentProvider = paymentProvider,
                    addressId = quote.addressId,
                    deliveryRequestId = quote.deliveryRequestId,
                    relayPointId = quote.relayPointId,
                    deliveryMode = quote.deliveryOption?.id,
                    testOrder = quote.testOrderAvailable,
                    redeemLoyaltyPoints = quote.redeemLoyaltyPoints,
                ),
            )
        }.body()

    suspend fun kkiapaySession(token: String, checkoutId: String): KkiapayPaymentLink =
        client.post("/api/orders/checkouts/$checkoutId/kkiapay-session") { bearerAuth(token) }.body()

    suspend fun refreshKkiapay(token: String, checkoutId: String): KkiapayPaymentStatus =
        client.post("/api/orders/checkouts/$checkoutId/kkiapay-refresh") { bearerAuth(token) }.body()

    suspend fun checkouts(token: String): List<CheckoutSummary> =
        client.get("/api/orders/checkouts") { bearerAuth(token) }.body()

    suspend fun orders(token: String): List<CustomerOrderDetails> =
        client.get("/api/orders") { bearerAuth(token) }.body()

    suspend fun confirmCustomerPickup(token: String, orderId: String, key: String): CustomerPickupOutcome {
        val order = orderId.encodeURLPathPart()
        try {
            val response = client.post("/api/orders/$order/pickup-confirmations") {
                bearerAuth(token)
                expectSuccess = false
                contentType(ContentType.Application.Json)
                setBody(CustomerPickupRequest(key))
            }
            if (response.status.isSuccess() && response.body<CustomerPickupReceipt>().matches(orderId)) {
                return CustomerPickupOutcome.Confirmed
            }
            if (response.status.value in setOf(400, 401, 403, 404, 409)) return CustomerPickupOutcome.Changed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A response or response body may be lost after the server commits the confirmation.
        }
        return checkCustomerPickup(token, orderId)
    }

    suspend fun checkCustomerPickup(token: String, orderId: String): CustomerPickupOutcome = try {
        val order = orderId.encodeURLPathPart()
        val receipts = client.get("/api/orders/$order/pickup-confirmations") {
            bearerAuth(token)
            header(HttpHeaders.CacheControl, "no-store")
        }.body<List<CustomerPickupReceipt>>()
        when {
            receipts.isEmpty() -> CustomerPickupOutcome.NoReceipt
            receipts.all { it.matches(orderId) } -> CustomerPickupOutcome.Confirmed
            else -> CustomerPickupOutcome.Unconfirmed
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        CustomerPickupOutcome.Unconfirmed
    }

    suspend fun deliveryPin(token: String, orderId: String, deliveryCode: String): CustomerDeliveryPin {
        val order = orderId.encodeURLPathPart()
        val delivery = deliveryCode.encodeURLPathPart()
        val response = client.post("/api/orders/$order/deliveries/$delivery/delivery-pin") {
            bearerAuth(token)
            header(HttpHeaders.CacheControl, "no-store")
            expectSuccess = false
        }
        if (response.status == HttpStatusCode.Conflict) {
            val code = try {
                response.body<DeliveryPinRejection>().code
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            throw CustomerDeliveryPinUnavailable(
                supportRequired = code in setOf("delivery_pin_managed_by_support", "delivery_pin_attempts_exhausted"),
            )
        }
        if (response.status == HttpStatusCode.NotFound) throw CustomerDeliveryPinUnavailable()
        check(response.status == HttpStatusCode.OK) { "Could not load delivery PIN." }
        return response.body<CustomerDeliveryPin>().also { credential ->
            check(credential.pin.matches(Regex("[0-9]{6}"))) { "Invalid delivery PIN response." }
        }
    }

    suspend fun relayPickups(token: String, orderId: String): List<CustomerRelayPickup> =
        client.get("/api/orders/$orderId/relay-pickups") { bearerAuth(token) }.body()

    suspend fun renewRelayPickup(token: String, orderId: String, parcelId: String) {
        client.post("/api/orders/$orderId/relay-pickups/$parcelId/credential") { bearerAuth(token) }
    }

    suspend fun returnEligibility(token: String, orderId: String): CustomerReturnEligibility =
        client.get("/api/returns/orders/$orderId/eligibility") { bearerAuth(token) }.body()

    suspend fun returns(token: String, orderId: String): List<CustomerReturnRequest> =
        client.get("/api/returns/orders/$orderId") { bearerAuth(token) }.body()

    suspend fun requestReturn(token: String, orderId: String, returnId: String, reason: String): CustomerReturnRequest =
        client.post("/api/returns") {
            bearerAuth(token)
            setBody(CustomerReturnRequestBody(orderId, returnId, reason))
        }.body()

    suspend fun confirmTestPayment(token:String,id:String): CheckoutSummary = client.post("/api/orders/checkouts/$id/test-payment") { bearerAuth(token) }.body()
    suspend fun testDispatch(token:String,id:String): TestDispatchState = client.get("/api/orders/checkouts/$id/test-dispatch") { bearerAuth(token) }.body()
    suspend fun assignTestRider(token:String,id:String,rider:String): TestDispatchState = client.post("/api/orders/checkouts/$id/test-dispatch") { bearerAuth(token);setBody(TestRiderAssignment(rider)) }.body()

    suspend fun demoJourney(token: String, checkoutId: String): DemoJourneyState {
        check(dev.orestegabo.sequo.core.network.NetworkConfig.Environment == "DEMO")
        return client.get("/api/demo/checkouts/$checkoutId") { bearerAuth(token) }.body()
    }

    suspend fun advanceDemo(token: String, checkoutId: String, action: String, riderId: String?): DemoJourneyState {
        check(dev.orestegabo.sequo.core.network.NetworkConfig.Environment == "DEMO")
        return client.post("/api/demo/checkouts/$checkoutId/advance") {
            bearerAuth(token); setBody(DemoJourneyStep(action, riderId))
        }.body()
    }

    fun close() = client.close()
}

@Serializable
private data class CartQuantityRequest(val quantity: Int)

@Serializable
private data class CartSaveForLaterRequest(val savedForLater: Boolean)

@Serializable
private data class CartBatchSaveForLaterRequest(val itemIds: List<String>, val savedForLater: Boolean)

@Serializable
private data class CartItemRequest(
    val productId: String,
    val quantity: Int,
    val selections: List<ProductOptionSelection>,
    val bargainingThreadId: String? = null,
    val preparationNote: String? = null,
)

@Serializable
internal data class CartSnapshot(
    val items: List<CartLine>,
    val totalItems: Int,
    val subtotalCfa: Int,
    val savedItems: List<CartLine> = emptyList(),
) {
    fun quantityAfter(lineId: String, delta: Int): Int? {
        require(delta == -1 || delta == 1)
        val line = items.singleOrNull { it.id == lineId } ?: savedItems.singleOrNull { it.id == lineId }
        return line?.let { (it.quantity + delta).coerceIn(1, 99) }
    }

    fun findLine(
        productId: String,
        selections: List<ProductOptionSelection>,
        bargainingThreadId: String? = null,
        includeSaved: Boolean = false,
        preparationNote: String? = null,
    ): CartLine? {
        val choices = selections.associate { it.groupId to it.optionIds }
        val note = preparationNote.normalizedPreparationNote()
        val lines = if (includeSaved) items + savedItems else items
        return lines.firstOrNull { line ->
            line.product.id == productId && line.bargainingThreadId == bargainingThreadId &&
                line.preparationNote == note && line.selections.associate { it.groupId to it.optionIds } == choices
        }
    }
}

@Serializable
internal data class CartLine(
    val id: String,
    val product: CartProduct,
    val quantity: Int,
    val selections: List<ProductOptionSelection>,
    val lineTotalCfa: Int?,
    val available: Boolean,
    val bargainingThreadId: String? = null,
    val negotiatedUnitPriceCfa: Int? = null,
    val negotiatedPriceExpiresAt: String? = null,
    val unavailableReason: String? = null,
    val relayRestriction: String? = null,
    val preparationNote: String? = null,
    val unavailabilityCode: String? = null,
    val unavailableOptionIds: List<String> = emptyList(),
)

// Older catalog responses omit the line restriction but include the product's server category.
internal val CartLine.relayBlockReason: String?
    get() = relayRestriction ?: when (product.category?.lowercase()) {
        "food", "grocery" -> "FOOD_OR_GROCERY"
        "perishable" -> "PERISHABLE"
        "sensitive", "pharmacy" -> "SENSITIVE"
        else -> null
    }

@Serializable
internal data class CartProduct(
    val id: String,
    val name: String,
    val customizations: List<ProductOptionGroup> = emptyList(),
    val imageUrl: String? = null,
    val imageUrls: List<String> = emptyList(),
    val thumbnailUrl: String? = null,
    val category: String? = null,
    val estimatedRestockDate: String? = null,
)

@Serializable
internal data class CartQuote(
    val addressId: String? = null,
    val revision: String,
    val productTotalCfa: Int,
    val optionTotalCfa: Int,
    val serviceFeeCfa: Int,
    val deliveryFeeCfa: Int,
    val totalCfa: Int,
    val relayPointId: String? = null,
    val fulfillmentMode: String = "HOME",
    val deliveryOption: DeliveryModeOffer? = null,
    val availableDeliveryModes: List<DeliveryModeOffer> = emptyList(),
    val unavailableDeliveryModes: List<DeliveryModeRestriction> = emptyList(),
    val deliveryBaseFeeCfa: Int? = null,
    val subscriptionDiscountCfa: Int = 0,
    val loyaltyDiscountCfa: Int = 0,
    val referralCreditAppliedCfa: Int = 0,
    val testOrderAvailable: Boolean = false,
    val loyaltyPointsApplied: Int = 0,
    val welcomeCreditAppliedCfa: Int = 0,
    val welcomeCreditPending: Boolean = false,
    val deliveryRequestId: String? = null,
    @Transient val redeemLoyaltyPoints: Boolean = false,
)


@Serializable
private data class CartCheckoutRequest(
    val quoteRevision: String,
    val deliveryRequestId: String? = null,
    val paymentProvider: String,
    val addressId: String? = null,
    val relayPointId: String? = null,
    val deliveryMode: String? = null,
    val testOrder: Boolean = false,
    val redeemLoyaltyPoints: Boolean = false,
)

@Serializable
internal data class CheckoutSummary(
    val paymentProvider: String? = null,
    val paymentSandbox: Boolean = false,
    val checkoutId: String,
    val orderId: String? = null,
    val status: String,
    val totalCfa: Int,
    val destinationLabel: String? = null,
    val createdAt: String,
    val lines: List<OrderedProduct>,
    val publicReference: String? = null,
    val orderReference: String? = null,
    val testOrder: Boolean = false,
)

internal enum class CustomerPickupOutcome { Confirmed, NoReceipt, Unconfirmed, Changed }

@Serializable
private data class CustomerPickupRequest(val idempotencyKey: String)

@Serializable
private data class CustomerPickupReceipt(val orderId: String, val confirmedAt: String, val orderStatus: String) {
    fun matches(expectedOrderId: String): Boolean = orderId == expectedOrderId && confirmedAt.isNotBlank() &&
        orderStatus in setOf("DELIVERED", "RETURN_REQUESTED", "REFUNDED")
}

@Serializable
internal data class CustomerOrderDetails(
    val order: CustomerOrder,
    val lines: List<OrderedProduct>,
    val deliveries: List<CustomerDeliveryTracking> = emptyList(),
    val merchantSubOrders: List<CustomerMerchantSubOrder> = emptyList(),
    val timeline: List<CustomerOrderTimelineEvent> = emptyList(),
    val orderUnderReview: Boolean? = null,
    val refundStatus: String? = null,
    val returnState: String? = null,
    val refundAmountCfa: Int? = null,
    val refundUpdatedAt: String? = null,
)

@Serializable
internal data class CustomerMerchantSubOrder(
    val status: String,
    val preparingAt: String? = null,
    val packedReadyAt: String? = null,
    val packageCount: Int? = null,
    val merchantId: String? = null,
    val acceptedAt: String? = null,
    val handedToCourierAt: String? = null,
    val responseState: String? = null,
    val cancellationReviewPending: Boolean? = null,
)

@Serializable
internal data class CustomerOrderTimelineEvent(val eventType: String, val createdAt: String)

@Serializable
internal data class CustomerDeliveryTracking(
    val deliveryCode: String,
    val status: String,
    val updatedAt: String,
    val relayDestination: RelayDestination? = null,
    val relayDepositedAt: String? = null,
    val deliveryOption: DeliveryModeOffer? = null,
    val publicReference: String? = null,
    val orderReference: String? = null,
    val destinationType: String? = null,
    val courierAssigned: Boolean? = null,
    val acceptedAt: String? = null,
    val pickupAt: String? = null,
    val deliveredAt: String? = null,
    val merchantId: String? = null,
)

@Serializable
internal class CustomerDeliveryPin(val pin: String, val expiresAt: String)

internal class CustomerDeliveryPinUnavailable(val supportRequired: Boolean = false) : Exception()

@Serializable
private class DeliveryPinRejection(val code: String)

@Serializable
internal data class RelayDestination(val id: String, val name: String, val city: String? = null,
    val neighborhood: String? = null, val landmark: String? = null,
    val latitude: Double? = null, val longitude: Double? = null,
    val todayOpensAt: String? = null, val todayClosesAt: String? = null)

@Serializable
internal data class CustomerOrder(
    val id: String,
    val checkoutId: String,
    val orderStatus: String,
    val totalCfa: Int,
    val createdAt: String,
    val publicReference: String? = null,
    val checkoutReference: String? = null,
    val testOrder: Boolean = false,
    val route: String? = null,
    val requiresConsolidation: Boolean? = null,
    val paymentStatus: String? = null,
    val deliveredAt: String? = null,
)

@Serializable
internal data class OrderedProduct(
    val productName: String,
    val quantity: Int,
    val optionLabel: String? = null,
    val preparationNote: String? = null,
    val sellerId: String? = null,
    val sellerName: String? = null,
    val productId: String? = null,
    val lineTotalCfa: Int? = null,
)


@Serializable
internal data class CheckoutProvider(
    val sandbox: Boolean = false,
    val providerId: String,
    val apiConfigured: Boolean = false,
    val checkoutConnected: Boolean = false,
) {
    val paymentAvailable: Boolean get() = apiConfigured && checkoutConnected
}

@Serializable
internal data class CustomerRelayPickup(val parcelId: String, val relayPointId: String, val status: String,
    val depositedAt: String? = null, val pickedUpAt: String? = null, val expiresAt: String? = null,
    val credentialState: String, val numericCode: String? = null, val qrModules: List<String> = emptyList(),
    val publicReference: String? = null, val parcelReference: String? = null,
    val relaySite: CustomerPickupRelaySite? = null, val canRenew: Boolean? = null)

@Serializable
internal data class CustomerPickupRelaySite(val name: String, val address: String = "",
    val latitude: Double? = null, val longitude: Double? = null, val hours: CustomerPickupRelayHours? = null)

@Serializable
internal data class CustomerPickupRelayHours(val opensAt: String? = null, val closesAt: String? = null, val exception: Boolean = false)

@Serializable
internal data class DeliveryModeOffer(val id: String, val missionMode: String, val etaMinMinutes: Int,
    val etaMaxMinutes: Int, val zoneId: String, val deliveryFeeCfa: Int, val scheduledPricing: ScheduledDeliveryPricing? = null)

@Serializable
internal data class DeliveryModeRestriction(
    val id: String,
    val reason: String,
    val cartItemIds: List<String> = emptyList(),
)

@Serializable
internal data class ScheduledDeliveryPricing(val distanceFeeCfa: Int, val weightFeeCfa: Int,
    val specialItems: List<ScheduledDeliveryItemCharge> = emptyList())

@Serializable
internal data class ScheduledDeliveryItemCharge(val cartItemId: String, val quantity: Int, val unitFeeCfa: Int)

@Serializable
internal data class LoyaltyBalance(val enabled: Boolean, val availablePoints: Long, val pendingPoints: Long)

@Serializable
private data class CustomerReferralCode(val code: String)

@Serializable
internal data class CustomerReferralClaim(val status: String)

@Serializable
private data class CustomerReturnRequestBody(val orderId: String, val returnId: String, val reason: String)

@Serializable
internal data class CustomerReturnRequest(val id: String, val orderId: String, val status: String,
    val reason: String, val requestedAt: String, val relayPointId: String? = null,
    val droppedAt: String? = null, val receivedBySequoAt: String? = null,
    val dropoffMethod: String? = null, val instructions: String? = null,
    val relayPoints: List<RelayDestination> = emptyList(), val returnPin: String? = null,
    val collectedBySequoAt: String? = null, val inspectionDecision: String? = null,
    val inspectedAt: String? = null, val refundInstruction: CustomerRefundInstruction? = null,
    val refundDeadlineState: String? = null, val refundDueAt: String? = null,
    val publicReference: String? = null, val orderReference: String? = null,
    val requestedRefundCfa: Int? = null)

@Serializable
internal data class CustomerRefundInstruction(val id: String, val amountCfa: Int,
    val currency: String, val requestedAt: String, val status: String, val paymentStatus: String,
    val publicReference: String? = null)

@Serializable
internal data class CustomerReturnEligibility(val orderId: String, val eligible: Boolean,
    val code: String? = null, val message: String? = null, val deliveredAt: String? = null,
    val returnWindowEndsAt: String? = null, val existingReturnId: String? = null,
    val dropoffMethod: String, val instructions: String, val relayPoints: List<RelayDestination> = emptyList(),
    val orderReference: String? = null, val existingReturnReference: String? = null)

@Serializable
internal data class CustomerBenefits(val subscriptionActive: Boolean,
    val subscriptionStatus: String? = null, val planName: String? = null, val monthlyPriceCfa: Int? = null,
    val deliveryDiscountPercent: Int = 0, val loyaltyEnabled: Boolean = false,
    val availableReferralCreditCfa: Int = 0, val currency: String = "XOF", val status: String)

@Serializable internal data class TestDispatchRider(val id:String,val name:String)
@Serializable internal data class TestDispatchState(val ready:Boolean,val assigned:Boolean,val message:String,val riders:List<TestDispatchRider> = emptyList())
@Serializable private data class TestRiderAssignment(val riderId:String)

@Serializable
internal data class DeliveryAddressInput(val label: String, val recipientName: String, val phoneNumber: String,
    val city: String, val area: String?, val streetHint: String?, val latitude: Double, val longitude: Double,
    val kind: String, val firstName: String? = null, val lastName: String? = null)

@Serializable
internal data class KkiapayPaymentLink(val url: String, val sandbox: Boolean, val expiresAt: String)
@Serializable
internal data class KkiapayPaymentStatus(val status: String, val message: String)
