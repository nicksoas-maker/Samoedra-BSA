package com.samoedra.bisa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BusinessRulesTest {
    @Test fun calculatesLineTotal() {
        assertEquals(17_500L, BusinessRules.lineTotal(2.0, 10_000L, 2_500L))
    }

    @Test fun rejectsDiscountAboveLineValue() {
        assertThrows(IllegalArgumentException::class.java) {
            BusinessRules.lineTotal(1.0, 10_000L, 10_001L)
        }
    }

    @Test fun calculatesSaleTotalAndOutstanding() {
        assertEquals(95_000L, BusinessRules.saleTotal(100_000L, 5_000L))
        assertEquals(35_000L, BusinessRules.outstanding(95_000L, 60_000L))
    }

    @Test fun calculatesCashChange() {
        assertEquals(5_000L, BusinessRules.change(95_000L, 100_000L))
        assertEquals(0L, BusinessRules.change(95_000L, 90_000L))
    }
}


class SaleCancellationRulesTest {
    @Test fun cancellationRefundIncludesCheckoutAndReceivablePayments() {
        val amounts = cancellationAmounts(listOf(40_000L, 10_000L), listOf(15_000L, 5_000L), listOf(30_000L))
        assertEquals(70_000L, amounts.refundDue)
        assertEquals(30_000L, amounts.receivableCancelled)
    }
    @Test fun cancellationWithoutPaymentsHasNoRefundDue() {
        val amounts = cancellationAmounts(emptyList(), emptyList(), listOf(75_000L))
        assertEquals(0L, amounts.refundDue)
        assertEquals(75_000L, amounts.receivableCancelled)
    }
    @Test fun cancellationRejectsNegativeAmounts() {
        assertThrows(IllegalArgumentException::class.java) {
            cancellationAmounts(listOf(-1L), emptyList(), emptyList())
        }
    }
}
