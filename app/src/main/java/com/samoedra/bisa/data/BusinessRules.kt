package com.samoedra.bisa.data

object BusinessRules {
    fun lineTotal(quantity: Double, unitPrice: Long, discount: Long): Long {
        require(quantity > 0.0) { "Jumlah harus lebih dari nol." }
        require(unitPrice >= 0L && discount >= 0L) { "Harga atau diskon tidak valid." }
        val gross = (quantity * unitPrice).toLong()
        require(discount <= gross) { "Diskon melebihi nilai barang." }
        return gross - discount
    }

    fun saleTotal(subtotal: Long, discount: Long): Long {
        require(subtotal >= 0L && discount >= 0L && discount <= subtotal) {
            "Diskon transaksi tidak valid."
        }
        return subtotal - discount
    }

    fun outstanding(total: Long, paid: Long): Long {
        require(total >= 0L && paid >= 0L && paid <= total) { "Pembayaran tidak valid." }
        return total - paid
    }

    fun checkedAdd(total: Long, amount: Long): Long {
        require(total >= 0L && amount >= 0L) { "Nominal tidak valid." }
        if (total > Long.MAX_VALUE - amount) throw ArithmeticException("Nominal melebihi batas Long.")
        return total + amount
    }

    fun change(total: Long, cashReceived: Long): Long {
        require(total >= 0L && cashReceived >= 0L) { "Nominal tunai tidak valid." }
        return maxOf(0L, cashReceived - total)
    }
}


/** Amounts to be returned when a sale is cancelled. */
data class CancellationAmounts(val refundDue: Long, val receivableCancelled: Long)

fun cancellationAmounts(salePayments: List<Long>, debtPayments: List<Long>, openReceivables: List<Long>): CancellationAmounts {
    require((salePayments + debtPayments + openReceivables).all { it >= 0L }) {
        "Nominal pembatalan tidak valid."
    }
    return CancellationAmounts(
        refundDue = (salePayments + debtPayments).fold(0L) { total, amount -> BusinessRules.checkedAdd(total, amount) },
        receivableCancelled = openReceivables.fold(0L) { total, amount -> BusinessRules.checkedAdd(total, amount) }
    )
}
