package dev.orestegabo.sequo

import dev.orestegabo.sequo.core.catalog.CartItemBlock
import dev.orestegabo.sequo.core.catalog.CartLine
import dev.orestegabo.sequo.core.catalog.CartProduct
import dev.orestegabo.sequo.ui.basket.relayRestrictionsByLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelayCheckoutReviewTest {
    @Test
    fun onlyKnownActiveBlockersAreSuggestedForSaving() {
        val fabric = line("fabric", "Wax fabric", "fashion")
        val milk = line("milk", "Fresh milk", "grocery")
        val staleQuote = CartItemBlock("removed", "Previous cart item", "SENSITIVE")

        assertTrue(relayRestrictionsByLine(listOf(fabric), listOf(staleQuote)).isEmpty())
        assertEquals(mapOf("milk" to "FOOD_OR_GROCERY"), relayRestrictionsByLine(listOf(fabric, milk)))

        val newServerRestriction = CartItemBlock("fabric", fabric.product.name, "RELAY_UNAVAILABLE_FOR_ITEM")
        assertEquals(
            mapOf("fabric" to "RELAY_UNAVAILABLE_FOR_ITEM", "milk" to "FOOD_OR_GROCERY"),
            relayRestrictionsByLine(listOf(fabric, milk), listOf(staleQuote, newServerRestriction)),
        )
    }

    private fun line(id: String, name: String, category: String) = CartLine(
        id = id,
        product = CartProduct(id = "product-$id", name = name, category = category),
        quantity = 1,
        selections = emptyList(),
        lineTotalCfa = 1500,
        available = true,
    )
}
