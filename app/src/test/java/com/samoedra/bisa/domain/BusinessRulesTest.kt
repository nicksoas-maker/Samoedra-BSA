package com.samoedra.bisa.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BusinessRulesTest {
    @Test fun computesRupiahLineTotal() {
        assertEquals(12500L, BusinessRules.lineTotal(CartLine(1, 2.5, 5000)))
    }

    @Test fun aggregatesDuplicateProductQuantities() {
        val result = BusinessRules.aggregateQuantities(listOf(CartLine(1, 2.0, 100), CartLine(1, 3.0, 100)))
        assertEquals(5.0, result[1L]!!, 0.0001)
    }

    @Test fun rejectsNegativePayment() {
        assertThrows(IllegalArgumentException::class.java) { BusinessRules.validatePayment(1000, -1) }
    }

    @Test fun rejectsEmptyCart() {
        assertThrows(IllegalArgumentException::class.java) { BusinessRules.saleTotal(emptyList()) }
    }
}
