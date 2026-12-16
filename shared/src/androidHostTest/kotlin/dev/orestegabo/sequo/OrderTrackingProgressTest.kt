package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CustomerDeliveryTracking
import dev.orestegabo.sequo.core.catalog.CustomerMerchantSubOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrderDetails
import dev.orestegabo.sequo.core.catalog.CustomerOrderTimelineEvent
import dev.orestegabo.sequo.core.catalog.OrderedProduct
import dev.orestegabo.sequo.ui.orders.OrderTrackingNotice
import dev.orestegabo.sequo.ui.orders.OrderTrackingStage
import dev.orestegabo.sequo.ui.orders.trackingProgress
import dev.orestegabo.sequo.ui.orders.OrderRefundTracking
import dev.orestegabo.sequo.ui.orders.refundTracking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrderTrackingProgressTest {
    @Test
    fun persistedLegacyOrderWaitsForSellerWithoutInventingPreparation() {
        val details = order()
        val progress = assertNotNull(details.trackingProgress())
        assertEquals(OrderTrackingStage.WaitingForSeller, progress.current)
        assertEquals(OrderTrackingStage.SellerAccepted, progress.next)
        assertEquals(at(0), progress.steps.first().reachedAt)
        assertNull(progress.steps.single { it.stage == OrderTrackingStage.Preparing }.reachedAt)
        assertNull(details.copy(order = details.order.copy(paymentStatus = "Pending")).trackingProgress())
    }

    @Test
    fun sellerAcceptanceAndHandoffHaveTheirOwnTimelineMilestones() {
        val acceptedPart = CustomerMerchantSubOrder("ACCEPTED", acceptedAt = at(2))
        val accepted = requireNotNull(order(sellers = listOf(acceptedPart)).trackingProgress())
        assertEquals(OrderTrackingStage.SellerAccepted, accepted.current)
        assertEquals(OrderTrackingStage.Preparing, accepted.next)
        assertEquals(at(2), accepted.steps.single { it.stage == OrderTrackingStage.SellerAccepted }.reachedAt)

        val handedPart = acceptedPart.copy(status = "HANDED_TO_COURIER", packedReadyAt = at(6), handedToCourierAt = at(8))
        val offered = delivery("direct", "ACCEPTED_BY_COURIER").copy(acceptedAt = at(7))
        val handed = requireNotNull(order(sellers = listOf(handedPart), deliveries = listOf(offered)).trackingProgress())
        assertEquals(OrderTrackingStage.HandedOff, handed.current)
        assertEquals(at(8), handed.steps.single { it.stage == OrderTrackingStage.HandedOff }.reachedAt)
        assertNull(handed.steps.single { it.stage == OrderTrackingStage.Delivered }.reachedAt)
    }

    @Test
    fun merchantPackingNeverAdvancesHomeDeliveryIntoCourierCustody() {
        val preparingPart = CustomerMerchantSubOrder("PREPARING", preparingAt = at(4))
        val preparing = assertNotNull(order(sellers = listOf(preparingPart)).trackingProgress())
        assertEquals(OrderTrackingStage.Preparing, preparing.current)
        assertEquals(at(4), preparing.steps.single { it.stage == OrderTrackingStage.Preparing }.reachedAt)
        assertNull(preparing.steps.single { it.stage == OrderTrackingStage.ReadyForRider }.reachedAt)

        val packedPart = preparingPart.copy(status = "PACKED_READY", packedReadyAt = at(7))
        val packedOrder = order(sellers = listOf(packedPart))
        val createdMission = delivery("direct", "CREATED")
        for (missions in listOf(emptyList(), listOf(createdMission))) {
            val ready = assertNotNull(packedOrder.copy(deliveries = missions).trackingProgress())
            assertEquals(OrderTrackingStage.ReadyForRider, ready.current)
            assertEquals(at(7), ready.steps.single { it.stage == OrderTrackingStage.ReadyForRider }.reachedAt)
            assertNull(ready.steps.single { it.stage == OrderTrackingStage.OnTheWay }.reachedAt)
        }
        val assigned = createdMission.copy(status = "ACCEPTED_BY_COURIER", acceptedAt = at(9))
        assertEquals(OrderTrackingStage.RiderAssigned, packedOrder.copy(deliveries = listOf(assigned)).trackingProgress()?.current)
        val pickedUp = assigned.copy(status = "PICKED_UP_FROM_SELLER", pickupAt = at(10))
        assertEquals(OrderTrackingStage.OnTheWay, packedOrder.copy(deliveries = listOf(pickedUp)).trackingProgress()?.current)
    }

    @Test
    fun persistedPickupShowsReadyOnlyAfterEveryPartIsPackedAndWaitsForCustomerCollection() {
        val packed = CustomerMerchantSubOrder("PACKED_READY", preparingAt = at(3), packedReadyAt = at(6))
        val other = CustomerMerchantSubOrder("PREPARING", preparingAt = at(4))
        val order = order(route = "Pickup", sellers = listOf(packed, other))
        assertEquals(OrderTrackingStage.Preparing, order.trackingProgress()?.current)
        val noReadyTime = order.copy(merchantSubOrders = listOf(packed, other.copy(status = "PACKED_READY")))
        val missingTime = assertNotNull(noReadyTime.trackingProgress())
        assertEquals(OrderTrackingStage.ReadyForCollection, missingTime.current)
        assertNull(missingTime.steps.single { it.stage == OrderTrackingStage.ReadyForCollection }.reachedAt)

        val allPacked = order.copy(merchantSubOrders = listOf(packed, other.copy(status = "PACKED_READY", packedReadyAt = at(8))))
        val ready = assertNotNull(allPacked.trackingProgress())
        assertEquals(OrderTrackingStage.ReadyForCollection, ready.current)
        assertEquals(OrderTrackingStage.Collected, ready.next)
        assertEquals(at(8), ready.steps.single { it.stage == OrderTrackingStage.ReadyForCollection }.reachedAt)
        assertNull(ready.steps.last().reachedAt)

        val collected = assertNotNull(allPacked.copy(order = allPacked.order.copy(orderStatus = "DELIVERED", deliveredAt = at(12))).trackingProgress())
        assertEquals(OrderTrackingStage.Collected, collected.current)
        assertEquals(at(12), collected.steps.last().reachedAt)
    }

    @Test
    fun mixedOrderWaitsForAllKnownPackagesAndUsesLastConfirmedTimestamp() {
        val active = delivery("first", "PICKED_UP_FROM_SELLER", pickupAt = at(12))
        val ready = CustomerMerchantSubOrder("PACKED_READY", preparingAt = at(2), packedReadyAt = at(7))
        val preparing = CustomerMerchantSubOrder("PREPARING", preparingAt = at(4))

        val incomplete = assertNotNull(order(sellers = listOf(ready, preparing), deliveries = listOf(active)).trackingProgress())
        assertEquals(OrderTrackingStage.Preparing, incomplete.current)
        assertEquals(at(4), incomplete.steps.single { it.stage == OrderTrackingStage.Preparing }.reachedAt)
        assertNull(incomplete.steps.single { it.stage == OrderTrackingStage.OnTheWay }.reachedAt)

        val secondReady = ready.copy(preparingAt = at(4), packedReadyAt = at(9))
        val packed = assertNotNull(order(sellers = listOf(ready, secondReady), deliveries = listOf(active)).trackingProgress())
        assertEquals(OrderTrackingStage.ReadyForRider, packed.current)
        assertEquals(at(9), packed.steps.single { it.stage == OrderTrackingStage.ReadyForRider }.reachedAt)

        val secondActive = delivery("second", "PICKED_UP_FROM_SELLER", pickupAt = at(15))
        val inTransit = assertNotNull(order(sellers = listOf(ready, secondReady), deliveries = listOf(active, secondActive)).trackingProgress())
        assertEquals(OrderTrackingStage.OnTheWay, inTransit.current)
        assertEquals(at(15), inTransit.steps.single { it.stage == OrderTrackingStage.OnTheWay }.reachedAt)
    }

    @Test
    fun relayDepositAndCollectionUseSeparatePersistedMilestones() {
        val deposited = delivery("relay", "DEPOSITED_AT_RELAY", "RELAY_POINT", at(11))
            .copy(relayDepositedAt = at(18))
        val ready = assertNotNull(order(route = "PointDeRelai", deliveries = listOf(deposited)).trackingProgress())
        assertEquals(OrderTrackingStage.ReadyAtRelay, ready.current)
        assertEquals(OrderTrackingStage.Collected, ready.next)
        assertEquals(at(18), ready.steps.single { it.stage == OrderTrackingStage.ReadyAtRelay }.reachedAt)

        val details = order(route = "PointDeRelai", status = "DELIVERED", deliveries = listOf(deposited.copy(
            status = "RELEASED_BY_RELAY", deliveredAt = at(20),
        ))).copy(timeline = listOf(CustomerOrderTimelineEvent("DELIVERED", at(20))))
        val collected = assertNotNull(details.trackingProgress())
        assertEquals(OrderTrackingStage.Collected, collected.current)
        assertEquals(at(20), collected.steps.last().reachedAt)
        assertNull(collected.next)
    }

    @Test
    fun groupedTrackingSeparatesTwoSequoReceiptsFromFinalCustomerDelivery() {
        val sellers = listOf(
            CustomerMerchantSubOrder("HANDED_TO_COURIER", preparingAt = at(3), packedReadyAt = at(8)),
            CustomerMerchantSubOrder("HANDED_TO_COURIER", preparingAt = at(4), packedReadyAt = at(9)),
        )
        val firstPickup = delivery("seller-one", "PICKED_UP_FROM_SELLER", "SEQUO_CONSOLIDATION", at(11))
        val secondPickup = delivery("seller-two", "PICKED_UP_FROM_SELLER", "SEQUO_CONSOLIDATION", at(12))
        val firstReceipt = firstPickup.copy(status = "HANDED_TO_SEQUO", updatedAt = at(13))
        val secondReceipt = secondPickup.copy(status = "HANDED_TO_SEQUO", updatedAt = at(15))
        val customerOrder = order(route = "GroupedSequo", sellers = sellers)

        assertEquals(OrderTrackingStage.OnTheWay, firstPickup.trackingProgress().current)
        assertEquals(OrderTrackingStage.ReceivedAtSequo, firstPickup.trackingProgress().next)
        for (legs in listOf(listOf(firstPickup, secondPickup), listOf(firstReceipt, secondPickup))) {
            val wholeOrder = assertNotNull(customerOrder.copy(deliveries = legs).trackingProgress())
            assertEquals(OrderTrackingStage.HandedOff, wholeOrder.current)
            assertNull(wholeOrder.steps.last().reachedAt)
        }
        val received = assertNotNull(customerOrder.copy(deliveries = listOf(firstReceipt, secondReceipt)).trackingProgress())
        assertEquals(OrderTrackingStage.ReceivedAtSequo, received.current)
        assertEquals(OrderTrackingStage.FinalCourierAssigned, received.next)
        assertEquals(at(15), received.steps.single { it.stage == OrderTrackingStage.ReceivedAtSequo }.reachedAt)
        assertNull(received.steps.last().reachedAt)
        for (receipt in listOf(firstReceipt, secondReceipt.copy(destinationType = null))) {
            val leg = receipt.trackingProgress()
            assertEquals(OrderTrackingStage.ReceivedAtSequo, leg.current)
            assertEquals(receipt.updatedAt, leg.steps.last().reachedAt)
            assertNull(receipt.deliveredAt)
            assertNull(leg.next)
            assertTrue(leg.steps.none { it.stage == OrderTrackingStage.Delivered })
        }

        val dispatched = listOf(firstReceipt, secondReceipt, delivery("final", "ACCEPTED_BY_COURIER").copy(acceptedAt = at(17)))
        assertEquals(OrderTrackingStage.FinalCourierAssigned, assertNotNull(customerOrder.copy(deliveries = dispatched).trackingProgress()).current)
        val pickedUp = dispatched.dropLast(1) + dispatched.last().copy(status = "PICKED_UP_FROM_SELLER", pickupAt = at(18))
        val inTransit = assertNotNull(customerOrder.copy(deliveries = pickedUp).trackingProgress())
        assertEquals(OrderTrackingStage.OnTheWay, inTransit.current)
        assertEquals(at(18), inTransit.steps.single { it.stage == OrderTrackingStage.OnTheWay }.reachedAt)

        val delivered = pickedUp.dropLast(1) + pickedUp.last().copy(status = "DELIVERED_TO_CUSTOMER", deliveredAt = at(20))
        assertEquals(OrderTrackingStage.OnTheWay, assertNotNull(customerOrder.copy(deliveries = delivered).trackingProgress()).current)
        val complete = customerOrder.copy(
            order = customerOrder.order.copy(orderStatus = "DELIVERED", deliveredAt = at(20)),
            deliveries = delivered,
        )
        val progress = assertNotNull(complete.trackingProgress())
        assertEquals(OrderTrackingStage.Delivered, progress.current)
        assertEquals(at(20), progress.steps.last().reachedAt)
        assertNull(progress.next)
    }

    @Test
    fun consolidatedRelayOrderUsesItsFinalLegOnceAllSellersAreReady() {
        val seller = CustomerMerchantSubOrder("HANDED_TO_COURIER", preparingAt = at(3), packedReadyAt = at(8))
        val finalLeg = delivery("final", "PICKED_UP_FROM_SELLER", "RELAY_POINT", at(17))
        val receipt = delivery("first-mile", "HANDED_TO_SEQUO", "SEQUO_CONSOLIDATION", at(12))
        val details = order(route = "PointDeRelai", sellers = listOf(seller, seller),
            deliveries = listOf(receipt, receipt.copy(deliveryCode = "second-pickup"), finalLeg))
        val consolidated = details.copy(order = details.order.copy(requiresConsolidation = true))
        assertEquals(OrderTrackingStage.OnTheWay, assertNotNull(consolidated.trackingProgress()).current)
        val packagesPreparing = consolidated.copy(merchantSubOrders = listOf(seller, CustomerMerchantSubOrder("PREPARING")))
        assertEquals(OrderTrackingStage.Preparing, assertNotNull(packagesPreparing.trackingProgress()).current)
    }

    @Test
    fun multiShopRelayWaitsForEverySeparateMerchantLegDespiteConsolidationFlag() {
        val seller = CustomerMerchantSubOrder("HANDED_TO_COURIER", merchantId = "one")
        val deposited = delivery("relay-one", "DEPOSITED_AT_RELAY", "RELAY_POINT", at(11))
            .copy(merchantId = "one", relayDepositedAt = at(14))
        val riding = delivery("relay-two", "PICKED_UP_FROM_SELLER", "RELAY_POINT", at(13)).copy(merchantId = "two")
        val details = order(route = "PointDeRelai", sellers = listOf(seller, seller.copy(merchantId = "two")),
            deliveries = listOf(deposited, riding)).let { it.copy(order = it.order.copy(requiresConsolidation = true)) }
        val onTheWay = requireNotNull(details.trackingProgress())
        assertEquals(OrderTrackingStage.OnTheWay, onTheWay.current)
        assertTrue(onTheWay.steps.none { it.stage == OrderTrackingStage.ReceivedAtSequo })
        val bothDeposited = details.copy(deliveries = listOf(deposited, riding.copy(status = "DEPOSITED_AT_RELAY", relayDepositedAt = at(17))))
        val atRelay = requireNotNull(bothDeposited.trackingProgress())
        assertEquals(OrderTrackingStage.ReadyAtRelay, atRelay.current)
        assertEquals(at(17), atRelay.steps.single { it.stage == OrderTrackingStage.ReadyAtRelay }.reachedAt)
        assertEquals(OrderTrackingStage.Collected, atRelay.next)
    }

    @Test
    fun courierOfferOnlyAdvancesWhenCourierIsAssigned() {
        val offered = delivery("offer", "OFFERED_TO_COURIER")
        assertEquals(OrderTrackingStage.ReadyForRider, offered.trackingProgress().current)
        val assigned = offered.copy(courierAssigned = true).trackingProgress()
        assertEquals(OrderTrackingStage.RiderAssigned, assigned.current)
        assertNull(assigned.steps.single { it.stage == OrderTrackingStage.RiderAssigned }.reachedAt)
        val created = offered.copy(status = "CREATED", courierAssigned = true)
        assertEquals(OrderTrackingStage.ReadyForRider, created.trackingProgress().current)
    }

    @Test
    fun problemAndCancellationStopSuggestedNextSteps() {
        val problem = delivery("problem", "PROBLEM_REPORTED", pickupAt = at(11))
        val mission = problem.trackingProgress()
        assertEquals(OrderTrackingStage.OnTheWay, mission.current)
        assertEquals(OrderTrackingNotice.DeliveryProblem, mission.notice)
        assertNull(mission.next)

        val cancelled = assertNotNull(order(status = "CANCELLED").trackingProgress())
        assertEquals(OrderTrackingNotice.Cancelled, cancelled.notice)
        assertNull(cancelled.next)
    }

    @Test
    fun confirmedMerchantResponseEventsDistinguishRefusalExpiryAndOtherCancellation() {
        val cancelled = order(status = "CANCELLED")
        val refusedEvent = CustomerOrderTimelineEvent("MERCHANT_RESPONSE_REJECTED", at(8))
        val expiredEvent = CustomerOrderTimelineEvent("MERCHANT_RESPONSE_EXPIRED", at(9))
        val refused = requireNotNull(cancelled.copy(timeline = listOf(refusedEvent)).trackingProgress())
        val expired = requireNotNull(cancelled.copy(timeline = listOf(expiredEvent)).trackingProgress())
        val otherCancellation = requireNotNull(cancelled.trackingProgress())
        assertEquals(OrderTrackingNotice.MerchantRefused, refused.notice)
        assertEquals(OrderTrackingNotice.MerchantConfirmationExpired, expired.notice)
        assertEquals(OrderTrackingNotice.Cancelled, otherCancellation.notice)
        assertFalse(refused.merchantResponseUnderReview)
        assertFalse(expired.merchantResponseUnderReview)
        val groupedReview = requireNotNull(order().copy(timeline = listOf(refusedEvent)).trackingProgress())
        assertEquals(OrderTrackingNotice.MerchantRefused, groupedReview.notice)
        assertTrue(groupedReview.merchantResponseUnderReview)
        assertNull(groupedReview.next)
        assertEquals(OrderTrackingNotice.RefundUnconfirmed, order(status = "REFUNDED").copy(timeline = listOf(refusedEvent)).trackingProgress()?.notice)
    }

    @Test
    fun acceptedOrderCancellationAndReviewFollowPersistedParentStatus() {
        val paid = order(route = "GroupedSequo").let { it.copy(order = it.order.copy(paymentStatus = "Validated")) }
        val review = CustomerOrderTimelineEvent("MERCHANT_CANCELLATION_REVIEW_REQUESTED", at(8))
        val cancelled = CustomerOrderTimelineEvent("MERCHANT_CANCELLED_ORDER", at(9))
        val pending = paid.copy(timeline = listOf(review))
        val reviewProgress = assertNotNull(pending.trackingProgress())
        assertEquals(OrderTrackingNotice.MerchantCancellationReview, reviewProgress.notice)
        assertTrue(reviewProgress.merchantResponseUnderReview)
        assertNull(reviewProgress.next)
        assertNull(paid.copy(timeline = listOf(cancelled)).trackingProgress()?.notice)

        val parentCancelled = paid.copy(order = paid.order.copy(orderStatus = "CANCELLED"), timeline = listOf(review, cancelled))
        val cancelledProgress = assertNotNull(parentCancelled.trackingProgress())
        assertEquals(OrderTrackingNotice.MerchantCancelled, cancelledProgress.notice)
        assertFalse(cancelledProgress.merchantResponseUnderReview)
        assertNull(cancelledProgress.next)
        assertEquals(OrderTrackingNotice.Cancelled, parentCancelled.copy(timeline = listOf(review)).trackingProgress()?.notice)
        assertEquals(OrderTrackingNotice.Refunded, parentCancelled.copy(
            order = parentCancelled.order.copy(orderStatus = "REFUNDED"), refundStatus = "PROVIDER_CONFIRMED",
        ).trackingProgress()?.notice)
        assertNull(pending.copy(order = pending.order.copy(orderStatus = "DELIVERED", deliveredAt = at(12))).trackingProgress()?.notice)
    }

    @Test
    fun groupedReviewKeepsOtherShopProgressAndUsesCurrentReviewInsteadOfHistory() {
        val working = CustomerMerchantSubOrder("PACKED_READY", merchantId = "one", packedReadyAt = at(6))
        val unfulfilled = CustomerMerchantSubOrder("REJECTED", merchantId = "two")
        val grouped = order(route = "GroupedSequo", sellers = listOf(working, unfulfilled)).copy(
            lines = listOf(OrderedProduct("Item A", 1, sellerId = "one", sellerName = "First shop"),
                OrderedProduct("Item B", 1, sellerId = "two", sellerName = "Second shop")),
            orderUnderReview = true,
            timeline = listOf(CustomerOrderTimelineEvent("MERCHANT_RESPONSE_REJECTED", at(8))),
        )
        val blocked = requireNotNull(grouped.trackingProgress())
        assertEquals(OrderTrackingNotice.OperationsReview, blocked.notice)
        assertTrue(blocked.merchantResponseUnderReview)
        assertNull(blocked.next)
        assertEquals(listOf("First shop", "Second shop"), blocked.sellerParts.map { it.sellerName })
        assertEquals(OrderTrackingStage.ReadyForRider, blocked.sellerParts[0].stage)
        assertEquals(OrderTrackingNotice.MerchantRefused, blocked.sellerParts[1].notice)
        val reviewWithoutEvent = requireNotNull(grouped.copy(timeline = emptyList()).trackingProgress())
        assertEquals(OrderTrackingNotice.OperationsReview, reviewWithoutEvent.notice)
        val cleared = requireNotNull(grouped.copy(orderUnderReview = false, merchantSubOrders = listOf(working, working)).trackingProgress())
        assertFalse(cleared.merchantResponseUnderReview)
        assertNull(cleared.notice)
    }

    @Test
    fun duplicateConsolidationReceiptsDoNotCoverAnotherShop() {
        val seller = CustomerMerchantSubOrder("HANDED_TO_COURIER", merchantId = "one", handedToCourierAt = at(9))
        val receipt = delivery("first", "HANDED_TO_SEQUO", "SEQUO_CONSOLIDATION").copy(merchantId = "one")
        val grouped = order(route = "GroupedSequo", sellers = listOf(seller, seller.copy(merchantId = "two")),
            deliveries = listOf(receipt, receipt.copy(deliveryCode = "duplicate")))
        assertEquals(OrderTrackingStage.HandedOff, requireNotNull(grouped.trackingProgress()).current)
        val complete = grouped.copy(deliveries = grouped.deliveries + receipt.copy(deliveryCode = "second", merchantId = "two"))
        assertEquals(OrderTrackingStage.ReceivedAtSequo, requireNotNull(complete.trackingProgress()).current)
        val linkedLeg = delivery("individual", "PICKED_UP_FROM_SELLER", pickupAt = at(16)).copy(merchantId = "one")
        assertEquals(OrderTrackingStage.ReceivedAtSequo, requireNotNull(complete.copy(
            deliveries = complete.deliveries + linkedLeg,
        ).trackingProgress()).current)
    }

    @Test
    fun refundNoticeRequiresAnExplicitProviderConfirmation() {
        val returned = order(status = "RETURN_REQUESTED")
        assertNull(returned.refundTracking())
        assertEquals(OrderRefundTracking.InstructionRecorded, returned.copy(refundStatus = "INSTRUCTION_RECORDED").refundTracking())
        assertEquals(OrderRefundTracking.Confirmed, returned.copy(refundStatus = "PROVIDER_CONFIRMED").refundTracking())
        val legacy = order(status = "REFUNDED")
        assertEquals(OrderRefundTracking.Unconfirmed, legacy.refundTracking())
        assertEquals(OrderTrackingNotice.RefundUnconfirmed, legacy.trackingProgress()?.notice)
        assertEquals(OrderTrackingNotice.RefundInstructionRecorded, legacy.copy(refundStatus = "INSTRUCTION_RECORDED").trackingProgress()?.notice)
        assertEquals(OrderTrackingNotice.Refunded, legacy.copy(refundStatus = "PROVIDER_CONFIRMED").trackingProgress()?.notice)
    }

    @Test
    fun confirmationExpiryShowsRefundProgressWithoutInventingProviderConfirmation() {
        val cancelled = order(status = "CANCELLED").copy(
            timeline = listOf(CustomerOrderTimelineEvent("MERCHANT_RESPONSE_EXPIRED", at(9))),
            refundAmountCfa = 2400,
            refundUpdatedAt = at(12),
        )
        val states = mapOf(
            null to OrderRefundTracking.Unconfirmed,
            "INSTRUCTION_RECORDED" to OrderRefundTracking.InstructionRecorded,
            "SUBMITTED" to OrderRefundTracking.Submitted,
            "REVIEW_REQUIRED" to OrderRefundTracking.ReviewRequired,
            "PROVIDER_CONFIRMED" to OrderRefundTracking.Confirmed,
        )
        for ((status, expected) in states) {
            val progress = assertNotNull(cancelled.copy(refundStatus = status).trackingProgress())
            assertEquals(OrderTrackingNotice.MerchantConfirmationExpired, progress.notice)
            assertNull(progress.next)
            val expiry = assertNotNull(progress.confirmationExpiry)
            assertEquals(at(9), expiry.expiredAt)
            assertEquals(expected, expiry.refund)
            assertEquals(2400, expiry.amountCfa)
            assertEquals(at(12), expiry.refundUpdatedAt)
        }

        val refunded = cancelled.copy(order = cancelled.order.copy(orderStatus = "REFUNDED"), refundStatus = "PROVIDER_CONFIRMED")
        assertEquals(OrderTrackingNotice.MerchantConfirmationExpired, refunded.trackingProgress()?.notice)
        assertEquals(OrderRefundTracking.Confirmed, refunded.trackingProgress()?.confirmationExpiry?.refund)
    }

    @Test
    fun expiryWithoutAChargeOrWithAnOngoingOrderDoesNotImplyARefund() {
        val placed = order().copy(timeline = listOf(CustomerOrderTimelineEvent("MERCHANT_RESPONSE_EXPIRED", at(9))))
        assertNull(placed.trackingProgress()?.confirmationExpiry)
        val cancelled = placed.copy(order = placed.order.copy(orderStatus = "CANCELLED"))
        val sandbox = cancelled.copy(refundStatus = "NOT_APPLICABLE", refundAmountCfa = 2400, refundUpdatedAt = at(12))
        val simulated = cancelled.copy(order = cancelled.order.copy(testOrder = true))
        for (details in listOf(sandbox, simulated)) {
            val expiry = assertNotNull(details.trackingProgress()?.confirmationExpiry)
            assertEquals(OrderRefundTracking.NotApplicable, expiry.refund)
            assertNull(expiry.amountCfa)
            assertNull(expiry.refundUpdatedAt)
        }
    }

    private fun order(
        route: String? = null,
        status: String = "ACCEPTED_FOR_FULFILLMENT",
        sellers: List<CustomerMerchantSubOrder> = emptyList(),
        deliveries: List<CustomerDeliveryTracking> = emptyList(),
    ) = CustomerOrderDetails(
        CustomerOrder("order", "checkout", status, 2400, at(0), route = route),
        lines = emptyList(),
        deliveries = deliveries,
        merchantSubOrders = sellers,
    )

    private fun delivery(id: String, status: String, destination: String = "CUSTOMER_ADDRESS", pickupAt: String? = null) =
        CustomerDeliveryTracking(id, status, at(20), destinationType = destination, pickupAt = pickupAt)

    private fun at(minute: Int) = "2026-12-11T10:${minute.toString().padStart(2, '0')}:00Z"
}
