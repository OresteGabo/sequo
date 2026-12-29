package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CheckoutProvider
import dev.orestegabo.sequo.ui.basket.CheckoutPaymentMethod
import dev.orestegabo.sequo.ui.basket.CheckoutPaymentSelection
import dev.orestegabo.sequo.ui.basket.selectCheckoutPayment
import kotlin.test.Test
import kotlin.test.assertEquals

class CheckoutPaymentSelectionTest {
    private val sandbox = CheckoutProvider(providerId = "kkiapay", apiConfigured = true, checkoutConnected = true, sandbox = true)
    private val live = sandbox.copy(sandbox = false)

    @Test
    fun connectedSandboxUsesTheHostedWidgetEvenWithALocalFixtureBuild() {
        for (environment in listOf("LOCAL_FIXTURE", "STAGING", "PRODUCTION", "DEMO")) {
            assertEquals(
                CheckoutPaymentSelection(CheckoutPaymentMethod.KkiaPay, available = true),
                selectCheckoutPayment(testOrder = true, listOf(sandbox), environment),
                environment,
            )
        }
    }

    @Test
    fun manualSimulationIsOnlyAnExplicitLocalFixtureFallback() {
        val noProvider = listOf(sandbox.copy(apiConfigured = false, checkoutConnected = false))
        assertEquals(
            CheckoutPaymentSelection(CheckoutPaymentMethod.LocalSimulation, available = true),
            selectCheckoutPayment(testOrder = true, noProvider, "LOCAL_FIXTURE"),
        )
        for (environment in listOf("STAGING", "PRODUCTION", "DEMO")) {
            assertEquals(
                CheckoutPaymentSelection(CheckoutPaymentMethod.KkiaPay, available = false),
                selectCheckoutPayment(testOrder = true, noProvider, environment),
                environment,
            )
        }
        for (providers in listOf(null, listOf(sandbox.copy(checkoutConnected = false)))) {
            assertEquals(
                CheckoutPaymentSelection(CheckoutPaymentMethod.KkiaPay, available = false),
                selectCheckoutPayment(testOrder = true, providers, "LOCAL_FIXTURE"),
            )
        }
    }

    @Test
    fun sandboxAndLiveAvailabilityMatchTheBasketKind() {
        assertEquals(
            CheckoutPaymentSelection(CheckoutPaymentMethod.KkiaPay, available = false, sandboxNeedsTestBasket = true),
            selectCheckoutPayment(testOrder = false, listOf(sandbox), "STAGING"),
        )
        assertEquals(
            CheckoutPaymentSelection(CheckoutPaymentMethod.KkiaPay, available = false),
            selectCheckoutPayment(testOrder = true, listOf(live), "STAGING"),
        )
        assertEquals(
            CheckoutPaymentSelection(CheckoutPaymentMethod.KkiaPay, available = true),
            selectCheckoutPayment(testOrder = false, listOf(live), "PRODUCTION"),
        )
    }
}
