package com.example.data

import android.content.Context
import com.example.BuildConfig
import com.example.api.Article
import com.example.api.ArticleSentiment
import com.example.api.Content
import com.example.api.GeminiApiService
import com.example.api.GenerateContentRequest
import com.example.api.NetworkClient
import com.example.api.NewsApiService
import com.example.api.Part
import com.example.api.SentimentResponseParser
import com.example.api.Source
import com.example.notifications.BreakingNewsNotifier
import com.example.notifications.TopicAlertsPreferences
import com.example.notifications.TrendSpikeAlert
import com.example.notifications.TrendSpikeDetector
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

    fun hasLiveNewsApiKey(): Boolean =
        newsApiOverride != null || configuredNewsApiKey != null

    fun hasLiveGeminiApiKey(): Boolean =
        geminiApiOverride != null || configuredGeminiApiKey != null

    suspend fun getCachedCategories(): List<String> {
        val dao = cachedArticleDao ?: return listOf("general")
        return runCatching {
            (listOf("general") + dao.getCachedCategories()).distinct()
        }.getOrDefault(listOf("general"))
    }

    suspend fun clearStaleArticles(maxAgeMs: Long = DEFAULT_CACHE_MAX_AGE_MS): Int {
        val dao = cachedArticleDao ?: return 0
        val cutoff = System.currentTimeMillis() - maxAgeMs
        return runCatching {
            dao.deleteStaleCache(cutoff)
        }.getOrDefault(0)
    }

    suspend fun refreshCachedCategories(
        categories: List<String>? = null
    ): Int {
        if (cachedArticleDao == null || !hasLiveNewsApiKey()) return 0

        val categoriesToSync = (categories ?: getCachedCategories()).distinct()
        var refreshedCount = 0
        for (category in categoriesToSync) {
            val result = fetchTopHeadlinesResult(category)
            if (!result.isOfflineFallback && result.articles.isNotEmpty()) {
                refreshedCount++
            }
        }
        return refreshedCount
    }

    suspend fun evaluateTrendSpikes(
        context: Context,
        topicAlertsPreferences: TopicAlertsPreferences,
        articles: List<Article>,
        forceSearchTopics: Boolean = false
    ): List<TrendSpikeAlert> {
        val settings = runCatching { topicAlertsPreferences.getSnapshot() }.getOrNull() ?: return emptyList()
        if (settings.followedTopics.isEmpty()) return emptyList()

        val externalCounts = mutableMapOf<String, Int>()
        val enrichedArticles = articles.toMutableList()
        val apiKey = configuredNewsApiKey

        if (forceSearchTopics && (newsApiOverride != null || apiKey != null)) {
            for (topic in settings.followedTopics) {
                runCatching {
                    val searchRes = newsApi.searchNews(
                        query = topic,
                        apiKey = apiKey ?: "test_key",
                        pageSize = 10
                    )
                    externalCounts[topic.lowercase()] = searchRes.totalResults
                    for (article in searchRes.articles) {
                        if (enrichedArticles.none { it.url == article.url }) {
                            enrichedArticles.add(article)
                        }
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                }
            }
        }

        val spikes = TrendSpikeDetector.detectSpikes(
            followedTopics = settings.followedTopics,
            articles = enrichedArticles,
            baselines = settings.baselines,
            externalCounts = externalCounts
        )

        val updatedCounts = settings.followedTopics.associateWith { topic ->
            val localCount = TrendSpikeDetector.countTopicMatches(topic, enrichedArticles)
            val externalCount = externalCounts[topic.lowercase()] ?: 0
            maxOf(localCount, externalCount)
        }

        runCatching {
            topicAlertsPreferences.updateBaselines(
                counts = updatedCounts,
                alertedTopics = spikes.map { it.topic }.toSet()
            )
        }

        if (settings.alertsEnabled && spikes.isNotEmpty()) {
            BreakingNewsNotifier.notifyTrendSpikes(context, spikes)
        }
        return spikes
    }

    suspend fun getTopHeadlines(category: String? = null): List<Article> {
        return fetchTopHeadlinesResult(category).articles
    }

    companion object {
        const val DEFAULT_CACHE_MAX_AGE_MS: Long = 24L * 60 * 60 * 1000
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
            val isPoliticsTopic = cacheKey == "politics"
            val apiCategory = when {
                category.isNullOrBlank() || category.equals("general", ignoreCase = true) -> null
                isPoliticsTopic -> null
                else -> category.lowercase()
            }
            val apiQuery = if (isPoliticsTopic) "politics" else null
            val response = newsApi.getTopHeadlines(
                category = apiCategory,
                query = apiQuery,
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

    suspend fun analyzeArticlesSentiment(articles: List<Article>): Map<String, ArticleSentiment> {
        val apiKey = configuredGeminiApiKey
        if (geminiApiOverride == null && apiKey == null) {
            return emptyMap()
        }
        val candidates = articles.filter {
            it.url.isNotBlank() && (!it.title.isNullOrBlank() || !it.description.isNullOrBlank())
        }
        if (candidates.isEmpty()) return emptyMap()

        val combinedResults = mutableMapOf<String, ArticleSentiment>()
        for (batch in candidates.chunked(15)) {
            val articlesPrompt = buildString {
                batch.forEachIndexed { index, article ->
                    val title = article.title.orEmpty().replace("\n", " ").trim()
                    val desc = article.description.orEmpty().replace("\n", " ").trim().take(240)
                    append("[$index] Title: $title")
                    if (desc.isNotBlank()) {
                        append(" | Summary: $desc")
                    }
                    append('\n')
                }
            }
            val prompt = """
                Classify the overall sentiment of each news article below as strictly one of: Positive, Negative, or Neutral.
                Respond ONLY with a valid JSON array matching the indices, e.g.:
                [{"index":0,"sentiment":"Positive"},{"index":1,"sentiment":"Neutral"}]

                Articles:
                $articlesPrompt
            """.trimIndent()

            runCatching {
                val response = geminiApi.generateContent(
                    apiKey = apiKey ?: "test_key",
                    request = GenerateContentRequest(
                        contents = listOf(Content(listOf(Part(prompt)))),
                        systemInstruction = Content(
                            listOf(
                                Part(
                                    "You are a precise news sentiment classifier. Return only raw JSON arrays with index and sentiment ('Positive', 'Negative', or 'Neutral')."
                                )
                            )
                        )
                    )
                )
                val rawText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                combinedResults.putAll(SentimentResponseParser.parseBatchResponse(rawText, batch))
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
        }
        return combinedResults
    }

    suspend fun analyzeArticleSentiment(article: Article): ArticleSentiment? {
        return analyzeArticlesSentiment(listOf(article))[article.url]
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
        return when (normalizeCategory(category)) {
            "technology" -> listOf(
                Article(
                    source = Source(name = "TechCrunch"),
                    title = "Next-Gen Edge AI Chips Ship to Mobile Devices",
                    description = "Hardware makers unveil faster on-device neural accelerators.",
                    url = "https://example.com/tech/1",
                    publishedAt = "2026-12-01T10:00:00Z"
                ),
                Article(
                    source = Source(name = "The Verge"),
                    title = "Open Source Mobile Frameworks Gain Momentum",
                    description = "Developers adopt declarative UI tooling across platforms.",
                    url = "https://example.com/tech/2",
                    publishedAt = "2026-12-01T08:30:00Z"
                )
            )
            "politics" -> listOf(
                Article(
                    source = Source(name = "Reuters"),
                    title = "Lawmakers Debate Global Digital Trade Accord",
                    description = "Parliamentary committees review cross-border data standards.",
                    url = "https://example.com/politics/1",
                    publishedAt = "2026-12-01T09:45:00Z"
                ),
                Article(
                    source = Source(name = "Associated Press"),
                    title = "Summit Leaders Outline Clean Energy Policy Targets",
                    description = "Regional coalitions agree on multi-year infrastructure funding.",
                    url = "https://example.com/politics/2",
                    publishedAt = "2026-12-01T07:15:00Z"
                )
            )
            "entertainment" -> listOf(
                Article(
                    source = Source(name = "Variety"),
                    title = "International Film Festival Announces Award Winners",
                    description = "Independent directors sweep major jury categories this season.",
                    url = "https://example.com/entertainment/1",
                    publishedAt = "2026-12-01T09:20:00Z"
                ),
                Article(
                    source = Source(name = "The Hollywood Reporter"),
                    title = "Live Concert Tours Set New Attendance Milestones",
                    description = "Global stadium shows expand dates into early next year.",
                    url = "https://example.com/entertainment/2",
                    publishedAt = "2026-12-01T06:50:00Z"
                )
            )
            else -> {
                val catLabel = category?.replaceFirstChar { it.uppercase() } ?: "World"
                listOf(
                    Article(
                        source = Source(name = "TechCrunch"),
                        title = "New AI Model Released — $catLabel",
                        description = "Engineers showcase faster on-device intelligence for phones.",
                        url = "https://example.com/$catLabel/1",
                        publishedAt = "2026-12-01T10:00:00Z"
                    ),
                    Article(
                        source = Source(name = "BBC News"),
                        title = "Global Markets Rally — $catLabel",
                        description = "International indexes post steady gains across major sectors.",
                        url = "https://example.com/$catLabel/2",
                        publishedAt = "2026-12-01T09:00:00Z"
                    ),
                    Article(
                        source = Source(name = "The Verge"),
                        title = "Next Gen Smartphone Review — $catLabel",
                        description = "Evaluating display durability and battery efficiency.",
                        url = "https://example.com/$catLabel/3",
                        publishedAt = "2026-12-01T08:00:00Z",
                        urlToImage = "https://images.unsplash.com/photo-1511707171634-5f897ff02aa9?q=80&w=600&auto=format&fit=crop"
                    )
                )
            }
        }
    }
}
