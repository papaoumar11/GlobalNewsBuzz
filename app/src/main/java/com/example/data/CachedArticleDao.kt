package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedArticleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArticle(article: CachedArticleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArticles(articles: List<CachedArticleEntity>)

    @Query("SELECT * FROM cached_articles ORDER BY cachedAt DESC, position ASC")
    fun observeAllArticles(): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE category = :category ORDER BY position ASC")
    fun observeArticlesByCategory(category: String): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE category = :category ORDER BY position ASC")
    suspend fun getArticlesByCategory(category: String): List<CachedArticleEntity>

    @Query("SELECT * FROM cached_articles WHERE category = :category AND url = :url LIMIT 1")
    suspend fun getArticleByKey(category: String, url: String): CachedArticleEntity?

    @Query("SELECT * FROM cached_articles WHERE category = :category AND url = :url LIMIT 1")
    fun observeArticleByKey(category: String, url: String): Flow<CachedArticleEntity?>

    @Query(
        "SELECT * FROM cached_articles " +
            "WHERE title LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%' " +
            "ORDER BY cachedAt DESC, position ASC"
    )
    fun searchArticles(query: String): Flow<List<CachedArticleEntity>>

    @Query("SELECT DISTINCT category FROM cached_articles")
    suspend fun getCachedCategories(): List<String>

    @Query("SELECT COUNT(*) FROM cached_articles")
    suspend fun getArticleCount(): Int

    @Update
    suspend fun updateArticle(article: CachedArticleEntity): Int

    @Query(
        "UPDATE cached_articles SET content = :content, description = :description, cachedAt = :updatedAt " +
            "WHERE category = :category AND url = :url"
    )
    suspend fun updateArticleContent(
        category: String,
        url: String,
        content: String?,
        description: String?,
        updatedAt: Long = System.currentTimeMillis()
    ): Int

    @Delete
    suspend fun deleteArticle(article: CachedArticleEntity): Int

    @Query("DELETE FROM cached_articles WHERE category = :category AND url = :url")
    suspend fun deleteArticleByKey(category: String, url: String): Int

    @Query("DELETE FROM cached_articles WHERE category = :category")
    suspend fun clearCategoryCache(category: String)

    @Transaction
    suspend fun replaceCategoryCache(category: String, articles: List<CachedArticleEntity>) {
        clearCategoryCache(category)
        if (articles.isNotEmpty()) {
            insertArticles(articles)
        }
    }

    @Query("DELETE FROM cached_articles WHERE cachedAt < :cutoffTimestamp")
    suspend fun deleteStaleCache(cutoffTimestamp: Long): Int

    @Query("DELETE FROM cached_articles")
    suspend fun clearAll(): Int
}
