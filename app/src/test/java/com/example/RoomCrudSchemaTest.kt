package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.api.Article
import com.example.api.ArticleSentiment
import com.example.api.Candidate
import com.example.api.Content
import com.example.api.GeminiApiService
import com.example.api.GenerateContentRequest
import com.example.api.GenerateContentResponse
import com.example.api.NewsApiService
import com.example.api.NewsArticles
import com.example.api.Part
import com.example.api.Source
import com.example.data.AppDatabase
import com.example.data.ArticleContentEntity
import com.example.data.NewsRepository
import com.example.data.toCachedEntity
import com.example.data.toContentEntity
import com.example.data.toEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RoomCrudSchemaTest {

    @Test
    fun articleContentDao_performsFullCrudOperations() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val contentDao = db.articleContentDao()
            val url = "https://news.example.com/articles/quantum-leap"

            // Create
            val initial = ArticleContentEntity(
                articleUrl = url,
                fullContent = "Initial full article body discussing quantum error correction.",
                summary = null,
                sentiment = null,
                readingTimeMinutes = 2,
                updatedAt = 10_000L
            )
            contentDao.insertContent(initial)

            // Read
            val fetched = contentDao.getContentByUrl(url)
            assertNotNull(fetched)
            assertEquals("Initial full article body discussing quantum error correction.", fetched!!.fullContent)
            assertEquals(1, contentDao.observeAllContents().first().size)

            // Update (targeted summary/sentiment + full entity update)
            val summaryRows = contentDao.updateSummary(url, "- Quantum error rate dropped", updatedAt = 12_000L)
            val sentimentRows = contentDao.updateSentiment(url, ArticleSentiment.POSITIVE.name, updatedAt = 13_000L)
            assertEquals(1, summaryRows)
            assertEquals(1, sentimentRows)

            val updated = contentDao.observeContentByUrl(url).first()
            assertNotNull(updated)
            assertEquals("- Quantum error rate dropped", updated!!.summary)
            assertEquals("POSITIVE", updated.sentiment)

            val editedEntity = updated.copy(
                fullContent = "Revised full article text.",
                readingTimeMinutes = 3,
                updatedAt = 14_000L
            )
            assertEquals(1, contentDao.updateContent(editedEntity))
            assertEquals("Revised full article text.", contentDao.getContentByUrl(url)?.fullContent)

            // Batch insert + stale delete + single delete
            contentDao.insertAllContents(
                listOf(
                    ArticleContentEntity(
                        articleUrl = "https://news.example.com/old",
                        fullContent = "Old content",
                        updatedAt = 1_000L
                    )
                )
            )
            assertEquals(1, contentDao.deleteStaleContent(cutoffTimestamp = 5_000L))
            assertNull(contentDao.getContentByUrl("https://news.example.com/old"))

            assertEquals(1, contentDao.deleteContentByUrl(url))
            assertTrue(contentDao.observeAllContents().first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun cachedArticleDaoAndArticleDao_performFullCrudOperations() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val cachedDao = db.cachedArticleDao()
            val articleDao = db.articleDao()

            // CachedArticleDao CRUD
            val article = Article(
                source = Source(id = "wired", name = "Wired"),
                author = "Alex Writer",
                title = "Edge AI Hardware Benchmark",
                description = "Detailed performance breakdown",
                url = "https://news.example.com/edge-ai",
                publishedAt = "2026-12-01T10:00:00Z",
                content = "Short preview"
            )
            cachedDao.insertArticle(article.toCachedEntity(category = "technology", position = 0, cachedAt = 5_000L))
            assertEquals(1, cachedDao.getArticleCount())

            val loaded = cachedDao.getArticleByKey("technology", article.url)
            assertNotNull(loaded)
            assertEquals("Edge AI Hardware Benchmark", loaded!!.title)

            assertEquals(1, cachedDao.searchArticles("Benchmark").first().size)

            val updatedCount = cachedDao.updateArticleContent(
                category = "technology",
                url = article.url,
                content = "Expanded full offline content",
                description = "Updated description",
                updatedAt = 9_000L
            )
            assertEquals(1, updatedCount)
            assertEquals(
                "Expanded full offline content",
                cachedDao.observeArticleByKey("technology", article.url).first()?.content
            )

            assertEquals(1, cachedDao.deleteArticleByKey("technology", article.url))
            assertEquals(0, cachedDao.getArticleCount())

            // ArticleDao (favorites) CRUD
            val favEntity = article.toEntity()
            articleDao.insertFavorite(favEntity)
            val savedFav = articleDao.getFavoriteByUrl(article.url)
            assertNotNull(savedFav)

            assertEquals(1, articleDao.updateFavorite(savedFav!!.copy(title = "Saved AI Benchmark")))
            assertEquals("Saved AI Benchmark", articleDao.observeFavoriteByUrl(article.url).first()?.title)

            assertEquals(1, articleDao.deleteFavoriteEntity(savedFav.copy(title = "Saved AI Benchmark")))
            assertNull(articleDao.getFavoriteByUrl(article.url))
        } finally {
            db.close()
        }
    }

    @Test
    fun newsRepository_persistsFetchedArticleContentSummariesAndSentimentsInRoom() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        var summaryCallCount = 0
        val fakeNewsApi = object : NewsApiService {
            override suspend fun getTopHeadlines(
                country: String,
                category: String?,
                apiKey: String,
                query: String?,
                pageSize: Int,
                page: Int
            ): NewsArticles = NewsArticles(
                status = "ok",
                totalResults = 1,
                articles = listOf(
                    Article(
                        source = Source(id = "reuters", name = "Reuters"),
                        title = "Clean Grid Expansion Accelerates",
                        description = "New transmission corridors connect solar farms.",
                        url = "https://news.example.com/clean-grid",
                        content = "Full clean grid article body stored locally in Room."
                    )
                )
            )

            override suspend fun searchNews(
                query: String,
                apiKey: String,
                sortBy: String,
                pageSize: Int,
                page: Int
            ): NewsArticles = NewsArticles()
        }

        val fakeGemini = object : GeminiApiService {
            override suspend fun generateContent(
                apiKey: String,
                request: GenerateContentRequest
            ): GenerateContentResponse {
                val prompt = request.contents.first().parts.first().text.orEmpty()
                val text = if (prompt.contains("sentiment", ignoreCase = true)) {
                    """[{"index":0,"sentiment":"Positive"}]"""
                } else {
                    summaryCallCount++
                    "- Clean grid expands rapidly."
                }
                return GenerateContentResponse(
                    candidates = listOf(Candidate(Content(listOf(Part(text)))))
                )
            }
        }

        try {
            val repository = NewsRepository(
                articleDao = db.articleDao(),
                newsApiOverride = fakeNewsApi,
                geminiApiOverride = fakeGemini,
                cachedArticleDao = db.cachedArticleDao(),
                articleContentDao = db.articleContentDao()
            )

            val fetchRes = repository.fetchTopHeadlinesResult("technology")
            val article = fetchRes.articles.first()

            val persistedContent = repository.getArticleContent(article.url)
            assertNotNull(persistedContent)
            assertEquals("Full clean grid article body stored locally in Room.", persistedContent!!.fullContent)

            val summary1 = repository.summarizeArticleContent(article)
            assertEquals("- Clean grid expands rapidly.", summary1)
            assertEquals(1, summaryCallCount)

            // Second summary read returns persisted Room summary without another API call
            val summary2 = repository.summarizeArticleContent(article)
            assertEquals("- Clean grid expands rapidly.", summary2)
            assertEquals(1, summaryCallCount)

            val sentiments = repository.analyzeArticlesSentiment(listOf(article))
            assertEquals(ArticleSentiment.POSITIVE, sentiments[article.url])
            assertEquals("POSITIVE", repository.getArticleContent(article.url)?.sentiment)

            assertEquals(1, repository.searchCachedArticles("Clean Grid").first().size)
        } finally {
            db.close()
        }
    }
}
