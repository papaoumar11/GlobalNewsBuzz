package com.example.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class NewsArticles(
    @param:Json(name = "status") val status: String = "",
    @param:Json(name = "totalResults") val totalResults: Int = 0,
    @param:Json(name = "articles") val articles: List<Article> = emptyList()
)

@JsonClass(generateAdapter = true)
data class Article(
    @param:Json(name = "source") val source: Source? = null,
    @param:Json(name = "author") val author: String? = null,
    @param:Json(name = "title") val title: String? = null,
    @param:Json(name = "description") val description: String? = null,
    @param:Json(name = "url") val url: String = "",
    @param:Json(name = "urlToImage") val urlToImage: String? = null,
    @param:Json(name = "publishedAt") val publishedAt: String? = null,
    @param:Json(name = "content") val content: String? = null
)

@JsonClass(generateAdapter = true)
data class Source(
    @param:Json(name = "id") val id: String? = null,
    @param:Json(name = "name") val name: String = "Unknown"
)

typealias NewsResponse = NewsArticles
typealias NewsArticle = Article
