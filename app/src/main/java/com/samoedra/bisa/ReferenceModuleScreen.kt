package com.samoedra.bisa

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.samoedra.bisa.data.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ReferenceModuleScreen(
    route: String,
    dao: ReferenceDao,
    operations: OperationsDao,
    contentPadding: PaddingValues
) {
    val products by dao.observeProducts().collectAsState(initial = emptyList())
    val suppliers by dao.observeSuppliers().collectAsState(initial = emptyList())
    val sales by dao.observeRecentSales().collectAsState(initial = emptyList())
    val purchases by dao.observeRecentPurchases().collectAsState(initial = emptyList())
    val debts by dao.observeOpenDebtDetails().collectAsState(initial = emptyList())
    val movements by dao.observeRecentCashMovements().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var paymentDebt by remember { mutableStateOf<DebtListItem?>(null) }
    var paymentAmount by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var message by remember { mutableStateOf("") }
    var selectedProduct by remember { mutableStateOf<Long?>(null) }
    var selectedSupplier by remember { mutableStateOf<Long?>(null) }
    var purchaseQty by remember { mutableStateOf("1") }
    var purchaseCost by remember { mutableStateOf("") }
    var purchasePaid by remember { mutableStateOf("") }
    var purchaseNote by remember { mutableStateOf("") }
    var purchaseBusy by remember { mutableStateOf(false) }
    var debtTab by remember { mutableStateOf("SEMUA") }
    var debtQuery by remember { mutableStateOf("") }
    val visibleDebts = debts.filter { debt ->
        (debtTab == "SEMUA" ||
            (debtTab == "UTANG" && debt.partyType != "CUSTOMER") ||
            (debtTab == "PIUTANG" && debt.partyType == "CUSTOMER")) &&
            (debtQuery.isBlank() || debt.partyName.contains(debtQuery.trim(), ignoreCase = true))
    }

    Column(Modifier.fillMaxSize().padding(contentPadding).padding(16.dp)) {
        Text(route, style = MaterialTheme.typography.headlineSmall)
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary)
        when (route) {
            "Riwayat Penjualan" -> {
                if (sales.isEmpty()) EmptyReferenceState("Belum ada transaksi penjualan.")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sales, key = { it.id }) { sale ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(sale.code, style = MaterialTheme.typography.titleMedium)
                                Text(dateText(sale.createdAt))
                                Text("Total ${rupiah(sale.total)} • Dibayar ${rupiah(sale.paid)}")
                                Text("Status: ${sale.status}")
                            }
                        }
                    }
                }
            }
            "Pembelian" -> {
                Text("Penerimaan pembelian / restok", style = MaterialTheme.typography.titleMedium)
                Text("Pilih supplier dan satu produk. Stok diperbarui setelah transaksi tersimpan.", style = MaterialTheme.typography.bodySmall)
                Text("Supplier", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    suppliers.forEach { supplier ->
                        FilterChip(selected = selectedSupplier == supplier.id, onClick = { selectedSupplier = supplier.id }, label = { Text(supplier.name) })
                    }
                }
                Text("Produk", style = MaterialTheme.typography.labelLarge)
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(products, key = { "purchase-product-${it.id}" }) { product ->
                        FilterChip(
                            selected = selectedProduct == product.id,
                            onClick = { selectedProduct = product.id; purchaseCost = product.costPrice.toString() },
                            label = { Text("${product.name} • stok ${product.stock}") }
                        )
                    }
                }
                OutlinedTextField(purchaseQty, { purchaseQty = it }, label = { Text("Jumlah masuk") }, singleLine = true)
                OutlinedTextField(purchaseCost, { purchaseCost = it.filter(Char::isDigit) }, label = { Text("Harga modal per satuan (Rp)") }, singleLine = true)
                OutlinedTextField(purchasePaid, { purchasePaid = it.filter(Char::isDigit) }, label = { Text("Dibayar sekarang (Rp)") }, singleLine = true)
                OutlinedTextField(purchaseNote, { purchaseNote = it }, label = { Text("Catatan (opsional)") }, singleLine = true)
                val qtyValue = purchaseQty.toDoubleOrNull() ?: 0.0
                val costValue = purchaseCost.toLongOrNull() ?: 0L
                val totalValue = (qtyValue * costValue).toLong()
                Text("Total pembelian: ${rupiah(totalValue)}", style = MaterialTheme.typography.titleMedium)
                Button(
                    enabled = !purchaseBusy && selectedProduct != null && qtyValue > 0 && qtyValue.isFinite() && costValue > 0 && (purchasePaid.toLongOrNull() ?: 0L) in 0L..totalValue && ((purchasePaid.toLongOrNull() ?: 0L) == totalValue || selectedSupplier != null),
                    onClick = {
                        purchaseBusy = true
                        scope.launch {
                            try {
                                val paid = purchasePaid.toLongOrNull() ?: 0L
                                val id = operations.receivePurchase(
                                    supplierId = selectedSupplier,
                                    lines = listOf(PurchaseLine(requireNotNull(selectedProduct), qtyValue, costValue)),
                                    paidAmount = paid,
                                    method = "TUNAI",
                                    note = purchaseNote.ifBlank { null }
                                )
                                message = "Pembelian #$id tersimpan. Stok berhasil ditambahkan."
                                selectedProduct = null
                                purchaseQty = "1"; purchaseCost = ""; purchasePaid = ""; purchaseNote = ""
                            } catch (e: Exception) {
                                message = e.message ?: "Pembelian gagal disimpan."
                            } finally { purchaseBusy = false }
                        }
                    }
                ) { Text(if (purchaseBusy) "Menyimpan..." else "Simpan Pembelian & Tambah Stok") }
                if (purchases.isEmpty()) EmptyReferenceState("Belum ada riwayat pembelian.")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(purchases, key = { it.id }) { purchase ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(purchase.supplierName ?: "Tanpa supplier", style = MaterialTheme.typography.titleMedium)
                                Text("Pembelian #${purchase.id} • ${dateText(purchase.createdAt)}")
                                Text("Total ${rupiah(purchase.total)} • Dibayar ${rupiah(purchase.paid)}")
                            }
                        }
                    }
                }
            }
            "Utang-Piutang" -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("SEMUA", "UTANG", "PIUTANG").forEach { tab ->
                        FilterChip(selected = debtTab == tab, onClick = { debtTab = tab }, label = { Text(tab) })
                    }
                }
                OutlinedTextField(value = debtQuery, onValueChange = { debtQuery = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Cari nama pelanggan / supplier") })
                if (visibleDebts.isEmpty()) EmptyReferenceState(
                    if (debts.isEmpty()) "Tidak ada tagihan yang masih terbuka."
                    else "Tidak ada tagihan yang cocok dengan pencarian atau kategori."
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(visibleDebts, key = { it.id }) { debt ->
                        ElevatedCard(Modifier.fillMaxWidth().clickable {
                            paymentDebt = debt
                            paymentAmount = debt.remainingAmount.toString()
                        }) {
                            Column(Modifier.padding(14.dp)) {
                                Text(debt.partyName, style = MaterialTheme.typography.titleMedium)
                                Text(if (debt.partyType == "CUSTOMER") "Piutang pelanggan" else "Utang supplier")
                                Text("Sisa: ${rupiah(debt.remainingAmount)}")
                                Text("Ketuk untuk mencatat pembayaran", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            "Arus Kas" -> {
                if (movements.isEmpty()) EmptyReferenceState("Belum ada pergerakan kas.")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(movements, key = { it.id }) { movement ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(movement.source.replace('_', ' '), style = MaterialTheme.typography.titleSmall)
                                    Text(dateText(movement.createdAt), style = MaterialTheme.typography.bodySmall)
                                }
                                Text((if (movement.direction == "MASUK") "+" else "-") + rupiah(movement.amount))
                            }
                        }
                    }
                }
            }
            "Laporan" -> {
                SummaryMetric("Transaksi terbaru (maks. 100)", sales.size.toString())
                SummaryMetric("Penjualan terbaru", rupiah(sales.filter { it.status != "DIBATALKAN" }.sumOf { it.total }))
                SummaryMetric("Pembelian terbaru", rupiah(purchases.sumOf { it.total }))
                SummaryMetric("Tagihan terbuka", rupiah(debts.sumOf { it.remainingAmount }))
                Text("Ringkasan ini memakai data lokal terbaru. Filter periode dan laporan laba-rugi rinci menyusul.", style = MaterialTheme.typography.bodySmall)
            }
            else -> EmptyReferenceState("Modul belum tersedia.")
        }
    }

    if (paymentDebt != null) {
        val debt = paymentDebt!!
        AlertDialog(
            onDismissRequest = { paymentDebt = null },
            title = { Text("Pembayaran • ${debt.partyName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sisa tagihan: ${rupiah(debt.remainingAmount)}")
                    OutlinedTextField(paymentAmount, { paymentAmount = it.filter(Char::isDigit) }, label = { Text("Nominal pembayaran (Rp)") }, singleLine = true)
                    OutlinedTextField(paymentMethod, { paymentMethod = it.uppercase() }, label = { Text("Metode (TUNAI/TRANSFER)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = paymentAmount.toLongOrNull()
                    if (amount != null && amount > 0 && amount <= debt.remainingAmount && paymentMethod.isNotBlank()) {
                        scope.launch {
                            try {
                                operations.recordDebtPayment(debt.id, amount, paymentMethod)
                                message = "Pembayaran berhasil dicatat."
                                paymentDebt = null
                            } catch (e: Exception) { message = e.message ?: "Pembayaran gagal." }
                        }
                    } else message = "Nominal pembayaran tidak valid."
                }) { Text("Simpan Pembayaran") }
            },
            dismissButton = { TextButton(onClick = { paymentDebt = null }) { Text("Batal") } }
        )
    }
}

@Composable
private fun SummaryMetric(label: String, value: String) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun EmptyReferenceState(message: String) {
    Text(message, modifier = Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
}

private fun dateText(timestamp: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date(timestamp))

private fun rupiah(value: Long): String = "Rp " + "%,d".format(value)
