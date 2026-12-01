package com.example.data

import androidx.room.Entity
import androidx.room.Index
import com.example.api.Article
import com.example.api.Source

@Entity(
    tableName = "cached_articles",
    primaryKeys = ["category", "url"],
    indices = [
        Index(value = ["category"]),
        Index(value = ["cachedAt"]),
        Index(value = ["url"])
    ]
)
data class CachedArticleEntity(
    val category: String,
    val url: String,
    val sourceId: String?,
    val sourceName: String?,
    val author: String?,
    val title: String?,
    val description: String?,
    val urlToImage: String?,
    val publishedAt: String?,
    val content: String?,
    val position: Int,
    val cachedAt: Long = System.currentTimeMillis()
)

fun Article.toCachedEntity(
    category: String,
    position: Int,
    cachedAt: Long = System.currentTimeMillis()
): CachedArticleEntity = CachedArticleEntity(
    category = category,
    url = url,
    sourceId = source?.id,
    sourceName = source?.name,
    author = author,
    title = title,
    description = description,
    urlToImage = urlToImage,
    publishedAt = publishedAt,
    content = content,
    position = position,
    cachedAt = cachedAt
)

fun CachedArticleEntity.toArticle(): Article = Article(
    source = Source(
        id = sourceId,
        name = sourceName ?: "Unknown"
    ),
    author = author,
    title = title,
    description = description,
    url = url,
    urlToImage = urlToImage,
    publishedAt = publishedAt,
    content = content
)
