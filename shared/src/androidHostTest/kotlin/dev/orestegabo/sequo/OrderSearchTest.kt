package dev.orestegabo.sequo

import dev.orestegabo.sequo.ui.orders.orderMatchesSearch
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OrderSearchTest {
    private val references = listOf("C01-QAA-001", "H19-WJ2-539")
    private val items = listOf("Café torréfié", "T-shirt en lin", "Bol d'attiéké")

    @Test
    fun blankQueriesKeepAllOrdersVisible() {
        assertTrue(orderMatchesSearch("", emptyList(), emptyList()))
        assertTrue(orderMatchesSearch("  \t", references, items))
    }

    @Test
    fun referenceSearchMatchesCompactAndSeparatedPartialValues() {
        assertTrue(orderMatchesSearch("c01qaa", references, items))
        assertTrue(orderMatchesSearch("C01-QA", references, items))
        assertTrue(orderMatchesSearch("h19 wj2 53", references, items))
        assertFalse(orderMatchesSearch("C01-ZZZ", references, items))
    }

    @Test
    fun accentsAndCaseAreFoldedAndAllTermsMustMatchTheSameOrder() {
        assertTrue(orderMatchesSearch("c01qaa Cafe\u0301 LIN", references, items))
        assertTrue(orderMatchesSearch("aTTieke torréf", references, items))
        assertFalse(orderMatchesSearch("c01qaa café coton", references, items))
        assertFalse(orderMatchesSearch("3bd9e441", references, items))
    }
}
