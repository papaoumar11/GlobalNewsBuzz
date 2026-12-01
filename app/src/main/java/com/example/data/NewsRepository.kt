package com.example.data

import com.example.BuildConfig
import com.example.api.Article
import com.example.api.Content
import com.example.api.GeminiApiService
import com.example.api.GenerateContentRequest
import com.example.api.NetworkClient
import com.example.api.NewsApiService
import com.example.api.Part
import com.example.api.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

data class FetchHeadlinesResult(
    val articles: List<Article>,
    val isFromCache: Boolean = false,
    val isOfflineFallback: Boolean = false
)

class NewsRepository(
    private val articleDao: ArticleDao,
    private val newsApiOverride: NewsApiService? = null,
    private val geminiApiOverride: GeminiApiService? = null,
    private val cachedArticleDao: CachedArticleDao? = null
) {
    private val newsApi by lazy { newsApiOverride ?: NetworkClient.newsApiService }
    private val geminiApi by lazy { geminiApiOverride ?: NetworkClient.geminiApiService }

    private val configuredNewsApiKey: String? = BuildConfig.NEWS_API_KEY
        .takeIf { it.isNotBlank() && it != "MY_NEWS_API_KEY" }

    private val configuredGeminiApiKey: String? = BuildConfig.GEMINI_API_KEY
        .takeIf { it.isNotBlank() && it != "MY_GEMINI_API_KEY" }

    fun observeCachedHeadlines(category: String? = null): Flow<List<Article>> {
        val dao = cachedArticleDao ?: return flowOf(emptyList())
        val cacheKey = normalizeCategory(category)
        return dao.observeArticlesByCategory(cacheKey)
            .map { entities -> entities.map { it.toArticle() } }
            .catch { emit(emptyList()) }
    }

    suspend fun getTopHeadlines(category: String? = null): List<Article> {
        return fetchTopHeadlinesResult(category).articles
    }

    suspend fun fetchTopHeadlinesResult(category: String? = null): FetchHeadlinesResult {
        val cacheKey = normalizeCategory(category)
        val apiKey = configuredNewsApiKey

        if (newsApiOverride == null && apiKey == null) {
            val cached = loadCachedArticles(cacheKey)
            if (cached.isNotEmpty()) {
                return FetchHeadlinesResult(
                    articles = cached,
                    isFromCache = true,
                    isOfflineFallback = false
                )
            }
            return FetchHeadlinesResult(
                articles = getMockArticles(category),
                isFromCache = false,
                isOfflineFallback = false
            )
        }

        return try {
            val response = newsApi.getTopHeadlines(
                category = category,
                apiKey = apiKey ?: "test_key"
            )
            val validArticles = response.articles.filter { it.url.isNotBlank() }
            if (validArticles.isNotEmpty()) {
                cacheArticles(cacheKey, validArticles)
                FetchHeadlinesResult(
                    articles = validArticles,
                    isFromCache = false,
                    isOfflineFallback = false
                )
            } else {
                val cached = loadCachedArticles(cacheKey)
                if (cached.isNotEmpty()) {
                    FetchHeadlinesResult(
                        articles = cached,
                        isFromCache = true,
                        isOfflineFallback = false
                    )
                } else {
                    FetchHeadlinesResult(articles = emptyList())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            val cached = loadCachedArticles(cacheKey)
            if (cached.isNotEmpty()) {
                FetchHeadlinesResult(
                    articles = cached,
                    isFromCache = true,
                    isOfflineFallback = true
                )
            } else {
                FetchHeadlinesResult(
                    articles = getMockArticles(category),
                    isFromCache = false,
                    isOfflineFallback = true
                )
            }
        }
    }

    private suspend fun cacheArticles(category: String, articles: List<Article>) {
        val dao = cachedArticleDao ?: return
        val now = System.currentTimeMillis()
        val entities = articles.mapIndexed { index, article ->
            article.toCachedEntity(category = category, position = index, cachedAt = now)
        }
        runCatching {
            dao.replaceCategoryCache(category, entities)
        }
    }

    private suspend fun loadCachedArticles(category: String): List<Article> {
        val dao = cachedArticleDao ?: return emptyList()
        return runCatching {
            dao.getArticlesByCategory(category).map { it.toArticle() }
        }.getOrDefault(emptyList())
    }

    private fun normalizeCategory(category: String?): String =
        category?.takeIf { it.isNotBlank() }?.lowercase() ?: "general"

    suspend fun searchNewsWithAI(query: String): String {
        val apiKey = configuredGeminiApiKey
        if (geminiApiOverride == null && apiKey == null) {
            return "AI summary is unavailable until a Gemini API key is configured in Secrets."
        }
        return try {
            val res = geminiApi.generateContent(
                apiKey = apiKey ?: "test_key",
                request = GenerateContentRequest(
                    contents = listOf(
                        Content(listOf(Part("Please provide a brief, professional summary of the latest news about: $query")))
                    )
                )
            )
            res.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: "No results found."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            "AI summary unavailable: ${e.message ?: "Network error"}"
        }
    }

    suspend fun translateText(text: String, targetLanguage: String): String {
        if (text.isBlank()) return text
        val apiKey = configuredGeminiApiKey
        if (geminiApiOverride == null && apiKey == null) {
            return text
        }
        return try {
            val res = geminiApi.generateContent(
                apiKey = apiKey ?: "test_key",
                request = GenerateContentRequest(
                    contents = listOf(
                        Content(listOf(Part("Translate the following text into $targetLanguage. Only provide the translation, no other text:\n$text")))
                    )
                )
            )
            res.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: text
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            text
        }
    }

    suspend fun summarizeArticleContent(article: Article): String {
        val textToSummarize = article.content ?: article.description ?: article.title ?: ""
        if (textToSummarize.isBlank()) return "No content available to summarize."
        val apiKey = configuredGeminiApiKey
        if (geminiApiOverride == null && apiKey == null) {
            return "AI summary is unavailable until a Gemini API key is configured in Secrets."
        }
        return try {
            val res = geminiApi.generateContent(
                apiKey = apiKey ?: "test_key",
                request = GenerateContentRequest(
                    contents = listOf(
                        Content(listOf(Part("Generate a brief bullet-point summary of the following article content:\n$textToSummarize")))
                    )
                )
            )
            res.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: "Failed to generate summary."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            "AI summary unavailable: ${e.message ?: "Network error"}"
        }
    }

    fun getFavorites(): Flow<List<Article>> {
        return articleDao.getFavorites()
            .map { entities -> entities.map { it.toArticle() } }
            .catch { emit(emptyList()) }
    }

    suspend fun toggleFavorite(article: Article, isFav: Boolean) {
        if (isFav) {
            articleDao.deleteFavorite(article.url)
        } else {
            articleDao.insertFavorite(article.toEntity())
        }
    }

    private fun getMockArticles(category: String?): List<Article> {
        val catStr = category ?: "General"
        return listOf(
            Article(
                source = Source(name = "TechCrunch"),
                title = "New AI Model Released $catStr",
                description = "Google just announced a new AI model for mobile devices.",
                url = "https://example.com/1",
                publishedAt = "2026-05-29T10:00:00Z"
            ),
            Article(
                source = Source(name = "BBC News"),
                title = "Global Markets Rally $catStr",
                description = "Stock markets around the world hit record highs today.",
                url = "https://example.com/2",
                publishedAt = "2026-05-29T09:00:00Z"
            ),
            Article(
                source = Source(name = "The Verge"),
                title = "Next Gen Smartphone Review $catStr",
                description = "Is the new foldable worth the price? We find out.",
                url = "https://example.com/3",
                publishedAt = "2026-05-29T08:00:00Z",
                urlToImage = "https://images.unsplash.com/photo-1511707171634-5f897ff02aa9?q=80&w=600&auto=format&fit=crop"
            )
        )
    }
}
