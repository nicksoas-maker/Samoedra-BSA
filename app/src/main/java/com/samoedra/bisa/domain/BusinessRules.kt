package com.samoedra.bisa.domain

data class CartLine(val productId: Long, val quantity: Double, val unitPrice: Long)

object BusinessRules {
    fun lineTotal(line: CartLine): Long {
        require(line.productId > 0L) { "Produk tidak valid." }
        require(line.quantity > 0.0 && line.quantity.isFinite()) { "Jumlah harus lebih dari nol." }
        require(line.unitPrice >= 0L) { "Harga tidak boleh negatif." }
        val value = line.quantity * line.unitPrice.toDouble()
        require(value.isFinite() && value <= Long.MAX_VALUE.toDouble()) { "Nilai transaksi terlalu besar." }
        return kotlin.math.round(value).toLong()
    }

    fun saleTotal(lines: List<CartLine>): Long {
        require(lines.isNotEmpty()) { "Keranjang masih kosong." }
        return lines.fold(0L) { total, line -> Math.addExact(total, lineTotal(line)) }
    }

    fun validatePayment(total: Long, paid: Long) {
        require(total > 0L) { "Total transaksi harus lebih dari nol." }
        require(paid in 0L..total) { "Pembayaran harus antara nol dan total transaksi." }
    }

    fun aggregateQuantities(lines: List<CartLine>): Map<Long, Double> =
        lines.groupBy { it.productId }.mapValues { (_, items) ->
            items.sumOf { item ->
                require(item.quantity > 0.0 && item.quantity.isFinite()) { "Jumlah tidak valid." }
                item.quantity
            }
        }
}
