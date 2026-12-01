package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedArticleDao {
    @Query("SELECT * FROM cached_articles WHERE category = :category ORDER BY position ASC")
    fun observeArticlesByCategory(category: String): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE category = :category ORDER BY position ASC")
    suspend fun getArticlesByCategory(category: String): List<CachedArticleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArticles(articles: List<CachedArticleEntity>)

    @Query("DELETE FROM cached_articles WHERE category = :category")
    suspend fun clearCategoryCache(category: String)

    @Transaction
    suspend fun replaceCategoryCache(category: String, articles: List<CachedArticleEntity>) {
        clearCategoryCache(category)
        if (articles.isNotEmpty()) {
            insertArticles(articles)
        }
    }

    @Query("SELECT DISTINCT category FROM cached_articles")
    suspend fun getCachedCategories(): List<String>

    @Query("DELETE FROM cached_articles WHERE cachedAt < :cutoffTimestamp")
    suspend fun deleteStaleCache(cutoffTimestamp: Long): Int
}
