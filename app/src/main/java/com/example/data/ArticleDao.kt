package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleDao {
    @Query("SELECT * FROM favorites ORDER BY timestamp DESC")
    fun getFavorites(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM favorites WHERE url = :url LIMIT 1")
    suspend fun getFavoriteByUrl(url: String): ArticleEntity?

    @Query("SELECT * FROM favorites WHERE url = :url LIMIT 1")
    fun observeFavoriteByUrl(url: String): Flow<ArticleEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(article: ArticleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(articles: List<ArticleEntity>)

    @Update
    suspend fun updateFavorite(article: ArticleEntity): Int

    @Delete
    suspend fun deleteFavoriteEntity(article: ArticleEntity): Int

    @Query("DELETE FROM favorites WHERE url = :url")
    suspend fun deleteFavorite(url: String)

    @Query("DELETE FROM favorites")
    suspend fun clearAllFavorites(): Int
}
