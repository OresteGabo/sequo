package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CustomerDeliveryTracking
import dev.orestegabo.sequo.core.catalog.CustomerMerchantSubOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrder
import dev.orestegabo.sequo.core.catalog.CustomerOrderDetails
import dev.orestegabo.sequo.core.catalog.CustomerOrderTimelineEvent
import dev.orestegabo.sequo.ui.orders.OrderTrackingNotice
import dev.orestegabo.sequo.ui.orders.OrderTrackingStage
import dev.orestegabo.sequo.ui.orders.trackingProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrderTrackingProgressTest {
    @Test
    fun persistedLegacyOrderWaitsForSellerWithoutInventingPreparation() {
        val details = order()
        val progress = assertNotNull(details.trackingProgress())
        assertEquals(OrderTrackingStage.WaitingForSeller, progress.current)
        assertEquals(OrderTrackingStage.Preparing, progress.next)
        assertEquals(at(0), progress.steps.first().reachedAt)
        assertNull(progress.steps.single { it.stage == OrderTrackingStage.Preparing }.reachedAt)
        assertNull(details.copy(order = details.order.copy(paymentStatus = "Pending")).trackingProgress())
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
    fun consolidationLegDoesNotAdvanceTheCustomerDelivery() {
        val received = delivery("sequo", "HANDED_TO_SEQUO", "SEQUO_CONSOLIDATION", at(13)).copy(deliveredAt = at(15))
        val seller = CustomerMerchantSubOrder("HANDED_TO_COURIER", preparingAt = at(3), packedReadyAt = at(8))
        val consolidation = assertNotNull(order(route = "GroupedSequo", sellers = listOf(seller), deliveries = listOf(received)).trackingProgress())
        assertEquals(OrderTrackingStage.ReadyForRider, consolidation.current)
        assertTrue(received.trackingProgress().steps.none { it.stage == OrderTrackingStage.Delivered })

        val grouped = assertNotNull(order(route = "GroupedSequo", sellers = listOf(seller, seller),
            deliveries = listOf(received, delivery("final", "PICKED_UP_FROM_SELLER", pickupAt = at(18)))).trackingProgress())
        assertEquals(OrderTrackingStage.OnTheWay, grouped.current)
    }

    @Test
    fun consolidatedRelayOrderUsesItsFinalLegOnceAllSellersAreReady() {
        val seller = CustomerMerchantSubOrder("HANDED_TO_COURIER", preparingAt = at(3), packedReadyAt = at(8))
        val finalLeg = delivery("final", "PICKED_UP_FROM_SELLER", "RELAY_POINT", at(17))
        val details = order(route = "PointDeRelai", sellers = listOf(seller, seller), deliveries = listOf(finalLeg))
        val consolidated = details.copy(order = details.order.copy(requiresConsolidation = true))
        assertEquals(OrderTrackingStage.OnTheWay, assertNotNull(consolidated.trackingProgress()).current)
        val packagesPreparing = consolidated.copy(merchantSubOrders = listOf(seller, CustomerMerchantSubOrder("PREPARING")))
        assertEquals(OrderTrackingStage.Preparing, assertNotNull(packagesPreparing.trackingProgress()).current)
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
