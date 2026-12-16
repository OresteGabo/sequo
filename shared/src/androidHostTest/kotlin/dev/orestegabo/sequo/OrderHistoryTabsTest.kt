package dev.orestegabo.sequo

import dev.orestegabo.sequo.ui.orders.OrderHistoryTab
import dev.orestegabo.sequo.ui.orders.OrderHistoryTab.Active
import dev.orestegabo.sequo.ui.orders.OrderHistoryTab.All
import dev.orestegabo.sequo.ui.orders.OrderHistoryTab.Past
import dev.orestegabo.sequo.ui.orders.OrderHistoryTab.Returns
import dev.orestegabo.sequo.ui.orders.includesOrder
import kotlin.test.Test
import kotlin.test.assertEquals

class OrderHistoryTabsTest {
    @Test
    fun persistedOrdersAreGroupedByConfirmedFulfillmentState() {
        assertEquals(listOf(All, Active), tabsFor("ACCEPTED_FOR_FULFILLMENT", persistedOrder = true))
        assertEquals(listOf(All, Past), tabsFor("DELIVERED", persistedOrder = true))
        assertEquals(listOf(All, Past), tabsFor("CANCELLED", persistedOrder = true))
        assertEquals(listOf(All, Returns), tabsFor("RETURN_REQUESTED", persistedOrder = true))
        assertEquals(listOf(All, Returns), tabsFor("REFUNDED", persistedOrder = true))
    }

    @Test
    fun unpairedCheckoutsRemainActiveUntilPaymentStopsOrAnOrderIsAvailable() {
        assertEquals(listOf(All, Active), tabsFor("AWAITING_WEBHOOK", persistedOrder = false))
        assertEquals(listOf(All, Active), tabsFor("COMPLETED", persistedOrder = false))
        assertEquals(listOf(All, Past), tabsFor("FAILED", persistedOrder = false))
        assertEquals(listOf(All, Past), tabsFor("CANCELLED", persistedOrder = false))
    }

    @Test
    fun statusesFromAnotherSourceAndUnknownStatusesStayInAll() {
        for (status in listOf("AWAITING_WEBHOOK", "COMPLETED", "FAILED", "UNKNOWN")) {
            assertEquals(listOf(All), tabsFor(status, persistedOrder = true), status)
        }
        for (status in listOf("ACCEPTED_FOR_FULFILLMENT", "DELIVERED", "RETURN_REQUESTED", "REFUNDED", "UNKNOWN")) {
            assertEquals(listOf(All), tabsFor(status, persistedOrder = false), status)
        }
    }

    @Test
    fun aRecordedRefundAlsoAppearsAlongsideItsFulfillmentStatus() {
        assertEquals(listOf(All, Past, Returns), tabsFor("DELIVERED", persistedOrder = true, hasRefund = true))
        assertEquals(listOf(All, Returns), tabsFor("UNKNOWN", persistedOrder = true, hasRefund = true))
    }

    private fun tabsFor(status: String, persistedOrder: Boolean, hasRefund: Boolean = false): List<OrderHistoryTab> =
        OrderHistoryTab.entries.filter { it.includesOrder(status, persistedOrder, hasRefund) }
}
