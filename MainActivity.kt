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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.samoedra.bisa.data.*
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = Room.databaseBuilder(applicationContext, BiSADatabase::class.java, "samoedra_bisa.db").build()
        val vm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = ProductViewModel(db.productDao()) as T
        })[ProductViewModel::class.java]
        setContent { MaterialTheme { HomeScreen(vm) } }
    }
}

class ProductViewModel(private val dao: ProductDao) : ViewModel() {
    val products = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun add(name: String, price: Long) { if (name.isNotBlank() && price >= 0) viewModelScope.launch { dao.insert(Product(name = name.trim(), price = price)) } }
}

@Composable
private fun HomeScreen(vm: ProductViewModel) {
    val products by vm.products.collectAsState()
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("Produk") }
    Scaffold(topBar = { TopAppBar(title = { Text("Samoedra BiSA") }) }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Kasir offline", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Kasir", "Produk", "Laporan").forEach { label ->
                    FilterChip(selected = tab == label, onClick = { tab = label }, label = { Text(label) })
                }
            }
            when (tab) {
                "Produk" -> {
                    OutlinedTextField(name, { name = it }, label = { Text("Nama produk") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(price, { price = it.filter(Char::isDigit) }, label = { Text("Harga (Rp)") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { vm.add(name, price.toLongOrNull() ?: -1); name = ""; price = "" }, modifier = Modifier.fillMaxWidth()) { Text("Simpan produk") }
                    Text("Daftar produk (${products.size})", style = MaterialTheme.typography.titleSmall)
                    LazyColumn { items(products, key = { it.id }) { p -> ListItem(headlineContent = { Text(p.name) }, supportingContent = { Text("Stok: ${p.stock}") }, trailingContent = { Text("Rp ${"%,d".format(p.price).replace(',', '.')}") }) } }
                }
                "Kasir" -> Text("Modul transaksi kasir sedang dalam tahap pengembangan.")
                else -> Text("Modul laporan sedang dalam tahap pengembangan.")
            }
        }
    }
}
