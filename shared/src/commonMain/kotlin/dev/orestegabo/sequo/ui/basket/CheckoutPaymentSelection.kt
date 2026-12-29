package dev.orestegabo.sequo.ui.basket

import dev.orestegabo.sequo.core.catalog.CheckoutProvider

internal enum class CheckoutPaymentMethod(val providerId: String) {
    KkiaPay("kkiapay"),
    LocalSimulation("yas_togo"),
}

internal data class CheckoutPaymentSelection(
    val method: CheckoutPaymentMethod,
    val available: Boolean,
    val sandboxNeedsTestBasket: Boolean = false,
)

internal fun selectCheckoutPayment(
    testOrder: Boolean,
    providers: List<CheckoutProvider>?,
    environment: String,
): CheckoutPaymentSelection {
    val kkiapay = providers?.firstOrNull { it.providerId == CheckoutPaymentMethod.KkiaPay.providerId }
    if (environment == "LOCAL_FIXTURE" && testOrder && providers != null && kkiapay?.apiConfigured != true) {
        return CheckoutPaymentSelection(CheckoutPaymentMethod.LocalSimulation, available = true)
    }

    return CheckoutPaymentSelection(
        method = CheckoutPaymentMethod.KkiaPay,
        available = kkiapay?.paymentAvailable == true && kkiapay.sandbox == testOrder,
        sandboxNeedsTestBasket = kkiapay?.paymentAvailable == true && kkiapay.sandbox && !testOrder,
    )
}
