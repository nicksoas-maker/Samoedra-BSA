package com.samoedra.bisa.data

import kotlinx.coroutines.flow.Flow

class ProductRepository(private val dao: ProductDao) {
    val products: Flow<List<Product>> = dao.observeAll()
    suspend fun add(product: Product) { dao.insert(product) }
}
