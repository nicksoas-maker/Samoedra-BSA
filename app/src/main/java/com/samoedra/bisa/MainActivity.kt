package com.samoedra.bisa

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.samoedra.bisa.data.BusinessDatabase
import com.samoedra.bisa.data.Product
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = BusinessDatabase.get(this)
        setContent { MaterialTheme { BisaHome(db) } }
    }
}

@Composable
private fun BisaHome(db: BusinessDatabase) {
    val products by db.products().observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
    val count by db.products().observeCount().collectAsStateWithLifecycle(initialValue = 0)
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    val rupiah = remember { NumberFormat.getCurrencyInstance(Locale("in", "ID")) }
    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("SAMOEDRA BiSA", style = MaterialTheme.typography.headlineMedium)
                Text("Satu aplikasi. Seluruh bisnis terkendali.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("DASHBOARD", style = MaterialTheme.typography.titleMedium)
                        Text("$count produk aktif", style = MaterialTheme.typography.headlineSmall)
                        Text("Mode offline • Data tersimpan di perangkat")
                    }
                }
            }
            item {
                Text("Tambah Produk", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(name, { name = it }, label = { Text("Nama produk") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(price, { price = it.filter(Char::isDigit) }, label = { Text("Harga jual (Rp)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(
                    onClick = {
                        val parsed = price.toLongOrNull() ?: 0L
                        if (name.isNotBlank()) scope.launch {
                            db.products().insert(Product(name = name.trim(), sellPrice = parsed))
                            name = ""; price = ""
                        }
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Simpan Produk") }
            }
            item { Text("Daftar Produk", style = MaterialTheme.typography.titleLarge) }
            if (products.isEmpty()) item { Text("Belum ada produk. Tambahkan produk pertama di atas.") }
            items(products, key = { it.id }) { p ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text("Stok: ${p.stock} ${p.unit}")
                        }
                        Text(rupiah.format(p.sellPrice))
                    }
                }
            }
            item { Text("Tahap awal: master produk dan database lokal. Modul transaksi, stok, utang-piutang, laporan, backup, dan printer akan ditambahkan bertahap setelah fondasi ini lolos build dan pengujian.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}
