package com.example.data

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

data class NewsCategory(
    val key: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector
)

enum class ArticleSortOption(@param:StringRes val labelRes: Int) {
    LATEST(R.string.sort_latest),
    OLDEST(R.string.sort_oldest),
    SOURCE(R.string.sort_source)
}

object NewsCategories {
    val all: List<NewsCategory> = listOf(
        NewsCategory("general", R.string.category_all, Icons.Default.Public),
        NewsCategory("technology", R.string.category_technology, Icons.Default.Computer),
        NewsCategory("politics", R.string.category_politics, Icons.Default.AccountBalance),
        NewsCategory("entertainment", R.string.category_entertainment, Icons.Default.Movie),
        NewsCategory("business", R.string.category_business, Icons.Default.Business),
        NewsCategory("sports", R.string.category_sports, Icons.Default.SportsSoccer),
        NewsCategory("science", R.string.category_science, Icons.Default.Science),
        NewsCategory("health", R.string.category_health, Icons.Default.HealthAndSafety)
    )

    fun findByKey(key: String): NewsCategory =
        all.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: all.first()
}
