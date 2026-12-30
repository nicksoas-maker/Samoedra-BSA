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
    operations: OperationsDao
) {
    val sales by dao.observeRecentSales().collectAsState(initial = emptyList())
    val purchases by dao.observeRecentPurchases().collectAsState(initial = emptyList())
    val debts by dao.observeOpenDebtDetails().collectAsState(initial = emptyList())
    val movements by dao.observeRecentCashMovements().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var paymentDebt by remember { mutableStateOf<DebtListItem?>(null) }
    var paymentAmount by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var message by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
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
                Text("Penerimaan barang dan pencatatan stok sudah tersedia di lapisan transaksi; formulir pembelian akan menjadi layar berikutnya.", style = MaterialTheme.typography.bodySmall)
            }
            "Utang-Piutang" -> {
                if (debts.isEmpty()) EmptyReferenceState("Tidak ada tagihan yang masih terbuka.")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(debts, key = { it.id }) { debt ->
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
                val today = remember {
                    val cal = java.util.Calendar.getInstance()
                    cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
                    cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
                    cal.timeInMillis
                }
                val tomorrow = remember(today) { today + 24L * 60 * 60 * 1000 }
                var summary by remember { mutableStateOf<SalesSummary?>(null) }
                var expense by remember { mutableStateOf(0L) }
                LaunchedEffect(today) {
                    // Report totals are read from the same local Room database.
                }
                SummaryMetric("Jumlah transaksi tersimpan", sales.size.toString())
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
