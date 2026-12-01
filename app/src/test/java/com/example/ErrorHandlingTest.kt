package com.example

import com.example.api.Article
import com.example.api.GeminiApiService
import com.example.api.GenerateContentRequest
import com.example.api.GenerateContentResponse
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Source
import com.example.data.ArticleDao
import com.example.data.ArticleEntity
import com.example.data.NewsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ErrorHandlingTest {

    private class FakeArticleDao : ArticleDao {
        override fun getFavorites(): Flow<List<ArticleEntity>> = flowOf(emptyList())
        override suspend fun getFavoriteByUrl(url: String): ArticleEntity? = null
        override fun observeFavoriteByUrl(url: String): Flow<ArticleEntity?> = flowOf(null)
        override suspend fun insertFavorite(article: ArticleEntity) = Unit
        override suspend fun insertFavorites(articles: List<ArticleEntity>) = Unit
        override suspend fun updateFavorite(article: ArticleEntity): Int = 0
        override suspend fun deleteFavoriteEntity(article: ArticleEntity): Int = 0
        override suspend fun deleteFavorite(url: String) = Unit
        override suspend fun clearAllFavorites(): Int = 0
    }

    @Test
    fun getTopHeadlines_fallsBackSafelyOnIoError() = runTest {
        val failingNewsApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles = throw IOException("Simulated network outage")

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles = throw IOException("Simulated network outage")
        }

        val repository = NewsRepository(
            articleDao = FakeArticleDao(),
            newsApiOverride = failingNewsApi
        )

        val articles = repository.getTopHeadlines("technology")
        assertTrue(articles.isNotEmpty())
    }

    @Test(expected = CancellationException::class)
    fun getTopHeadlines_propagatesCancellationException() = runTest {
        val cancellingNewsApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles = throw CancellationException("Cancelled")

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles = throw CancellationException("Cancelled")
        }

        val repository = NewsRepository(
            articleDao = FakeArticleDao(),
            newsApiOverride = cancellingNewsApi
        )

        repository.getTopHeadlines("general")
    }

    @Test
    fun aiMethods_handleApiErrorsGracefullyWithoutCrashing() = runTest {
        val failingGeminiApi = object : GeminiApiService {
            override suspend fun generateContent(
                apiKey: String,
                request: GenerateContentRequest
            ): GenerateContentResponse = throw IOException("Gemini unreachable")
        }

        val repository = NewsRepository(
            articleDao = FakeArticleDao(),
            geminiApiOverride = failingGeminiApi
        )

        val searchMessage = repository.searchNewsWithAI("world economy")
        assertTrue(searchMessage.contains("AI summary unavailable"))

        val article = Article(
            source = Source(name = "GlobalDesk"),
            title = "Breaking Report",
            description = "Detailed description",
            url = "https://example.com/article"
        )
        val summaryMessage = repository.summarizeArticleContent(article)
        assertTrue(summaryMessage.contains("AI summary unavailable"))

        val original = "Hello World"
        val translated = repository.translateText(original, "French")
        assertEquals(original, translated)
    }
}
