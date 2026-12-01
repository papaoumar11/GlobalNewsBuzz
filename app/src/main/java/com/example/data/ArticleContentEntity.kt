package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.api.Article
import kotlin.math.ceil
import kotlin.math.max

@Entity(
    tableName = "article_contents",
    indices = [Index(value = ["updatedAt"])]
)
data class ArticleContentEntity(
    @PrimaryKey val articleUrl: String,
    val fullContent: String,
    val summary: String? = null,
    val sentiment: String? = null,
    val readingTimeMinutes: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

fun Article.toContentEntity(
    summary: String? = null,
    sentiment: String? = null,
    updatedAt: Long = System.currentTimeMillis()
): ArticleContentEntity {
    val body = content?.takeIf { it.isNotBlank() }
        ?: description?.takeIf { it.isNotBlank() }
        ?: title.orEmpty()
    val words = body.split(Regex("\\s+")).count { it.isNotBlank() }
    val readingMinutes = max(1, ceil(words / 200.0).toInt())
    return ArticleContentEntity(
        articleUrl = url,
        fullContent = body,
        summary = summary,
        sentiment = sentiment,
        readingTimeMinutes = readingMinutes,
        updatedAt = updatedAt
    )
}
