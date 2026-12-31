package com.samoedra.bisa

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import com.samoedra.bisa.data.*
import com.samoedra.bisa.update.AppUpdateScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = BisaDatabase.get(this)
        setContent { MaterialTheme { BisaHome(ProductRepository(db.productDao()), db.partyDao(), db.transactionDao(), db.financeDao(), db.referenceDao(), db.operationsDao()) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BisaHome(repository: ProductRepository, parties: PartyDao, transactions: TransactionDao, finance: FinanceDao, reference: ReferenceDao, operations: OperationsDao) {
    val scope = rememberCoroutineScope()
    val products by repository.products.collectAsState(initial = emptyList())
    val customers by parties.observeCustomers().collectAsState(initial = emptyList())
    val suppliers by parties.observeSuppliers().collectAsState(initial = emptyList())
    val expenses by finance.observeRecentExpenses().collectAsState(initial = emptyList())
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var stock by remember { mutableStateOf("0") }
    var barcode by remember { mutableStateOf("") }
    var minimumStock by remember { mutableStateOf("0") }
    var unit by remember { mutableStateOf("pcs") }
    var showAdd by remember { mutableStateOf(false) }
    var showPartyAdd by remember { mutableStateOf(false) }
    var showExpenseAdd by remember { mutableStateOf(false) }
    var expenseTitle by remember { mutableStateOf("") }
    var expenseCategory by remember { mutableStateOf("Operasional") }
    var expenseAmount by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("Beranda") }
    val cart = remember { mutableStateListOf<CartLine>() }
    var saleMessage by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var selectedCustomerId by remember { mutableStateOf<Long?>(null) }
    var paidNow by remember { mutableStateOf("") }
    var invoiceDiscount by remember { mutableStateOf("0") }
    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var productQuery by remember { mutableStateOf("") }
    val cartSubtotal = cart.sumOf { (it.quantity * it.unitPrice).toLong() - it.discount }
    val discountValue = invoiceDiscount.toLongOrNull() ?: 0L
    val cartTotal = (cartSubtotal - discountValue).coerceAtLeast(0L)
    val cashierProducts = products.filter { productQuery.isBlank() || productQuery.trim().let { q -> it.name.contains(q, true) || (it.barcode?.contains(q, true) == true) } }
    val canCheckout = cart.isNotEmpty() && !busy && cartTotal > 0 && discountValue <= cartSubtotal &&
        (paidNow.toLongOrNull() ?: cartTotal) <= cartTotal &&
        ((paidNow.toLongOrNull() ?: 0L) >= cartTotal || selectedCustomerId != null)
    val checkout: () -> Unit = {
        if (canCheckout) {
            busy = true
            scope.launch {
                try {
                    val result = transactions.checkout(
                        code = "BISA-${System.currentTimeMillis()}",
                        customerId = selectedCustomerId,
                        lines = cart.toList(),
                        discount = discountValue,
                        paid = paidNow.toLongOrNull() ?: cartTotal,
                        method = paymentMethod
                    )
                    saleMessage = "Transaksi #${result.saleId} tersimpan. Total ${rupiah(result.total)} • Dibayar ${rupiah((paidNow.toLongOrNull() ?: cartTotal).coerceAtMost(result.total))} • Sisa piutang ${rupiah(result.receivable)}."
                    cart.clear()
                    paidNow = ""
                    invoiceDiscount = "0"
                    selectedCustomerId = null
                } catch (e: Exception) {
                    saleMessage = e.message ?: "Transaksi gagal."
                } finally {
                    busy = false
                }
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Column { Text("SAMOEDRA BiSA", style = MaterialTheme.typography.titleMedium); Text("Satu aplikasi. Seluruh bisnis terkendali.", style = MaterialTheme.typography.labelSmall) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF1565C0), titleContentColor = Color.White, actionIconContentColor = Color.White), actions = {
            if (selected == "Produk") IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, "Tambah produk") }
            if (selected == "Pelanggan" || selected == "Supplier") IconButton(onClick = { showPartyAdd = true }) { Icon(Icons.Default.PersonAdd, "Tambah data") }
        }) },
        bottomBar = {
            Column(Modifier.fillMaxWidth().imePadding()) {
                if (selected == "Kasir") {
                    Surface(tonalElevation = 4.dp, shadowElevation = 4.dp) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("TOTAL BAYAR", style = MaterialTheme.typography.labelSmall)
                                Text(rupiah(cartTotal), style = MaterialTheme.typography.titleLarge)
                            }
                            Button(
                                onClick = checkout,
                                enabled = canCheckout,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text(if (busy) "Memproses..." else "Bayar") }
                        }
                    }
                }
                NavigationBar {
                    listOf("Beranda", "Produk", "Kasir", "Pelanggan", "Lainnya").forEach { item ->
                        NavigationBarItem(selected == item, onClick = { selected = item },
                            icon = { Icon(when(item) {
                                "Produk" -> Icons.Default.Inventory2
                                "Kasir" -> Icons.Default.PointOfSale
                                "Pelanggan" -> Icons.Default.People
                                "Supplier" -> Icons.Default.LocalShipping
                                "Lainnya" -> Icons.Default.Menu
                                else -> Icons.Default.Home
                            }, item) },
                            label = {
                                Text(
                                    item,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontSize = 10.sp
                                )
                            })
                    }
                }
            }
        }
    ) { padding ->
        if (selected == "Pembaruan Aplikasi") {
            AppUpdateScreen(Modifier.padding(padding))
        } else if (selected in listOf("Pembelian", "Utang-Piutang", "Riwayat Penjualan", "Arus Kas", "Laporan")) {
            ReferenceModuleScreen(selected, reference, operations, padding)
        } else LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text(when(selected) {
                "Produk" -> "Produk"; "Pelanggan" -> "Data Pelanggan"; "Supplier" -> "Data Supplier"
                "Lainnya" -> "Semua Modul"; "Kasir" -> "Kasir"; else -> "Ringkasan Usaha"
            }, style = MaterialTheme.typography.headlineSmall) }
            when (selected) {
                "Beranda" -> {
                    item {
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF2FF))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("RINGKASAN USAHA", color = Color(0xFF174EA6), style = MaterialTheme.typography.labelLarge)
                                Text("Pantau aktivitas toko dalam satu layar.", style = MaterialTheme.typography.titleMedium, color = Color(0xFF16345B))
                                Text("Data tersimpan lokal di perangkat", style = MaterialTheme.typography.bodySmall, color = Color(0xFF52657D))
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryCardCompact("PRODUK", products.size.toString(), Modifier.weight(1f))
                            SummaryCardCompact("PELANGGAN", customers.size.toString(), Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryCardCompact("SUPPLIER", suppliers.size.toString(), Modifier.weight(1f))
                            SummaryCardCompact("BIAYA TERBARU", expenses.size.toString(), Modifier.weight(1f))
                        }
                    }
                    item { Text("MENU UTAMA", style = MaterialTheme.typography.titleMedium, color = Color(0xFF17365D)) }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModuleTile("Kasir", "Penjualan", Icons.Default.PointOfSale, Modifier.weight(1f)) { selected = "Kasir" }
                            ModuleTile("Produk", "Stok & harga", Icons.Default.Inventory2, Modifier.weight(1f)) { selected = "Produk" }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModuleTile("Pembelian", "Barang masuk", Icons.Default.ShoppingCart, Modifier.weight(1f)) { selected = "Pembelian" }
                            ModuleTile("Pelanggan", "Data pelanggan", Icons.Default.People, Modifier.weight(1f)) { selected = "Pelanggan" }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModuleTile("Supplier", "Data pemasok", Icons.Default.LocalShipping, Modifier.weight(1f)) { selected = "Supplier" }
                            ModuleTile("Utang-Piutang", "Tagihan", Icons.Default.AccountBalanceWallet, Modifier.weight(1f)) { selected = "Utang-Piutang" }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModuleTile("Arus Kas", "Kas masuk/keluar", Icons.Default.AccountBalance, Modifier.weight(1f)) { selected = "Arus Kas" }
                            ModuleTile("Laporan", "Rekap usaha", Icons.Default.Assessment, Modifier.weight(1f)) { selected = "Laporan" }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showExpenseAdd = true }, modifier = Modifier.weight(1f)) { Text("Catat Biaya") }
                            OutlinedButton(onClick = { selected = "Kasir" }, modifier = Modifier.weight(1f)) { Text("Buka Kasir") }
                        }
                    }
                    item { Text("Biaya terbaru", style = MaterialTheme.typography.titleMedium) }
                    items(expenses, key = { "expense-${it.id}" }) { e ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(e.title, style = MaterialTheme.typography.titleSmall)
                                    Text(e.category, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(rupiah(e.amount))
                            }
                        }
                    }
                    if (expenses.isEmpty()) item { Text("Belum ada biaya yang dicatat.", style = MaterialTheme.typography.bodySmall) }
                    item { Text("Data disimpan di database lokal perangkat.", style = MaterialTheme.typography.bodySmall) }
                }
                "Produk" -> {
                    item {
                        OutlinedTextField(productQuery, { productQuery = it }, label = { Text("Cari nama / barcode produk") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Tambah Produk") }
                    }
                    items(products.filter { productQuery.isBlank() || it.name.contains(productQuery, true) || (it.barcode?.contains(productQuery, true) == true) }, key = { it.id }) { p ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                                    Text("Stok ${p.stock} • Modal ${rupiah(p.costPrice)}", style = MaterialTheme.typography.bodySmall)
                                }
                                Text(rupiah(p.sellPrice), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
                "Kasir" -> {
                    item {
                        OutlinedTextField(
                            value = productQuery,
                            onValueChange = { productQuery = it },
                            label = { Text("Cari produk / scan barcode") },
                            placeholder = { Text("Nama produk atau barcode") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                val scannedCode = productQuery.trim()
                                val match = products.firstOrNull { it.barcode?.trim() == scannedCode }
                                if (match != null && match.stock > 0) {
                                    val index = cart.indexOfFirst { it.productId == match.id }
                                    val added = if (index >= 0) {
                                        val old = cart[index]
                                        if (old.quantity + 1 <= match.stock) {
                                            cart[index] = old.copy(quantity = old.quantity + 1)
                                            true
                                        } else {
                                            saleMessage = "Stok ${match.name} tidak mencukupi."
                                            false
                                        }
                                    } else {
                                        cart.add(CartLine(match.id, 1.0, match.sellPrice))
                                        true
                                    }
                                    if (added) {
                                        saleMessage = "${match.name} ditambahkan."
                                        productQuery = ""
                                    }
                                } else if (match == null) {
                                    saleMessage = "Barcode tidak ditemukan. Hasil pencarian nama tetap ditampilkan."
                                } else {
                                    saleMessage = "Stok ${match.name} habis."
                                }
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Ketik nama produk atau scan barcode pada kolom yang sama.", style = MaterialTheme.typography.bodySmall)
                    }
                    items(cashierProducts, key = { "cash-${it.id}" }) { p ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.titleSmall)
                                    Text("Stok ${p.stock} • ${rupiah(p.sellPrice)}", style = MaterialTheme.typography.bodySmall)
                                }
                                Button(enabled = p.stock > 0 && !busy, onClick = {
                                    val index = cart.indexOfFirst { it.productId == p.id }
                                    if (index >= 0) {
                                        val old = cart[index]
                                        if (old.quantity + 1 <= p.stock) cart[index] = old.copy(quantity = old.quantity + 1)
                                    } else cart.add(CartLine(p.id, 1.0, p.sellPrice))
                                }) { Text("Tambah") }
                            }
                        }
                    }
                    item {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Keranjang (${cart.size} baris)", style = MaterialTheme.typography.titleMedium)
                                if (cart.isEmpty()) Text("Belum ada barang.")
                                cart.forEachIndexed { index, line ->
                                    val productName = products.firstOrNull { it.id == line.productId }?.name ?: "Produk"
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column(Modifier.weight(1f)) {
                                            Text("$productName × ${line.quantity}")
                                            Text(rupiah((line.quantity * line.unitPrice).toLong()), style = MaterialTheme.typography.bodySmall)
                                        }
                                        Row {
                                            TextButton(onClick = {
                                                val product = products.firstOrNull { it.id == line.productId }
                                                if (line.quantity > 1.0) cart[index] = line.copy(quantity = line.quantity - 1.0)
                                            }) { Text("−") }
                                            TextButton(onClick = {
                                                val product = products.firstOrNull { it.id == line.productId }
                                                if (product != null && line.quantity + 1.0 <= product.stock) cart[index] = line.copy(quantity = line.quantity + 1.0)
                                            }) { Text("+") }
                                            TextButton(onClick = { cart.removeAt(index) }) { Text("Hapus") }
                                        }
                                    }
                                }
                                Divider()
                                Text("Subtotal ${rupiah(cartSubtotal)}")
                                OutlinedTextField(
                                    value = invoiceDiscount,
                                    onValueChange = { invoiceDiscount = it.filter(Char::isDigit) },
                                    label = { Text("Diskon transaksi (Rp)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Pelanggan", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = selectedCustomerId == null, onClick = { selectedCustomerId = null }, label = { Text("Umum") })
                                    customers.forEach { customer ->
                                        FilterChip(selected = selectedCustomerId == customer.id, onClick = { selectedCustomerId = customer.id }, label = { Text(customer.name) })
                                    }
                                }
                                OutlinedTextField(
                                    value = paidNow,
                                    onValueChange = { paidNow = it.filter(Char::isDigit) },
                                    label = { Text("Dibayar sekarang (Rp)") },
                                    supportingText = { Text("Isi 0 untuk kredit penuh. Sisa otomatis menjadi piutang pelanggan.") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = paymentMethod == "TUNAI", onClick = { paymentMethod = "TUNAI" }, label = { Text("Tunai") })
                                    FilterChip(selected = paymentMethod == "TRANSFER", onClick = { paymentMethod = "TRANSFER" }, label = { Text("Transfer") })
                                }
                                if (saleMessage.isNotBlank()) Text(saleMessage, color = MaterialTheme.colorScheme.primary)
                                Text("Penjualan kredit dan pembayaran sebagian memerlukan pelanggan. Pembayaran lanjutan dicatat melalui menu Utang-Piutang.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                "Pelanggan" -> {
                    item { Button(onClick = { showPartyAdd = true }, modifier = Modifier.fillMaxWidth()) { Text("Tambah Pelanggan") } }
                    items(customers, key = { it.id }) { c -> PartyCard(c.name, c.phone ?: "-", c.address ?: "") }
                    if (customers.isEmpty()) item { Text("Belum ada data pelanggan.") }
                }
                "Supplier" -> {
                    item { Button(onClick = { showPartyAdd = true }, modifier = Modifier.fillMaxWidth()) { Text("Tambah Supplier") } }
                    items(suppliers, key = { it.id }) { s -> PartyCard(s.name, s.phone ?: "-", s.address ?: "") }
                    if (suppliers.isEmpty()) item { Text("Belum ada data supplier.") }
                }
                else -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Pembelian", "Utang-Piutang", "Riwayat Penjualan", "Arus Kas", "Laporan", "Pembaruan Aplikasi").forEach { module ->
                                OutlinedButton(onClick = { selected = module }, modifier = Modifier.fillMaxWidth()) {
                                    Text(module)
                                }
                            }
                            Text("Menu operasional mengikuti alur aplikasi kasir referensi. Modul lain ditambahkan bertahap.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AlertDialog(onDismissRequest = { showAdd = false }, title = { Text("Tambah Produk") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nama produk") }, singleLine = true)
                OutlinedTextField(cost, { cost = it }, label = { Text("Harga modal (Rp)") }, singleLine = true)
                OutlinedTextField(price, { price = it }, label = { Text("Harga jual (Rp)") }, singleLine = true)
                OutlinedTextField(stock, { stock = it }, label = { Text("Stok awal") }, singleLine = true)
                OutlinedTextField(barcode, { barcode = it }, label = { Text("Barcode / kode produk") }, singleLine = true)
                OutlinedTextField(minimumStock, { minimumStock = it }, label = { Text("Batas stok minimum") }, singleLine = true)
                OutlinedTextField(unit, { unit = it }, label = { Text("Satuan dasar") }, singleLine = true)
            } },
            confirmButton = { TextButton(onClick = {
                val c = cost.toLongOrNull(); val s = price.toLongOrNull(); val q = stock.toDoubleOrNull(); val min = minimumStock.toDoubleOrNull()
                if (name.isNotBlank() && c != null && s != null && q != null && min != null && c >= 0 && s >= 0 && q >= 0 && min >= 0 && unit.isNotBlank()) {
                    scope.launch { repository.add(Product(name = name.trim(), barcode = barcode.trim().ifBlank { null }, costPrice = c, sellPrice = s, stock = q, minimumStock = min, unit = unit.trim())); showAdd = false; name = ""; cost = ""; price = ""; stock = "0"; barcode = ""; minimumStock = "0"; unit = "pcs" }
                }
            }) { Text("Simpan") } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Batal") } }
        )
    }

    if (showExpenseAdd) {
        AlertDialog(onDismissRequest = { showExpenseAdd = false }, title = { Text("Catat Biaya") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(expenseTitle, { expenseTitle = it }, label = { Text("Keterangan biaya") }, singleLine = true)
                OutlinedTextField(expenseCategory, { expenseCategory = it }, label = { Text("Kategori") }, singleLine = true)
                OutlinedTextField(expenseAmount, { expenseAmount = it }, label = { Text("Nominal (Rp)") }, singleLine = true)
            } },
            confirmButton = { TextButton(onClick = {
                val amount = expenseAmount.toLongOrNull()
                if (expenseTitle.isNotBlank() && expenseCategory.isNotBlank() && amount != null && amount > 0) {
                    scope.launch {
                        try { finance.recordExpense(expenseTitle, expenseCategory, amount)
                            expenseTitle = ""; expenseAmount = ""; showExpenseAdd = false
                        } catch (e: Exception) { saleMessage = e.message ?: "Gagal menyimpan biaya." }
                    }
                }
            }) { Text("Simpan") } },
            dismissButton = { TextButton(onClick = { showExpenseAdd = false }) { Text("Batal") } }
        )
    }

    if (showPartyAdd) {
        AlertDialog(onDismissRequest = { showPartyAdd = false }, title = { Text(if (selected == "Supplier") "Tambah Supplier" else "Tambah Pelanggan") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nama") }, singleLine = true)
                OutlinedTextField(phone, { phone = it }, label = { Text("Nomor telepon") }, singleLine = true)
            } },
            confirmButton = { TextButton(onClick = {
                if (name.isNotBlank()) scope.launch {
                    if (selected == "Supplier") parties.addSupplier(Supplier(name = name.trim(), phone = phone.trim().ifBlank { null }))
                    else parties.addCustomer(Customer(name = name.trim(), phone = phone.trim().ifBlank { null }))
                    name = ""; phone = ""; showPartyAdd = false
                }
            }) { Text("Simpan") } },
            dismissButton = { TextButton(onClick = { showPartyAdd = false }) { Text("Batal") } }
        )
    }
}

@Composable private fun SummaryCard(label: String, value: String) {
    ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(value, style = MaterialTheme.typography.headlineMedium)
    } }
}
@Composable private fun SummaryCardCompact(label: String, value: String, modifier: Modifier = Modifier) {
    ElevatedCard(modifier, colors = CardDefaults.elevatedCardColors(containerColor = Color(0xFFF4F7FC))) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF53657D))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = Color(0xFF174EA6))
        }
    }
}
@Composable private fun ModuleTile(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = modifier, colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = title, tint = Color(0xFF1565C0), modifier = Modifier.size(27.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color(0xFF17365D))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFF64748B))
        }
    }
}
@Composable private fun PartyCard(name: String, phone: String, address: String) {
    ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text(phone)
        if (address.isNotBlank()) Text(address, style = MaterialTheme.typography.bodySmall)
    } }
}
private fun rupiah(value: Long): String = "Rp " + "%,d".format(value).replace(",", ".")
