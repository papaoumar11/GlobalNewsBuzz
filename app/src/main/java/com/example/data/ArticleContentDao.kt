package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleContentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContent(content: ArticleContentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllContents(contents: List<ArticleContentEntity>)

    @Query("SELECT * FROM article_contents ORDER BY updatedAt DESC")
    fun observeAllContents(): Flow<List<ArticleContentEntity>>

    @Query("SELECT * FROM article_contents WHERE articleUrl = :url LIMIT 1")
    suspend fun getContentByUrl(url: String): ArticleContentEntity?

    @Query("SELECT * FROM article_contents WHERE articleUrl = :url LIMIT 1")
    fun observeContentByUrl(url: String): Flow<ArticleContentEntity?>

    @Update
    suspend fun updateContent(content: ArticleContentEntity): Int

    @Query("UPDATE article_contents SET summary = :summary, updatedAt = :updatedAt WHERE articleUrl = :url")
    suspend fun updateSummary(
        url: String,
        summary: String?,
        updatedAt: Long = System.currentTimeMillis()
    ): Int

    @Query("UPDATE article_contents SET sentiment = :sentiment, updatedAt = :updatedAt WHERE articleUrl = :url")
    suspend fun updateSentiment(
        url: String,
        sentiment: String?,
        updatedAt: Long = System.currentTimeMillis()
    ): Int

    @Delete
    suspend fun deleteContent(content: ArticleContentEntity): Int

    @Query("DELETE FROM article_contents WHERE articleUrl = :url")
    suspend fun deleteContentByUrl(url: String): Int

    @Query("DELETE FROM article_contents WHERE updatedAt < :cutoffTimestamp")
    suspend fun deleteStaleContent(cutoffTimestamp: Long): Int

    @Query("DELETE FROM article_contents")
    suspend fun clearAll(): Int
}
